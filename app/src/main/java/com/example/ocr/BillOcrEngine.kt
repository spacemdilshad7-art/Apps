package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToLong

enum class OcrConfidence {
    HIGH, MEDIUM, LOW, NONE
}

data class BillOcrResult(
    val rawText: String = "",
    val merchantName: String = "",
    val merchantConfidence: OcrConfidence = OcrConfidence.NONE,
    val billNumber: String = "",
    val billNumberConfidence: OcrConfidence = OcrConfidence.NONE,
    val dateMillis: Long? = null,
    val dateConfidence: OcrConfidence = OcrConfidence.NONE,
    val timeDetected: Boolean = false,
    val totalAmountPaise: Long? = null,
    val amountConfidence: OcrConfidence = OcrConfidence.NONE,
    val taxAmountPaise: Long = 0L,
    val paymentMethodCode: String? = null,
    val suggestedCategoryId: String? = null,
    val itemDetails: String = "",
    val description: String = "",
    val overallConfidence: OcrConfidence = OcrConfidence.NONE
)

/**
 * Pure, deterministic parser extracting structured financial fields from OCR text
 * (supports English and Hindi keywords, UPI screenshots, and status bar noise filtering).
 */
object BillTextParser {

    private val amountRegex = Regex("""(?:₹|rs\.?|inr|\$)?\s*(\d{1,3}(?:,\d{2,3})+(?:\.\d{1,3})?|\d+(?:\.\d{1,3})?)""", RegexOption.IGNORE_CASE)
    private val billNoRegex = Regex("""(?:bill|invoice|inv|receipt|rcpt|upi\s*ref|ref|utr|txn|slip|बिल|रसीद)\s*(?:no\.?|number|#|:|नं\.?|संख्या)?\s*[:\-]?\s*([A-Za-z0-9\-/]{3,24})""", RegexOption.IGNORE_CASE)
    private val dateNumericRegex = Regex("""\b(\d{1,2})[\-/.\s](\d{1,2})[\-/.\s](\d{2,4})\b""")
    private val dateIsoRegex = Regex("""\b(\d{4})[\-/](\d{1,2})[\-/](\d{1,2})\b""")
    private val dateWordRegex = Regex("""\b(\d{1,2})[\-\s]+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[\-,\s]+(\d{2,4})\b""", RegexOption.IGNORE_CASE)
    private val timeAmPmRegex = Regex("""\b(\d{1,2}):(\d{2})(?::\d{2})?\s*(am|pm)\b""", RegexOption.IGNORE_CASE)
    private val time24Regex = Regex("""\b(\d{1,2}):(\d{2})(?::\d{2})?\b""")
    private val statusNetRegex = Regex("""\b(volte|vo5g|5g\+|5g|4g|lte)\b""", RegexOption.IGNORE_CASE)

    private fun isStatusBarNoise(line: String): Boolean {
        val lower = line.lowercase(Locale.ENGLISH)
        if (listOf("kb/s", "mb/s", "vo!", "unselect all").any { lower.contains(it) }) return true
        if (statusNetRegex.containsMatchIn(lower)) return true
        if (lower.matches(Regex("""^\d{1,2}:\d{2}\s*[0-9oq©®@•|!,.\-_\s]*$"""))) return true
        if (lower.matches(Regex(""".*\b\d{1,3}%\s*$""")) && line.length < 30 &&
            listOf("gst", "tax", "vat", "disc", "off", "cashback", "fee", "interest").none { lower.contains(it) }) return true
        return false
    }

    fun parse(rawText: String, transactionType: String = "EXPENSE"): BillOcrResult {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() && !isStatusBarNoise(it) }
        if (lines.isEmpty()) return BillOcrResult()
        val cleanText = lines.joinToString("\n")

