package com.example

import com.example.data.AccountingEngine
import com.example.data.db.DefaultCategories
import com.example.data.db.PersonalTransactionEntity
import com.example.data.db.UdhaarEntryEntity
import com.example.data.db.UdhaarPersonEntity
import com.example.export.AccountExcelExporter
import com.example.export.PersonalExcelMode
import com.example.export.UdhaarExcelMode
import com.example.ocr.BillTextParser
import com.example.security.AutoLockPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvancedFeaturesTest {

    @Test
    fun autoLockPolicyRespectsTimeouts() {
        val t0 = 1_000_000L
        assertTrue(AutoLockPolicy.shouldLock(true, AutoLockPolicy.IMMEDIATE, t0, t0 + 1_000L))
        assertFalse(AutoLockPolicy.shouldLock(true, AutoLockPolicy.ONE_MINUTE, t0, t0 + 45_000L))
        assertTrue(AutoLockPolicy.shouldLock(true, AutoLockPolicy.ONE_MINUTE, t0, t0 + 60_000L))
        assertFalse(AutoLockPolicy.shouldLock(true, AutoLockPolicy.FIVE_MINUTES, t0, t0 + 200_000L))
        assertTrue(AutoLockPolicy.shouldLock(true, AutoLockPolicy.FIVE_MINUTES, t0, t0 + 301_000L))
        assertFalse(AutoLockPolicy.shouldLock(false, AutoLockPolicy.IMMEDIATE, t0, t0 + 999_000L))
    }

    @Test
    fun ocrParserExtractsPetrolReceiptTotalOverSubtotalAndTax() {
        val receipt = """
            ABC Petrol Pump
            Bill No: INV-2026-412
            Date: 31-12-2026 09:45 AM
            Petrol 15.0 L       1400.00
            Subtotal            1400.00
            CGST 50.00
            SGST 50.00
            Grand Total: ₹1,500.00
            Paid via UPI
        """.trimIndent()

        val result = BillTextParser.parse(receipt, "EXPENSE")
        assertEquals("ABC Petrol Pump", result.merchantName)
        assertEquals("INV-2026-412", result.billNumber)
        assertEquals(1_500_00L, result.totalAmountPaise)
        assertEquals(100_00L, result.taxAmountPaise)
        assertEquals("UPI", result.paymentMethodCode)
        assertEquals("cat_fuel", result.suggestedCategoryId)
        assertNotNull(result.dateMillis)
        assertTrue(result.timeDetected)
    }

    @Test
    fun ocrParserHandlesIncomeSalarySlip() {
        val slip = """
            Acme Technologies Pvt Ltd
            Salary Slip - December 2026
            Ref No: SAL202612
            Date: 2026-12-30
            Basic Salary 55000.00
            TDS Deduction 5000.00
            Net Pay: ₹62,500.00
            NEFT Bank Transfer
        """.trimIndent()

        val result = BillTextParser.parse(slip, "INCOME")
        assertEquals(62_500_00L, result.totalAmountPaise)
        assertEquals("BANK_TRANSFER", result.paymentMethodCode)
        assertEquals("inc_salary", result.suggestedCategoryId)
    }

    @Test
    fun personalAccountExcelIncludesExactColumnsAndTotals() {
        val now = 1_700_000_000_000L
        val txs = listOf(
            PersonalTransactionEntity("tx1", "INCOME", 40_000_00L, "inc_salary", "BANK_TRANSFER", now, "Salary"),
            PersonalTransactionEntity("tx2", "EXPENSE", 1_500_00L, "cat_fuel", "UPI", now, "Fuel")
        )
        val sheets = AccountExcelExporter.buildPersonalSheets(
            mode = PersonalExcelMode.COMPLETE,
            periodLabel = "This Month",
            transactions = txs,
            categories = DefaultCategories.all,
            isHindi = false
        )
        assertEquals(1, sheets.size)
        val sheet = sheets.first()
        val header = sheet.rows[1]
        assertEquals("Date", header[0])
        assertEquals("Income Amount", header[7])
        assertEquals("Expense Amount", header[8])
        val totalRow = sheet.rows.last()
        assertEquals("TOTAL", totalRow[0])
        assertEquals("40000", totalRow[7])
        assertEquals("1500", totalRow[8])
    }

    @Test
    fun udhaarSeparatePersonExcelBuildsIndividualTabsAndRunningBalance() {
        val now = 1_700_000_000_000L
        val rahul = UdhaarPersonEntity("r1", "Rahul", "9876543210")
        val amit = UdhaarPersonEntity("a1", "Amit", "9999999999")
        val entries = listOf(
            UdhaarEntryEntity("e1", "r1", "GIVEN", 10_000_00L, now - 100_000L),
            UdhaarEntryEntity("e2", "r1", "RECEIVED_BACK", 3_000_00L, now),
            UdhaarEntryEntity("e3", "a1", "BORROWED", 5_000_00L, now - 50_000L),
            UdhaarEntryEntity("e4", "a1", "REPAID", 2_000_00L, now)
        )
        val summary = AccountingEngine.computeUdhaarSummary(listOf(rahul, amit), entries, now)

        val separateSheets = AccountExcelExporter.buildUdhaarSheets(
            mode = UdhaarExcelMode.ALL_SEPARATE,
            periodLabel = "All",
            ledgers = summary.personLedgers,
            rangeStart = null,
            rangeEnd = null,
            isHindi = false
        )
        assertEquals(3, separateSheets.size)

        val singleRahul = AccountExcelExporter.buildUdhaarSheets(
            mode = UdhaarExcelMode.SINGLE_PERSON,
            periodLabel = "All",
            ledgers = listOf(summary.personLedgers.first { it.person.fullName == "Rahul" }),
            rangeStart = null,
            rangeEnd = null,
            isHindi = false
        )
        assertEquals(1, singleRahul.size)
        val rahulTotalRow = singleRahul.first().rows.last()
        assertEquals("10000", rahulTotalRow[5])
        assertEquals("3000", rahulTotalRow[7])
        assertEquals("7000", rahulTotalRow[9])
    }
}
