package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.model.ChatMessage
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates clean, printable PDF receipts for Business Orders and Group Split Bills
 * natively using Android's PdfDocument (works 100% offline).
 */
object InvoicePdfGenerator {

    fun buildReceiptText(message: ChatMessage, chatTitle: String): String {
        val isOrder = message.fileType == "order"
        val sb = StringBuilder()
        sb.appendLine(if (isOrder) "ChatWave Order Invoice" else "ChatWave Split Bill Receipt")
        sb.appendLine("Chat: $chatTitle")
        sb.appendLine("Ref: ${message.id.take(10).ifBlank { "CW-LOCAL" }}")
        sb.appendLine("By: ${message.senderName.ifBlank { "ChatWave User" }}")
        if (isOrder) {
            sb.appendLine("Item: ${message.orderTitle.ifBlank { message.text }}")
            sb.appendLine("Price: ${message.orderPrice}")
            sb.appendLine("Status: ${message.orderStatus.ifBlank { "Pending" }}")
        } else {
            sb.appendLine("Expense: ${message.text.ifBlank { "Group Expense" }}")
            sb.appendLine("Total: ${message.splitCurrency}${String.format(Locale.US, "%.2f", message.splitTotalAmount)}")
            message.splitPaidByMap.forEach { (uid, amt) ->
                sb.appendLine("• ${uid.take(8)}: ${message.splitCurrency}${String.format(Locale.US, "%.2f", amt)}")
            }
        }
        return sb.toString().trim()
    }

    fun generateOrderOrSplitPdf(
        context: Context,
        message: ChatMessage,
        chatTitle: String
    ): File? {
        return try {
            val doc = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 at 72 dpi
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas

            val primaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#008069")
                style = Paint.Style.FILL
            }
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 24f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E0F2EF")
                textSize = 12f
            }
            val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#111827")
                textSize = 16f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#374151")
                textSize = 13f
            }
            val linePaint = Paint().apply {
                color = Color.parseColor("#D1D5DB")
                strokeWidth = 1f
            }

            // Header banner
            canvas.drawRect(0f, 0f, 595f, 110f, primaryPaint)
            val isOrder = message.fileType == "order"
            canvas.drawText(
                if (isOrder) "ChatWave Order Invoice" else "ChatWave Split Bill Receipt",
                40f,
                56f,
                titlePaint
            )
            val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
            canvas.drawText("Generated: $dateStr  •  Ref: ${message.id.take(10).ifBlank { "CW-LOCAL" }}", 40f, 84f, subWhitePaint)

            var y = 158f
            canvas.drawText("Chat / Group: $chatTitle", 40f, y, headingPaint)
            y += 26f
            canvas.drawText("Created by: ${message.senderName.ifBlank { "ChatWave User" }}", 40f, y, bodyPaint)
            y += 18f
            canvas.drawLine(40f, y, 555f, y, linePaint)
            y += 34f

            if (isOrder) {
                canvas.drawText("Order Item", 40f, y, headingPaint)
                y += 26f
                canvas.drawText(message.orderTitle.ifBlank { message.text.ifBlank { "Product Order" } }, 40f, y, bodyPaint)
                y += 28f
                canvas.drawText("Price: ${message.orderPrice.ifBlank { "—" }}", 40f, y, headingPaint)
                y += 26f
                canvas.drawText("Status: ${message.orderStatus.ifBlank { "Pending" }}", 40f, y, bodyPaint)
            } else {
                canvas.drawText("Expense Summary", 40f, y, headingPaint)
                y += 26f
                canvas.drawText(message.text.ifBlank { "Shared Expense" }, 40f, y, bodyPaint)
                y += 28f
                canvas.drawText("Total Amount: ${message.splitCurrency}${String.format(Locale.US, "%.2f", message.splitTotalAmount)}", 40f, y, headingPaint)
                y += 30f
                canvas.drawText("Settlement Breakdown:", 40f, y, headingPaint)
                y += 24f
                if (message.splitPaidByMap.isEmpty()) {
                    canvas.drawText("No payments recorded yet.", 48f, y, bodyPaint)
                } else {
                    message.splitPaidByMap.forEach { (uid, amt) ->
                        canvas.drawText("• Member ${uid.take(8)}: ${message.splitCurrency}${String.format(Locale.US, "%.2f", amt)}", 48f, y, bodyPaint)
                        y += 22f
                    }
                }
            }

            y += 40f
            canvas.drawLine(40f, y, 555f, y, linePaint)
            y += 26f
            canvas.drawText("Thank you for using ChatWave!", 40f, y, bodyPaint)

            doc.finishPage(page)

            val outDir = File(context.cacheDir, "invoices").apply { mkdirs() }
            val fileName = "${if (isOrder) "Invoice" else "SplitBill"}_${System.currentTimeMillis()}.pdf"
            val outFile = File(outDir, fileName)
            outFile.outputStream().use { doc.writeTo(it) }
            doc.close()
            outFile
        } catch (_: Throwable) {
            null
        }
    }

    fun sharePdf(context: Context, pdfFile: File, title: String): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                pdfFile
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share PDF Receipt")
            if (context !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            true
        } catch (_: Throwable) {
            false
        }
    }
}
