package com.yopos.app.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.yopos.app.domain.model.Invoice
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.BusinessRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object InvoicePdfGenerator {

    private suspend fun fetchLogoBitmap(urlStr: String): Bitmap? = withContext(Dispatchers.IO) {
        if (urlStr.isBlank()) return@withContext null
        runCatching {
            val conn = URL(urlStr).openConnection().apply {
                connectTimeout = 4000
                readTimeout = 4000
            }
            conn.getInputStream().use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }

    suspend fun createInvoicePdf(context: Context, invoice: Invoice, config: OutletConfig): File {
        val logoBmp = if (config.showLogoOnBill && config.logoUrl.isNotBlank()) {
            fetchLogoBitmap(config.logoUrl)
        } else null
        val qrInfo = UpiQrGenerator.resolveBillQr(invoice, config)
        val qrBmp = qrInfo?.let { UpiQrGenerator.generateQrBitmap(it.content, 240) }

        return withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
            val safeName = invoice.invoiceNumber.replace("/", "_").ifBlank { invoice.id }
            val outFile = File(dir, "$safeName.pdf")

            val pageWidth = 300
            val logoExtraH = if (logoBmp != null) 62 else 0
            val qrExtraH = if (qrBmp != null) 148 else 0
            val estimatedHeight = (432 + logoExtraH + qrExtraH + invoice.items.size * 22).coerceAtLeast(490)

            val doc = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, estimatedHeight, 1).create()
            val page = doc.startPage(pageInfo)
            val canvas: Canvas = page.canvas

            val titlePaint = Paint().apply {
                color = Color.BLACK
                textSize = 14f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val bodyPaint = Paint().apply {
                color = Color.BLACK
                textSize = 9.5f
                typeface = Typeface.MONOSPACE
            }
            val boldPaint = Paint().apply {
                color = Color.BLACK
                textSize = 10f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            val linePaint = Paint().apply {
                color = Color.DKGRAY
                strokeWidth = 0.8f
            }

            var y = 18f
            val cx = pageWidth / 2f

            if (logoBmp != null) {
                val maxH = 50f
                val maxW = 140f
                val ratio = minOf(maxW / logoBmp.width.coerceAtLeast(1), maxH / logoBmp.height.coerceAtLeast(1))
                val drawW = logoBmp.width * ratio
                val drawH = logoBmp.height * ratio
                val dst = RectF(cx - drawW / 2f, y, cx + drawW / 2f, y + drawH)
                canvas.drawBitmap(logoBmp, null, dst, null)
                y += drawH + 14f
            } else {
                y = 26f
            }

            canvas.drawText(config.resName.ifBlank { "YO POS" }, cx, y, titlePaint)
            y += 14f
            if (config.showAddressOnBill && config.address.isNotBlank()) {
                bodyPaint.textAlign = Paint.Align.CENTER
                canvas.drawText(config.address.take(42), cx, y, bodyPaint)
                y += 12f
            }
            if (config.showGstinOnBill && config.gstin.isNotBlank()) {
                bodyPaint.textAlign = Paint.Align.CENTER
                canvas.drawText("GSTIN: ${config.gstin}", cx, y, bodyPaint)
                y += 14f
            }

            bodyPaint.textAlign = Paint.Align.LEFT
            canvas.drawLine(12f, y, pageWidth - 12f, y, linePaint)
            y += 14f

            val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date(invoice.timestampMs))
            canvas.drawText("Bill: ${invoice.invoiceNumber}", 12f, y, boldPaint)
            y += 12f
            canvas.drawText("Table: ${invoice.table ?: invoice.channel.label}", 12f, y, bodyPaint)
            y += 12f
            canvas.drawText(dateStr, 12f, y, bodyPaint)
            y += 10f
            canvas.drawLine(12f, y, pageWidth - 12f, y, linePaint)
            y += 14f

            val curr = config.currency
            invoice.items.forEach { item ->
                val name = item.name.take(20)
                val amt = BusinessRules.formatCurrency(item.pricePaise * item.qty, curr)
                canvas.drawText("${item.qty}x $name", 12f, y, bodyPaint)
                bodyPaint.textAlign = Paint.Align.RIGHT
                canvas.drawText(amt, pageWidth - 12f, y, bodyPaint)
                bodyPaint.textAlign = Paint.Align.LEFT
                y += 14f
            }

            canvas.drawLine(12f, y, pageWidth - 12f, y, linePaint)
            y += 14f

            fun drawSummaryRow(label: String, amount: Long, paint: Paint = bodyPaint) {
                paint.textAlign = Paint.Align.LEFT
                canvas.drawText(label, 12f, y, paint)
                paint.textAlign = Paint.Align.RIGHT
                canvas.drawText(BusinessRules.formatCurrency(amount, curr), pageWidth - 12f, y, paint)
                paint.textAlign = Paint.Align.LEFT
                y += 13f
            }

            drawSummaryRow("Sub Total", invoice.subtotalPaise)
            if (invoice.discountPaise > 0) drawSummaryRow("Discount", -invoice.discountPaise)
            if (invoice.serviceChargePaise > 0) drawSummaryRow("Service Charge", invoice.serviceChargePaise)
            if (invoice.packagingPaise + invoice.deliveryPaise > 0) {
                drawSummaryRow("Pkg / Delivery", invoice.packagingPaise + invoice.deliveryPaise)
            }
            drawSummaryRow(config.taxLabel, invoice.taxPaise)
            if (invoice.tipPaise > 0) drawSummaryRow("Tip", invoice.tipPaise)

            y += 4f
            drawSummaryRow("GRAND TOTAL", invoice.grandTotalPaise, boldPaint)
            drawSummaryRow("Paid (${invoice.paymentMethod.ifBlank { "UNPAID" }})", invoice.paidAmountPaise)
            if (invoice.remainingPaise > 0) {
                drawSummaryRow("Balance Due", invoice.remainingPaise, boldPaint)
            }

            if (qrInfo != null && qrBmp != null) {
                y += 8f
                canvas.drawLine(12f, y, pageWidth - 12f, y, linePaint)
                y += 14f
                boldPaint.textAlign = Paint.Align.CENTER
                canvas.drawText(qrInfo.title, cx, y, boldPaint)
                y += 8f
                val qrSize = 96f
                val qrRect = RectF(cx - qrSize / 2f, y, cx + qrSize / 2f, y + qrSize)
                canvas.drawBitmap(qrBmp, null, qrRect, null)
                y += qrSize + 12f
                bodyPaint.textAlign = Paint.Align.CENTER
                canvas.drawText(qrInfo.subtitle.take(42), cx, y, bodyPaint)
                boldPaint.textAlign = Paint.Align.LEFT
                y += 8f
            }

            y += 10f
            bodyPaint.textAlign = Paint.Align.CENTER
            val carePhone = config.customerCarePhone.trim()
            val careEmail = config.customerCareEmail.trim()
            if (carePhone.isNotBlank() || careEmail.isNotBlank()) {
                boldPaint.textAlign = Paint.Align.CENTER
                canvas.drawText("Customer Care / Complaints", cx, y, boldPaint)
                boldPaint.textAlign = Paint.Align.LEFT
                y += 12f
                if (carePhone.isNotBlank()) {
                    canvas.drawText("Ph / WA: $carePhone", cx, y, bodyPaint)
                    y += 11f
                }
                if (careEmail.isNotBlank()) {
                    canvas.drawText("Email: $careEmail", cx, y, bodyPaint)
                    y += 12f
                }
            }
            canvas.drawText(config.billFooter.ifBlank { "Thank you! Visit Again." }, cx, y, bodyPaint)

            doc.finishPage(page)
            FileOutputStream(outFile).use { doc.writeTo(it) }
            doc.close()
            outFile
        }
    }

    suspend fun shareInvoicePdf(context: Context, invoice: Invoice, config: OutletConfig) {
        val file = createInvoicePdf(context, invoice, config)
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Invoice ${invoice.invoiceNumber} - ${config.resName}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Share Invoice PDF"))
        }.onFailure {
            android.widget.Toast.makeText(context, "No app found to share PDF", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    fun shareWhatsAppText(context: Context, invoice: Invoice, config: OutletConfig) {
        val curr = config.currency
        val msg = buildString {
            append("*${config.resName}*\n")
            append("Invoice: ${invoice.invoiceNumber}\n")
            append("Table: ${invoice.table ?: invoice.channel.label}\n")
            append("----------------\n")
            invoice.items.forEach {
                append("${it.qty}x ${it.name} - ${BusinessRules.formatCurrency(it.pricePaise * it.qty, curr)}\n")
            }
            append("----------------\n")
            append("*Total: ${BusinessRules.formatCurrency(invoice.grandTotalPaise, curr)}*\n")
            append("Status: ${invoice.status.key}\n")
            val carePhone = config.customerCarePhone.trim()
            val careEmail = config.customerCareEmail.trim()
            if (carePhone.isNotBlank() || careEmail.isNotBlank()) {
                append("----------------\n")
                append("Customer Care / Complaints:\n")
                if (carePhone.isNotBlank()) append("Ph/WA: $carePhone\n")
                if (careEmail.isNotBlank()) append("Email: $careEmail\n")
            }
            append(config.billFooter)
        }
        val rawPhone = (invoice.customerPhone ?: "").filter { it.isDigit() }
        val phoneWithCode = if (rawPhone.length == 10) "91$rawPhone" else rawPhone
        val encoded = URLEncoder.encode(msg, "UTF-8")
        val url = if (phoneWithCode.isNotBlank()) {
            "https://wa.me/$phoneWithCode?text=$encoded"
        } else {
            "https://wa.me/?text=$encoded"
        }
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            android.widget.Toast.makeText(context, "WhatsApp is not installed", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    suspend fun printViaAndroidPrintManager(context: Context, invoice: Invoice, config: OutletConfig) {
        val file = createInvoicePdf(context, invoice, config)
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder("${invoice.invoiceNumber}.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print("YO_POS_${invoice.invoiceNumber}", adapter, null)
    }
}
