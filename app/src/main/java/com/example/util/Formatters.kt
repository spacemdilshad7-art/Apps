package com.example.util

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

object Formatters {
    private val inrLocale = Locale("en", "IN")

    fun formatInr(paise: Long, showPlus: Boolean = false, hideZeroDecimals: Boolean = false): String {
        val negative = paise < 0
        val absPaise = abs(paise)
        val rupees = absPaise / 100.0
        val formattedNumber = formatIndianGrouping(rupees, hideZeroDecimals && (absPaise % 100L == 0L))
        return when {
            negative -> "-₹$formattedNumber"
            showPlus && paise > 0 -> "+₹$formattedNumber"
            else -> "₹$formattedNumber"
        }
    }

    private fun formatIndianGrouping(value: Double, integerOnly: Boolean): String {
        val symbols = DecimalFormatSymbols(Locale.ENGLISH)
        val pattern = if (integerOnly) "##,##0" else "##,##0.00"
        val raw = DecimalFormat(pattern, symbols).format(value)
        // Apply Indian lakh/crore grouping on integer part
        val parts = raw.replace(",", "").split(".")
        val intPart = parts[0]
        val grouped = if (intPart.length <= 3) {
            intPart
        } else {
            val last3 = intPart.takeLast(3)
            val rest = intPart.dropLast(3)
            val restGrouped = rest.reversed().chunked(2).joinToString(",").reversed()
            "$restGrouped,$last3"
        }
        return if (parts.size > 1) "$grouped.${parts[1]}" else grouped
    }

    fun formatCompactInr(paise: Long): String {
        val absRupees = abs(paise) / 100.0
        val sign = if (paise < 0) "-" else ""
        return when {
            absRupees >= 10_000_000 -> "${sign}₹${String.format(Locale.ENGLISH, "%.1f", absRupees / 10_000_000)}Cr"
            absRupees >= 100_000 -> "${sign}₹${String.format(Locale.ENGLISH, "%.1f", absRupees / 100_000)}L"
            absRupees >= 1_000 -> "${sign}₹${String.format(Locale.ENGLISH, "%.1f", absRupees / 1_000)}K"
            else -> formatInr(paise, hideZeroDecimals = true)
        }
    }

    fun parseRupeesToPaise(input: String): Long? {
        val cleaned = input.trim().replace(",", "").replace("₹", "")
        if (cleaned.isEmpty()) return null
        val value = cleaned.toDoubleOrNull() ?: return null
        if (value <= 0.0) return null
        return (value * 100.0).roundToLong()
    }

    fun formatPaiseForInput(paise: Long): String {
        if (paise == 0L) return ""
        return if (paise % 100L == 0L) {
            (paise / 100L).toString()
        } else {
            String.format(Locale.ENGLISH, "%.2f", paise / 100.0)
        }
    }

    fun formatDate(millis: Long): String =
        SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(millis))

    fun formatShortDate(millis: Long): String =
        SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(millis))

    fun formatTime(millis: Long): String =
        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(millis))

    fun formatDateTime(millis: Long): String =
        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(millis))

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format(Locale.ENGLISH, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.ENGLISH, "%.2f MB", bytes / (1024.0 * 1024.0))
        }
    }

    fun formatInterest(rate: Double?): String {
        if (rate == null || rate <= 0.0) return ""
        return String.format(Locale.ENGLISH, "%.1f%% p.a.", rate)
    }

    fun unusedLocaleNote(): Locale = inrLocale
}
