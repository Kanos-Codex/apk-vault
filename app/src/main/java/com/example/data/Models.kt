package com.example.data

import androidx.compose.ui.graphics.ImageBitmap
import androidx.room.Entity
import androidx.room.PrimaryKey

enum class AppFilter {
    ALL,
    USER,
    SYSTEM
}

enum class AppSortOption {
    NAME,
    SIZE,
    INSTALL_DATE
}

enum class SortOrder {
    ASC,
    DESC;

    fun toggled(): SortOrder = if (this == ASC) DESC else ASC
}

data class InstalledAppInfo(
    val label: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val sourceDir: String,
    val splitSourceDirs: List<String>,
    val baseSizeBytes: Long,
    val totalSizeBytes: Long,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val minSdkVersion: Int,
    val targetSdkVersion: Int,
    val permissionCount: Int
) {
    val isSplitApk: Boolean get() = splitSourceDirs.isNotEmpty()
    val splitCount: Int get() = splitSourceDirs.size
}

@Entity(tableName = "extracted_apks")
data class ExtractedApkEntity(
    @PrimaryKey val id: String,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val sizeBytes: Long,
    val installedAtMillis: Long,
    val extractedAtMillis: Long,
    val fileName: String,
    val filePath: String,
    val isBundle: Boolean,
    val splitCount: Int,
    val minSdkVersion: Int,
    val targetSdkVersion: Int,
    val sha256: String,
    val savedLocallyLabel: String? = null
)

data class InspectedApkInfo(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val fileName: String,
    val fileSizeBytes: Long,
    val minSdkVersion: Int,
    val targetSdkVersion: Int,
    val permissions: List<String>,
    val sha256: String,
    val isSplitBundle: Boolean,
    val splitEntryNames: List<String>,
    val cachedFilePath: String,
    val icon: ImageBitmap?,
    val isAlreadyInstalled: Boolean,
    val installedVersionName: String?
)

sealed interface InstallUiState {
    data object Idle : InstallUiState
    data object Inspecting : InstallUiState
    data class Ready(val info: InspectedApkInfo) : InstallUiState
    data class Installing(val info: InspectedApkInfo, val message: String) : InstallUiState
    data class Success(val appName: String, val packageName: String) : InstallUiState
    data class Cancelled(val info: InspectedApkInfo?) : InstallUiState
    data class Error(val message: String, val info: InspectedApkInfo? = null) : InstallUiState
}
