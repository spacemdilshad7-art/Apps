package com.example.data.model

import com.example.data.db.BillAttachmentEntity
import com.example.data.db.CategoryEntity
import com.example.data.db.PersonalTransactionEntity
import com.example.data.db.UdhaarEntryEntity
import com.example.data.db.UdhaarPersonEntity
import com.squareup.moshi.JsonClass

enum class PaymentMethod(val code: String, val labelEn: String, val labelHi: String) {
    CASH("CASH", "Cash", "नकद"),
    UPI("UPI", "UPI", "यूपीआई"),
    BANK_TRANSFER("BANK_TRANSFER", "Bank Transfer", "बैंक ट्रांसफर"),
    DEBIT_CARD("DEBIT_CARD", "Debit Card", "डेबिट कार्ड"),
    CREDIT_CARD("CREDIT_CARD", "Credit Card", "क्रेडिट कार्ड"),
    OTHER("OTHER", "Other", "अन्य");

    fun label(isHindi: Boolean): String = if (isHindi) labelHi else labelEn

    companion object {
        fun fromCode(code: String): PaymentMethod =
            entries.find { it.code == code } ?: CASH
    }
}

enum class TransactionKind(val code: String, val labelEn: String, val labelHi: String) {
    INCOME("INCOME", "Personal Income", "व्यक्तिगत आय"),
    EXPENSE("EXPENSE", "Personal Expense", "व्यक्तिगत खर्च"),
    GIVEN("GIVEN", "Money Given", "पैसे दिए"),
    BORROWED("BORROWED", "Money Borrowed", "पैसे लिए"),
    RECEIVED_BACK("RECEIVED_BACK", "Received Back", "वापस मिले"),
    REPAID("REPAID", "Repaid", "वापस किए");

    fun label(isHindi: Boolean): String = if (isHindi) labelHi else labelEn

    val isPersonal: Boolean get() = this == INCOME || this == EXPENSE
    val isInflow: Boolean get() = this == INCOME || this == RECEIVED_BACK

    companion object {
        fun fromCode(code: String): TransactionKind =
            entries.find { it.code == code } ?: EXPENSE
    }
}

enum class DateRangePreset(val labelEn: String, val labelHi: String) {
    ALL("All Time", "सभी"),
    TODAY("Today", "आज"),
    YESTERDAY("Yesterday", "कल"),
    LAST_7_DAYS("Last 7 Days", "पिछले 7 दिन"),
    LAST_30_DAYS("Last 30 Days", "पिछले 30 दिन"),
    THIS_MONTH("This Month", "इस महीने"),
    PREVIOUS_MONTH("Previous Month", "पिछला महीना"),
    THIS_YEAR("This Year", "इस साल"),
    CUSTOM("Custom", "कस्टम");

    fun label(isHindi: Boolean): String = if (isHindi) labelHi else labelEn
}

data class CategorySpend(
    val category: CategoryEntity,
    val totalPaise: Long,
    val count: Int,
    val percentage: Float
)

data class PeriodBarData(
    val label: String,
    val incomePaise: Long,
    val expensePaise: Long
)

data class PersonalSummary(
    val availableBalancePaise: Long = 0L,
    val todayIncomePaise: Long = 0L,
    val todayExpensePaise: Long = 0L,
    val weekIncomePaise: Long = 0L,
    val weekExpensePaise: Long = 0L,
    val monthIncomePaise: Long = 0L,
    val monthExpensePaise: Long = 0L,
    val monthlySavingsPaise: Long = 0L,
    val totalIncomePaise: Long = 0L,
    val totalExpensePaise: Long = 0L,
    val categoryBreakdown: List<CategorySpend> = emptyList(),
    val last7DaysTrend: List<PeriodBarData> = emptyList(),
    val last6MonthsTrend: List<PeriodBarData> = emptyList()
)

data class PersonLedger(
    val person: UdhaarPersonEntity,
    val totalGivenPaise: Long,
    val totalBorrowedPaise: Long,
    val totalReceivedBackPaise: Long,
    val totalRepaidPaise: Long,
    val receivableRemainingPaise: Long,
    val payableRemainingPaise: Long,
    val netBalancePaise: Long, // positive = they owe user, negative = user owes them
    val entries: List<UdhaarEntryEntity>,
    val nextDueDateMillis: Long?,
    val hasOverdue: Boolean,
    val lastTransactionMillis: Long
)

data class UdhaarDueReminder(
    val entry: UdhaarEntryEntity,
    val person: UdhaarPersonEntity,
    val dueDateMillis: Long,
    val remainingForSidePaise: Long,
    val isOverdue: Boolean,
    val daysDelta: Long // negative if overdue, 0 if today, positive if upcoming
)

data class UdhaarSummary(
    val totalGivenPaise: Long = 0L,
    val totalBorrowedPaise: Long = 0L,
    val totalReceivedBackPaise: Long = 0L,
    val totalRepaidPaise: Long = 0L,
    val outstandingReceivablesPaise: Long = 0L,
    val outstandingPayablesPaise: Long = 0L,
    val personLedgers: List<PersonLedger> = emptyList(),
    val upcomingReminders: List<UdhaarDueReminder> = emptyList(),
    val overdueReminders: List<UdhaarDueReminder> = emptyList()
)

data class CombinedTransaction(
    val id: String,
    val kind: TransactionKind,
    val amountPaise: Long,
    val timestampMillis: Long,
    val paymentMethod: PaymentMethod,
    val title: String,
    val personName: String?,
    val category: CategoryEntity?,
    val description: String,
    val notes: String,
    val sourcePersonal: PersonalTransactionEntity? = null,
    val sourceUdhaar: UdhaarEntryEntity? = null
)

@JsonClass(generateAdapter = true)
data class BackupAttachmentBlob(
    val attachmentId: String,
    val base64Content: String,
    val fileExtension: String
)

@JsonClass(generateAdapter = true)
data class BackupPayload(
    val schemaVersion: Int = 2,
    val appVersion: String = "1.1",
    val exportedAtMillis: Long,
    val checksumSha256: String = "",
    val language: String = "en",
    val themeMode: String = "system",
    val remindersEnabled: Boolean = true,
    val categories: List<CategoryEntity>,
    val personalTransactions: List<PersonalTransactionEntity>,
    val udhaarPersons: List<UdhaarPersonEntity>,
    val udhaarEntries: List<UdhaarEntryEntity>,
    val billAttachments: List<BillAttachmentEntity> = emptyList(),
    val attachmentBlobs: List<BackupAttachmentBlob> = emptyList()
)
