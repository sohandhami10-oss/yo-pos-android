package com.yopos.app.presentation.reports

import android.content.ContentValues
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
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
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

data class ExportResult(
    val fileName: String,
    val displayPath: String,
    val uri: Uri?,
    val mimeType: String
)

object ReportsExportHelper {

    private const val PDF_MIME = "application/pdf"
    private const val CSV_MIME = "text/csv"
    private const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    private fun buildFileName(config: OutletConfig, rangeLabel: String, ext: String): String {
        val brand = config.resName.ifBlank { "YOPOS" }
            .replace(Regex("[^A-Za-z0-9]+"), "_")
            .trim('_')
            .take(24)
        val safeRange = rangeLabel.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').take(24)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return "${brand}_${safeRange}_${stamp}.$ext"
    }

    /** Save bytes directly to Downloads/YO_POS with zero permission prompts on Android 10+. */
    private fun saveToDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        sourceFile: File
    ): ExportResult {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/YO_POS")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create file in Downloads")
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input -> input.copyTo(out) }
            } ?: error("Could not open Downloads output stream")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            ExportResult(fileName, "Downloads/YO_POS/$fileName", uri, mimeType)
        } else {
            val downloadsDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "YO_POS"
            ).apply { mkdirs() }
            val dest = File(downloadsDir, fileName)
            sourceFile.copyTo(dest, overwrite = true)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
            ExportResult(fileName, "Downloads/YO_POS/$fileName", uri, mimeType)
        }
    }

    fun openExportedFile(context: Context, result: ExportResult) {
        val uri = result.uri ?: return
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, result.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Open ${result.fileName}")) }
            .onFailure {
                Toast.makeText(context, "Saved to ${result.displayPath}", Toast.LENGTH_LONG).show()
            }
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

    // ==================== CSV (UTF-8 BOM so Excel renders ₹ cleanly) ====================

    private suspend fun buildCsvCacheFile(
        context: Context,
        config: OutletConfig,
        rangeLabel: String,
        report: AggregatedReport
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val fileName = buildFileName(config, rangeLabel, "csv")
        val file = File(dir, fileName)
        val generatedAt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date())
        val sb = StringBuilder()
        sb.append('\uFEFF') // UTF-8 BOM for ₹ symbol in Microsoft Excel
        sb.appendLine("YO POS - ENTERPRISE SALES REPORT")
        sb.appendLine("Outlet,${escapeCsv(config.resName)},GSTIN,${escapeCsv(config.gstin.ifBlank { "N/A" })}")
        sb.appendLine("Date Range,${escapeCsv(rangeLabel)},Generated At,${escapeCsv(generatedAt)}")
        if (config.address.isNotBlank()) sb.appendLine("Address,${escapeCsv(config.address)}")
        sb.appendLine()
        sb.appendLine("EXECUTIVE SUMMARY")
        sb.appendLine("Metric,Amount (${config.currency})")
        sb.appendLine("Gross Revenue,${BusinessRules.toRupeesString(report.grossRevenuePaise)}")
        sb.appendLine("Discounts Given,${BusinessRules.toRupeesString(report.totalDiscountPaise)}")
        sb.appendLine("Tax (${config.taxLabel}),${BusinessRules.toRupeesString(report.totalTaxPaise)}")
        sb.appendLine("CGST (50%),${BusinessRules.toRupeesString(report.taxSummary.cgstPaise)}")
        sb.appendLine("SGST (50%),${BusinessRules.toRupeesString(report.taxSummary.sgstPaise)}")
        sb.appendLine("Net Sales,${BusinessRules.toRupeesString(report.netSalesPaise)}")
        sb.appendLine("Total Orders,${report.totalOrders}")
        sb.appendLine("Average Ticket Value,${BusinessRules.toRupeesString(report.avgTicketPaise)}")
        sb.appendLine()
        sb.appendLine("PAYMENT BREAKDOWN")
        sb.appendLine("Method,Transactions,Amount (${config.currency}),Share %")
        report.paymentWise.forEach { p ->
            sb.appendLine("${escapeCsv(p.method)},${p.txnCount},${BusinessRules.toRupeesString(p.amountPaise)},${fmt1(p.sharePercent)}%")
        }
        sb.appendLine()
        sb.appendLine("CATEGORY-WISE SALES")
        sb.appendLine("Category,Qty,Net Sales (${config.currency}),Share %")
        report.categoryWise.forEach { c ->
            sb.appendLine("${escapeCsv(c.category)},${c.qty},${BusinessRules.toRupeesString(c.netPaise)},${fmt1(c.sharePercent)}%")
        }
        if (report.staffWise.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("STAFF PERFORMANCE")
            sb.appendLine("Staff,Orders,Revenue (${config.currency})")
            report.staffWise.forEach { s ->
                sb.appendLine("${escapeCsv(s.staffName)},${s.orderCount},${BusinessRules.toRupeesString(s.revenuePaise)}")
            }
        }
        if (report.hourlyWise.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("HOURLY SALES")
            sb.appendLine("Hour,Orders,Revenue (${config.currency})")
            report.hourlyWise.forEach { h ->
                sb.appendLine("${escapeCsv(h.label)},${h.orderCount},${BusinessRules.toRupeesString(h.revenuePaise)}")
            }
        }
        sb.appendLine()
        sb.appendLine("ITEM-WISE SALES (SKU REPORT)")
        sb.appendLine("Code,Item Name,Category,Qty,Gross,Discount,Tax,Net Sales")
        report.itemWise.forEach { r ->
            sb.appendLine(
                "${escapeCsv(r.itemCode)},${escapeCsv(r.name)},${escapeCsv(r.category)},${r.qty}," +
                    "${BusinessRules.toRupeesString(r.grossPaise)},${BusinessRules.toRupeesString(r.discountPaise)}," +
                    "${BusinessRules.toRupeesString(r.taxPaise)},${BusinessRules.toRupeesString(r.netPaise)}"
            )
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
        file
    }

    suspend fun downloadCsv(
        context: Context,
        config: OutletConfig,
        rangeLabel: String,
        report: AggregatedReport
    ): Result<ExportResult> = runCatching {
        val file = buildCsvCacheFile(context, config, rangeLabel, report)
        withContext(Dispatchers.IO) { saveToDownloads(context, file.name, CSV_MIME, file) }
    }

    suspend fun exportCsv(
        context: Context,
        config: OutletConfig,
        rangeLabel: String,
        report: AggregatedReport
    ) {
        runCatching {
            val file = buildCsvCacheFile(context, config, rangeLabel, report)
            withContext(Dispatchers.Main) {
                shareFile(context, file, CSV_MIME, "Share Sales CSV", "${config.resName} Report ($rangeLabel)")
            }
        }.onFailure {
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "CSV export failed: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ==================== STYLED EXCEL (.XLSX) ====================

    private suspend fun buildXlsxCacheFile(
        context: Context,
        config: OutletConfig,
        rangeLabel: String,
        report: AggregatedReport
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, buildFileName(config, rangeLabel, "xlsx"))
        val generatedAt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date())

        // Style indices: 0=normal, 1=title banner, 2=section header, 3=table header, 4=bold currency, 5=zebra row
        data class XCell(val value: String, val style: Int = 0)
        val rows = mutableListOf<List<XCell>>()
        rows += listOf(XCell("YO POS — ENTERPRISE SALES REPORT", 1), XCell("", 1), XCell("", 1), XCell("", 1))
        rows += listOf(XCell("Outlet: ${config.resName}", 2), XCell("GSTIN: ${config.gstin.ifBlank { "N/A" }}", 2), XCell("Range: $rangeLabel", 2), XCell("Generated: $generatedAt", 2))
        rows.add(emptyList())
        rows += listOf(XCell("EXECUTIVE SUMMARY", 3), XCell("VALUE (${config.currency})", 3))
        rows += listOf(XCell("Gross Revenue", 0), XCell(BusinessRules.toRupeesString(report.grossRevenuePaise), 4))
        rows += listOf(XCell("Discounts Given", 5), XCell(BusinessRules.toRupeesString(report.totalDiscountPaise), 5))
        rows += listOf(XCell("Tax (${config.taxLabel})", 0), XCell(BusinessRules.toRupeesString(report.totalTaxPaise), 0))
        rows += listOf(XCell("CGST (50%)", 5), XCell(BusinessRules.toRupeesString(report.taxSummary.cgstPaise), 5))
        rows += listOf(XCell("SGST (50%)", 0), XCell(BusinessRules.toRupeesString(report.taxSummary.sgstPaise), 0))
        rows += listOf(XCell("NET SALES", 4), XCell(BusinessRules.toRupeesString(report.netSalesPaise), 4))
        rows += listOf(XCell("Total Orders", 5), XCell(report.totalOrders.toString(), 5))
        rows += listOf(XCell("Average Ticket Value", 0), XCell(BusinessRules.toRupeesString(report.avgTicketPaise), 0))
        rows.add(emptyList())
        rows += listOf(XCell("PAYMENT METHOD", 3), XCell("TXNS", 3), XCell("AMOUNT (${config.currency})", 3), XCell("SHARE %", 3))
        report.paymentWise.forEachIndexed { i, p ->
            val st = if (i % 2 == 1) 5 else 0
            rows += listOf(XCell(p.method, st), XCell(p.txnCount.toString(), st), XCell(BusinessRules.toRupeesString(p.amountPaise), st), XCell("${fmt1(p.sharePercent)}%", st))
        }
        rows.add(emptyList())
        rows += listOf(XCell("CATEGORY", 3), XCell("QTY", 3), XCell("NET SALES (${config.currency})", 3), XCell("SHARE %", 3))
        report.categoryWise.forEachIndexed { i, c ->
            val st = if (i % 2 == 1) 5 else 0
            rows += listOf(XCell(c.category, st), XCell(c.qty.toString(), st), XCell(BusinessRules.toRupeesString(c.netPaise), st), XCell("${fmt1(c.sharePercent)}%", st))
        }
        if (report.staffWise.isNotEmpty()) {
            rows.add(emptyList())
            rows += listOf(XCell("STAFF", 3), XCell("ORDERS", 3), XCell("REVENUE (${config.currency})", 3))
            report.staffWise.forEachIndexed { i, s ->
                val st = if (i % 2 == 1) 5 else 0
                rows += listOf(XCell(s.staffName, st), XCell(s.orderCount.toString(), st), XCell(BusinessRules.toRupeesString(s.revenuePaise), st))
            }
        }
        rows.add(emptyList())
        rows += listOf(
            XCell("CODE", 3), XCell("ITEM NAME", 3), XCell("CATEGORY", 3), XCell("QTY", 3),
            XCell("GROSS", 3), XCell("DISCOUNT", 3), XCell("TAX", 3), XCell("NET SALES", 3)
        )
        report.itemWise.forEachIndexed { i, r ->
            val st = if (i % 2 == 1) 5 else 0
            rows += listOf(
                XCell(r.itemCode, st), XCell(r.name, st), XCell(r.category, st), XCell(r.qty.toString(), st),
                XCell(BusinessRules.toRupeesString(r.grossPaise), st),
                XCell(BusinessRules.toRupeesString(r.discountPaise), st),
                XCell(BusinessRules.toRupeesString(r.taxPaise), st),
                XCell(BusinessRules.toRupeesString(r.netPaise), st)
            )
        }

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
          <fonts count="4">
            <font><sz val="10"/><name val="Calibri"/></font>
            <font><b/><sz val="14"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
            <font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
            <font><b/><sz val="10"/><color rgb="FF065F46"/><name val="Calibri"/></font>
          </fonts>
          <fills count="6">
            <fill><patternFill patternType="none"/></fill>
            <fill><patternFill patternType="gray125"/></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FF0F172A"/></patternFill></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FFDC143C"/></patternFill></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FFD1FAE5"/></patternFill></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FFF1F5F9"/></patternFill></fill>
          </fills>
          <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
          <cellXfs count="6">
            <xf fontId="0" fillId="0" borderId="0"/>
            <xf fontId="1" fillId="2" borderId="0" applyFont="1" applyFill="1"/>
            <xf fontId="0" fillId="5" borderId="0" applyFill="1"/>
            <xf fontId="2" fillId="3" borderId="0" applyFont="1" applyFill="1"/>
            <xf fontId="3" fillId="4" borderId="0" applyFont="1" applyFill="1"/>
            <xf fontId="0" fillId="5" borderId="0" applyFill="1"/>
          </cellXfs>
        </styleSheet>""".trimIndent()

        val sheetXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
            append("""<cols>""")
            listOf(14, 28, 18, 10, 14, 14, 14, 16).forEachIndexed { idx, w ->
                append("""<col min="${idx + 1}" max="${idx + 1}" width="$w" customWidth="1"/>""")
            }
            append("""</cols><sheetData>""")
            rows.forEachIndexed { rIdx, cols ->
                append("""<row r="${rIdx + 1}">""")
                cols.forEachIndexed { cIdx, cell ->
                    val colLetter = ('A' + cIdx)
                    append("""<c r="$colLetter${rIdx + 1}" s="${cell.style}" t="inlineStr"><is><t>${escapeXml(cell.value)}</t></is></c>""")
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
                  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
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
                  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
                </Relationships>""".trimIndent()
            )
            put("xl/styles.xml", stylesXml)
            put("xl/worksheets/sheet1.xml", sheetXml)
        }
        file
    }

    suspend fun downloadXlsx(
        context: Context,
        config: OutletConfig,
        rangeLabel: String,
        report: AggregatedReport
    ): Result<ExportResult> = runCatching {
        val file = buildXlsxCacheFile(context, config, rangeLabel, report)
        withContext(Dispatchers.IO) { saveToDownloads(context, file.name, XLSX_MIME, file) }
    }

    suspend fun exportXlsx(
        context: Context,
        config: OutletConfig,
        rangeLabel: String,
        report: AggregatedReport
    ) {
        runCatching {
            val file = buildXlsxCacheFile(context, config, rangeLabel, report)
            withContext(Dispatchers.Main) {
                shareFile(context, file, XLSX_MIME, "Share Excel (XLSX)", "${config.resName} Sales Report ($rangeLabel)")
            }
        }.onFailure {
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "Excel export failed: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ==================== EXECUTIVE MULTI-PAGE PDF ====================

    private suspend fun buildPdfCacheFile(
        context: Context,
        config: OutletConfig,
        rangeLabel: String,
        report: AggregatedReport
    ): File = withContext(Dispatchers.IO) {
        val logoBmp: Bitmap? = if (config.logoUrl.isBlank()) null else runCatching {
            val bytes = URL(config.logoUrl).openStream().use { it.readBytes() }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 256 || bounds.outHeight / sample > 256) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()

        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val outFile = File(dir, buildFileName(config, rangeLabel, "pdf"))

        val pageW = 595f // A4 portrait
        val pageH = 842f
        val margin = 28f
        val contentW = pageW - margin * 2
        val bottomLimit = pageH - 42f
        val curr = config.currency
        val generatedAt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date())

        val doc = PdfDocument()
        var pageNum = 0
        lateinit var page: PdfDocument.Page
        lateinit var canvas: Canvas
        var y = 0f

        // Paints
        val bgNavy = Paint().apply { color = Color.rgb(15, 23, 42); style = Paint.Style.FILL }
        val bgCrimson = Paint().apply { color = Color.rgb(220, 20, 60); style = Paint.Style.FILL }
        val bgZebra = Paint().apply { color = Color.rgb(248, 250, 252); style = Paint.Style.FILL }
        val bgEmeraldSoft = Paint().apply { color = Color.rgb(236, 253, 245); style = Paint.Style.FILL }
        val bgCard = Paint().apply { color = Color.rgb(241, 245, 249); style = Paint.Style.FILL }
        val borderPaint = Paint().apply { color = Color.rgb(203, 213, 225); style = Paint.Style.STROKE; strokeWidth = 0.8f }
        val emeraldBorder = Paint().apply { color = Color.rgb(16, 185, 129); style = Paint.Style.STROKE; strokeWidth = 1.2f }
        val barTrack = Paint().apply { color = Color.rgb(226, 232, 240); style = Paint.Style.FILL }
        val barEmerald = Paint().apply { color = Color.rgb(16, 185, 129); style = Paint.Style.FILL }
        val barBlue = Paint().apply { color = Color.rgb(59, 130, 246); style = Paint.Style.FILL }

        val whiteTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 18f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val whiteSub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(203, 213, 225); textSize = 9.5f }
        val secPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(15, 23, 42); textSize = 11.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 8.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val thRight = Paint(thPaint).apply { textAlign = Paint.Align.RIGHT }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 41, 59); textSize = 8.5f }
        val bodyBold = Paint(bodyPaint).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val bodyRight = Paint(bodyPaint).apply { textAlign = Paint.Align.RIGHT }
        val bodyRightBold = Paint(bodyBold).apply { textAlign = Paint.Align.RIGHT }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(100, 116, 139); textSize = 8f }
        val kpiLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(71, 85, 105); textSize = 7.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val kpiVal = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(15, 23, 42); textSize = 13.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val kpiValEmerald = Paint(kpiVal).apply { color = Color.rgb(4, 120, 87) }

        fun drawFooter() {
            val fy = pageH - 22f
            canvas.drawLine(margin, fy - 12f, pageW - margin, fy - 12f, borderPaint)
            canvas.drawText(
                "YO POS Executive Report • Support: ${config.customerCarePhone.ifBlank { "+919913536550" }}",
                margin, fy, mutedPaint
            )
            val pRight = Paint(mutedPaint).apply { textAlign = Paint.Align.RIGHT }
            canvas.drawText("Page $pageNum", pageW - margin, fy, pRight)
        }

        fun startNewPage(isFirst: Boolean) {
            if (pageNum > 0) {
                drawFooter()
                doc.finishPage(page)
            }
            pageNum++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageW.toInt(), pageH.toInt(), pageNum).create())
            canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            if (isFirst) {
                // Executive navy + crimson banner
                canvas.drawRect(0f, 0f, pageW, 6f, bgCrimson)
                canvas.drawRect(0f, 6f, pageW, 92f, bgNavy)
                var textX = margin
                if (logoBmp != null) {
                    val logoRect = RectF(margin, 20f, margin + 54f, 74f)
                    canvas.drawRoundRect(logoRect, 10f, 10f, Paint().apply { color = Color.WHITE })
                    canvas.drawBitmap(logoBmp, null, RectF(margin + 3f, 23f, margin + 51f, 71f), null)
                    textX = margin + 66f
                }
                canvas.drawText(config.resName.ifBlank { "YO POS" }, textX, 38f, whiteTitle)
                val meta = buildString {
                    append("Enterprise Sales Report  |  $rangeLabel")
                    if (config.gstin.isNotBlank()) append("  |  GSTIN: ${config.gstin}")
                }
                canvas.drawText(meta, textX, 55f, whiteSub)
                canvas.drawText(
                    listOfNotNull(
                        config.address.takeIf { it.isNotBlank() },
                        "Generated: $generatedAt"
                    ).joinToString("  •  "),
                    textX, 71f, whiteSub
                )
                y = 112f
            } else {
                canvas.drawRect(0f, 0f, pageW, 38f, bgNavy)
                canvas.drawRect(0f, 38f, pageW, 41f, bgCrimson)
                val smallWhite = Paint(whiteTitle).apply { textSize = 11f }
                canvas.drawText("${config.resName.ifBlank { "YO POS" }} — Sales Report ($rangeLabel)", margin, 25f, smallWhite)
                y = 58f
            }
        }

        fun ensureSpace(needed: Float, onNewPage: (() -> Unit)? = null) {
            if (y + needed > bottomLimit) {
                startNewPage(false)
                onNewPage?.invoke()
            }
        }

        fun drawSectionTitle(title: String) {
            ensureSpace(28f)
            canvas.drawRect(margin, y - 9f, margin + 3.5f, y + 3f, bgCrimson)
            canvas.drawText(title, margin + 10f, y, secPaint)
            y += 12f
        }

        fun drawItemHeader() {
            canvas.drawRect(margin, y, pageW - margin, y + 20f, bgNavy)
            val ty = y + 13f
            canvas.drawText("CODE", margin + 6f, ty, thPaint)
            canvas.drawText("ITEM NAME", margin + 58f, ty, thPaint)
            canvas.drawText("CATEGORY", margin + 225f, ty, thPaint)
            canvas.drawText("QTY", margin + 336f, ty, thRight)
            canvas.drawText("GROSS", margin + 392f, ty, thRight)
            canvas.drawText("DISC", margin + 438f, ty, thRight)
            canvas.drawText("TAX", margin + 480f, ty, thRight)
            canvas.drawText("NET SALES", pageW - margin - 6f, ty, thRight)
            y += 20f
        }

        // Start Page 1
        startNewPage(true)

        // 2x3 Executive KPI Cards
        drawSectionTitle("EXECUTIVE SUMMARY")
        val kpis = listOf(
            Triple("GROSS REVENUE", BusinessRules.formatCurrency(report.grossRevenuePaise, curr), false),
            Triple("TOTAL ORDERS", report.totalOrders.toString(), false),
            Triple("AVG TICKET VALUE", BusinessRules.formatCurrency(report.avgTicketPaise, curr), false),
            Triple("TAX (${config.taxLabel})", BusinessRules.formatCurrency(report.totalTaxPaise, curr), false),
            Triple("DISCOUNTS GIVEN", BusinessRules.formatCurrency(report.totalDiscountPaise, curr), false),
            Triple("NET SALES", BusinessRules.formatCurrency(report.netSalesPaise, curr), true)
        )
        val gap = 10f
        val cardW = (contentW - gap * 2f) / 3f
        val cardH = 48f
        kpis.chunked(3).forEach { row ->
            row.forEachIndexed { idx, (label, value, highlight) ->
                val x = margin + idx * (cardW + gap)
                val rect = RectF(x, y, x + cardW, y + cardH)
                canvas.drawRoundRect(rect, 8f, 8f, if (highlight) bgEmeraldSoft else bgCard)
                canvas.drawRoundRect(rect, 8f, 8f, if (highlight) emeraldBorder else borderPaint)
                canvas.drawText(label, x + 10f, y + 17f, kpiLabel)
                canvas.drawText(value, x + 10f, y + 36f, if (highlight) kpiValEmerald else kpiVal)
            }
            y += cardH + 8f
        }
        y += 8f

        // Payment Method Breakdown + Tax Summary side by side
        ensureSpace(95f)
        val halfGap = 12f
        val halfW = (contentW - halfGap) / 2f
        val boxStartY = y
        // Left: Payment breakdown
        canvas.drawText("PAYMENT BREAKDOWN", margin, y + 2f, secPaint)
        var py = y + 14f
        canvas.drawRect(margin, py, margin + halfW, py + 17f, bgNavy)
        canvas.drawText("METHOD", margin + 6f, py + 11.5f, thPaint)
        canvas.drawText("TXNS", margin + 108f, py + 11.5f, thRight)
        canvas.drawText("AMOUNT", margin + halfW - 6f, py + 11.5f, thRight)
        py += 17f
        report.paymentWise.forEachIndexed { i, p ->
            if (i % 2 == 1) canvas.drawRect(margin, py, margin + halfW, py + 20f, bgZebra)
            canvas.drawText(p.method, margin + 6f, py + 11f, bodyBold)
            canvas.drawText(p.txnCount.toString(), margin + 108f, py + 11f, bodyRight)
            canvas.drawText("${BusinessRules.formatCurrency(p.amountPaise, curr)} (${fmt1(p.sharePercent)}%)", margin + halfW - 6f, py + 11f, bodyRight)
            canvas.drawRect(margin + 6f, py + 15f, margin + halfW - 6f, py + 17.5f, barTrack)
            val fillW = ((halfW - 12f) * (p.sharePercent / 100.0).toFloat()).coerceIn(2f, halfW - 12f)
            canvas.drawRect(margin + 6f, py + 15f, margin + 6f + fillW, py + 17.5f, barEmerald)
            py += 20f
        }

        // Right: Tax Summary
        val rx = margin + halfW + halfGap
        canvas.drawText("TAX SUMMARY (${config.taxLabel})", rx, boxStartY + 2f, secPaint)
        val taxBox = RectF(rx, boxStartY + 14f, rx + halfW, boxStartY + 96f)
        canvas.drawRoundRect(taxBox, 8f, 8f, bgCard)
        canvas.drawRoundRect(taxBox, 8f, 8f, borderPaint)
        var ty = boxStartY + 32f
        fun drawTaxRow(lbl: String, amt: Long, bold: Boolean = false) {
            canvas.drawText(lbl, rx + 10f, ty, if (bold) bodyBold else bodyPaint)
            canvas.drawText(BusinessRules.formatCurrency(amt, curr), rx + halfW - 10f, ty, if (bold) bodyRightBold else bodyRight)
            ty += 16f
        }
        drawTaxRow("Taxable Value", report.taxSummary.taxablePaise)
        drawTaxRow("CGST (50%)", report.taxSummary.cgstPaise)
        drawTaxRow("SGST (50%)", report.taxSummary.sgstPaise)
        drawTaxRow("Total Tax Collected", report.taxSummary.taxPaise, bold = true)

        y = maxOf(py, taxBox.bottom) + 18f

        // Category-wise sales
        if (report.categoryWise.isNotEmpty()) {
            drawSectionTitle("CATEGORY-WISE SALES")
            canvas.drawRect(margin, y, pageW - margin, y + 18f, bgNavy)
            canvas.drawText("CATEGORY", margin + 6f, y + 12f, thPaint)
            canvas.drawText("QTY", margin + 250f, y + 12f, thRight)
            canvas.drawText("SHARE", margin + 390f, y + 12f, thRight)
            canvas.drawText("NET SALES", pageW - margin - 6f, y + 12f, thRight)
            y += 18f
            report.categoryWise.forEachIndexed { i, c ->
                ensureSpace(19f)
                if (i % 2 == 1) canvas.drawRect(margin, y, pageW - margin, y + 18f, bgZebra)
                canvas.drawText(c.category.take(30), margin + 6f, y + 12f, bodyBold)
                canvas.drawText(c.qty.toString(), margin + 250f, y + 12f, bodyRight)
                val barX = margin + 270f
                val maxBar = 82f
                canvas.drawRect(barX, y + 7f, barX + maxBar, y + 11f, barTrack)
                canvas.drawRect(barX, y + 7f, barX + (maxBar * (c.sharePercent / 100.0).toFloat()).coerceIn(2f, maxBar), y + 11f, barBlue)
                canvas.drawText("${fmt1(c.sharePercent)}%", margin + 390f, y + 12f, bodyRight)
                canvas.drawText(BusinessRules.formatCurrency(c.netPaise, curr), pageW - margin - 6f, y + 12f, bodyRightBold)
                y += 18f
            }
            y += 16f
        }

        // Full Item-Wise SKU Table (automatic multi-page pagination!)
        if (report.itemWise.isNotEmpty()) {
            drawSectionTitle("ITEM-WISE SALES (${report.itemWise.size} ITEMS)")
            drawItemHeader()
            report.itemWise.forEachIndexed { i, r ->
                ensureSpace(17f) { drawItemHeader() }
                if (i % 2 == 1) canvas.drawRect(margin, y, pageW - margin, y + 16f, bgZebra)
                val rowY = y + 11.5f
                canvas.drawText(r.itemCode.take(8), margin + 6f, rowY, mutedPaint)
                canvas.drawText(r.name.take(28), margin + 58f, rowY, bodyBold)
                canvas.drawText(r.category.take(16), margin + 225f, rowY, mutedPaint)
                canvas.drawText(r.qty.toString(), margin + 336f, rowY, bodyRight)
                canvas.drawText(BusinessRules.toRupeesString(r.grossPaise), margin + 392f, rowY, bodyRight)
                canvas.drawText(BusinessRules.toRupeesString(r.discountPaise), margin + 438f, rowY, bodyRight)
                canvas.drawText(BusinessRules.toRupeesString(r.taxPaise), margin + 480f, rowY, bodyRight)
                canvas.drawText(BusinessRules.formatCurrency(r.netPaise, curr), pageW - margin - 6f, rowY, bodyRightBold)
                y += 16f
            }
            // Subtotal row
            ensureSpace(24f)
            canvas.drawRect(margin, y, pageW - margin, y + 20f, bgEmeraldSoft)
            canvas.drawLine(margin, y, pageW - margin, y, emeraldBorder)
            canvas.drawText("TOTAL NET SALES", margin + 6f, y + 13f, bodyBold)
            canvas.drawText(report.itemWise.sumOf { it.qty }.toString(), margin + 336f, y + 13f, bodyRightBold)
            canvas.drawText(BusinessRules.formatCurrency(report.netSalesPaise, curr), pageW - margin - 6f, y + 13f, bodyRightBold)
            y += 28f
        }

        // Staff Performance
        if (report.staffWise.isNotEmpty()) {
            ensureSpace(60f)
            drawSectionTitle("STAFF PERFORMANCE")
            canvas.drawRect(margin, y, pageW - margin, y + 18f, bgNavy)
            canvas.drawText("STAFF MEMBER", margin + 6f, y + 12f, thPaint)
            canvas.drawText("ORDERS", margin + 340f, y + 12f, thRight)
            canvas.drawText("REVENUE", pageW - margin - 6f, y + 12f, thRight)
            y += 18f
            report.staffWise.forEachIndexed { i, s ->
                ensureSpace(17f)
                if (i % 2 == 1) canvas.drawRect(margin, y, pageW - margin, y + 16f, bgZebra)
                canvas.drawText(s.staffName.take(36), margin + 6f, y + 11.5f, bodyBold)
                canvas.drawText(s.orderCount.toString(), margin + 340f, y + 11.5f, bodyRight)
                canvas.drawText(BusinessRules.formatCurrency(s.revenuePaise, curr), pageW - margin - 6f, y + 11.5f, bodyRightBold)
                y += 16f
            }
        }

        drawFooter()
        doc.finishPage(page)
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        logoBmp?.recycle()
        outFile
    }

    suspend fun downloadPdfReport(
        context: Context,
        config: OutletConfig,
        rangeLabel: String,
        report: AggregatedReport
    ): Result<ExportResult> = runCatching {
        val file = buildPdfCacheFile(context, config, rangeLabel, report)
        withContext(Dispatchers.IO) { saveToDownloads(context, file.name, PDF_MIME, file) }
    }

    suspend fun sharePdfReport(
        context: Context,
        config: OutletConfig,
        rangeLabel: String,
        report: AggregatedReport
    ) {
        runCatching {
            val file = buildPdfCacheFile(context, config, rangeLabel, report)
            withContext(Dispatchers.Main) {
                shareFile(context, file, PDF_MIME, "Share Sales Report PDF", "${config.resName} Sales Report ($rangeLabel)")
            }
        }.onFailure {
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "PDF share failed: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    suspend fun printPdfReport(
        context: Context,
        config: OutletConfig,
        rangeLabel: String,
        report: AggregatedReport
    ) {
        val pdfFile = buildPdfCacheFile(context, config, rangeLabel, report)
        val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?, newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) { callback.onLayoutCancelled(); return }
                callback.onLayoutFinished(
                    PrintDocumentInfo.Builder(pdfFile.name)
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN).build(), true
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
        pm.print(pdfFile.nameWithoutExtension, adapter, null)
    }

    private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)

    private fun escapeCsv(s: String): String =
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) "\"${s.replace("\"", "\"\"")}\"" else s

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
