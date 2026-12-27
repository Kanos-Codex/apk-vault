package com.example.export

import com.example.data.ExtractedApkEntity
import com.example.data.InstalledAppInfo
import com.example.ui.util.FormatUtils

enum class ExportStage(val label: String, val isTerminal: Boolean = false) {
    QUEUED("Queued"),
    INSPECTING("Inspecting source"),
    PACKAGING("Packaging"),
    CHECKSUMMING("Verifying SHA-256"),
    INDEXING("Saving to Vault"),
    EXPORTING_LOCAL("Saving to Downloads"),
    COMPLETED("Completed", isTerminal = true),
    FAILED("Failed", isTerminal = true),
    CANCELLED("Cancelled", isTerminal = true)
}

enum class ExportNamingTemplate(val label: String, val example: String) {
    APP_NAME_VERSION("App + Version", "MyApp_v2.4.0.apk"),
    PACKAGE_VERSION("Package + Version", "com.example.app_v2.4.0.apk"),
    APP_NAME_ONLY("App Name", "MyApp.apk")
}

data class ExportOptions(
    val namingTemplate: ExportNamingTemplate = ExportNamingTemplate.APP_NAME_VERSION,
    val includeSplitBundles: Boolean = true,
    val verifyIntegrity: Boolean = true,
    val exportToDownloads: Boolean = false
)

data class ExportJob(
    val id: String,
    val app: InstalledAppInfo,
    val options: ExportOptions,
    val shareAfterExport: Boolean = false,
    val stage: ExportStage = ExportStage.QUEUED,
    val bytesProcessed: Long = 0L,
    val totalBytes: Long = app.totalSizeBytes,
    val stageProgress: Float = 0f,
    val overallProgress: Float = 0f,
    val outputFileName: String = "",
    val resultEntity: ExtractedApkEntity? = null,
    val localExportLabel: String? = null,
    val errorMessage: String? = null,
    val startedAtMillis: Long = 0L,
    val finishedAtMillis: Long = 0L
)

data class ExportPipelineState(
    val jobs: List<ExportJob> = emptyList()
) {
    val activeJob: ExportJob?
        get() = jobs.firstOrNull { !it.stage.isTerminal && it.stage != ExportStage.QUEUED }

    val queuedCount: Int
        get() = jobs.count { it.stage == ExportStage.QUEUED }

    val completedCount: Int
        get() = jobs.count { it.stage == ExportStage.COMPLETED }

    val failedCount: Int
        get() = jobs.count { it.stage == ExportStage.FAILED }

    val activeOrQueuedCount: Int
        get() = jobs.count { !it.stage.isTerminal }

    val isRunning: Boolean
        get() = activeOrQueuedCount > 0

    val overallProgress: Float
        get() {
            if (jobs.isEmpty()) return 0f
            val sum = jobs.sumOf { job ->
                when (job.stage) {
                    ExportStage.COMPLETED -> 1.0
                    ExportStage.CANCELLED, ExportStage.FAILED -> 1.0
                    else -> job.overallProgress.toDouble().coerceIn(0.0, 1.0)
                }
            }
            return (sum / jobs.size).toFloat().coerceIn(0f, 1f)
        }
}

object ExportFileNaming {

    fun shouldBundleSplits(app: InstalledAppInfo, options: ExportOptions): Boolean {
        return app.isSplitApk && options.includeSplitBundles
    }

    fun buildFileName(app: InstalledAppInfo, options: ExportOptions): String {
        val ext = if (shouldBundleSplits(app, options)) "apks" else "apk"
        val cleanName = FormatUtils.sanitizeFileName(app.label)
        val cleanPkg = FormatUtils.sanitizeFileName(app.packageName)
        val cleanVer = FormatUtils.sanitizeFileName(app.versionName)

        return when (options.namingTemplate) {
            ExportNamingTemplate.APP_NAME_VERSION -> "${cleanName}_v${cleanVer}_${app.versionCode}.$ext"
            ExportNamingTemplate.PACKAGE_VERSION -> "${cleanPkg}_v${cleanVer}_${app.versionCode}.$ext"
            ExportNamingTemplate.APP_NAME_ONLY -> "${cleanName}.$ext"
        }
    }

    fun previewFileName(template: ExportNamingTemplate, isSplit: Boolean = false): String {
        val ext = if (isSplit) "apks" else "apk"
        return when (template) {
            ExportNamingTemplate.APP_NAME_VERSION -> "Notes_v2.4.0_240.$ext"
            ExportNamingTemplate.PACKAGE_VERSION -> "com.example.notes_v2.4.0_240.$ext"
            ExportNamingTemplate.APP_NAME_ONLY -> "Notes.$ext"
        }
    }

    fun computeOverallJobProgress(
        stage: ExportStage,
        stageFraction: Float,
        verifyIntegrity: Boolean,
        exportToDownloads: Boolean
    ): Float {
        val clamped = stageFraction.coerceIn(0f, 1f)
        val pkgWeight = 0.55f
        val verifyWeight = if (verifyIntegrity) 0.18f else 0f
        val indexWeight = 0.07f
        val localWeight = if (exportToDownloads) 0.20f else 0f
        val total = pkgWeight + verifyWeight + indexWeight + localWeight

        val done = when (stage) {
            ExportStage.QUEUED -> 0f
            ExportStage.INSPECTING -> 0.02f * total
            ExportStage.PACKAGING -> clamped * pkgWeight
            ExportStage.CHECKSUMMING -> pkgWeight + clamped * verifyWeight
            ExportStage.INDEXING -> pkgWeight + verifyWeight + clamped * indexWeight
            ExportStage.EXPORTING_LOCAL -> pkgWeight + verifyWeight + indexWeight + clamped * localWeight
            ExportStage.COMPLETED -> total
            ExportStage.FAILED, ExportStage.CANCELLED -> 0f
        }
        return (done / total).coerceIn(0f, 1f)
    }
}
