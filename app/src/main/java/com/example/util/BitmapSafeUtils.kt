package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

object BitmapSafeUtils {
    private const val TAG = "BitmapSafeUtils"

    private val memoryCache: LruCache<String, Bitmap> by lazy {
        val maxKb = ((Runtime.getRuntime().maxMemory() / 1024L) / 8L).toInt().coerceIn(8 * 1024, 24 * 1024)
        object : LruCache<String, Bitmap>(maxKb) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int {
                return (bitmap.byteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    private fun cacheKey(raw: String, maxDim: Int): String =
        "${maxDim}_${raw.length}_${raw.hashCode()}_${raw.take(24)}_${raw.takeLast(16)}"

    fun getCachedBase64Bitmap(base64: String, maxDim: Int = 1024): Bitmap? {
        if (base64.isBlank()) return null
        return memoryCache.get(cacheKey(base64, maxDim))?.takeIf { !it.isRecycled }
    }

    fun getCachedFileBitmap(path: String, maxDim: Int = 1440): Bitmap? {
        if (path.isBlank()) return null
        return memoryCache.get("file_${maxDim}_$path")?.takeIf { !it.isRecycled }
    }

    fun decodeBase64Safe(base64: String, maxDim: Int = 1024): Bitmap? {
        if (base64.isBlank()) return null
        val key = cacheKey(base64, maxDim)
        memoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
        return try {
            val clean = if (base64.startsWith("data:image", ignoreCase = true)) {
                base64.substringAfter("base64,", base64)
            } else base64
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            if (bytes.isEmpty()) return null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim, maxDim)

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.also { bmp ->
                memoryCache.put(key, bmp)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "decodeBase64Safe failed: ${t.message}")
            null
        }
    }

    fun decodeFileSafe(path: String, maxDim: Int = 1440): Bitmap? {
        if (path.isBlank()) return null
        val key = "file_${maxDim}_$path"
        memoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
        return try {
            val file = File(path)
            if (!file.exists() || !file.canRead()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim, maxDim)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(path, opts)?.also { bmp ->
                memoryCache.put(key, bmp)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "decodeFileSafe failed: ${t.message}")
            null
        }
    }

    fun decodeUriDownsampled(context: Context, uri: Uri, maxDim: Int = 1080): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim, maxDim)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return null

            val ratio = minOf(maxDim.toFloat() / decoded.width, maxDim.toFloat() / decoded.height, 1f)
            if (ratio < 1f) {
                val w = (decoded.width * ratio).toInt().coerceAtLeast(1)
                val h = (decoded.height * ratio).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(decoded, w, h, true)
                if (scaled !== decoded) decoded.recycle()
                scaled
            } else {
                decoded
            }
        } catch (t: Throwable) {
            Log.w(TAG, "decodeUriDownsampled failed: ${t.message}")
            null
        }
    }

    fun saveWallpaperFromUri(context: Context, uri: Uri): String? {
        return try {
            val bmp = decodeUriDownsampled(context, uri, maxDim = 1440) ?: return null
            clearSavedWallpaper(context)
            val outFile = File(context.filesDir, "custom_chat_wallpaper_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 86, fos)
            }
            bmp.recycle()
            outFile.absolutePath
        } catch (t: Throwable) {
            Log.e(TAG, "saveWallpaperFromUri failed", t)
            null
        }
    }

    fun clearSavedWallpaper(context: Context) {
        try {
            context.filesDir.listFiles()?.forEach { f ->
                if (f.name.startsWith("custom_chat_wallpaper")) {
                    f.delete()
                }
            }
        } catch (_: Throwable) {}
    }

    fun compressBitmapToBase64(bitmap: Bitmap, quality: Int = 72, maxBytes: Int = 750_000): String? {
        return try {
            var q = quality
            var bytes: ByteArray
            do {
                val baos = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, q, baos)
                bytes = baos.toByteArray()
                q -= 12
            } while (bytes.size > maxBytes && q >= 28)

            if (bytes.size > maxBytes) null
            else Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (t: Throwable) {
            null
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    @Composable
    fun rememberBase64ImageBitmap(base64: String, maxDim: Int = 1024): ImageBitmap? {
        val initial = remember(base64, maxDim) {
            getCachedBase64Bitmap(base64, maxDim)?.asImageBitmap()
        }
        val state by produceState<ImageBitmap?>(initialValue = initial, key1 = base64, key2 = maxDim) {
            if (base64.isBlank()) {
                value = null
                return@produceState
            }
            val cached = getCachedBase64Bitmap(base64, maxDim)
            if (cached != null) {
                value = cached.asImageBitmap()
            } else {
                value = withContext(Dispatchers.Default) {
                    decodeBase64Safe(base64, maxDim)?.asImageBitmap()
                }
            }
        }
        return state
    }

    @Composable
    fun rememberFileImageBitmap(path: String, maxDim: Int = 1440): ImageBitmap? {
        val initial = remember(path, maxDim) {
            getCachedFileBitmap(path, maxDim)?.asImageBitmap()
        }
        val state by produceState<ImageBitmap?>(initialValue = initial, key1 = path, key2 = maxDim) {
            if (path.isBlank()) {
                value = null
                return@produceState
            }
            val cached = getCachedFileBitmap(path, maxDim)
            if (cached != null) {
                value = cached.asImageBitmap()
            } else {
                value = withContext(Dispatchers.IO) {
                    decodeFileSafe(path, maxDim)?.asImageBitmap()
                }
            }
        }
        return state
    }
}
