package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.ui.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApkRepository(
    private val context: Context,
    private val dao: ExtractedApkDao
) {
    private val vaultDir: File
        get() = File(context.filesDir, "extracted_apks").apply { if (!exists()) mkdirs() }

    private val shareCacheDir: File
        get() = File(context.cacheDir, "share_cache").apply { if (!exists()) mkdirs() }

    fun observeExtractedApks(): Flow<List<ExtractedApkEntity>> = dao.observeAll()

    suspend fun syncDatabaseWithDisk() = withContext(Dispatchers.IO) {
        val entries = dao.getAll()
        val staleIds = entries.filter { !File(it.filePath).exists() }.map { it.id }
        if (staleIds.isNotEmpty()) {
            dao.deleteByIds(staleIds)
        }
    }

    suspend fun loadInstalledApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val packages: List<PackageInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }

        packages.mapNotNull { pkg ->
            val appInfo = pkg.applicationInfo ?: return@mapNotNull null
            val sourceDir = appInfo.sourceDir ?: return@mapNotNull null
            val baseFile = File(sourceDir)
            if (!baseFile.exists()) return@mapNotNull null

            val splitDirs = appInfo.splitSourceDirs?.filter { File(it).exists() }.orEmpty()
            val baseSize = baseFile.length()
            val splitSize = splitDirs.sumOf { File(it).length() }
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                .getOrDefault(pkg.packageName)
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkg.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkg.versionCode.toLong()
            }

            val permissionCount = runCatching {
                val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(
                        pkg.packageName,
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg.packageName, PackageManager.GET_PERMISSIONS)
                }
                pInfo.requestedPermissions?.size ?: 0
            }.getOrDefault(0)

            InstalledAppInfo(
                label = label.ifBlank { pkg.packageName },
                packageName = pkg.packageName,
                versionName = pkg.versionName?.ifBlank { "1.0" } ?: "1.0",
                versionCode = versionCode,
                isSystemApp = isSystem,
                sourceDir = sourceDir,
                splitSourceDirs = splitDirs,
                baseSizeBytes = baseSize,
                totalSizeBytes = baseSize + splitSize,
                firstInstallTime = pkg.firstInstallTime,
                lastUpdateTime = pkg.lastUpdateTime,
                minSdkVersion = appInfo.minSdkVersion,
                targetSdkVersion = appInfo.targetSdkVersion,
                permissionCount = permissionCount
            )
        }
    }

    suspend fun getPackagePermissions(packageName: String): List<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
            }
            info.requestedPermissions?.toList()?.sorted().orEmpty()
        }.getOrDefault(emptyList())
    }

    suspend fun extractApp(app: InstalledAppInfo): Result<ExtractedApkEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val ext = if (app.isSplitApk) "apks" else "apk"
            val fileName = "${FormatUtils.sanitizeFileName(app.label)}_v${FormatUtils.sanitizeFileName(app.versionName)}_${app.versionCode}.$ext"
            val targetFile = File(vaultDir, fileName)

            writePackageToFile(app, targetFile)

            val entity = ExtractedApkEntity(
                id = fileName,
                appName = app.label,
                packageName = app.packageName,
                versionName = app.versionName,
                versionCode = app.versionCode,
                isSystemApp = app.isSystemApp,
                sizeBytes = targetFile.length(),
                installedAtMillis = app.firstInstallTime,
                extractedAtMillis = System.currentTimeMillis(),
                fileName = fileName,
                filePath = targetFile.absolutePath,
                isBundle = app.isSplitApk,
                splitCount = app.splitCount,
                minSdkVersion = app.minSdkVersion,
                targetSdkVersion = app.targetSdkVersion,
                sha256 = FormatUtils.computeSha256(targetFile)
            )
            dao.upsert(entity)
            entity
        }
    }

    suspend fun prepareShareFile(app: InstalledAppInfo, existing: ExtractedApkEntity?): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (existing != null) {
                    val file = File(existing.filePath)
                    if (file.exists()) return@runCatching file
                }
                val ext = if (app.isSplitApk) "apks" else "apk"
                val fileName = "${FormatUtils.sanitizeFileName(app.label)}_v${FormatUtils.sanitizeFileName(app.versionName)}.$ext"
                val tempFile = File(shareCacheDir, fileName)
                writePackageToFile(app, tempFile)
                tempFile
            }
        }

    private fun writePackageToFile(app: InstalledAppInfo, destination: File) {
        if (!app.isSplitApk) {
            FileInputStream(File(app.sourceDir)).use { input ->
                FileOutputStream(destination).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }
        } else {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(destination))).use { zipOut ->
                val allParts = buildList {
                    add("base.apk" to File(app.sourceDir))
                    app.splitSourceDirs.forEachIndexed { index, path ->
                        val f = File(path)
                        val name = f.name.ifBlank { "split_$index.apk" }
                        add(name to f)
                    }
                }
                allParts.forEach { (entryName, sourceFile) ->
                    val entry = ZipEntry(entryName)
                    zipOut.putNextEntry(entry)
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(zipOut, bufferSize = 32 * 1024)
                    }
                    zipOut.closeEntry()
                }
            }
        }
    }

    fun buildShareIntent(files: List<File>, title: String): Intent? {
        val validFiles = files.filter { it.exists() }
        if (validFiles.isEmpty()) return null
        val authority = "${context.packageName}.fileprovider"

        val allApk = validFiles.all { it.extension.equals("apk", ignoreCase = true) }
        val mimeType = if (allApk) "application/vnd.android.package-archive" else "application/octet-stream"

        return if (validFiles.size == 1) {
            val uri = FileProvider.getUriForFile(context, authority, validFiles.first())
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val uris = ArrayList<Uri>(validFiles.map { FileProvider.getUriForFile(context, authority, it) })
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mimeType
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    suspend fun saveCopyToUri(sourceFile: File, targetUri: Uri): Result<Unit> =
        LocalApkExporter.saveCopyToUri(context, sourceFile, targetUri)

    suspend fun saveToDeviceDownloads(item: ExtractedApkEntity): Result<String> {
        val result = LocalApkExporter.saveToDownloads(context, File(item.filePath), item.fileName)
        result.onSuccess { label ->
            dao.updateSavedLocallyLabel(item.id, label)
        }
        return result
    }

    suspend fun saveManyToFolder(items: List<ExtractedApkEntity>, treeUri: Uri): Result<Int> {
        val pairs = items.map { File(it.filePath) to it.fileName }
        val result = LocalApkExporter.saveManyToTreeUri(context, treeUri, pairs)
        result.onSuccess { count ->
            if (count > 0) {
                items.forEach { item ->
                    if (File(item.filePath).exists()) {
                        dao.updateSavedLocallyLabel(item.id, "Custom folder/${item.fileName}")
                    }
                }
            }
        }
        return result
    }

    suspend fun markSavedLocally(id: String, label: String) {
        dao.updateSavedLocallyLabel(id, label)
    }

    suspend fun deleteExtracted(items: List<ExtractedApkEntity>) = withContext(Dispatchers.IO) {
        items.forEach { item ->
            runCatching {
                val file = File(item.filePath)
                if (file.exists()) file.delete()
            }
        }
        dao.deleteByIds(items.map { it.id })
    }

    fun getLaunchIntent(packageName: String): Intent? {
        return context.packageManager.getLaunchIntentForPackage(packageName)
    }

    fun getAppSettingsIntent(packageName: String): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
