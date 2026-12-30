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
 * (supports English and Hindi keywords, disambiguates invoice totals vs subtotals/taxes).
 */
object BillTextParser {

    private val amountRegex = Regex("""(?:₹|rs\.?|inr|\$)?\s*(\d{1,3}(?:,\d{2,3})*(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
    private val billNoRegex = Regex("""(?:bill|invoice|inv|receipt|rcpt|ref|utr|txn|slip|बिल|रसीद)\s*(?:no\.?|number|#|:|नं\.?|संख्या)?\s*[:\-]?\s*([A-Za-z0-9\-/]{3,24})""", RegexOption.IGNORE_CASE)
    private val dateNumericRegex = Regex("""\b(\d{1,2})[\-/.\s](\d{1,2})[\-/.\s](\d{2,4})\b""")
    private val dateIsoRegex = Regex("""\b(\d{4})[\-/](\d{1,2})[\-/](\d{1,2})\b""")
    private val dateWordRegex = Regex("""\b(\d{1,2})[\-\s]+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[\-,\s]+(\d{2,4})\b""", RegexOption.IGNORE_CASE)
    private val timeRegex = Regex("""\b(\d{1,2}):(\d{2})(?::\d{2})?\s*(am|pm)?\b""", RegexOption.IGNORE_CASE)

    fun parse(rawText: String, transactionType: String = "EXPENSE"): BillOcrResult {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return BillOcrResult()

        val (merchant, merchantConf) = extractMerchant(lines)
        val (billNo, billConf) = extractBillNumber(rawText)
        val (dateMillis, dateConf, hasTime) = extractDateAndTime(rawText)
        val (totalPaise, totalConf) = extractTotalAmount(lines, transactionType)
        val taxPaise = extractTaxAmount(lines)
        val paymentMethod = extractPaymentMethod(rawText)
        val categoryId = suggestCategory(rawText, merchant, transactionType)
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

    private fun extractMerchant(lines: List<String>): Pair<String, OcrConfidence> {
        val skipWords = listOf(
            "tax invoice", "cash memo", "receipt", "welcome", "gstin", "duplicate",
            "original", "phone", "tel:", "mob:", "date", "bill no", "invoice no", "page ",
            "सत्यमेव", "रसीद", "बिल"
        )
        val candidate = lines.take(6).firstOrNull { line ->
            val lower = line.lowercase(Locale.ENGLISH)
            line.length in 3..48 &&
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
        val match = billNoRegex.find(text)
        val raw = match?.groupValues?.getOrNull(1)?.trim()
        return if (!raw.isNullOrBlank() && raw.any { it.isDigit() }) {
            raw to OcrConfidence.HIGH
        } else if (!raw.isNullOrBlank()) {
            raw to OcrConfidence.LOW
        } else {
            "" to OcrConfidence.NONE
        }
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
        val timeMatch = timeRegex.find(text)
        if (timeMatch != null && parsedCal != null) {
            var hour = timeMatch.groupValues[1].toIntOrNull() ?: 0
            val minute = timeMatch.groupValues[2].toIntOrNull() ?: 0
            val amPm = timeMatch.groupValues[3].lowercase(Locale.ENGLISH)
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
            "phone", "mobile", "pin", "gstin", "invoice", "bill no", "deduction", "pf ", "tds"
        )

        lines.forEachIndexed { idx, line ->
            val lower = line.lowercase(Locale.ENGLISH)
            // Skip lines that look like pure phone numbers / GSTIN / dates without money keyword
            if (lower.contains("gstin") || lower.contains("phone") || lower.contains("mob:")) return@forEachIndexed

            var baseScore = 0
            if (highPositive.any { lower.contains(it) }) baseScore += 14
            else if (mediumPositive.any { lower.contains(it) }) baseScore += 6

            if (negativeWords.any { lower.contains(it) } && !highPositive.any { lower.contains(it) }) {
                baseScore -= 10
            }
            if (line.contains("₹") || lower.contains("rs.") || lower.contains("inr")) {
                baseScore += 3
            }
            if (idx > lines.size / 2) {
                baseScore += 1 // Totals normally appear in lower half of receipt
            }
            if (transactionType == "INCOME" && (lower.contains("net pay") || lower.contains("credited") || lower.contains("received"))) {
                baseScore += 6
            }

            // Use the last numeric value on the line (amounts are usually right-aligned)
            val matches = amountRegex.findAll(line).toList()
            val lastMatch = matches.lastOrNull() ?: return@forEachIndexed
            val cleaned = lastMatch.groupValues[1].replace(",", "")
            val value = cleaned.toDoubleOrNull() ?: return@forEachIndexed
            // Reject implausible tiny integers without money label or huge IDs (> 10 crore)
            if (value <= 0.0 || value > 100_000_000.0) return@forEachIndexed
            if (value > 100_000 && !line.contains("₹") && baseScore < 6) return@forEachIndexed
            if (cleaned.length >= 10 && !cleaned.contains(".")) return@forEachIndexed // phone number guard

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
            listOf("petrol", "diesel", "fuel", "hpcl", "bpcl", "iocl", "indian oil", "bharat petroleum", "cng", "पेट्रोल", "डीजल").any { blob.contains(it) } -> "cat_fuel"
            listOf("restaurant", "cafe", "hotel", "swiggy", "zomato", "food", "bakery", "pizza", "biryani", "भोजन", "रेस्तरां").any { blob.contains(it) } -> "cat_food"
            listOf("pharmacy", "medical", "hospital", "clinic", "apollo", "medicine", "pathology", "दवा", "अस्पताल", "मेडिकल").any { blob.contains(it) } -> "cat_medical"
            listOf("electricity", "power", "discom", "bses", "uppcl", "tata power", "bijli", "बिजली").any { blob.contains(it) } -> "cat_electricity"
            listOf("recharge", "jio", "airtel", "vi ", "vodafone", "bsnl", "mobile", "रिचार्ज").any { blob.contains(it) } -> "cat_mobile"
            listOf("broadband", "internet", "wifi", "fiber", "act fibernet", "इंटरनेट").any { blob.contains(it) } -> "cat_internet"
            listOf("uber", "ola", "metro", "irctc", "train", "bus", "flight", "ticket", "यात्रा").any { blob.contains(it) } -> "cat_travel"
            listOf("rent", "landlord", "lease", "किराया").any { blob.contains(it) } -> "cat_rent"
            listOf("emi", "loan", "instalment", "installment", "ईएमआई", "लोन").any { blob.contains(it) } -> "cat_emi"
            listOf("school", "college", "tuition", "books", "education", "fee", "शिक्षा", "फीस").any { blob.contains(it) } -> "cat_education"
            listOf("grocery", "kirana", "supermarket", "dmart", "bigbasket", "milk", "vegetable", "घरेलू", "किराना").any { blob.contains(it) } -> "cat_household"
            listOf("amazon", "flipkart", "myntra", "mall", "store", "shopping", "fashion", "खरीदारी").any { blob.contains(it) } -> "cat_shopping"
            else -> "cat_other_expense"
        }
    }

    private fun extractItemSummary(lines: List<String>): String {
        val itemLines = lines.filter { line ->
            val lower = line.lowercase(Locale.ENGLISH)
            line.length in 5..52 &&
                amountRegex.containsMatchIn(line) &&
                listOf("total", "subtotal", "gst", "cgst", "sgst", "date", "bill no", "phone", "invoice", "kul").none { lower.contains(it) }
        }
        return itemLines.take(4).joinToString("; ")
    }
}

/**
 * Offline on-device OCR engine using Google ML Kit (Latin + Devanagari/Hindi)
 * supporting JPG/PNG images and multi-page PDF documents.
 */
object BillOcrEngine {

    suspend fun extractFromFile(
        context: Context,
        file: File,
        mimeType: String,
        transactionType: String
    ): BillOcrResult = withContext(Dispatchers.IO) {
        try {
            val bitmaps = if (mimeType.contains("pdf", ignoreCase = true) || file.extension.equals("pdf", true)) {
                renderPdfPages(file, maxPages = 3)
            } else {
                listOfNotNull(decodeScaledBitmap(file))
            }
            if (bitmaps.isEmpty()) return@withContext BillOcrResult()

            val combinedText = StringBuilder()
            for (bmp in bitmaps) {
                val latin = recognizeWithLatin(bmp)
                val devanagari = recognizeWithDevanagari(bmp)
                if (latin.isNotBlank()) combinedText.appendLine(latin)
                // Append Devanagari text if it contains non-ASCII Hindi characters
                if (devanagari.any { it.code in 0x0900..0x097F }) {
                    combinedText.appendLine(devanagari)
                }
                bmp.recycle()
            }
            BillTextParser.parse(combinedText.toString(), transactionType)
        } catch (_: Exception) {
            BillOcrResult()
        }
    }

    private fun decodeScaledBitmap(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        return try {
            val exif = ExifInterface(file.absolutePath)
            val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            val degrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (degrees == 0f) raw else {
                val matrix = Matrix().apply { postRotate(degrees) }
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                    if (it != raw) raw.recycle()
                }
            }
        } catch (_: Exception) {
            raw
        }
    }

    private fun renderPdfPages(file: File, maxPages: Int): List<Bitmap> {
        val bitmaps = mutableListOf<Bitmap>()
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val count = minOf(renderer.pageCount, maxPages)
                for (i in 0 until count) {
                    renderer.openPage(i).use { page ->
                        val scale = (1400f / page.width.coerceAtLeast(1)).coerceIn(1f, 2.5f)
                        val w = (page.width * scale).toInt()
                        val h = (page.height * scale).toInt()
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmaps.add(bmp)
                    }
                }
            }
        }
        return bitmaps
    }

    private suspend fun recognizeWithLatin(bitmap: Bitmap): String =
        suspendCancellableCoroutine { cont ->
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    recognizer.close()
                    if (cont.isActive) cont.resume(result.text)
                }
                .addOnFailureListener {
                    recognizer.close()
                    if (cont.isActive) cont.resume("")
                }
        }

    private suspend fun recognizeWithDevanagari(bitmap: Bitmap): String =
        suspendCancellableCoroutine { cont ->
            val recognizer = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    recognizer.close()
                    if (cont.isActive) cont.resume(result.text)
                }
                .addOnFailureListener {
                    recognizer.close()
                    if (cont.isActive) cont.resume("")
                }
        }
}
