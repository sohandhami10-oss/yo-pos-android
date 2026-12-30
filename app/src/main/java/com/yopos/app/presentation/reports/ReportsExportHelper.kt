package com.yopos.app.presentation.reports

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
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.widget.Toast
import androidx.core.content.FileProvider
import com.yopos.app.data.model.AggregatedReport
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.BusinessRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ReportsExportHelper {

    fun exportCsv(
        context: Context,
        config: OutletConfig,
        rangeLabel: String,
        report: AggregatedReport
    ) {
        runCatching {
            val dir = File(context.cacheDir, "reports").apply { mkdirs() }
            val safe = rangeLabel.replace(Regex("[^A-Za-z0-9]"), "_").lowercase(Locale.US)
            val file = File(dir, "yopos_report_$safe.csv")
            val sb = StringBuilder()
            sb.appendLine("YO POS Enterprise Sales Report")
            sb.appendLine("Outlet,${escapeCsv(config.resName)},Range,${escapeCsv(rangeLabel)}")
            sb.appendLine("Gross Revenue,${BusinessRules.toRupeesString(report.grossRevenuePaise)}")
            sb.appendLine("Discounts,${BusinessRules.toRupeesString(report.totalDiscountPaise)}")
            sb.appendLine("Tax (${config.taxLabel}),${BusinessRules.toRupeesString(report.totalTaxPaise)}")
            sb.appendLine("Net Sales,${BusinessRules.toRupeesString(report.netSalesPaise)}")
            sb.appendLine("Total Orders,${report.totalOrders}")
            sb.appendLine()
            sb.appendLine("ITEM-WISE SALES")
            sb.appendLine("Code,Item Name,Category,Qty,Gross,Discount,Tax,Net Sales")
            report.itemWise.forEach { r ->
                sb.appendLine(
                    "${escapeCsv(r.itemCode)},${escapeCsv(r.name)},${escapeCsv(r.category)},${r.qty}," +
                        "${BusinessRules.toRupeesString(r.grossPaise)},${BusinessRules.toRupeesString(r.discountPaise)}," +
                        "${BusinessRules.toRupeesString(r.taxPaise)},${BusinessRules.toRupeesString(r.netPaise)}"
                )
            }
            sb.appendLine()
            sb.appendLine("CATEGORY-WISE SALES")
            sb.appendLine("Category,Qty,Net Sales,Share %")
            report.categoryWise.forEach { c ->
                sb.appendLine("${escapeCsv(c.category)},${c.qty},${BusinessRules.toRupeesString(c.netPaise)},${String.format(Locale.US, "%.1f", c.sharePercent)}%")
            }
            sb.appendLine()
            sb.appendLine("PAYMENT BREAKDOWN")
            sb.appendLine("Method,Txns,Amount,Share %")
            report.paymentWise.forEach { p ->
                sb.appendLine("${escapeCsv(p.method)},${p.txnCount},${BusinessRules.toRupeesString(p.amountPaise)},${String.format(Locale.US, "%.1f", p.sharePercent)}%")
            }
            file.writeText(sb.toString())
            shareFile(context, file, "text/csv", "Export Sales CSV", "${config.resName} Report ($rangeLabel)")
        }.onFailure {
            Toast.makeText(context, "CSV export failed: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Generates a lightweight, real OOXML .xlsx spreadsheet using java.util.zip
     * with ZERO external dependencies (opens natively in Excel, Sheets, LibreOffice).
     */
    suspend fun exportXlsx(
        context: Context,
        config: OutletConfig,
        rangeLabel: String,
        report: AggregatedReport
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "reports").apply { mkdirs() }
            val safe = rangeLabel.replace(Regex("[^A-Za-z0-9]"), "_").lowercase(Locale.US)
            val file = File(dir, "yopos_report_$safe.xlsx")

            val rows = mutableListOf<List<String>>()
            rows += listOf("YO POS Enterprise Sales Report", config.resName, rangeLabel)
            rows += listOf("Metric", "Value")
            rows += listOf("Gross Revenue", BusinessRules.toRupeesString(report.grossRevenuePaise))
            rows += listOf("Discounts", BusinessRules.toRupeesString(report.totalDiscountPaise))
            rows += listOf("Tax (${config.taxLabel})", BusinessRules.toRupeesString(report.totalTaxPaise))
            rows += listOf("Net Sales", BusinessRules.toRupeesString(report.netSalesPaise))
            rows += listOf("Total Orders", report.totalOrders.toString())
            rows += listOf("Avg Ticket", BusinessRules.toRupeesString(report.avgTicketPaise))
            rows.add(emptyList())
            rows += listOf("Code", "Item Name", "Category", "Qty", "Gross", "Discount", "Tax", "Net Sales")
            report.itemWise.forEach { r ->
                rows += listOf(
                    r.itemCode, r.name, r.category, r.qty.toString(),
                    BusinessRules.toRupeesString(r.grossPaise),
                    BusinessRules.toRupeesString(r.discountPaise),
                    BusinessRules.toRupeesString(r.taxPaise),
                    BusinessRules.toRupeesString(r.netPaise)
                )
            }

            val sheetXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
                rows.forEachIndexed { rIdx, cols ->
                    append("""<row r="${rIdx + 1}">""")
                    cols.forEachIndexed { cIdx, cellVal ->
                        val colLetter = ('A' + cIdx)
                        append("""<c r="$colLetter${rIdx + 1}" t="inlineStr"><is><t>${escapeXml(cellVal)}</t></is></c>""")
                    }
                    append("""</row>""")
                }
                append("""</sheetData></worksheet>""")
            }

            ZipOutputStream(FileOutputStream(file)).use { zip ->
                fun put(path: String, content: String) {
                    zip.putNextEntry(ZipEntry(path))
                    zip.write(content.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                }
                put(
                    "[Content_Types].xml",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                      <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                      <Default Extension="xml" ContentType="application/xml"/>
                      <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                      <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                    </Types>""".trimIndent()
                )
                put(
                    "_rels/.rels",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                    </Relationships>""".trimIndent()
                )
                put(
                    "xl/workbook.xml",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheets><sheet name="SalesReport" sheetId="1" r:id="rId1"/></sheets>
                    </workbook>""".trimIndent()
                )
                put(
                    "xl/_rels/workbook.xml.rels",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                    </Relationships>""".trimIndent()
                )
                put("xl/worksheets/sheet1.xml", sheetXml)
            }

            withContext(Dispatchers.Main) {
                shareFile(
                    context,
                    file,
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "Export Excel (XLSX)",
                    "${config.resName} Sales Report ($rangeLabel)"
                )
            }
        }.onFailure {
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "Excel export failed: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    suspend fun printPdfReport(
        context: Context,
        config: OutletConfig,
        rangeLabel: String,
        report: AggregatedReport
    ) {
        val logoBmp = withContext(Dispatchers.IO) {
            if (config.logoUrl.isBlank()) null
            else runCatching {
                URL(config.logoUrl).openStream().use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        }

        val pdfFile = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "reports").apply { mkdirs() }
            val outFile = File(dir, "yopos_sales_report.pdf")
            val pageW = 595
            val pageH = (420 + (report.itemWise.size.coerceAtMost(35) + report.categoryWise.size + report.paymentWise.size) * 18).coerceAtLeast(842)
            val doc = PdfDocument()
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
            val canvas: Canvas = page.canvas

            val titlePaint = Paint().apply { color = Color.BLACK; textSize = 18f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
            val headingPaint = Paint().apply { color = Color.rgb(220, 20, 60); textSize = 12f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
            val bodyPaint = Paint().apply { color = Color.BLACK; textSize = 10f; typeface = Typeface.MONOSPACE }
            val mutedPaint = Paint().apply { color = Color.DKGRAY; textSize = 9f }
            val linePaint = Paint().apply { color = Color.LTGRAY; strokeWidth = 1f }

            var y = 32f
            if (logoBmp != null) {
                canvas.drawBitmap(logoBmp, null, RectF(32f, 20f, 82f, 70f), null)
                runCatching { logoBmp.recycle() }
                canvas.drawText(config.resName.ifBlank { "YO POS" }, 96f, 44f, titlePaint)
                canvas.drawText("Enterprise Sales Report • $rangeLabel", 96f, 62f, mutedPaint)
                y = 88f
            } else {
                canvas.drawText(config.resName.ifBlank { "YO POS" }, 32f, y, titlePaint)
                y += 16f
                canvas.drawText("Enterprise Sales Report • $rangeLabel", 32f, y, mutedPaint)
                y += 18f
            }

            val generatedAt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date())
            canvas.drawText("Generated: $generatedAt", 32f, y, mutedPaint)
            y += 10f
            canvas.drawLine(32f, y, pageW - 32f, y, linePaint)
            y += 22f

            val curr = config.currency
            canvas.drawText("SUMMARY", 32f, y, headingPaint)
            y += 16f
            canvas.drawText("Gross Revenue : ${BusinessRules.formatCurrency(report.grossRevenuePaise, curr)}", 32f, y, bodyPaint)
            canvas.drawText("Total Orders  : ${report.totalOrders}", 320f, y, bodyPaint); y += 15f
            canvas.drawText("Discounts     : ${BusinessRules.formatCurrency(report.totalDiscountPaise, curr)}", 32f, y, bodyPaint)
            canvas.drawText("Avg Ticket    : ${BusinessRules.formatCurrency(report.avgTicketPaise, curr)}", 320f, y, bodyPaint); y += 15f
            canvas.drawText("Tax (${config.taxLabel})   : ${BusinessRules.formatCurrency(report.totalTaxPaise, curr)}", 32f, y, bodyPaint)
            canvas.drawText("NET SALES     : ${BusinessRules.formatCurrency(report.netSalesPaise, curr)}", 320f, y, bodyPaint); y += 22f

            canvas.drawLine(32f, y, pageW - 32f, y, linePaint); y += 18f
            canvas.drawText("ITEM-WISE SALES (TOP ${report.itemWise.size.coerceAtMost(35)})", 32f, y, headingPaint); y += 16f
            canvas.drawText("CODE    ITEM                      QTY      NET SALES", 32f, y, bodyPaint); y += 14f
            report.itemWise.take(35).forEach { r ->
                val line = "${r.itemCode.take(6).padEnd(7)} ${r.name.take(24).padEnd(25)} ${r.qty.toString().padStart(3)} ${BusinessRules.formatCurrency(r.netPaise, curr).padStart(14)}"
                canvas.drawText(line, 32f, y, bodyPaint)
                y += 14f
            }

            y += 12f
            canvas.drawLine(32f, y, pageW - 32f, y, linePaint); y += 18f
            canvas.drawText("PAYMENT BREAKDOWN", 32f, y, headingPaint); y += 16f
            report.paymentWise.forEach { p ->
                canvas.drawText("${p.method.padEnd(14)} ${p.txnCount.toString().padStart(4)} txns  ${BusinessRules.formatCurrency(p.amountPaise, curr).padStart(14)}  (${String.format(Locale.US, "%.1f", p.sharePercent)}%)", 32f, y, bodyPaint)
                y += 14f
            }

            doc.finishPage(page)
            FileOutputStream(outFile).use { doc.writeTo(it) }
            doc.close()
            outFile
        }

        val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?, newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) { callback.onLayoutCancelled(); return }
                callback.onLayoutFinished(
                    PrintDocumentInfo.Builder("YO_POS_Report.pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(1).build(), true
                )
            }

            override fun onWrite(
                pages: Array<out PageRange>?, destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?, callback: WriteResultCallback
            ) {
                runCatching {
                    FileInputStream(pdfFile).use { i -> FileOutputStream(destination.fileDescriptor).use { o -> i.copyTo(o) } }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                }.onFailure { callback.onWriteFailed(it.message) }
            }
        }
        pm.print("YO_POS_Sales_Report", adapter, null)
    }

    private fun shareFile(context: Context, file: File, mime: String, chooserTitle: String, subject: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, chooserTitle)) }
            .onFailure { Toast.makeText(context, "No app available to share file", Toast.LENGTH_SHORT).show() }
    }

    private fun escapeCsv(s: String): String =
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) "\"${s.replace("\"", "\"\"")}\"" else s

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