        val (merchant, merchantConf) = extractMerchant(lines, transactionType)
        val (billNo, billConf) = extractBillNumber(cleanText)
        val (dateMillis, dateConf, hasTime) = extractDateAndTime(cleanText)
        val wordsPaise = parseAmountInWords(cleanText)
        val (parsedPaise, parsedConf) = extractTotalAmount(lines, transactionType)
        val (totalPaise, totalConf) = if (wordsPaise != null) {
            wordsPaise to OcrConfidence.HIGH
        } else {
            parsedPaise to parsedConf
        }
        val taxPaise = extractTaxAmount(lines)
        val paymentMethod = extractPaymentMethod(cleanText)
        val categoryId = suggestCategory(cleanText, merchant, transactionType)
        val itemDetails = extractItemSummary(lines)

        val description = buildString {
            if (merchant.isNotBlank()) append(merchant)
            if (billNo.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append("Bill #$billNo")
            }
        }

        val score = listOf(merchantConf, dateConf, totalConf).count { it == OcrConfidence.HIGH }
        val overall = when {
            totalConf == OcrConfidence.HIGH && score >= 2 -> OcrConfidence.HIGH
            totalPaise != null -> OcrConfidence.MEDIUM
            lines.isNotEmpty() -> OcrConfidence.LOW
            else -> OcrConfidence.NONE
        }

