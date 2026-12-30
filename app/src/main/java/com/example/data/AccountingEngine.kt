package com.example.data

import com.example.data.db.CategoryEntity
import com.example.data.db.PersonalTransactionEntity
import com.example.data.db.UdhaarEntryEntity
import com.example.data.db.UdhaarPersonEntity
import com.example.data.model.CategorySpend
import com.example.data.model.CombinedTransaction
import com.example.data.model.DateRangePreset
import com.example.data.model.PaymentMethod
import com.example.data.model.PeriodBarData
import com.example.data.model.PersonLedger
import com.example.data.model.PersonalSummary
import com.example.data.model.TransactionKind
import com.example.data.model.UdhaarDueReminder
import com.example.data.model.UdhaarSummary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max

/**
 * Pure, deterministic accounting engine using integer paise (Long) to avoid floating-point errors.
 *
 * STRICT ACCOUNTING RULE:
 * Personal income/expense totals NEVER include Udhaar entries (GIVEN, BORROWED, RECEIVED_BACK, REPAID).
 */
object AccountingEngine {

    fun startOfDay(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun endOfDay(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    fun startOfMonth(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun endOfMonth(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    fun resolveDateRange(
        preset: DateRangePreset,
        nowMillis: Long = System.currentTimeMillis(),
        customStart: Long? = null,
        customEnd: Long? = null
    ): Pair<Long?, Long?> {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return when (preset) {
            DateRangePreset.ALL -> null to null
            DateRangePreset.TODAY -> startOfDay(nowMillis) to endOfDay(nowMillis)
            DateRangePreset.YESTERDAY -> {
                cal.add(Calendar.DAY_OF_YEAR, -1)
                startOfDay(cal.timeInMillis) to endOfDay(cal.timeInMillis)
            }
            DateRangePreset.LAST_7_DAYS -> {
                cal.add(Calendar.DAY_OF_YEAR, -6)
                startOfDay(cal.timeInMillis) to endOfDay(nowMillis)
            }
            DateRangePreset.LAST_30_DAYS -> {
                cal.add(Calendar.DAY_OF_YEAR, -29)
                startOfDay(cal.timeInMillis) to endOfDay(nowMillis)
            }
            DateRangePreset.THIS_MONTH -> startOfMonth(nowMillis) to endOfMonth(nowMillis)
            DateRangePreset.PREVIOUS_MONTH -> {
                cal.add(Calendar.MONTH, -1)
                startOfMonth(cal.timeInMillis) to endOfMonth(cal.timeInMillis)
            }
            DateRangePreset.THIS_YEAR -> {
                cal.set(Calendar.MONTH, Calendar.JANUARY)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                val start = startOfDay(cal.timeInMillis)
                cal.set(Calendar.MONTH, Calendar.DECEMBER)
                cal.set(Calendar.DAY_OF_MONTH, 31)
                val end = endOfDay(cal.timeInMillis)
                start to end
            }
            DateRangePreset.CUSTOM -> {
                val start = customStart?.let { startOfDay(it) }
                val end = customEnd?.let { endOfDay(it) }
                start to end
            }
        }
    }

    fun computePersonalSummary(
        transactions: List<PersonalTransactionEntity>,
        categories: List<CategoryEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): PersonalSummary {
        val todayStart = startOfDay(nowMillis)
        val todayEnd = endOfDay(nowMillis)
        val monthStart = startOfMonth(nowMillis)
        val monthEnd = endOfMonth(nowMillis)
        val weekStart = Calendar.getInstance().apply {
            timeInMillis = todayStart
            add(Calendar.DAY_OF_YEAR, -6)
        }.timeInMillis

        var totalIncome = 0L
        var totalExpense = 0L
        var todayIncome = 0L
        var todayExpense = 0L
        var weekIncome = 0L
        var weekExpense = 0L
        var monthIncome = 0L
        var monthExpense = 0L

        val expenseByCategory = mutableMapOf<String, Pair<Long, Int>>()

        for (tx in transactions) {
            when (tx.type) {
                "INCOME" -> {
                    totalIncome += tx.amountPaise
                    if (tx.timestampMillis in todayStart..todayEnd) todayIncome += tx.amountPaise
                    if (tx.timestampMillis in weekStart..todayEnd) weekIncome += tx.amountPaise
                    if (tx.timestampMillis in monthStart..monthEnd) monthIncome += tx.amountPaise
                }
                "EXPENSE" -> {
                    totalExpense += tx.amountPaise
                    if (tx.timestampMillis in todayStart..todayEnd) todayExpense += tx.amountPaise
                    if (tx.timestampMillis in weekStart..todayEnd) weekExpense += tx.amountPaise
                    if (tx.timestampMillis in monthStart..monthEnd) {
                        monthExpense += tx.amountPaise
                        val prev = expenseByCategory[tx.categoryId] ?: (0L to 0)
                        expenseByCategory[tx.categoryId] = (prev.first + tx.amountPaise) to (prev.second + 1)
                    }
                }
            }
        }

        val categoryMap = categories.associateBy { it.id }
        val breakdown = expenseByCategory.entries
            .mapNotNull { (catId, pair) ->
                val cat = categoryMap[catId] ?: return@mapNotNull null
                val pct = if (monthExpense > 0L) (pair.first.toFloat() / monthExpense.toFloat()) * 100f else 0f
                CategorySpend(
                    category = cat,
                    totalPaise = pair.first,
                    count = pair.second,
                    percentage = pct
                )
            }
            .sortedByDescending { it.totalPaise }

        val dayFmt = SimpleDateFormat("EEE", Locale.getDefault())
        val last7Days = (6 downTo 0).map { daysAgo ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = todayStart
                add(Calendar.DAY_OF_YEAR, -daysAgo)
            }
            val start = startOfDay(cal.timeInMillis)
            val end = endOfDay(cal.timeInMillis)
            var inc = 0L
            var exp = 0L
            for (tx in transactions) {
                if (tx.timestampMillis in start..end) {
                    if (tx.type == "INCOME") inc += tx.amountPaise
                    else if (tx.type == "EXPENSE") exp += tx.amountPaise
                }
            }
            PeriodBarData(dayFmt.format(Date(start)), inc, exp)
        }

        val monthFmt = SimpleDateFormat("MMM", Locale.getDefault())
        val last6Months = (5 downTo 0).map { monthsAgo ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = monthStart
                add(Calendar.MONTH, -monthsAgo)
            }
            val start = startOfMonth(cal.timeInMillis)
            val end = endOfMonth(cal.timeInMillis)
            var inc = 0L
            var exp = 0L
            for (tx in transactions) {
                if (tx.timestampMillis in start..end) {
                    if (tx.type == "INCOME") inc += tx.amountPaise
                    else if (tx.type == "EXPENSE") exp += tx.amountPaise
                }
            }
            PeriodBarData(monthFmt.format(Date(start)), inc, exp)
        }

        return PersonalSummary(
            availableBalancePaise = totalIncome - totalExpense,
            todayIncomePaise = todayIncome,
            todayExpensePaise = todayExpense,
            weekIncomePaise = weekIncome,
            weekExpensePaise = weekExpense,
            monthIncomePaise = monthIncome,
            monthExpensePaise = monthExpense,
            monthlySavingsPaise = monthIncome - monthExpense,
            totalIncomePaise = totalIncome,
            totalExpensePaise = totalExpense,
            categoryBreakdown = breakdown,
            last7DaysTrend = last7Days,
            last6MonthsTrend = last6Months
        )
    }

    fun computeUdhaarSummary(
        persons: List<UdhaarPersonEntity>,
        entries: List<UdhaarEntryEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): UdhaarSummary {
        val todayStart = startOfDay(nowMillis)
        val entriesByPerson = entries.groupBy { it.personId }
        val oneDayMs = 86_400_000L

        var totalGiven = 0L
        var totalBorrowed = 0L
        var totalReceivedBack = 0L
        var totalRepaid = 0L
        var totalReceivableRemaining = 0L
        var totalPayableRemaining = 0L

        val upcoming = mutableListOf<UdhaarDueReminder>()
        val overdue = mutableListOf<UdhaarDueReminder>()

        val ledgers = persons.map { person ->
            val personEntries = (entriesByPerson[person.id] ?: emptyList())
                .sortedByDescending { it.timestampMillis }

            var given = 0L
            var borrowed = 0L
            var received = 0L
            var repaid = 0L
            var lastTs = person.createdAt

            for (e in personEntries) {
                if (e.timestampMillis > lastTs) lastTs = e.timestampMillis
                when (e.entryType) {
                    "GIVEN" -> given += e.amountPaise
                    "BORROWED" -> borrowed += e.amountPaise
                    "RECEIVED_BACK" -> received += e.amountPaise
                    "REPAID" -> repaid += e.amountPaise
                }
            }

            val recRem = max(0L, given - received)
            val payRem = max(0L, borrowed - repaid)
            val net = (given - received) - (borrowed - repaid)

            totalGiven += given
            totalBorrowed += borrowed
            totalReceivedBack += received
            totalRepaid += repaid
            totalReceivableRemaining += recRem
            totalPayableRemaining += payRem

            var nextDue: Long? = null
            var hasOverdue = false

            for (e in personEntries) {
                val due = e.expectedDueDateMillis ?: continue
                val remainingForSide = when (e.entryType) {
                    "GIVEN" -> recRem
                    "BORROWED" -> payRem
                    else -> 0L
                }
                if (remainingForSide <= 0L) continue

                val dueDayStart = startOfDay(due)
                val daysDelta = (dueDayStart - todayStart) / oneDayMs

                if (nextDue == null || dueDayStart < nextDue) {
                    nextDue = dueDayStart
                }

                if (daysDelta < 0) {
                    hasOverdue = true
                    overdue.add(
                        UdhaarDueReminder(
                            entry = e,
                            person = person,
                            dueDateMillis = dueDayStart,
                            remainingForSidePaise = remainingForSide,
                            isOverdue = true,
                            daysDelta = daysDelta
                        )
                    )
                } else if (daysDelta <= 7) {
                    upcoming.add(
                        UdhaarDueReminder(
                            entry = e,
                            person = person,
                            dueDateMillis = dueDayStart,
                            remainingForSidePaise = remainingForSide,
                            isOverdue = false,
                            daysDelta = daysDelta
                        )
                    )
                }
            }

            PersonLedger(
                person = person,
                totalGivenPaise = given,
                totalBorrowedPaise = borrowed,
                totalReceivedBackPaise = received,
                totalRepaidPaise = repaid,
                receivableRemainingPaise = recRem,
                payableRemainingPaise = payRem,
                netBalancePaise = net,
                entries = personEntries,
                nextDueDateMillis = nextDue,
                hasOverdue = hasOverdue,
                lastTransactionMillis = lastTs
            )
        }.sortedWith(
            compareByDescending<PersonLedger> { it.hasOverdue }
                .thenByDescending { it.receivableRemainingPaise + it.payableRemainingPaise > 0L }
                .thenByDescending { it.lastTransactionMillis }
        )

        return UdhaarSummary(
            totalGivenPaise = totalGiven,
            totalBorrowedPaise = totalBorrowed,
            totalReceivedBackPaise = totalReceivedBack,
            totalRepaidPaise = totalRepaid,
            outstandingReceivablesPaise = totalReceivableRemaining,
            outstandingPayablesPaise = totalPayableRemaining,
            personLedgers = ledgers,
            upcomingReminders = upcoming.sortedBy { it.dueDateMillis },
            overdueReminders = overdue.sortedBy { it.dueDateMillis }
        )
    }

    fun combineTransactions(
        personalTransactions: List<PersonalTransactionEntity>,
        categories: List<CategoryEntity>,
        udhaarPersons: List<UdhaarPersonEntity>,
        udhaarEntries: List<UdhaarEntryEntity>,
        isHindi: Boolean
    ): List<CombinedTransaction> {
        val categoryMap = categories.associateBy { it.id }
        val personMap = udhaarPersons.associateBy { it.id }

        val personalMapped = personalTransactions.map { tx ->
            val kind = if (tx.type == "INCOME") TransactionKind.INCOME else TransactionKind.EXPENSE
            val cat = categoryMap[tx.categoryId]
            val catName = if (isHindi) cat?.nameHi else cat?.nameEn
            CombinedTransaction(
                id = "p_${tx.id}",
                kind = kind,
                amountPaise = tx.amountPaise,
                timestampMillis = tx.timestampMillis,
                paymentMethod = PaymentMethod.fromCode(tx.paymentMethod),
                title = tx.description.ifBlank { catName ?: kind.label(isHindi) },
                personName = null,
                category = cat,
                description = tx.description,
                notes = tx.notes,
                sourcePersonal = tx
            )
        }

        val udhaarMapped = udhaarEntries.map { entry ->
            val kind = TransactionKind.fromCode(entry.entryType)
            val personName = personMap[entry.personId]?.fullName ?: ""
            CombinedTransaction(
                id = "u_${entry.id}",
                kind = kind,
                amountPaise = entry.amountPaise,
                timestampMillis = entry.timestampMillis,
                paymentMethod = PaymentMethod.fromCode(entry.paymentMethod),
                title = personName.ifBlank { kind.label(isHindi) },
                personName = personName,
                category = null,
                description = entry.description,
                notes = entry.notes,
                sourceUdhaar = entry
            )
        }

        return (personalMapped + udhaarMapped).sortedByDescending { it.timestampMillis }
    }
}
