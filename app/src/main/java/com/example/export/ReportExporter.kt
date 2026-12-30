package com.example.export

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.data.db.CategoryEntity
import com.example.data.db.UdhaarEntryEntity
import com.example.data.model.CombinedTransaction
import com.example.data.model.PaymentMethod
import com.example.data.model.PersonLedger
import com.example.data.model.PersonalSummary
import com.example.data.model.TransactionKind
import com.example.data.model.UdhaarSummary
import com.example.util.Formatters
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ReportExporter {

    private fun exportDir(context: Context): File =
        File(context.cacheDir, "exports").apply { mkdirs() }

    private fun safeFileName(prefix: String, ext: String): String {
        val cleaned = prefix.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(36)
        return "${cleaned}_${System.currentTimeMillis()}.$ext"
    }

    fun shareFile(context: Context, file: File, mimeType: String, title: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun printPdfFile(context: Context, file: File, jobName: String) {
        val printManager = context.getSystemService(PrintManager::class.java) ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(file.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (destination == null) {
                    callback?.onWriteFailed("No destination")
                    return
                }
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, null)
    }

    // 1. Complete Financial Report PDF
    fun generateCompleteReportPdf(
        context: Context,
        title: String,
        periodLabel: String,
        personalSummary: PersonalSummary,
        udhaarSummary: UdhaarSummary,
        transactions: List<CombinedTransaction>,
        isHindi: Boolean
    ): File {
        val doc = PdfDocument()
        val pageWidth = 595 // A4 points
        val pageHeight = 842
        val margin = 36f

        val headerBg = Paint().apply { color = Color.parseColor("#0F5C4D") }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            isFakeBoldText = true
        }
        val subTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D8F3EC")
            textSize = 10f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F5C4D")
            textSize = 12f
            isFakeBoldText = true
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E2926")
            textSize = 9.5f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5C6B67")
            textSize = 8.5f
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#DCE4E1")
            strokeWidth = 0.8f
        }
        val greenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0D7A52")
            textSize = 9.5f
            isFakeBoldText = true
        }
        val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C53030")
            textSize = 9.5f
            isFakeBoldText = true
        }

        var pageNumber = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas = page.canvas
        var y = 0f

        fun drawHeader() {
            canvas.drawRect(0f, 0f, pageWidth.toFloat(), 68f, headerBg)
            canvas.drawText(title, margin, 32f, titlePaint)
            canvas.drawText(
                "$periodLabel  |  ${Formatters.formatDateTime(System.currentTimeMillis())}",
                margin,
                52f,
                subTitlePaint
            )
            y = 92f
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > pageHeight - 40f) {
                canvas.drawText("Expense Manager • Page $pageNumber", margin, pageHeight - 18f, mutedPaint)
                doc.finishPage(page)
                pageNumber++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas
                y = 40f
            }
        }

        drawHeader()

        // Personal Finance Summary
        canvas.drawText(if (isHindi) "व्यक्तिगत आय और खर्च सारांश" else "Personal Income & Expense Summary", margin, y, sectionPaint)
        y += 18f
        val personalRows = listOf(
            (if (isHindi) "कुल व्यक्तिगत आय" else "Total Personal Income") to (Formatters.formatInr(personalSummary.totalIncomePaise) to greenPaint),
            (if (isHindi) "कुल व्यक्तिगत खर्च" else "Total Personal Expenses") to (Formatters.formatInr(personalSummary.totalExpensePaise) to redPaint),
            (if (isHindi) "उपलब्ध व्यक्तिगत शेष" else "Available Personal Balance") to (Formatters.formatInr(personalSummary.availableBalancePaise) to labelPaint),
            (if (isHindi) "इस महीने की बचत" else "Monthly Savings") to (Formatters.formatInr(personalSummary.monthlySavingsPaise) to labelPaint)
        )
        for ((k, vPair) in personalRows) {
            canvas.drawText(k, margin, y, labelPaint)
            canvas.drawText(vPair.first, pageWidth - margin - vPair.second.measureText(vPair.first), y, vPair.second)
            y += 15f
        }
        y += 6f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 18f

        // Udhaar Summary (Strictly separate)
        canvas.drawText(if (isHindi) "उधार खाता सारांश (व्यक्तिगत से अलग)" else "Udhaar Khata Summary (Separate Ledger)", margin, y, sectionPaint)
        y += 18f
        val udhaarRows = listOf(
            (if (isHindi) "कुल पैसे दिए" else "Total Money Given") to Formatters.formatInr(udhaarSummary.totalGivenPaise),
            (if (isHindi) "कुल पैसे लिए" else "Total Money Borrowed") to Formatters.formatInr(udhaarSummary.totalBorrowedPaise),
            (if (isHindi) "वापस मिले" else "Total Received Back") to Formatters.formatInr(udhaarSummary.totalReceivedBackPaise),
            (if (isHindi) "वापस किए" else "Total Repaid") to Formatters.formatInr(udhaarSummary.totalRepaidPaise),
            (if (isHindi) "लेना बाकी" else "Outstanding Receivables") to Formatters.formatInr(udhaarSummary.outstandingReceivablesPaise),
            (if (isHindi) "देना बाकी" else "Outstanding Payables") to Formatters.formatInr(udhaarSummary.outstandingPayablesPaise)
        )
        for ((k, v) in udhaarRows) {
            canvas.drawText(k, margin, y, labelPaint)
            canvas.drawText(v, pageWidth - margin - labelPaint.measureText(v), y, labelPaint)
            y += 15f
        }
        y += 6f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 18f

        // Category breakdown
        if (personalSummary.categoryBreakdown.isNotEmpty()) {
            ensureSpace(40f)
            canvas.drawText(if (isHindi) "श्रेणी अनुसार मासिक खर्च" else "Category-wise Monthly Expenses", margin, y, sectionPaint)
            y += 18f
            for (item in personalSummary.categoryBreakdown) {
                ensureSpace(18f)
                val catName = if (isHindi) item.category.nameHi else item.category.nameEn
                val valStr = "${Formatters.formatInr(item.totalPaise)} (${String.format("%.1f%%", item.percentage)})"
                canvas.drawText(catName, margin, y, labelPaint)
                canvas.drawText(valStr, pageWidth - margin - labelPaint.measureText(valStr), y, labelPaint)
                y += 14f
            }
            y += 6f
            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            y += 18f
        }

        // Combined Transactions Table
        ensureSpace(40f)
        canvas.drawText(
            (if (isHindi) "लेन-देन इतिहास" else "Transaction History") + " (${transactions.size})",
            margin,
            y,
            sectionPaint
        )
        y += 18f
        for (tx in transactions.take(250)) {
            ensureSpace(24f)
            val dateStr = Formatters.formatShortDate(tx.timestampMillis)
            val lineTitle = tx.title.take(32)
            val typeStr = tx.kind.label(isHindi)
            val amtPaint = if (tx.kind.isInflow) greenPaint else if (tx.kind == TransactionKind.EXPENSE || tx.kind == TransactionKind.REPAID) redPaint else labelPaint
            val amtStr = Formatters.formatInr(tx.amountPaise)
            canvas.drawText(dateStr, margin, y, mutedPaint)
            canvas.drawText(lineTitle, margin + 52f, y, labelPaint)
            canvas.drawText("$typeStr • ${tx.paymentMethod.label(isHindi)}", margin + 52f, y + 10f, mutedPaint)
            canvas.drawText(amtStr, pageWidth - margin - amtPaint.measureText(amtStr), y + 4f, amtPaint)
            y += 22f
            canvas.drawLine(margin, y - 4f, pageWidth - margin, y - 4f, linePaint)
        }

        canvas.drawText("Expense Manager • Page $pageNumber", margin, pageHeight - 18f, mutedPaint)
        doc.finishPage(page)

        val outFile = File(exportDir(context), safeFileName("expense_report", "pdf"))
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    // 2. Person-wise Udhaar Statement PDF
    fun generatePersonStatementPdf(
        context: Context,
        ledger: PersonLedger,
        isHindi: Boolean
    ): File {
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f

        val headerBg = Paint().apply { color = Color.parseColor("#0F5C4D") }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 18f; isFakeBoldText = true }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D8F3EC"); textSize = 10f }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F5C4D"); textSize = 12f; isFakeBoldText = true }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E2926"); textSize = 10f }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#5C6B67"); textSize = 8.5f }
        val linePaint = Paint().apply { color = Color.parseColor("#DCE4E1"); strokeWidth = 0.8f }
        val greenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0D7A52"); textSize = 10f; isFakeBoldText = true }
        val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C53030"); textSize = 10f; isFakeBoldText = true }

        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas = page.canvas
        canvas.drawRect(0f, 0f, pageWidth.toFloat(), 72f, headerBg)
        canvas.drawText(if (isHindi) "उधार खाता विवरण" else "Udhaar Account Statement", margin, 32f, titlePaint)
        canvas.drawText(
            "${ledger.person.fullName}" + if (ledger.person.mobileNumber.isNotBlank()) "  •  ${ledger.person.mobileNumber}" else "",
            margin,
            54f,
            subPaint
        )

        var y = 96f
        val rows = listOf(
            (if (isHindi) "कुल पैसे दिए" else "Total Money Given") to Formatters.formatInr(ledger.totalGivenPaise),
            (if (isHindi) "कुल वापस मिले" else "Total Received Back") to Formatters.formatInr(ledger.totalReceivedBackPaise),
            (if (isHindi) "लेना बाकी" else "Remaining Receivable") to Formatters.formatInr(ledger.receivableRemainingPaise),
            (if (isHindi) "कुल पैसे लिए" else "Total Money Borrowed") to Formatters.formatInr(ledger.totalBorrowedPaise),
            (if (isHindi) "कुल वापस किए" else "Total Repaid") to Formatters.formatInr(ledger.totalRepaidPaise),
            (if (isHindi) "देना बाकी" else "Remaining Payable") to Formatters.formatInr(ledger.payableRemainingPaise)
        )
        for ((label, value) in rows) {
            canvas.drawText(label, margin, y, bodyPaint)
            canvas.drawText(value, pageWidth - margin - bodyPaint.measureText(value), y, bodyPaint)
            y += 16f
        }
        y += 8f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 20f
        canvas.drawText(if (isHindi) "लेन-देन विवरण" else "Account History", margin, y, sectionPaint)
        y += 18f

        for (e in ledger.entries) {
            if (y > pageHeight - 50f) {
                canvas.drawText("Expense Manager • Page $pageNum", margin, pageHeight - 18f, mutedPaint)
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = 40f
            }
            val kind = TransactionKind.fromCode(e.entryType)
            val amtPaint = if (kind == TransactionKind.RECEIVED_BACK || kind == TransactionKind.GIVEN) greenPaint else redPaint
            val amtText = Formatters.formatInr(e.amountPaise)
            canvas.drawText(Formatters.formatDate(e.timestampMillis), margin, y, mutedPaint)
            canvas.drawText(kind.label(isHindi), margin + 78f, y, bodyPaint)
            canvas.drawText(PaymentMethod.fromCode(e.paymentMethod).label(isHindi), margin + 200f, y, mutedPaint)
            canvas.drawText(amtText, pageWidth - margin - amtPaint.measureText(amtText), y, amtPaint)
            if (e.description.isNotBlank() || e.referenceNumber.isNotBlank()) {
                y += 12f
                val meta = listOfNotNull(
                    e.description.takeIf { it.isNotBlank() },
                    e.referenceNumber.takeIf { it.isNotBlank() }?.let { "Ref: $it" }
                ).joinToString(" • ")
                canvas.drawText(meta.take(70), margin + 78f, y, mutedPaint)
            }
            y += 14f
            canvas.drawLine(margin, y - 4f, pageWidth - margin, y - 4f, linePaint)
            y += 6f
        }

        canvas.drawText("Generated on ${Formatters.formatDateTime(System.currentTimeMillis())} • Page $pageNum", margin, pageHeight - 18f, mutedPaint)
        doc.finishPage(page)

        val outFile = File(exportDir(context), safeFileName("statement_${ledger.person.fullName}", "pdf"))
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    // 3. Single Payment Receipt PDF (printable & shareable)
    fun generateReceiptPdf(
        context: Context,
        personName: String,
        mobile: String,
        entry: UdhaarEntryEntity,
        remainingBalancePaise: Long,
        isHindi: Boolean
    ): File {
        val doc = PdfDocument()
        val pageWidth = 420
        val pageHeight = 560
        val margin = 28f
        val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
        val canvas: Canvas = page.canvas

        val headerBg = Paint().apply { color = Color.parseColor("#0F5C4D") }
        val whiteBold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 18f; isFakeBoldText = true }
        val whiteSub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D8F3EC"); textSize = 10f }
        val bigAmt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F5C4D"); textSize = 26f; isFakeBoldText = true }
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#5C6B67"); textSize = 10f }
        val value = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E2926"); textSize = 11f; isFakeBoldText = true }
        val line = Paint().apply { color = Color.parseColor("#DCE4E1"); strokeWidth = 1f }

        canvas.drawRect(0f, 0f, pageWidth.toFloat(), 84f, headerBg)
        canvas.drawText(if (isHindi) "भुगतान रसीद" else "PAYMENT RECEIPT", margin, 38f, whiteBold)
        canvas.drawText("Expense Manager • ID: ${entry.id.take(8).uppercase()}", margin, 60f, whiteSub)

        val kind = TransactionKind.fromCode(entry.entryType)
        var y = 128f
        canvas.drawText(kind.label(isHindi), margin, y, label)
        y += 32f
        canvas.drawText(Formatters.formatInr(entry.amountPaise), margin, y, bigAmt)
        y += 22f
        canvas.drawLine(margin, y, pageWidth - margin, y, line)
        y += 24f

        val details = buildList {
            add((if (isHindi) "नाम" else "Person") to personName)
            if (mobile.isNotBlank()) add((if (isHindi) "मोबाइल" else "Mobile") to mobile)
            add((if (isHindi) "दिनांक और समय" else "Date & Time") to Formatters.formatDateTime(entry.timestampMillis))
            add((if (isHindi) "भुगतान माध्यम" else "Payment Method") to PaymentMethod.fromCode(entry.paymentMethod).label(isHindi))
            if (entry.referenceNumber.isNotBlank()) add((if (isHindi) "संदर्भ संख्या" else "Reference No.") to entry.referenceNumber)
            if (entry.interestRatePercent != null && entry.interestRatePercent > 0) {
                add((if (isHindi) "ब्याज दर" else "Interest Rate") to Formatters.formatInterest(entry.interestRatePercent))
            }
            if (entry.expectedDueDateMillis != null) {
                add((if (isHindi) "अपेक्षित तिथि" else "Expected Due") to Formatters.formatDate(entry.expectedDueDateMillis))
            }
            if (entry.description.isNotBlank()) add((if (isHindi) "विवरण" else "Description") to entry.description)
            if (entry.notes.isNotBlank()) add((if (isHindi) "नोट्स" else "Notes") to entry.notes)
            add((if (isHindi) "बकाया शेष" else "Current Balance") to Formatters.formatInr(remainingBalancePaise))
        }

        for ((k, v) in details) {
            canvas.drawText(k, margin, y, label)
            canvas.drawText(v.take(30), pageWidth - margin - value.measureText(v.take(30)), y, value)
            y += 24f
        }

        canvas.drawLine(margin, pageHeight - 54f, pageWidth - margin, pageHeight - 54f, line)
        canvas.drawText("Expense Manager Digital Ledger", margin, pageHeight - 32f, label)

        doc.finishPage(page)
        val outFile = File(exportDir(context), safeFileName("receipt_$personName", "pdf"))
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    // 4. Real Multi-sheet Excel (.xlsx) Export via pure Kotlin OOXML ZIP
    fun generateExcelWorkbook(
        context: Context,
        personalSummary: PersonalSummary,
        udhaarSummary: UdhaarSummary,
        transactions: List<CombinedTransaction>,
        categories: List<CategoryEntity>,
        isHindi: Boolean
    ): File {
        val outFile = File(exportDir(context), safeFileName("expense_manager_report", "xlsx"))
        val catMap = categories.associateBy { it.id }

        val summaryRows = listOf(
            listOf("Section", "Metric", "Amount (INR)"),
            listOf("Personal", "Total Personal Income", Formatters.formatPaiseForInput(personalSummary.totalIncomePaise)),
            listOf("Personal", "Total Personal Expenses", Formatters.formatPaiseForInput(personalSummary.totalExpensePaise)),
            listOf("Personal", "Available Personal Balance", Formatters.formatPaiseForInput(personalSummary.availableBalancePaise)),
            listOf("Personal", "Current Month Income", Formatters.formatPaiseForInput(personalSummary.monthIncomePaise)),
            listOf("Personal", "Current Month Expenses", Formatters.formatPaiseForInput(personalSummary.monthExpensePaise)),
            listOf("Personal", "Monthly Savings", Formatters.formatPaiseForInput(personalSummary.monthlySavingsPaise)),
            listOf("Udhaar Khata", "Total Money Given", Formatters.formatPaiseForInput(udhaarSummary.totalGivenPaise)),
            listOf("Udhaar Khata", "Total Money Borrowed", Formatters.formatPaiseForInput(udhaarSummary.totalBorrowedPaise)),
            listOf("Udhaar Khata", "Total Received Back", Formatters.formatPaiseForInput(udhaarSummary.totalReceivedBackPaise)),
            listOf("Udhaar Khata", "Total Repaid", Formatters.formatPaiseForInput(udhaarSummary.totalRepaidPaise)),
            listOf("Udhaar Khata", "Outstanding Receivables", Formatters.formatPaiseForInput(udhaarSummary.outstandingReceivablesPaise)),
            listOf("Udhaar Khata", "Outstanding Payables", Formatters.formatPaiseForInput(udhaarSummary.outstandingPayablesPaise))
        )

        val personalRows = buildList {
            add(listOf("Date", "Time", "Type", "Category", "Payment Method", "Amount (INR)", "Description", "Notes"))
            transactions.filter { it.kind.isPersonal }.forEach { tx ->
                val catName = tx.category?.let { if (isHindi) it.nameHi else it.nameEn }
                    ?: tx.sourcePersonal?.categoryId?.let { id -> catMap[id]?.let { if (isHindi) it.nameHi else it.nameEn } }
                    ?: ""
                add(
                    listOf(
                        Formatters.formatDate(tx.timestampMillis),
                        Formatters.formatTime(tx.timestampMillis),
                        tx.kind.labelEn,
                        catName,
                        tx.paymentMethod.labelEn,
                        Formatters.formatPaiseForInput(tx.amountPaise),
                        tx.description,
                        tx.notes
                    )
                )
            }
        }

        val udhaarRows = buildList {
            add(listOf("Date", "Time", "Type", "Person", "Payment Method", "Amount (INR)", "Description", "Notes"))
            transactions.filter { !it.kind.isPersonal }.forEach { tx ->
                add(
                    listOf(
                        Formatters.formatDate(tx.timestampMillis),
                        Formatters.formatTime(tx.timestampMillis),
                        tx.kind.labelEn,
                        tx.personName.orEmpty(),
                        tx.paymentMethod.labelEn,
                        Formatters.formatPaiseForInput(tx.amountPaise),
                        tx.description,
                        tx.notes
                    )
                )
            }
        }

        val personRows = buildList {
            add(listOf("Person", "Mobile", "Given", "Received Back", "Receivable Due", "Borrowed", "Repaid", "Payable Due"))
            udhaarSummary.personLedgers.forEach { l ->
                add(
                    listOf(
                        l.person.fullName,
                        l.person.mobileNumber,
                        Formatters.formatPaiseForInput(l.totalGivenPaise),
                        Formatters.formatPaiseForInput(l.totalReceivedBackPaise),
                        Formatters.formatPaiseForInput(l.receivableRemainingPaise),
                        Formatters.formatPaiseForInput(l.totalBorrowedPaise),
                        Formatters.formatPaiseForInput(l.totalRepaidPaise),
                        Formatters.formatPaiseForInput(l.payableRemainingPaise)
                    )
                )
            }
        }

        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", CONTENT_TYPES_XML)
            writeZipEntry(zip, "_rels/.rels", ROOT_RELS_XML)
            writeZipEntry(zip, "xl/workbook.xml", WORKBOOK_XML)
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels", WORKBOOK_RELS_XML)
            writeZipEntry(zip, "xl/styles.xml", STYLES_XML)
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", buildWorksheetXml(summaryRows))
            writeZipEntry(zip, "xl/worksheets/sheet2.xml", buildWorksheetXml(personalRows))
            writeZipEntry(zip, "xl/worksheets/sheet3.xml", buildWorksheetXml(udhaarRows))
            writeZipEntry(zip, "xl/worksheets/sheet4.xml", buildWorksheetXml(personRows))
        }
        return outFile
    }

    private fun writeZipEntry(zip: ZipOutputStream, path: String, content: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun escapeXml(s: String): String = buildString {
        for (c in s) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (c.code >= 32 || c == '\n' || c == '\t') append(c)
            }
        }
    }

    private fun columnRef(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A' + (n % 26)))
            n = n / 26 - 1
        }
        return sb.toString()
    }

    private fun buildWorksheetXml(rows: List<List<String>>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        rows.forEachIndexed { rIdx, row ->
            val rNum = rIdx + 1
            append("""<row r="$rNum">""")
            row.forEachIndexed { cIdx, cellVal ->
                val ref = "${columnRef(cIdx)}$rNum"
                val styleAttr = if (rIdx == 0) """ s="1"""" else ""
                val numVal = if (rIdx > 0 && cellVal.matches(Regex("""^-?\d+(\.\d+)?$"""))) cellVal else null
                if (numVal != null) {
                    append("""<c r="$ref"$styleAttr><v>$numVal</v></c>""")
                } else {
                    append("""<c r="$ref" t="inlineStr"$styleAttr><is><t>${escapeXml(cellVal)}</t></is></c>""")
                }
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }

    private const val CONTENT_TYPES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet3.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet4.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""

    private const val ROOT_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private const val WORKBOOK_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="Summary" sheetId="1" r:id="rId1"/>
    <sheet name="Personal Transactions" sheetId="2" r:id="rId2"/>
    <sheet name="Udhaar Khata" sheetId="3" r:id="rId3"/>
    <sheet name="Person Balances" sheetId="4" r:id="rId4"/>
  </sheets>
</workbook>"""

    private const val WORKBOOK_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet3.xml"/>
  <Relationship Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet4.xml"/>
  <Relationship Id="rId5" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

    private const val STYLES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
  </fonts>
  <fills count="3">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0F5C4D"/></patternFill></fill>
  </fills>
  <borders count="1"><border/></borders>
  <cellXfs count="2">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" applyFont="1" applyFill="1"/>
  </cellXfs>
</styleSheet>"""
}
