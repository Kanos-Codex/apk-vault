package com.example.installer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import com.example.data.AppIconCache
import com.example.data.InspectedApkInfo
import com.example.ui.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipFile

class ApkInstallerEngine(private val context: Context) {

    private val installCacheDir: File
        get() = File(context.cacheDir, "install_cache").apply { if (!exists()) mkdirs() }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildManageUnknownSourcesIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    suspend fun inspectFromUri(uri: Uri): Result<InspectedApkInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = resolveDisplayName(uri) ?: "selected_package.apk"
            val sanitized = FormatUtils.sanitizeFileName(displayName)
            val cachedFile = File(installCacheDir, "picked_${System.currentTimeMillis()}_$sanitized")

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(cachedFile).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            } ?: error("Could not read the selected file.")

            inspectLocalFile(cachedFile, displayName).getOrThrow()
        }
    }

    suspend fun inspectLocalFile(file: File, displayNameOverride: String? = null): Result<InspectedApkInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!file.exists() || file.length() == 0L) {
                    error("Selected file is empty or unavailable.")
                }

                val displayName = displayNameOverride ?: file.name
                val lowerName = displayName.lowercase()
                val isBundleByName = lowerName.endsWith(".apks") || lowerName.endsWith(".xapk") || lowerName.endsWith(".apkm")

                val apkEntries = if (isBundleByName || looksLikeSplitBundle(file)) {
                    readApkEntryNames(file)
                } else {
                    emptyList()
                }
                val isSplitBundle = apkEntries.isNotEmpty()

                val metadataApkFile = if (isSplitBundle) {
                    val baseName = apkEntries.firstOrNull { it.endsWith("base.apk", ignoreCase = true) }
                        ?: apkEntries.first()
                    val tempBase = File(installCacheDir, "meta_base_${System.currentTimeMillis()}.apk")
                    ZipFile(file).use { zip ->
                        val entry = zip.getEntry(baseName) ?: error("Bundle missing APK entry")
                        zip.getInputStream(entry).use { input ->
                            FileOutputStream(tempBase).use { output ->
                                input.copyTo(output, bufferSize = 32 * 1024)
                            }
                        }
                    }
                    tempBase
                } else {
                    file
                }

                val pm = context.packageManager
                val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_META_DATA
                @Suppress("DEPRECATION")
                val archiveInfo = pm.getPackageArchiveInfo(metadataApkFile.absolutePath, flags)
                    ?: error("Not a valid Android APK package.")

                val appInfo = archiveInfo.applicationInfo
                appInfo?.sourceDir = metadataApkFile.absolutePath
                appInfo?.publicSourceDir = metadataApkFile.absolutePath

                val appName = appInfo?.let {
                    runCatching { it.loadLabel(pm).toString() }.getOrNull()
                }?.takeIf { it.isNotBlank() } ?: archiveInfo.packageName

                val icon = appInfo?.let {
                    runCatching { AppIconCache.drawableToImageBitmap(it.loadIcon(pm), 128) }.getOrNull()
                }

                val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    archiveInfo.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    archiveInfo.versionCode.toLong()
                }

                val installedVersion = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getPackageInfo(
                            archiveInfo.packageName,
                            PackageManager.PackageInfoFlags.of(0L)
                        ).versionName
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getPackageInfo(archiveInfo.packageName, 0).versionName
                    }
                }.getOrNull()

                val minSdk = appInfo?.minSdkVersion ?: 0
                val targetSdk = appInfo?.targetSdkVersion ?: 0
                val permissions = archiveInfo.requestedPermissions?.toList()?.sorted().orEmpty()
                val sha256 = FormatUtils.computeSha256(file)

                if (metadataApkFile != file) {
                    runCatching { metadataApkFile.delete() }
                }

                InspectedApkInfo(
                    appName = appName,
                    packageName = archiveInfo.packageName,
                    versionName = archiveInfo.versionName?.ifBlank { "1.0" } ?: "1.0",
                    versionCode = versionCode,
                    fileName = displayName,
                    fileSizeBytes = file.length(),
                    minSdkVersion = minSdk,
                    targetSdkVersion = targetSdk,
                    permissions = permissions,
                    sha256 = sha256,
                    isSplitBundle = isSplitBundle,
                    splitEntryNames = apkEntries,
                    cachedFilePath = file.absolutePath,
                    icon = icon,
                    isAlreadyInstalled = installedVersion != null,
                    installedVersionName = installedVersion
                )
            }
        }

    suspend fun startInstallSession(info: InspectedApkInfo): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(info.cachedFilePath)
            if (!file.exists()) error("Package file is no longer available.")

            val packageInstaller = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(info.packageName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                }
            }

            val sessionId = packageInstaller.createSession(params)
            val session = packageInstaller.openSession(sessionId)

            try {
                if (info.isSplitBundle) {
                    ZipFile(file).use { zip ->
                        info.splitEntryNames.forEachIndexed { index, entryName ->
                            val entry = zip.getEntry(entryName) ?: return@forEachIndexed
                            val safeName = "split_$index.apk"
                            val entrySize = if (entry.size > 0) entry.size else -1L
                            session.openWrite(safeName, 0, entrySize).use { out ->
                                zip.getInputStream(entry).use { input ->
                                    input.copyTo(out, bufferSize = 32 * 1024)
                                }
                                session.fsync(out)
                            }
                        }
                    }
                } else {
                    session.openWrite("base.apk", 0, file.length()).use { out ->
                        FileInputStream(file).use { input ->
                            input.copyTo(out, bufferSize = 32 * 1024)
                        }
                        session.fsync(out)
                    }
                }

                val callbackIntent = Intent(context, ApkInstallResultReceiver::class.java)
                val pendingFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callbackIntent,
                    pendingFlags
                )
                session.commit(pendingIntent.intentSender)
            } catch (t: Throwable) {
                runCatching { session.abandon() }
                throw t
            } finally {
                session.close()
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) return cursor.getString(idx)
                    }
                }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun looksLikeSplitBundle(file: File): Boolean {
        return runCatching {
            ZipFile(file).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name
                    if (name.endsWith(".apk", ignoreCase = true)) return@use true
                }
                false
            }
        }.getOrDefault(false)
    }

    private fun readApkEntryNames(file: File): List<String> {
        return runCatching {
            ZipFile(file).use { zip ->
                val list = mutableListOf<String>()
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (!entry.isDirectory && entry.name.endsWith(".apk", ignoreCase = true)) {
                        list.add(entry.name)
                    }
                }
                list.sortedWith(compareByDescending<String> { it.endsWith("base.apk", ignoreCase = true) }.thenBy { it })
            }
        }.getOrDefault(emptyList())
    }
}
