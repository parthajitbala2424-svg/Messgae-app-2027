package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

object BitmapSafeUtils {
    private const val TAG = "BitmapSafeUtils"

    fun decodeBase64Safe(base64: String, maxDim: Int = 1024): Bitmap? {
        if (base64.isBlank()) return null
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
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (t: Throwable) {
            Log.w(TAG, "decodeBase64Safe failed: ${t.message}")
            null
        }
    }

    fun decodeFileSafe(path: String, maxDim: Int = 1440): Bitmap? {
        if (path.isBlank()) return null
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
            BitmapFactory.decodeFile(path, opts)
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
}
