package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.abs

data class CustomStickerItem(
    val id: String,
    val label: String,
    val filePath: String
)

object CustomStickerStore {
    private const val PREFS_NAME = "chatwave_custom_stickers"
    private const val KEY_LIST = "stickers_json"

    private fun dir(context: Context): File =
        File(context.applicationContext.filesDir, "custom_stickers").apply { mkdirs() }

    fun loadAll(context: Context): List<CustomStickerItem> {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = sp.getString(KEY_LIST, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val path = obj.optString("filePath")
                if (path.isNotBlank() && File(path).exists()) {
                    CustomStickerItem(
                        id = obj.optString("id"),
                        label = obj.optString("label", "Sticker"),
                        filePath = path
                    )
                } else null
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun delete(context: Context, id: String) {
        val current = loadAll(context)
        val target = current.firstOrNull { it.id == id }
        if (target != null) {
            try { File(target.filePath).delete() } catch (_: Exception) {}
        }
        saveList(context, current.filterNot { it.id == id })
    }

    private fun saveList(context: Context, items: List<CustomStickerItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("label", it.label)
                put("filePath", it.filePath)
            })
        }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LIST, arr.toString())
            .apply()
    }

    /**
     * Renders a crisp 384x384 PNG sticker with optional circle/rounded mask, white border,
     * light-background fade (simple cutout), and caption text stamp.
     */
    fun createAndSaveSticker(
        context: Context,
        sourceBitmap: Bitmap,
        label: String,
        circleCrop: Boolean,
        removeBrightBackground: Boolean,
        addWhiteBorder: Boolean
    ): CustomStickerItem {
        val size = 384
        val scaled = Bitmap.createScaledBitmap(sourceBitmap, size, size, true)
        val cutout = if (removeBrightBackground) {
            removeNearWhiteCorners(scaled)
        } else {
            scaled
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val pad = if (addWhiteBorder) 14f else 4f
        val rect = RectF(pad, pad, size - pad, size - pad)

        if (addWhiteBorder) {
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            if (circleCrop) {
                canvas.drawOval(RectF(4f, 4f, size - 4f, size - 4f), borderPaint)
            } else {
                canvas.drawRoundRect(RectF(4f, 4f, size - 4f, size - 4f), 64f, 64f, borderPaint)
            }
        }

        val layer = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val lCanvas = Canvas(layer)
        val path = Path().apply {
            if (circleCrop) addOval(rect, Path.Direction.CW)
            else addRoundRect(rect, 56f, 56f, Path.Direction.CW)
        }
        lCanvas.drawPath(path, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        lCanvas.drawBitmap(cutout, 0f, 0f, paint)
        paint.xfermode = null
        canvas.drawBitmap(layer, 0f, 0f, null)

        val cleanLabel = label.trim()
        if (cleanLabel.isNotBlank()) {
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 44f
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
                setShadowLayer(8f, 0f, 3f, Color.BLACK)
            }
            val strokePaint = Paint(textPaint).apply {
                style = Paint.Style.STROKE
                strokeWidth = 6f
                color = Color.parseColor("#111827")
            }
            val y = size - 34f
            canvas.drawText(cleanLabel.take(18), size / 2f, y, strokePaint)
            canvas.drawText(cleanLabel.take(18), size / 2f, y, textPaint)
        }

        val id = UUID.randomUUID().toString()
        val file = File(dir(context), "stk_$id.png")
        file.outputStream().use { fos -> out.compress(Bitmap.CompressFormat.PNG, 92, fos) }

        val item = CustomStickerItem(id = id, label = cleanLabel.ifBlank { "Sticker" }, filePath = file.absolutePath)
        val updated = listOf(item) + loadAll(context)
        saveList(context, updated.take(48))
        return item
    }

    private fun removeNearWhiteCorners(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val ref = pixels[0]
        val rr = Color.red(ref)
        val rg = Color.green(ref)
        val rb = Color.blue(ref)
        val tolerance = 48
        for (i in pixels.indices) {
            val c = pixels[i]
            val dr = abs(Color.red(c) - rr)
            val dg = abs(Color.green(c) - rg)
            val db = abs(Color.blue(c) - rb)
            if (dr < tolerance && dg < tolerance && db < tolerance) {
                pixels[i] = Color.TRANSPARENT
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    fun loadAsBase64(item: CustomStickerItem): String? {
        return try {
            val bmp = BitmapFactory.decodeFile(item.filePath) ?: return null
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 85, baos)
            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }
}
