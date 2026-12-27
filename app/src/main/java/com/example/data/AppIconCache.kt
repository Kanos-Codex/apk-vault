package com.example.data

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppIconCache(private val context: Context) {

    private val cache = object : LruCache<String, ImageBitmap>(180) {}

    fun getCached(key: String): ImageBitmap? = cache.get(key)

    suspend fun loadInstalledAppIcon(packageName: String): ImageBitmap? {
        cache.get(packageName)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val drawable = context.packageManager.getApplicationIcon(packageName)
                drawableToImageBitmap(drawable, 128)
            }.getOrNull()?.also { bitmap ->
                cache.put(packageName, bitmap)
            }
        }
    }

    suspend fun loadArchiveIcon(apkPath: String, cacheKey: String): ImageBitmap? {
        cache.get(cacheKey)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                @Suppress("DEPRECATION")
                val info = pm.getPackageArchiveInfo(apkPath, PackageManager.GET_META_DATA)
                    ?: return@withContext null
                val appInfo = info.applicationInfo ?: return@withContext null
                appInfo.sourceDir = apkPath
                appInfo.publicSourceDir = apkPath
                val drawable = appInfo.loadIcon(pm)
                drawableToImageBitmap(drawable, 128)
            }.getOrNull()?.also { bitmap ->
                cache.put(cacheKey, bitmap)
            }
        }
    }

    companion object {
        fun drawableToImageBitmap(drawable: Drawable, targetSizePx: Int = 128): ImageBitmap {
            if (drawable is BitmapDrawable && drawable.bitmap != null) {
                val bmp = drawable.bitmap
                if (bmp.width <= targetSizePx && bmp.height <= targetSizePx) {
                    return bmp.asImageBitmap()
                }
                val scaled = Bitmap.createScaledBitmap(bmp, targetSizePx, targetSizePx, true)
                return scaled.asImageBitmap()
            }
            val width = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(targetSizePx) ?: targetSizePx
            val height = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(targetSizePx) ?: targetSizePx
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            return bitmap.asImageBitmap()
        }
    }
}
