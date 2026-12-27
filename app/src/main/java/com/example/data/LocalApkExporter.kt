package com.example.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

/**
 * Exports extracted APK and split bundle files to user-accessible device storage
 * without requiring legacy broad storage permissions (READ/WRITE_EXTERNAL_STORAGE).
 *
 * Uses MediaStore.Downloads on Android 10+ (API 29+) and falls back cleanly to
 * Storage Access Framework (CreateDocument / OpenDocumentTree) on Android 7–9.
 */
object LocalApkExporter {

    const val EXPORT_SUBFOLDER = "APK Vault"
    val DISPLAY_FOLDER_LABEL: String = "Downloads/$EXPORT_SUBFOLDER"

    fun supportsDirectDownloadsExport(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    fun mimeTypeFor(fileName: String): String {
        return if (fileName.endsWith(".apk", ignoreCase = true)) {
            "application/vnd.android.package-archive"
        } else {
            "application/octet-stream"
        }
    }

    suspend fun saveToDownloads(
        context: Context,
        sourceFile: File,
        displayName: String = sourceFile.name
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!sourceFile.exists() || sourceFile.length() == 0L) {
                error("Source APK file is missing or empty.")
            }

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                error("Direct Downloads export requires Android 10 or newer. Use Save As instead.")
            }

            val resolver = context.contentResolver
            val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$EXPORT_SUBFOLDER/"
            val mimeType = mimeTypeFor(displayName)

            val contentValues = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }

            val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                ?: error("Could not create file in Downloads/$EXPORT_SUBFOLDER.")

            try {
                resolver.openOutputStream(itemUri)?.use { output ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                } ?: error("Could not open output stream in Downloads.")

                val readyValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(itemUri, readyValues, null, null)
                "$DISPLAY_FOLDER_LABEL/$displayName"
            } catch (t: Throwable) {
                runCatching { resolver.delete(itemUri, null, null) }
                throw t
            }
        }
    }

    suspend fun saveManyToTreeUri(
        context: Context,
        treeUri: Uri,
        items: List<Pair<File, String>>
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var savedCount = 0

            // Avoid adding documentfile dependency by using DocumentsContract directly
            val parentDocId = android.provider.DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                parentDocId
            )

            items.forEach { (sourceFile, displayName) ->
                if (!sourceFile.exists()) return@forEach
                val createdUri = android.provider.DocumentsContract.createDocument(
                    resolver,
                    parentDocUri,
                    mimeTypeFor(displayName),
                    displayName
                ) ?: return@forEach

                val wrote = runCatching {
                    resolver.openOutputStream(createdUri)?.use { output ->
                        FileInputStream(sourceFile).use { input ->
                            input.copyTo(output, bufferSize = 32 * 1024)
                        }
                    } != null
                }.getOrDefault(false)

                if (wrote) {
                    savedCount++
                } else {
                    runCatching { android.provider.DocumentsContract.deleteDocument(resolver, createdUri) }
                }
            }
            savedCount
        }
    }

    suspend fun saveCopyToUri(
        context: Context,
        sourceFile: File,
        targetUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!sourceFile.exists()) error("Source file is missing.")
            FileInputStream(sourceFile).use { input ->
                context.contentResolver.openOutputStream(targetUri)?.use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                } ?: error("Unable to open destination file.")
            }
            Unit
        }
    }
}
