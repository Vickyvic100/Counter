package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.Batch
import com.example.data.Scan
import com.example.data.ScanAggregation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReportExporter {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 36f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN * 2)

    private fun safeFileName(name: String): String =
        name.trim().replace(Regex("[^a-zA-Z0-9_-]+"), "_").trim('_').ifEmpty { "Batch" }

    private fun escapeCsv(value: String): String {
        val trimmed = value.replace("\r\n", " ").replace("\n", " ").replace("\r", " ")
        val neutralized = if (trimmed.isNotEmpty() && trimmed[0] in charArrayOf('=', '+', '-', '@')) {
            "'$trimmed"
        } else {
            trimmed
        }
        return if (neutralized.contains(",") || neutralized.contains("\"")) {
            "\"${neutralized.replace("\"", "\"\"")}\""
        } else {
            neutralized
        }
    }

    suspend fun exportFullAuditCsv(
        context: Context,
        batch: Batch,
        aggregation: List<ScanAggregation>,
        scans: List<Scan>
    ): File = withContext(Dispatchers.IO) {
        val fileTimestamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.getDefault()).format(Date())
        val dateTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val dateOnlyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val timeOnlyFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

        val fileName = "HYSAM_Full_Audit_${safeFileName(batch.name)}_$fileTimestamp.csv"
        val file = File(context.cacheDir, fileName)

        val totalFoams = scans.size
        val orderedScans = scans.sortedWith(compareBy<Scan> { it.scannedAt }.thenBy { it.id })

        file.bufferedWriter().use { writer ->
            writer.write("Report,HYSAM FOAM COUNTER - FULL AUDIT REPORT\n")
            writer.write("Batch Name,${escapeCsv(batch.name)}\n")
            writer.write("Status,${escapeCsv(batch.status)}\n")
            writer.write("Started,${escapeCsv(dateTimeFormat.format(Date(batch.date)))}\n")
            writer.write(
                "Completed,${
                    escapeCsv(
                        batch.completedAt?.let { dateTimeFormat.format(Date(it)) } ?: "In Progress"
                    )
                }\n"
            )
            writer.write("Notes,${escapeCsv(batch.notes)}\n")
            writer.write("Total Unique Foams,$totalFoams\n")
            writer.write("Unique Product Codes,${aggregation.size}\n")
            writer.write("\n")

            writer.write("SUMMARY BY PRODUCT CODE\n")
            writer.write("Code,Quantity,Percentage\n")
            aggregation.forEach { item ->
                val pct = if (totalFoams > 0) {
                    String.format(Locale.US, "%.1f%%", (item.quantity * 100.0) / totalFoams)
                } else {
                    "0.0%"
                }
                writer.write("${escapeCsv(item.code)},${item.quantity},$pct\n")
            }
            writer.write("TOTAL,$totalFoams,100.0%\n")
            writer.write("\n")

            writer.write("DETAILED UNIQUE SKU LOG\n")
            writer.write("#,SKU,Code,Scanned Date,Scanned Time\n")
            orderedScans.forEachIndexed { index, scan ->
                val d = Date(scan.scannedAt)
                writer.write(
                    "${index + 1},${escapeCsv(scan.sku)},${escapeCsv(scan.code)},${dateOnlyFormat.format(d)},${timeOnlyFormat.format(d)}\n"
                )
            }
        }
        file
    }

    suspend fun exportAuditPdf(
        context: Context,
        batch: Batch,
        aggregation: List<ScanAggregation>,
        scans: List<Scan>
    ): File = withContext(Dispatchers.IO) {
        val fileTimestamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.getDefault()).format(Date())
        val dateTimeFormat = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
        val scanTimeFormat = SimpleDateFormat("dd MMM HH:mm:ss", Locale.getDefault())

        val fileName = "HYSAM_Audit_Report_${safeFileName(batch.name)}_$fileTimestamp.pdf"
        val file = File(context.cacheDir, fileName)

        val document = PdfDocument()
        val orderedScans = scans.sortedWith(compareBy<Scan> { it.scannedAt }.thenBy { it.id })
        val totalFoams = scans.size

        val purpleColor = Color.rgb(74, 20, 140)
        val lightPurpleBg = Color.rgb(243, 229, 245)
        val goldColor = Color.rgb(255, 215, 0)
        val darkText = Color.rgb(33, 33, 33)
        val mutedText = Color.rgb(100, 100, 100)
        val dividerColor = Color.rgb(215, 215, 215)
        val rowAltBg = Color.rgb(250, 248, 252)

        val headerBgPaint = Paint().apply { color = purpleColor }
        val goldLinePaint = Paint().apply {
            color = goldColor
            strokeWidth = 3f
        }
        val cardBgPaint = Paint().apply { color = lightPurpleBg }
        val rowAltPaint = Paint().apply { color = rowAltBg }
        val dividerPaint = Paint().apply {
            color = dividerColor
            strokeWidth = 1f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(230, 215, 250)
            textSize = 10f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = purpleColor
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText
            textSize = 10f
        }
        val smallMutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedText
            textSize = 8.5f
        }
        val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = purpleColor
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        var pageNumber = 0
        var page: PdfDocument.Page? = null
        var canvas: android.graphics.Canvas? = null
        var y = 0f

        fun finishCurrentPage() {
            val currentCanvas = canvas
            val currentPage = page
            if (currentCanvas != null && currentPage != null) {
                currentCanvas.drawLine(MARGIN, PAGE_HEIGHT - 36f, PAGE_WIDTH - MARGIN, PAGE_HEIGHT - 36f, dividerPaint)
                currentCanvas.drawText(
                    "Offline Audit Report • Generated ${dateTimeFormat.format(Date())}",
                    MARGIN,
                    PAGE_HEIGHT - 20f,
                    smallMutedPaint
                )
                val pageLabel = "Page $pageNumber"
                val labelWidth = smallMutedPaint.measureText(pageLabel)
                currentCanvas.drawText(
                    pageLabel,
                    PAGE_WIDTH - MARGIN - labelWidth,
                    PAGE_HEIGHT - 20f,
                    smallMutedPaint
                )
                document.finishPage(currentPage)
            }
            page = null
            canvas = null
        }

        fun startNewPage(isFirstPage: Boolean) {
            finishCurrentPage()
            pageNumber += 1
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val newPage = document.startPage(pageInfo)
            val newCanvas = newPage.canvas
            page = newPage
            canvas = newCanvas

            if (isFirstPage) {
                newCanvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 74f, headerBgPaint)
                newCanvas.drawLine(0f, 74f, PAGE_WIDTH.toFloat(), 74f, goldLinePaint)
                newCanvas.drawText("HYSAM FOAM COUNTER", MARGIN, 34f, titlePaint)
                newCanvas.drawText("STOCK COUNT & UNIQUE SKU AUDIT REPORT", MARGIN, 54f, subtitlePaint)
                y = 96f
            } else {
                newCanvas.drawText("HYSAM FOAM COUNTER — ${batch.name}", MARGIN, 32f, smallMutedPaint)
                newCanvas.drawLine(MARGIN, 40f, PAGE_WIDTH - MARGIN, 40f, dividerPaint)
                y = 58f
            }
        }

        fun ensureSpace(neededHeight: Float, onNewPage: () -> Unit = {}) {
            if (y + neededHeight > PAGE_HEIGHT - 50f) {
                startNewPage(isFirstPage = false)
                onNewPage()
            }
        }

        fun drawSummaryHeader(c: android.graphics.Canvas) {
            c.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 22f, cardBgPaint)
            c.drawText("Product Code", MARGIN + 8f, y + 15f, boldBodyPaint)
            c.drawText("Quantity", MARGIN + 280f, y + 15f, boldBodyPaint)
            c.drawText("Share", MARGIN + 420f, y + 15f, boldBodyPaint)
            y += 24f
        }

        fun drawDetailHeader(c: android.graphics.Canvas) {
            c.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 22f, cardBgPaint)
            c.drawText("#", MARGIN + 8f, y + 15f, boldBodyPaint)
            c.drawText("Unique SKU", MARGIN + 44f, y + 15f, boldBodyPaint)
            c.drawText("Code", MARGIN + 260f, y + 15f, boldBodyPaint)
            c.drawText("Scanned Time", MARGIN + 390f, y + 15f, boldBodyPaint)
            y += 24f
        }

        try {
            startNewPage(isFirstPage = true)
            val c1 = canvas!!

            // Batch Metadata Card
            val infoBoxHeight = if (batch.notes.isNotBlank()) 86f else 68f
            c1.drawRoundRect(
                RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + infoBoxHeight),
                8f,
                8f,
                cardBgPaint
            )
            c1.drawText("Batch: ${batch.name}", MARGIN + 12f, y + 20f, boldBodyPaint)
            c1.drawText("Status: ${batch.status}", MARGIN + 330f, y + 20f, boldBodyPaint)
            c1.drawText("Started: ${dateTimeFormat.format(Date(batch.date))}", MARGIN + 12f, y + 38f, bodyPaint)
            val completedStr = batch.completedAt?.let { dateTimeFormat.format(Date(it)) } ?: "In Progress"
            c1.drawText("Completed: $completedStr", MARGIN + 330f, y + 38f, bodyPaint)
            c1.drawText("Duplicate Policy: Strict 1-per-SKU Enforcement", MARGIN + 12f, y + 56f, smallMutedPaint)
            if (batch.notes.isNotBlank()) {
                val truncatedNotes = if (batch.notes.length > 78) batch.notes.take(75) + "..." else batch.notes
                c1.drawText("Notes: $truncatedNotes", MARGIN + 12f, y + 74f, bodyPaint)
            }
            y += infoBoxHeight + 14f

            // KPI Boxes
            val kpiWidth = (CONTENT_WIDTH - 14f) / 2f
            c1.drawRoundRect(RectF(MARGIN, y, MARGIN + kpiWidth, y + 54f), 8f, 8f, rowAltPaint)
            c1.drawRoundRect(RectF(MARGIN + kpiWidth + 14f, y, PAGE_WIDTH - MARGIN, y + 54f), 8f, 8f, rowAltPaint)
            c1.drawText("TOTAL FOAMS COUNTED", MARGIN + 12f, y + 18f, smallMutedPaint)
            c1.drawText(totalFoams.toString(), MARGIN + 12f, y + 42f, kpiValuePaint)
            c1.drawText("UNIQUE PRODUCT CODES", MARGIN + kpiWidth + 26f, y + 18f, smallMutedPaint)
            c1.drawText(aggregation.size.toString(), MARGIN + kpiWidth + 26f, y + 42f, kpiValuePaint)
            y += 74f

            // Section 1: Summary by Product Code
            canvas!!.drawText("1. Summary by Product Code", MARGIN, y, sectionPaint)
            y += 10f
            drawSummaryHeader(canvas!!)

            aggregation.forEachIndexed { index, item ->
                ensureSpace(22f) { drawSummaryHeader(canvas!!) }
                val c = canvas!!
                if (index % 2 == 1) {
                    c.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 20f, rowAltPaint)
                }
                val pct = if (totalFoams > 0) {
                    String.format(Locale.US, "%.1f%%", (item.quantity * 100.0) / totalFoams)
                } else {
                    "0.0%"
                }
                c.drawText(item.code, MARGIN + 8f, y + 14f, bodyPaint)
                c.drawText(item.quantity.toString(), MARGIN + 280f, y + 14f, boldBodyPaint)
                c.drawText(pct, MARGIN + 420f, y + 14f, bodyPaint)
                y += 20f
            }

            ensureSpace(28f)
            canvas!!.drawLine(MARGIN, y + 2f, PAGE_WIDTH - MARGIN, y + 2f, dividerPaint)
            canvas!!.drawText("TOTAL", MARGIN + 8f, y + 17f, boldBodyPaint)
            canvas!!.drawText(totalFoams.toString(), MARGIN + 280f, y + 17f, boldBodyPaint)
            canvas!!.drawText("100.0%", MARGIN + 420f, y + 17f, boldBodyPaint)
            y += 36f

            // Section 2: Detailed Unique SKU Log
            ensureSpace(64f)
            canvas!!.drawText("2. Detailed Unique SKU Audit Log (${orderedScans.size} items)", MARGIN, y, sectionPaint)
            y += 10f
            drawDetailHeader(canvas!!)

            orderedScans.forEachIndexed { index, scan ->
                ensureSpace(20f) { drawDetailHeader(canvas!!) }
                val c = canvas!!
                if (index % 2 == 1) {
                    c.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 18f, rowAltPaint)
                }
                c.drawText("${index + 1}", MARGIN + 8f, y + 13f, smallMutedPaint)
                c.drawText(scan.sku, MARGIN + 44f, y + 13f, bodyPaint)
                c.drawText(scan.code, MARGIN + 260f, y + 13f, bodyPaint)
                c.drawText(scanTimeFormat.format(Date(scan.scannedAt)), MARGIN + 390f, y + 13f, smallMutedPaint)
                y += 18f
            }

            // Verification Signature Line
            ensureSpace(48f)
            y += 22f
            canvas!!.drawLine(MARGIN, y + 18f, MARGIN + 220f, y + 18f, dividerPaint)
            canvas!!.drawText("Auditor Name / Signature", MARGIN, y + 30f, smallMutedPaint)
            canvas!!.drawLine(MARGIN + 280f, y + 18f, PAGE_WIDTH - MARGIN, y + 18f, dividerPaint)
            canvas!!.drawText("Verification Date", MARGIN + 280f, y + 30f, smallMutedPaint)

            finishCurrentPage()
            FileOutputStream(file).use { out ->
                document.writeTo(out)
            }
        } finally {
            document.close()
        }

        file
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }
}