        return BillOcrResult(
            rawText = rawText,
            merchantName = merchant,
            merchantConfidence = merchantConf,
            billNumber = billNo,
            billNumberConfidence = billConf,
            dateMillis = dateMillis,
            dateConfidence = dateConf,
            timeDetected = hasTime,
            totalAmountPaise = totalPaise,
            amountConfidence = totalConf,
            taxAmountPaise = taxPaise,
            paymentMethodCode = paymentMethod,
            suggestedCategoryId = categoryId,
            itemDetails = itemDetails,
            description = description,
            overallConfidence = overall
        )
    }

    private fun wordsToNumber(words: List<String>): Long? {
        val units = mapOf(
            "zero" to 0L, "one" to 1L, "two" to 2L, "three" to 3L, "four" to 4L,
            "five" to 5L, "six" to 6L, "seven" to 7L, "eight" to 8L, "nine" to 9L,
            "ten" to 10L, "eleven" to 11L, "twelve" to 12L, "thirteen" to 13L,
            "fourteen" to 14L, "fifteen" to 15L, "sixteen" to 16L, "seventeen" to 17L,
            "eighteen" to 18L, "nineteen" to 19L, "twenty" to 20L, "thirty" to 30L,
            "forty" to 40L, "fourty" to 40L, "fifty" to 50L, "sixty" to 60L,
            "seventy" to 70L, "eighty" to 80L, "ninety" to 90L
        )
        var total = 0L
        var current = 0L
        var matchedAny = false
        for (w in words) {
            when {
                w == "and" || w.isBlank() -> continue
                units.containsKey(w) -> { current += units[w]!!; matchedAny = true }
                w == "hundred" -> { current = (if (current == 0L) 1L else current) * 100L; matchedAny = true }
                w == "thousand" -> { total += (if (current == 0L) 1L else current) * 1_000L; current = 0L; matchedAny = true }
                w == "lakh" || w == "lac" || w == "lakhs" -> { total += (if (current == 0L) 1L else current) * 100_000L; current = 0L; matchedAny = true }
                w == "crore" || w == "crores" -> { total += (if (current == 0L) 1L else current) * 10_000_000L; current = 0L; matchedAny = true }
                else -> return null
            }
        }
        return if (matchedAny) total + current else null
    }

    private fun parseAmountInWords(text: String): Long? {
        val flat = text.replace('\n', ' ').replace(Regex("""\s+"""), " ")
        val match = Regex("""(?:rupees|rs\.?|inr)\s+([a-z\s\-]+?)\s+only\b""", RegexOption.IGNORE_CASE).find(flat)
            ?: return null
        val phrase = match.groupValues[1].lowercase(Locale.ENGLISH).replace('-', ' ').trim()
        val tokens = phrase.split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return null
        val paiseIdx = tokens.indexOfFirst { it == "paise" || it == "paisa" }
        return if (paiseIdx >= 0) {
            val beforePaise = tokens.subList(0, paiseIdx)
            val lastAnd = beforePaise.lastIndexOf("and")
            val rupees = if (lastAnd > 0) wordsToNumber(beforePaise.subList(0, lastAnd)) ?: return null else 0L
            val paiseTokens = if (lastAnd >= 0) beforePaise.subList(lastAnd + 1, beforePaise.size) else beforePaise
            val paise = wordsToNumber(paiseTokens) ?: return null
            if (paise !in 0L..99L) null else (rupees * 100L + paise).takeIf { it > 0L }
        } else {
            val rupees = wordsToNumber(tokens) ?: return null
            if (rupees > 0L) rupees * 100L else null
        }
    }

    private fun extractMerchant(lines: List<String>, transactionType: String): Pair<String, OcrConfidence> {
        val targetLabels = if (transactionType == "INCOME") {
            listOf("from", "received from", "paid by", "sender")
        } else {
            listOf("to", "paid to", "sent to", "merchant")
        }
        for (i in lines.indices) {
            val lower = lines[i].lowercase(Locale.ENGLISH).trimEnd(':', ' ')
            if (targetLabels.any { lower == it } && i + 1 < lines.size) {
                val next = lines[i + 1].trim(' ', ':', '•', '✓', '✔', '|')
                if (next.length in 2..48 && next.any { it.isLetter() }) {
                    return next to OcrConfidence.HIGH
                }
            }
        }

        val skipWords = listOf(
            "tax invoice", "cash memo", "receipt", "welcome", "gstin", "duplicate",
            "original", "phone", "tel:", "mob:", "date", "bill no", "invoice no", "page ",
            "money received", "payment successful", "transaction successful", "share", "help",
            "amount", "rupees", "remarks", "edit", "view history", "upi id", "done",
            "सत्यमेव", "रसीद", "बिल"
        )
        val candidate = lines.take(10).firstOrNull { line ->
            val lower = line.lowercase(Locale.ENGLISH)
            line.length in 3..48 &&
                lower != "pay" &&
                skipWords.none { lower.contains(it) } &&
                line.any { it.isLetter() } &&
                !lower.matches(Regex("""^[\d\s/\-:.,₹]+$"""))
        }
        return if (candidate != null) {
            candidate to if (candidate.length >= 5) OcrConfidence.HIGH else OcrConfidence.MEDIUM
        } else {
            "" to OcrConfidence.LOW
        }
    }

    private fun extractBillNumber(text: String): Pair<String, OcrConfidence> {
        val matches = billNoRegex.findAll(text).toList()
        for (match in matches) {
            val raw = match.groupValues.getOrNull(1)?.trim() ?: continue
            if (raw.count { it.isDigit() } >= 3) {
                return raw to OcrConfidence.HIGH
            }
        }
        return "" to OcrConfidence.NONE
    }

    private fun extractDateAndTime(text: String): Triple<Long?, OcrConfidence, Boolean> {
        var parsedCal: Calendar? = null
        var conf = OcrConfidence.NONE

        dateIsoRegex.find(text)?.let { m ->
            val y = m.groupValues[1].toIntOrNull()
            val mo = m.groupValues[2].toIntOrNull()
            val d = m.groupValues[3].toIntOrNull()
            if (isValidDate(y, mo, d)) {
                parsedCal = Calendar.getInstance().apply {
                    set(Calendar.YEAR, y!!)
                    set(Calendar.MONTH, mo!! - 1)
                    set(Calendar.DAY_OF_MONTH, d!!)
                }
                conf = OcrConfidence.HIGH
            }
        }

        if (parsedCal == null) {
            dateWordRegex.find(text)?.let { m ->
                val raw = "${m.groupValues[1]} ${m.groupValues[2]} ${normalizeYear(m.groupValues[3])}"
                try {
                    val fmt = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
                    val dt = fmt.parse(raw)
                    if (dt != null) {
                        parsedCal = Calendar.getInstance().apply { time = dt }
                        conf = OcrConfidence.HIGH
                    }
                } catch (_: Exception) { }
            }
        }

        if (parsedCal == null) {
            dateNumericRegex.find(text)?.let { m ->
                val d = m.groupValues[1].toIntOrNull()
                val mo = m.groupValues[2].toIntOrNull()
                val y = normalizeYear(m.groupValues[3]).toIntOrNull()
                if (isValidDate(y, mo, d)) {
                    parsedCal = Calendar.getInstance().apply {
                        set(Calendar.YEAR, y!!)
                        set(Calendar.MONTH, mo!! - 1)
                        set(Calendar.DAY_OF_MONTH, d!!)
                    }
                    conf = OcrConfidence.HIGH
                }
            }
        }

        var hasTime = false
        val timeMatch = timeAmPmRegex.find(text) ?: time24Regex.find(text)
        if (timeMatch != null && parsedCal != null) {
            var hour = timeMatch.groupValues[1].toIntOrNull() ?: 0
            val minute = timeMatch.groupValues[2].toIntOrNull() ?: 0
            val amPm = timeMatch.groupValues.getOrNull(3)?.lowercase(Locale.ENGLISH) ?: ""
            if (hour in 0..23 && minute in 0..59) {
                if (amPm == "pm" && hour < 12) hour += 12
                if (amPm == "am" && hour == 12) hour = 0
                parsedCal?.set(Calendar.HOUR_OF_DAY, hour)
                parsedCal?.set(Calendar.MINUTE, minute)
                hasTime = true
            }
        }

        return Triple(parsedCal?.timeInMillis, if (parsedCal != null) conf else OcrConfidence.LOW, hasTime)
    }

    private fun normalizeYear(y: String): String =
        if (y.length == 2) "20$y" else y

    private fun isValidDate(y: Int?, m: Int?, d: Int?): Boolean =
        y != null && m != null && d != null && y in 2000..2100 && m in 1..12 && d in 1..31

    private fun extractTotalAmount(lines: List<String>, transactionType: String): Pair<Long?, OcrConfidence> {
        data class ScoredAmount(val paise: Long, val score: Int, val lineIdx: Int)

        val candidates = mutableListOf<ScoredAmount>()
        val highPositive = listOf(
            "grand total", "net payable", "total payable", "amount payable", "net amount",
            "total amount", "amount paid", "final amount", "amount received", "net pay",
            "take home", "net salary", "total rs", "कुल राशि", "कुल देय", "देय राशि", "कुल योग", "प्राप्त राशि"
        )
        val mediumPositive = listOf("total", "amount", "paid", "payable", "कुल", "राशि", "salary")
        val negativeWords = listOf(
            "subtotal", "sub total", "sub-total", "cgst", "sgst", "igst", "gst", "vat",
            "tax", "discount", "round off", "rounding", "qty", "rate", "mrp", "change",
            "phone", "mobile", "pin", "gstin", "invoice", "bill no", "deduction", "pf ", "tds",
            "upi id", "ref no", "utr", "bank -", "a/c"
        )

        lines.forEachIndexed { idx, line ->
            val lower = line.lowercase(Locale.ENGLISH)
            if (lower.contains("gstin") || lower.contains("phone") || lower.contains("mob:") || lower.contains("upi id") || lower.contains("ref no")) return@forEachIndexed

            val prevLower = if (idx > 0) lines[idx - 1].lowercase(Locale.ENGLISH).trimEnd(':', ' ') else ""
            var baseScore = 0
            if (highPositive.any { lower.contains(it) }) baseScore += 14
            else if (mediumPositive.any { lower.contains(it) }) baseScore += 6

            if (prevLower in listOf("amount", "total", "total amount", "amount paid", "amount received", "paid", "money received")) {
                baseScore += 16
            }

            if (negativeWords.any { lower.contains(it) } && !highPositive.any { lower.contains(it) }) {
                baseScore -= 10
            }
            if (line.contains("₹") || lower.contains("rs.") || lower.contains("inr")) {
                baseScore += 6
            }
            if (transactionType == "INCOME" && (lower.contains("net pay") || lower.contains("credited") || lower.contains("received"))) {
                baseScore += 6
            }

            val matches = amountRegex.findAll(line).toList()
            val match = matches.firstOrNull { it.value.contains("₹") }
                ?: matches.lastOrNull { it.value.contains(".") }
                ?: matches.lastOrNull()
                ?: return@forEachIndexed
            val cleaned = match.groupValues[1].replace(",", "")
            val value = cleaned.toDoubleOrNull() ?: return@forEachIndexed
            if (value <= 0.0 || value > 100_000_000.0) return@forEachIndexed
            if (value > 100_000 && !line.contains("₹") && baseScore < 6) return@forEachIndexed
            if (cleaned.length >= 10 && !cleaned.contains(".")) return@forEachIndexed

            val paise = (value * 100.0).roundToLong()
            candidates.add(ScoredAmount(paise, baseScore, idx))
        }

        val best = candidates.sortedWith(
            compareByDescending<ScoredAmount> { it.score }
                .thenByDescending { it.paise }
        ).firstOrNull() ?: return null to OcrConfidence.LOW

        val conf = when {
            best.score >= 12 -> OcrConfidence.HIGH
            best.score >= 5 -> OcrConfidence.MEDIUM
            else -> OcrConfidence.LOW
        }
        return best.paise to conf
    }

    private fun extractTaxAmount(lines: List<String>): Long {
        var totalTaxPaise = 0L
        var combinedGst = 0L
        var splitTax = 0L

        for (line in lines) {
            val lower = line.lowercase(Locale.ENGLISH)
            val value = amountRegex.findAll(line).lastOrNull()?.groupValues?.get(1)
                ?.replace(",", "")?.toDoubleOrNull() ?: continue
            if (value <= 0.0 || value > 10_000_000.0) continue
            val paise = (value * 100.0).roundToLong()

            when {
                lower.contains("total tax") || lower.contains("total gst") -> combinedGst = maxOf(combinedGst, paise)
                lower.contains("cgst") || lower.contains("sgst") || lower.contains("igst") -> splitTax += paise
                lower.contains("gst") || lower.contains("vat") -> if (paise < 1_000_000_00L) totalTaxPaise = maxOf(totalTaxPaise, paise)
            }
        }
        return when {
            combinedGst > 0L -> combinedGst
            splitTax > 0L -> splitTax
            else -> totalTaxPaise
        }
    }

    private fun extractPaymentMethod(text: String): String? {
        val lower = text.lowercase(Locale.ENGLISH)
        return when {
            listOf("upi", "gpay", "phonepe", "paytm", "bhim", "qr").any { lower.contains(it) } -> "UPI"
            listOf("credit card", "visa", "mastercard", "amex").any { lower.contains(it) } -> "CREDIT_CARD"
            listOf("debit card", "pos ", "card swipe").any { lower.contains(it) } -> "DEBIT_CARD"
            listOf("neft", "rtgs", "imps", "bank transfer", "netbanking", "credited to a/c").any { lower.contains(it) } -> "BANK_TRANSFER"
            listOf("cash", "नकद").any { lower.contains(it) } -> "CASH"
            else -> null
        }
    }

    private fun suggestCategory(text: String, merchant: String, transactionType: String): String? {
        val blob = "$merchant $text".lowercase(Locale.ENGLISH)
        if (transactionType == "INCOME") {
            return when {
                listOf("salary", "payroll", "payslip", "वेतन", "सैलरी").any { blob.contains(it) } -> "inc_salary"
                listOf("incentive", "bonus", "commission", "प्रोत्साहन").any { blob.contains(it) } -> "inc_incentive"
                listOf("freelance", "consulting", "project fee", "फ्रीलांस").any { blob.contains(it) } -> "inc_freelance"
                listOf("invoice", "client", "business", "sales", "व्यापार").any { blob.contains(it) } -> "inc_business"
                else -> "inc_other"
            }
        }
        return when {
            listOf("petrol", "diesel", "fuel", "hpcl", "bpcl", "iocl", "indian oil", "bharat petroleum", "cng", "पेट्रोल", "डीजल").any { blob.contains(it) } -> "cat_fue
