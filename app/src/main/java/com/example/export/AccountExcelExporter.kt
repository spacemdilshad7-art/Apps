package com.example.export

import android.content.Context
import android.net.Uri
import com.example.data.db.CategoryEntity
import com.example.data.db.PersonalTransactionEntity
import com.example.data.model.PaymentMethod
import com.example.data.model.PersonLedger
import com.example.data.model.TransactionKind
import com.example.util.Formatters
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class PersonalExcelMode(val labelEn: String, val labelHi: String) {
    COMPLETE("Complete Personal", "संपूर्ण व्यक्तिगत"),
    INCOME_ONLY("Income Only", "केवल आय"),
    EXPENSE_ONLY("Expenses Only", "केवल खर्च"),
    CATEGORY_WISE("Category-wise Expenses", "श्रेणी अनुसार खर्च"),
    PAYMENT_METHOD_WISE("Payment Method-wise", "भुगतान माध्यम अनुसार");

    fun label(isHindi: Boolean): String = if (isHindi) labelHi else labelEn
}

enum class UdhaarExcelMode(val labelEn: String, val labelHi: String) {
    SINGLE_PERSON("Selected Person", "चुने हुए व्यक्ति"),
    ALL_SEPARATE("All People (Separate Sheets)", "सभी व्यक्ति (अलग शीट)"),
    ALL_COMBINED("All Udhaar Records", "सभी उधार रिकॉर्ड");

    fun label(isHindi: Boolean): String = if (isHindi) labelHi else labelEn
}

data class ExcelSheetSpec(
    val name: String,
    val rows: List<List<String>>,
    val totalRowIndex: Int? = null
)

object AccountExcelExporter {

    private fun exportDir(context: Context): File =
        File(context.cacheDir, "exports").apply { mkdirs() }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(38).ifBlank { "export" }

    private fun sanitizeSheetName(raw: String, used: MutableSet<String>): String {
        val cleaned = raw.replace(Regex("[\\\\/?*\\[\\]:]"), "_").trim().take(28).ifBlank { "Sheet" }
        var candidate = cleaned
        var i = 2
        while (!used.add(candidate.lowercase())) {
            candidate = "${cleaned.take(24)}_$i"
            i++
        }
        return candidate
    }

