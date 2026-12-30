package com.example

import com.example.backup.BackupSerializer
import com.example.data.AccountingEngine
import com.example.data.db.DefaultCategories
import com.example.data.db.PersonalTransactionEntity
import com.example.data.db.UdhaarEntryEntity
import com.example.data.db.UdhaarPersonEntity
import com.example.data.model.BackupPayload
import com.example.security.PinSecurity
import com.example.util.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountingEngineTest {

    @Test
    fun personalTotalsStrictlyExcludeUdhaarTransactions() {
        val now = System.currentTimeMillis()
        val personal = listOf(
            PersonalTransactionEntity("p1", "INCOME", 50_000_00L, "inc_salary", "BANK_TRANSFER", now, "Salary"),
            PersonalTransactionEntity("p2", "EXPENSE", 12_500_00L, "cat_rent", "UPI", now, "Rent"),
            PersonalTransactionEntity("p3", "EXPENSE", 2_500_00L, "cat_food", "CASH", now, "Groceries")
        )
        val summary = AccountingEngine.computePersonalSummary(personal, DefaultCategories.all, now)
        assertEquals(50_000_00L, summary.totalIncomePaise)
        assertEquals(15_000_00L, summary.totalExpensePaise)
        assertEquals(35_000_00L, summary.availableBalancePaise)
        assertEquals(35_000_00L, summary.monthlySavingsPaise)
        assertEquals(2, summary.categoryBreakdown.size)
    }

    @Test
    fun udhaarPartialPaymentsAndRemindersComputeAccurately() {
        val now = AccountingEngine.startOfDay(System.currentTimeMillis()) + 12 * 3_600_000L
        val rahul = UdhaarPersonEntity("r1", "Rahul", "9876543210")
        val amit = UdhaarPersonEntity("a1", "Amit", "9999999999")
        val entries = listOf(
            UdhaarEntryEntity("e1", "r1", "GIVEN", 10_000_00L, now - 5 * 86_400_000L, expectedDueDateMillis = now - 86_400_000L),
            UdhaarEntryEntity("e2", "r1", "RECEIVED_BACK", 3_000_00L, now),
            UdhaarEntryEntity("e3", "a1", "BORROWED", 5_000_00L, now - 2 * 86_400_000L, expectedDueDateMillis = now + 2 * 86_400_000L),
            UdhaarEntryEntity("e4", "a1", "REPAID", 2_000_00L, now)
        )

        val summary = AccountingEngine.computeUdhaarSummary(listOf(rahul, amit), entries, now)
        assertEquals(10_000_00L, summary.totalGivenPaise)
        assertEquals(3_000_00L, summary.totalReceivedBackPaise)
        assertEquals(7_000_00L, summary.outstandingReceivablesPaise)

        assertEquals(5_000_00L, summary.totalBorrowedPaise)
        assertEquals(2_000_00L, summary.totalRepaidPaise)
        assertEquals(3_000_00L, summary.outstandingPayablesPaise)

        assertEquals(1, summary.overdueReminders.size)
        assertEquals("Rahul", summary.overdueReminders.first().person.fullName)
        assertEquals(1, summary.upcomingReminders.size)
        assertEquals("Amit", summary.upcomingReminders.first().person.fullName)
    }

    @Test
    fun pinSecurityHashesAndVerifies() {
        val salt = PinSecurity.generateSalt()
        val hash = PinSecurity.hashPin("4826", salt)
        assertTrue(PinSecurity.verifyPin("4826", hash, salt))
        assertFalse(PinSecurity.verifyPin("0000", hash, salt))
    }

    @Test
    fun encryptedBackupRoundTripPreservesDataAndIntegrity() {
        val payload = BackupPayload(
            exportedAtMillis = 1_700_000_000_000L,
            categories = DefaultCategories.all.take(2),
            personalTransactions = listOf(
                PersonalTransactionEntity("tx-1", "EXPENSE", 450_50L, "cat_food", "UPI", 1_700_000_000_000L, "Lunch")
            ),
            udhaarPersons = listOf(UdhaarPersonEntity("p-1", "Suresh")),
            udhaarEntries = listOf(UdhaarEntryEntity("u-1", "p-1", "GIVEN", 2_000_00L, 1_700_000_000_000L))
        )
        val encrypted = BackupSerializer.serializeEncrypted(payload, "SecretPass#2026")
        val restored = BackupSerializer.deserializeAndVerify(encrypted, "SecretPass#2026")
        assertEquals(1, restored.personalTransactions.size)
        assertEquals(450_50L, restored.personalTransactions.first().amountPaise)
        assertEquals("Suresh", restored.udhaarPersons.first().fullName)
    }

    @Test
    fun indianCurrencyFormatting() {
        assertEquals("₹1,25,000.00", Formatters.formatInr(12_500_000L))
        assertEquals("₹7,000", Formatters.formatInr(700_000L, hideZeroDecimals = true))
        assertEquals(15050L, Formatters.parseRupeesToPaise("150.50"))
    }
}
