package com.example.export

import android.content.Context
import com.example.data.ExtractedApkDao
import com.example.data.ExtractedApkEntity
import com.example.data.InstalledAppInfo
import com.example.data.LocalApkExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

sealed interface ExportPipelineEvent {
    data class JobCompleted(val job: ExportJob, val entity: ExtractedApkEntity) : ExportPipelineEvent
    data class JobFailed(val job: ExportJob, val error: String) : ExportPipelineEvent
    data class BatchFinished(val completed: Int, val failed: Int, val exportedLocal: Int) : ExportPipelineEvent
    data class ShareReady(val file: File, val title: String) : ExportPipelineEvent
}

/**
 * Staged APK export pipeline:
 *   Inspect -> Package (atomic .tmp file) -> Verify SHA-256 & Archive -> Index (Room) -> Local Downloads Export
 *
 * Uses a single sequential background worker coroutine on Dispatchers.IO to avoid
 * storage thrashing and keep byte-level progress responsive and cancellable.
 */
class ApkExportPipeline(
    private val context: Context,
    private val dao: ExtractedApkDao,
    private val scope: CoroutineScope
) {
    private val vaultDir: File
        get() = File(context.filesDir, "extracted_apks").apply { if (!exists()) mkdirs() }

    private val _state = MutableStateFlow(ExportPipelineState())
    val state: StateFlow<ExportPipelineState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<ExportPipelineEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<ExportPipelineEvent> = _events.asSharedFlow()

    private var workerJob: Job? = null
    private var currentActiveExecutionJob: Job? = null
    private var activeJobId: String? = null
    private val cancelledIds = mutableSetOf<String>()

    fun enqueue(
        app: InstalledAppInfo,
        options: ExportOptions,
        shareAfterExport: Boolean = false
    ): ExportJob {
        val fileName = ExportFileNaming.buildFileName(app, options)
        val totalBytes = if (ExportFileNaming.shouldBundleSplits(app, options)) {
            app.totalSizeBytes
        } else {
            app.baseSizeBytes
        }
        val job = ExportJob(
            id = UUID.randomUUID().toString(),
            app = app,
            options = options,
            shareAfterExport = shareAfterExport,
            totalBytes = totalBytes,
            outputFileName = fileName
        )
        _state.update { it.copy(jobs = it.jobs + job) }
        ensureWorkerRunning()
        return job
    }

    fun enqueueMany(apps: List<InstalledAppInfo>, options: ExportOptions): List<ExportJob> {
        if (apps.isEmpty()) return emptyList()
        val newJobs = apps.map { app ->
            val fileName = ExportFileNaming.buildFileName(app, options)
            val totalBytes = if (ExportFileNaming.shouldBundleSplits(app, options)) {
                app.totalSizeBytes
            } else {
                app.baseSizeBytes
            }
            ExportJob(
                id = UUID.randomUUID().toString(),
                app = app,
                options = options,
                totalBytes = totalBytes,
                outputFileName = fileName
            )
        }
        _state.update { it.copy(jobs = it.jobs + newJobs) }
        ensureWorkerRunning()
        return newJobs
    }

    fun cancelJob(jobId: String) {
        cancelledIds.add(jobId)
        if (activeJobId == jobId) {
            currentActiveExecutionJob?.cancel()
        } else {
            updateJob(jobId) {
                it.copy(
                    stage = ExportStage.CANCELLED,
                    finishedAtMillis = System.currentTimeMillis()
                )
            }
        }
    }

    fun cancelAll() {
        val snapshot = _state.value.jobs
        snapshot.filter { !it.stage.isTerminal }.forEach { job ->
            cancelledIds.add(job.id)
            if (job.id != activeJobId) {
                updateJob(job.id) {
                    it.copy(
                        stage = ExportStage.CANCELLED,
                        finishedAtMillis = System.currentTimeMillis()
                    )
                }
            }
        }
        currentActiveExecutionJob?.cancel()
    }

    fun retryJob(jobId: String) {
        val target = _state.value.jobs.firstOrNull { it.id == jobId } ?: return
        if (!target.stage.isTerminal) return
        cancelledIds.remove(jobId)
        updateJob(jobId) {
            it.copy(
                stage = ExportStage.QUEUED,
                bytesProcessed = 0L,
                stageProgress = 0f,
                overallProgress = 0f,
                errorMessage = null,
                localExportLabel = null,
                finishedAtMillis = 0L
            )
        }
        ensureWorkerRunning()
    }

    fun clearFinished() {
        _state.update { current ->
            current.copy(jobs = current.jobs.filter { !it.stage.isTerminal })
        }
    }

    private fun ensureWorkerRunning() {
        if (workerJob?.isActive == true) return
        workerJob = scope.launch(Dispatchers.IO) {
            var completedInRun = 0
            var failedInRun = 0
            var exportedLocalInRun = 0

            while (true) {
                val nextJob = _state.value.jobs.firstOrNull { it.stage == ExportStage.QUEUED }
                    ?: break

                if (nextJob.id in cancelledIds) {
                    cancelledIds.remove(nextJob.id)
                    updateJob(nextJob.id) {
                        it.copy(
                            stage = ExportStage.CANCELLED,
                            finishedAtMillis = System.currentTimeMillis()
                        )
                    }
                    continue
                }

                activeJobId = nextJob.id
                val execJob = launch {
                    runPipelineForJob(
                        job = nextJob,
                        onCompleted = { completedInRun++ },
                        onLocalSaved = { exportedLocalInRun++ },
                        onFailed = { failedInRun++ }
                    )
                }
                currentActiveExecutionJob = execJob
                execJob.join()
                currentActiveExecutionJob = null
                activeJobId = null
            }

            if (completedInRun + failedInRun > 1) {
                _events.tryEmit(
                    ExportPipelineEvent.BatchFinished(
                        completed = completedInRun,
                        failed = failedInRun,
                        exportedLocal = exportedLocalInRun
                    )
                )
            }
        }
    }

    private suspend fun runPipelineForJob(
        job: ExportJob,
        onCompleted: () -> Unit,
        onLocalSaved: () -> Unit,
        onFailed: () -> Unit
    ) {
        val options = job.options
        val app = job.app
        val bundleSplits = ExportFileNaming.shouldBundleSplits(app, options)
        val finalName = job.outputFileName.ifBlank { ExportFileNaming.buildFileName(app, options) }
        val finalFile = File(vaultDir, finalName)
        val stagingFile = File(vaultDir, "$finalName.tmp")
        val canExportDownloads = options.exportToDownloads && LocalApkExporter.supportsDirectDownloadsExport()

        try {
            // Stage 1: Inspect source APK(s)
            updateStage(job.id, ExportStage.INSPECTING, 0.3f, 0L, job.totalBytes, options, canExportDownloads)
            currentCoroutineContext().ensureActive()

            val baseFile = File(app.sourceDir)
            if (!baseFile.exists() || !baseFile.canRead()) {
                error("Source APK file is not accessible.")
            }

            val splitFiles = if (bundleSplits) {
                app.splitSourceDirs.map { File(it) }.filter { it.exists() && it.canRead() }
            } else {
                emptyList()
            }
            val totalInputBytes = (baseFile.length() + splitFiles.sumOf { it.length() }).coerceAtLeast(1L)

            // Stage 2: Atomic packaging to .tmp file with live byte progress
            if (stagingFile.exists()) stagingFile.delete()
            updateStage(job.id, ExportStage.PACKAGING, 0f, 0L, totalInputBytes, options, canExportDownloads)

            packageToStaging(
                jobId = job.id,
                baseFile = baseFile,
                splitFiles = splitFiles,
                stagingFile = stagingFile,
                totalInputBytes = totalInputBytes,
                options = options,
                canExportDownloads = canExportDownloads
            )

            currentCoroutineContext().ensureActive()

            // Stage 3: Verify archive integrity & compute SHA-256 checksum
            val sha256 = if (options.verifyIntegrity) {
                updateStage(
                    job.id,
                    ExportStage.CHECKSUMMING,
                    0f,
                    0L,
                    stagingFile.length().coerceAtLeast(1L),
                    options,
                    canExportDownloads
                )
                verifyArchiveHeader(stagingFile)
                computeSha256WithProgress(job.id, stagingFile, options, canExportDownloads)
            } else {
                ""
            }

            currentCoroutineContext().ensureActive()

            // Atomic promotion from .tmp -> final file
            if (finalFile.exists()) finalFile.delete()
            if (!stagingFile.renameTo(finalFile)) {
                stagingFile.copyTo(finalFile, overwrite = true)
                stagingFile.delete()
            }

            // Stage 4: Persist metadata in Room index
            updateStage(
                job.id,
                ExportStage.INDEXING,
                0.5f,
                finalFile.length(),
                finalFile.length(),
                options,
                canExportDownloads
            )
            val entity = ExtractedApkEntity(
                id = finalName,
                appName = app.label,
                packageName = app.packageName,
                versionName = app.versionName,
                versionCode = app.versionCode,
                isSystemApp = app.isSystemApp,
                sizeBytes = finalFile.length(),
                installedAtMillis = app.firstInstallTime,
                extractedAtMillis = System.currentTimeMillis(),
                fileName = finalName,
                filePath = finalFile.absolutePath,
                isBundle = splitFiles.isNotEmpty(),
                splitCount = splitFiles.size,
                minSdkVersion = app.minSdkVersion,
                targetSdkVersion = app.targetSdkVersion,
                sha256 = sha256
            )
            dao.upsert(entity)

            // Stage 5: Optional export to device Downloads/APK Vault via MediaStore
            var savedLabel: String? = null
            if (canExportDownloads) {
                updateStage(
                    job.id,
                    ExportStage.EXPORTING_LOCAL,
                    0.35f,
                    finalFile.length(),
                    finalFile.length(),
                    options,
                    canExportDownloads
                )
                currentCoroutineContext().ensureActive()
                val localResult = LocalApkExporter.saveToDownloads(context, finalFile, finalName)
                localResult.onSuccess { label ->
                    savedLabel = label
                    dao.updateSavedLocallyLabel(entity.id, label)
                    onLocalSaved()
                }
            }

            val finalEntity = if (savedLabel != null) entity.copy(savedLocallyLabel = savedLabel) else entity
            val completedJob = _state.value.jobs.firstOrNull { it.id == job.id }?.copy(
                stage = ExportStage.COMPLETED,
                bytesProcessed = finalFile.length(),
                totalBytes = finalFile.length(),
                stageProgress = 1f,
                overallProgress = 1f,
                resultEntity = finalEntity,
                localExportLabel = savedLabel,
                finishedAtMillis = System.currentTimeMillis()
            )
            if (completedJob != null) {
                updateJob(job.id) { completedJob }
                _events.tryEmit(ExportPipelineEvent.JobCompleted(completedJob, finalEntity))
                if (completedJob.shareAfterExport) {
                    _events.tryEmit(ExportPipelineEvent.ShareReady(finalFile, app.label))
                }
            }
            onCompleted()
        } catch (ce: CancellationException) {
            runCatching { if (stagingFile.exists()) stagingFile.delete() }
            cancelledIds.remove(job.id)
            updateJob(job.id) {
                it.copy(
                    stage = ExportStage.CANCELLED,
                    finishedAtMillis = System.currentTimeMillis()
                )
            }
            throw ce
        } catch (t: Throwable) {
            runCatching { if (stagingFile.exists()) stagingFile.delete() }
            val message = t.message?.takeIf { it.isNotBlank() } ?: "Unexpected export error."
            updateJob(job.id) {
                it.copy(
                    stage = ExportStage.FAILED,
                    errorMessage = message,
                    finishedAtMillis = System.currentTimeMillis()
                )
            }
            _state.value.jobs.firstOrNull { it.id == job.id }?.let { failedJob ->
                _events.tryEmit(ExportPipelineEvent.JobFailed(failedJob, message))
            }
            onFailed()
        }
    }

    private suspend fun packageToStaging(
        jobId: String,
        baseFile: File,
        splitFiles: List<File>,
        stagingFile: File,
        totalInputBytes: Long,
        options: ExportOptions,
        canExportDownloads: Boolean
    ) = withContext(Dispatchers.IO) {
        val buffer = ByteArray(64 * 1024)
        var copied = 0L
        var lastEmitBytes = 0L
        val emitThreshold = (totalInputBytes / 40L).coerceAtLeast(128 * 1024L)

        if (splitFiles.isEmpty()) {
            FileInputStream(baseFile).use { input ->
                FileOutputStream(stagingFile).use { output ->
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        currentCoroutineContext().ensureActive()
                        output.write(buffer, 0, read)
                        copied += read
                        if (copied - lastEmitBytes >= emitThreshold || copied >= totalInputBytes) {
                            lastEmitBytes = copied
                            val fraction = (copied.toFloat() / totalInputBytes).coerceIn(0f, 1f)
                            updateStage(jobId, ExportStage.PACKAGING, fraction, copied, totalInputBytes, options, canExportDownloads)
                        }
                    }
                    output.flush()
                }
            }
        } else {
            val allParts = buildList {
                add("base.apk" to baseFile)
                splitFiles.forEachIndexed { index, f ->
                    val name = f.name.ifBlank { "split_$index.apk" }
                    add(name to f)
                }
            }
            ZipOutputStream(BufferedOutputStream(FileOutputStream(stagingFile))).use { zipOut ->
                allParts.forEach { (entryName, partFile) ->
                    zipOut.putNextEntry(ZipEntry(entryName))
                    FileInputStream(partFile).use { input ->
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            currentCoroutineContext().ensureActive()
                            zipOut.write(buffer, 0, read)
                            copied += read
                            if (copied - lastEmitBytes >= emitThreshold || copied >= totalInputBytes) {
                                lastEmitBytes = copied
                                val fraction = (copied.toFloat() / totalInputBytes).coerceIn(0f, 1f)
                                updateStage(jobId, ExportStage.PACKAGING, fraction, copied, totalInputBytes, options, canExportDownloads)
                            }
                        }
                    }
                    zipOut.closeEntry()
                }
                zipOut.flush()
            }
        }
    }

    private fun verifyArchiveHeader(file: File) {
        if (!file.exists() || file.length() < 4L) {
            error("Output package is empty or truncated.")
        }
        // Standard APK / APKS files are ZIP archives starting with PK\x03\x04
        RandomAccessFile(file, "r").use { raf ->
            val magic = ByteArray(4)
            raf.readFully(magic)
            val isZip = magic[0] == 0x50.toByte() && magic[1] == 0x4B.toByte()
            if (!isZip) {
                error("Archive header verification failed.")
            }
        }
        // Ensure central directory is readable
        ZipFile(file).use { zip ->
            if (zip.size() == 0) error("Archive contains no entries.")
        }
    }

    private suspend fun computeSha256WithProgress(
        jobId: String,
        file: File,
        options: ExportOptions,
        canExportDownloads: Boolean
    ): String = withContext(Dispatchers.IO) {
        val total = file.length().coerceAtLeast(1L)
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var hashed = 0L
        var lastEmit = 0L
        val emitStep = (total / 16L).coerceAtLeast(256 * 1024L)

        FileInputStream(file).use { input ->
            var read: Int
            while (input.read(buffer).also { read = it } != -1) {
                currentCoroutineContext().ensureActive()
                digest.update(buffer, 0, read)
                hashed += read
                if (hashed - lastEmit >= emitStep || hashed >= total) {
                    lastEmit = hashed
                    val fraction = (hashed.toFloat() / total).coerceIn(0f, 1f)
                    updateStage(jobId, ExportStage.CHECKSUMMING, fraction, hashed, total, options, canExportDownloads)
                }
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun updateStage(
        jobId: String,
        stage: ExportStage,
        stageFraction: Float,
        bytesProcessed: Long,
        totalBytes: Long,
        options: ExportOptions,
        canExportDownloads: Boolean
    ) {
        val overall = ExportFileNaming.computeOverallJobProgress(
            stage = stage,
            stageFraction = stageFraction,
            verifyIntegrity = options.verifyIntegrity,
            exportToDownloads = canExportDownloads
        )
        updateJob(jobId) {
            it.copy(
                stage = stage,
                stageProgress = stageFraction.coerceIn(0f, 1f),
                overallProgress = overall,
                bytesProcessed = bytesProcessed,
                totalBytes = totalBytes,
                startedAtMillis = if (it.startedAtMillis == 0L) System.currentTimeMillis() else it.startedAtMillis
            )
        }
    }

    private fun updateJob(jobId: String, transform: (ExportJob) -> ExportJob) {
        _state.update { current ->
            current.copy(
                jobs = current.jobs.map { if (it.id == jobId) transform(it) else it }
            )
        }
    }
}