    fun copyFileToUri(context: Context, source: File, destUri: Uri): Boolean {
        return try {
            context.contentResolver.openOutputStream(destUri)?.use { out ->
                source.inputStream().use { inp -> inp.copyTo(out) }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Generates a pure-Kotlin OOXML .xlsx file for Self Expenses with exact requested columns:
     * Date | Time | Transaction ID | Transaction Type | Category | Description | Payment Method | Income Amount | Expense Amount | Notes
     */
    fun exportPersonalExcel(
        context: Context,
        mode: PersonalExcelMode,
        periodLabel: String,
        transactions: List<PersonalTransactionEntity>,
        categories: List<CategoryEntity>,
        isHindi: Boolean
    ): File {
        val sheets = buildPersonalSheets(mode, periodLabel, transactions, categories, isHindi)
        val file = File(
            exportDir(context),
            "${sanitizeFileName("Personal_${mode.name}_${periodLabel}")}_${System.currentTimeMillis()}.xlsx"
        )
        writeWorkbook(file, sheets)
        return file
    }

    fun buildPersonalSheets(
        mode: PersonalExcelMode,
        periodLabel: String,
        transactions: List<PersonalTransactionEntity>,
        categories: List<CategoryEntity>,
        isHindi: Boolean
    ): List<ExcelSheetSpec> {
        val catMap = categories.associateBy { it.id }
        val filtered = when (mode) {
            PersonalExcelMode.INCOME_ONLY -> transactions.filter { it.type == "INCOME" }
            PersonalExcelMode.EXPENSE_ONLY, PersonalExcelMode.CATEGORY_WISE -> transactions.filter { it.type == "EXPENSE" }
            else -> transactions
        }.sortedByDescending { it.timestampMillis }

        val mainHeader = listOf(
            "Date", "Time", "Transaction ID", "Transaction Type", "Category",
            "Description", "Payment Method", "Income Amount", "Expense Amount", "Notes"
        )

        var totalInc = 0L
        var totalExp = 0L
        val detailRows = mutableListOf<List<String>>()
        detailRows.add(listOf("Expense Manager - ${mode.label(isHindi)}", "Period: $periodLabel"))
        detailRows.add(mainHeader)

        for (tx in filtered) {
            val cat = catMap[tx.categoryId]
            val catName = cat?.let { if (isHindi) it.nameHi else it.nameEn } ?: tx.categoryId
            val method = PaymentMethod.fromCode(tx.paymentMethod).label(isHindi)
            val incStr = if (tx.type == "INCOME") {
                totalInc += tx.amountPaise
                Formatters.formatPaiseForInput(tx.amountPaise)
            } else "0"
            val expStr = if (tx.type == "EXPENSE") {
                totalExp += tx.amountPaise
                Formatters.formatPaiseForInput(tx.amountPaise)
            } else "0"

            detailRows.add(
                listOf(
                    Formatters.formatDate(tx.timestampMillis),
                    Formatters.formatTime(tx.timestampMillis),
                    tx.id.take(12),
                    if (tx.type == "INCOME") "Income" else "Expense",
                    catName,
                    tx.description,
                    method,
                    incStr,
                    expStr,
                    tx.notes
                )
            )
        }
        val totalIdx = detailRows.size
        detailRows.add(
            listOf(
                "TOTAL", "", "", "", "", "Net Balance: ${Formatters.formatPaiseForInput(totalInc - totalExp)}", "",
                Formatters.formatPaiseForInput(totalInc),
                Formatters.formatPaiseForInput(totalExp),
                ""
            )
        )

        val usedNames = mutableSetOf<String>()
        val sheets = mutableListOf<ExcelSheetSpec>()

        if (mode == PersonalExcelMode.CATEGORY_WISE) {
            val catRows = mutableListOf(listOf("Category", "Transaction Count", "Total Expense (INR)"))
            val grouped = filtered.groupBy { it.categoryId }
            var sum = 0L
            grouped.entries
                .sortedByDescending { (_, list) -> list.sumOf { it.amountPaise } }
                .forEach { (catId, list) ->
                    val s = list.sumOf { it.amountPaise }
                    sum += s
                    val cName = catMap[catId]?.let { if (isHindi) it.nameHi else it.nameEn } ?: catId
                    catRows.add(listOf(cName, list.size.toString(), Formatters.formatPaiseForInput(s)))
                }
            val catTotalIdx = catRows.size
            catRows.add(listOf("TOTAL", filtered.size.toString(), Formatters.formatPaiseForInput(sum)))
            sheets.add(ExcelSheetSpec(sanitizeSheetName("Category Summary", usedNames), catRows, catTotalIdx))
        }

        if (mode == PersonalExcelMode.PAYMENT_METHOD_WISE) {
            val methodRows = mutableListOf(listOf("Payment Method", "Count", "Income (INR)", "Expense (INR)"))
            PaymentMethod.entries.forEach { m ->
                val subset = filtered.filter { it.paymentMethod == m.code }
                if (subset.isNotEmpty()) {
                    val inc = subset.filter { it.type == "INCOME" }.sumOf { it.amountPaise }
                    val exp = subset.filter { it.type == "EXPENSE" }.sumOf { it.amountPaise }
                    methodRows.add(listOf(m.label(isHindi), subset.size.toString(), Formatters.formatPaiseForInput(inc), Formatters.formatPaiseForInput(exp)))
                }
            }
            val mTotalIdx = methodRows.size
            methodRows.add(listOf("TOTAL", filtered.size.toString(), Formatters.formatPaiseForInput(totalInc), Formatters.formatPaiseForInput(totalExp)))
            sheets.add(ExcelSheetSpec(sanitizeSheetName("Payment Methods", usedNames), methodRows, mTotalIdx))
        }

        sheets.add(ExcelSheetSpec(sanitizeSheetName("Transactions", usedNames), detailRows, totalIdx))
        return sheets
    }

    /**
     * Generates a pure-Kotlin OOXML .xlsx file for Udhaar Khata with exact requested columns:
     * Person Name | Mobile Number | Transaction Date | Transaction ID | Transaction Type |
     * Amount Given | Amount Borrowed | Amount Received Back | Amount Repaid | Outstanding Balance |
     * Payment Method | Description | Notes
     */
    fun exportUdhaarExcel(
        context: Context,
        mode: UdhaarExcelMode,
        periodLabel: String,
        ledgers: List<PersonLedger>,
        rangeStart: Long?,
        rangeEnd: Long?,
        isHindi: Boolean
    ): File {
        val sheets = buildUdhaarSheets(mode, periodLabel, ledgers, rangeStart, rangeEnd, isHindi)
        val label = when {
            mode == UdhaarExcelMode.SINGLE_PERSON && ledgers.size == 1 -> "Udhaar_${ledgers.first().person.fullName}"
            else -> "Udhaar_${mode.name}"
        }
        val file = File(
            exportDir(context),
            "${sanitizeFileName("${label}_$periodLabel")}_${System.currentTimeMillis()}.xlsx"
        )
        writeWorkbook(file, sheets)
        return file
    }

    fun buildUdhaarSheets(
        mode: UdhaarExcelMode,
        periodLabel: String,
        ledgers: List<PersonLedger>,
        rangeStart: Long?,
        rangeEnd: Long?,
        isHindi: Boolean
    ): List<ExcelSheetSpec> {
        val usedNames = mutableSetOf<String>()
        val sheets = mutableListOf<ExcelSheetSpec>()

        fun buildPersonSheet(ledger: PersonLedger): ExcelSheetSpec {
            val entries = ledger.entries
                .filter { e ->
                    (rangeStart == null || e.timestampMillis >= rangeStart) &&
                        (rangeEnd == null || e.timestampMillis <= rangeEnd)
                }
                .sortedBy { it.timestampMillis } // chronological for accurate running balance!

            val rows = mutableListOf<List<String>>()
            rows.add(listOf("Account: ${ledger.person.fullName}", "Mobile: ${ledger.person.mobileNumber}", "Period: $periodLabel"))
            rows.add(
                listOf(
                    "Person Name", "Mobile Number", "Transaction Date", "Transaction ID", "Transaction Type",
                    "Amount Given", "Amount Borrowed", "Amount Received Back", "Amount Repaid",
                    "Outstanding Balance", "Payment Method", "Description", "Notes"
                )
            )

            var runningNet = 0L // positive = receivable, negative = payable
            var givenSum = 0L
            var borrowedSum = 0L
            var recSum = 0L
            var repaidSum = 0L

            for (e in entries) {
                var g = 0L; var b = 0L; var r = 0L; var p = 0L
                when (e.entryType) {
                    "GIVEN" -> { g = e.amountPaise; givenSum += g; runningNet += g }
                    "BORROWED" -> { b = e.amountPaise; borrowedSum += b; runningNet -= b }
                    "RECEIVED_BACK" -> { r = e.amountPaise; recSum += r; runningNet -= r }
                    "REPAID" -> { p = e.amountPaise; repaidSum += p; runningNet += p }
                }
                rows.add(
                    listOf(
                        ledger.person.fullName,
                        ledger.person.mobileNumber,
                        Formatters.formatDate(e.timestampMillis),
                        e.id.take(12),
                        TransactionKind.fromCode(e.entryType).label(isHindi),
                        Formatters.formatPaiseForInput(g).ifBlank { "0" },
                        Formatters.formatPaiseForInput(b).ifBlank { "0" },
                        Formatters.formatPaiseForInput(r).ifBlank { "0" },
                        Formatters.formatPaiseForInput(p).ifBlank { "0" },
                        Formatters.formatPaiseForInput(runningNet).ifBlank { "0" },
                        PaymentMethod.fromCode(e.paymentMethod).label(isHindi),
                        e.description,
                        e.notes
                    )
                )
            }
            val totalIdx = rows.size
            rows.add(
                listOf(
                    "TOTAL", "", "", "", "",
                    Formatters.formatPaiseForInput(givenSum).ifBlank { "0" },
                    Formatters.formatPaiseForInput(borrowedSum).ifBlank { "0" },
                    Formatters.formatPaiseForInput(recSum).ifBlank { "0" },
                    Formatters.formatPaiseForInput(repaidSum).ifBlank { "0" },
                    Formatters.formatPaiseForInput(runningNet).ifBlank { "0" },
                    "",
                    "To Receive: ${Formatters.formatPaiseForInput(ledger.receivableRemainingPaise).ifBlank { "0" }}",
                    "To Pay: ${Formatters.formatPaiseForInput(ledger.payableRemainingPaise).ifBlank { "0" }}"
                )
            )
            return ExcelSheetSpec(sanitizeSheetName(ledger.person.fullName, usedNames), rows, totalIdx)
        }

        // Always include a Summary sheet when exporting multiple accounts
        if (mode != UdhaarExcelMode.SINGLE_PERSON) {
            val sumRows = mutableListOf(
                listOf("Person Name", "Mobile Number", "Total Given", "Received Back", "Remaining Receivable", "Total Borrowed", "Total Repaid", "Remaining Payable")
            )
            var tG = 0L; var tR = 0L; var tRecRem = 0L; var tB = 0L; var tP = 0L; var tPayRem = 0L
            for (l in ledgers) {
                tG += l.totalGivenPaise; tR += l.totalReceivedBackPaise; tRecRem += l.receivableRemainingPaise
                tB += l.totalBorrowedPaise; tP += l.totalRepaidPaise; tPayRem += l.payableRemainingPaise
                sumRows.add(
                    listOf(
                        l.person.fullName,
                        l.person.mobileNumber,
                        Formatters.formatPaiseForInput(l.totalGivenPaise).ifBlank { "0" },
                        Formatters.formatPaiseForInput(l.totalReceivedBackPaise).ifBlank { "0" },
                        Formatters.formatPaiseForInput(l.receivableRemainingPaise).ifBlank { "0" },
                        Formatters.formatPaiseForInput(l.totalBorrowedPaise).ifBlank { "0" },
                        Formatters.formatPaiseForInput(l.totalRepaidPaise).ifBlank { "0" },
                        Formatters.formatPaiseForInput(l.payableRemainingPaise).ifBlank { "0" }
                    )
                )
            }
            val sumTotalIdx = sumRows.size
            sumRows.add(
                listOf(
                    "TOTAL", "",
                    Formatters.formatPaiseForInput(tG).ifBlank { "0" },
                    Formatters.formatPaiseForInput(tR).ifBlank { "0" },
                    Formatters.formatPaiseForInput(tRecRem).ifBlank { "0" },
                    Formatters.formatPaiseForInput(tB).ifBlank { "0" },
                    Formatters.formatPaiseForInput(tP).ifBlank { "0" },
                    Formatters.formatPaiseForInput(tPayRem).ifBlank { "0" }
                )
            )
            sheets.add(ExcelSheetSpec(sanitizeSheetName("Summary", usedNames), sumRows, sumTotalIdx))
        }

        when (mode) {
            UdhaarExcelMode.SINGLE_PERSON -> {
                ledgers.firstOrNull()?.let { sheets.add(buildPersonSheet(it)) }
            }
            UdhaarExcelMode.ALL_SEPARATE -> {
                ledgers.forEach { sheets.add(buildPersonSheet(it)) }
            }
            UdhaarExcelMode.ALL_COMBINED -> {
                val allRows = mutableListOf(
                    listOf(
                        "Person Name", "Mobile Number", "Transaction Date", "Transaction ID", "Transaction Type",
                        "Amount Given", "Amount Borrowed", "Amount Received Back", "Amount Repaid",
                        "Outstanding Balance", "Payment Method", "Description", "Notes"
                    )
                )
                var gSum = 0L; var bSum = 0L; var rSum = 0L; var pSum = 0L
                val flat = ledgers.flatMap { l -> l.entries.map { l to it } }
                    .filter { (_, e) ->
                        (rangeStart == null || e.timestampMillis >= rangeStart) &&
                            (rangeEnd == null || e.timestampMillis <= rangeEnd)
                    }
                    .sortedByDescending { it.second.timestampMillis }
                for ((l, e) in flat) {
                    val g = if (e.entryType == "GIVEN") e.amountPaise else 0L
                    val b = if (e.entryType == "BORROWED") e.amountPaise else 0L
                    val r = if (e.entryType == "RECEIVED_BACK") e.amountPaise else 0L
                    val p = if (e.entryType == "REPAID") e.amountPaise else 0L
                    gSum += g; bSum += b; rSum += r; pSum += p
                    allRows.add(
                        listOf(
                            l.person.fullName,
                            l.person.mobileNumber,
                            Formatters.formatDate(e.timestampMillis),
                            e.id.take(12),
                            TransactionKind.fromCode(e.entryType).label(isHindi),
                            Formatters.formatPaiseForInput(g).ifBlank { "0" },
                            Formatters.formatPaiseForInput(b).ifBlank { "0" },
                            Formatters.formatPaiseForInput(r).ifBlank { "0" },
                            Formatters.formatPaiseForInput(p).ifBlank { "0" },
                            Formatters.formatPaiseForInput(l.netBalancePaise).ifBlank { "0" },
                            PaymentMethod.fromCode(e.paymentMethod).label(isHindi),
                            e.description,
                            e.notes
                        )
                    )
                }
                val totalIdx = allRows.size
                allRows.add(
                    listOf(
                        "TOTAL", "", "", "", "",
                        Formatters.formatPaiseForInput(gSum).ifBlank { "0" },
                        Formatters.formatPaiseForInput(bSum).ifBlank { "0" },
                        Formatters.formatPaiseForInput(rSum).ifBlank { "0" },
                        Formatters.formatPaiseForInput(pSum).ifBlank { "0" },
                        "", "", "", ""
                    )
                )
                sheets.add(ExcelSheetSpec(sanitizeSheetName("All Udhaar", usedNames), allRows, totalIdx))
            }
        }
        return sheets
    }

    private fun writeWorkbook(outFile: File, sheets: List<ExcelSheetSpec>) {
        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            writeZip(zip, "[Content_Types].xml", buildContentTypes(sheets.size))
            writeZip(zip, "_rels/.rels", ROOT_RELS_XML)
            writeZip(zip, "xl/workbook.xml", buildWorkbookXml(sheets))
            writeZip(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRels(sheets.size))
            writeZip(zip, "xl/styles.xml", STYLES_XML)
            sheets.forEachIndexed { idx, spec ->
                writeZip(zip, "xl/worksheets/sheet${idx + 1}.xml", buildSheetXml(spec))
            }
        }
    }

    private fun writeZip(zip: ZipOutputStream, entryName: String, content: String) {
        zip.putNextEntry(ZipEntry(entryName))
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

    private fun colRef(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A' + (n % 26)))
            n = n / 26 - 1
        }
        return sb.toString()
    }

    private fun buildSheetXml(spec: ExcelSheetSpec): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        spec.rows.forEachIndexed { rIdx, row ->
            val rNum = rIdx + 1
            val isHeader = rIdx == 0 || (spec.rows.size > 1 && rIdx == 1 && spec.rows[0].size <= 3)
            val isTotal = spec.totalRowIndex != null && rIdx == spec.totalRowIndex
            val styleAttr = when {
                isHeader -> """ s="1""""
                isTotal -> """ s="2""""
                else -> ""
            }
            append("""<row r="$rNum">""")
            row.forEachIndexed { cIdx, cellVal ->
                val ref = "${colRef(cIdx)}$rNum"
                val numVal = if (!isHeader && cellVal.matches(Regex("""^-?\d+(\.\d+)?$"""))) cellVal else null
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

    private fun buildContentTypes(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..sheetCount) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("</Types>")
    }

    private fun buildWorkbookXml(sheets: List<ExcelSheetSpec>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""")
        sheets.forEachIndexed { idx, spec ->
            append("""<sheet name="${escapeXml(spec.name)}" sheetId="${idx + 1}" r:id="rId${idx + 1}"/>""")
        }
        append("</sheets></workbook>")
    }

    private fun buildWorkbookRels(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    private const val ROOT_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private const val STYLES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="3">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FF0F5C4D"/><name val="Calibri"/></font>
  </fonts>
  <fills count="4">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0F5C4D"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE4F6EE"/></patternFill></fill>
  </fills>
  <borders count="1"><border/></borders>
  <cellXfs count="3">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" applyFont="1" applyFill="1"/>
    <xf numFmtId="0" fontId="2" fillId="3" borderId="0" applyFont="1" applyFill="1"/>
  </cellXfs>
</styleSheet>"""
}
