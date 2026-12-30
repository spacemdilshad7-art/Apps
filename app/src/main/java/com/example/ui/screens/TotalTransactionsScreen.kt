package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AccountingEngine
import com.example.data.db.PersonalTransactionEntity
import com.example.data.db.UdhaarEntryEntity
import com.example.data.model.DateRangePreset
import com.example.data.model.PaymentMethod
import com.example.data.model.TransactionKind
import com.example.export.ReportExporter
import com.example.ui.AppUiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.IncomeExpenseBarChart
import com.example.ui.components.MetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TransactionRow
import com.example.ui.components.showNativeDatePicker
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalFinanceColors
import com.example.util.Formatters

@Composable
fun TotalTransactionsScreen(
    uiState: AppUiState,
    onEditPersonal: (PersonalTransactionEntity) -> Unit,
    onEditUdhaar: (UdhaarEntryEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val finance = LocalFinanceColors.current
    val context = LocalContext.current
    val pSummary = uiState.personalSummary
    val uSummary = uiState.udhaarSummary

    var searchQuery by remember { mutableStateOf("") }
    var showFilters by remember { mutableStateOf(false) }
    var datePreset by remember { mutableStateOf(DateRangePreset.ALL) }
    var customStartMillis by remember { mutableStateOf<Long?>(null) }
    var customEndMillis by remember { mutableStateOf<Long?>(null) }
    var kindFilter by remember { mutableStateOf<TransactionKind?>(null) }
    var methodFilter by remember { mutableStateOf<PaymentMethod?>(null) }
    var categoryFilterId by remember { mutableStateOf<String?>(null) }
    var personFilterName by remember { mutableStateOf<String?>(null) }

    val (rangeStart, rangeEnd) = remember(datePreset, customStartMillis, customEndMillis) {
        AccountingEngine.resolveDateRange(datePreset, customStart = customStartMillis, customEnd = customEndMillis)
    }

    val filteredTransactions = remember(
        uiState.combinedTransactions,
        searchQuery,
        rangeStart,
        rangeEnd,
        kindFilter,
        methodFilter,
        categoryFilterId,
        personFilterName
    ) {
        uiState.combinedTransactions.filter { tx ->
            val inDate = (rangeStart == null || tx.timestampMillis >= rangeStart) &&
                (rangeEnd == null || tx.timestampMillis <= rangeEnd)
            val matchKind = kindFilter == null || tx.kind == kindFilter
            val matchMethod = methodFilter == null || tx.paymentMethod == methodFilter
            val matchCat = categoryFilterId == null || tx.category?.id == categoryFilterId
            val matchPerson = personFilterName == null || tx.personName.equals(personFilterName, ignoreCase = true)
            val matchSearch = searchQuery.isBlank() ||
                tx.title.contains(searchQuery, ignoreCase = true) ||
                tx.description.contains(searchQuery, ignoreCase = true) ||
                tx.notes.contains(searchQuery, ignoreCase = true) ||
                (tx.personName?.contains(searchQuery, ignoreCase = true) == true)
            inDate && matchKind && matchMethod && matchCat && matchPerson && matchSearch
        }
    }

    val hasActiveFilter = datePreset != DateRangePreset.ALL || kindFilter != null ||
        methodFilter != null || categoryFilterId != null || personFilterName != null || searchQuery.isNotBlank()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    text = s.tabTotal,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = s.totalSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = finance.mutedText
                )
            }
        }

        // Complete 8-Card Financial Dashboard (Personal & Udhaar kept distinct!)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricCard(s.totalIncome, Formatters.formatCompactInr(pSummary.totalIncomePaise), finance.income, finance.incomeBg, Icons.Rounded.TrendingUp, Modifier.weight(1f))
                    MetricCard(s.totalExpense, Formatters.formatCompactInr(pSummary.totalExpensePaise), finance.expense, finance.expenseBg, Icons.Rounded.TrendingDown, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricCard(s.totalGiven, Formatters.formatCompactInr(uSummary.totalGivenPaise), finance.receivable, finance.receivableBg, Icons.Rounded.ArrowUpward, Modifier.weight(1f))
                    MetricCard(s.totalBorrowed, Formatters.formatCompactInr(uSummary.totalBorrowedPaise), finance.payable, finance.payableBg, Icons.Rounded.ArrowDownward, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricCard(s.totalReceivedBack, Formatters.formatCompactInr(uSummary.totalReceivedBackPaise), finance.income, finance.incomeBg, Icons.Rounded.ArrowDownward, Modifier.weight(1f))
                    MetricCard(s.totalRepaid, Formatters.formatCompactInr(uSummary.totalRepaidPaise), finance.expense, finance.expenseBg, Icons.Rounded.ArrowUpward, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricCard(s.outstandingReceivables, Formatters.formatCompactInr(uSummary.outstandingReceivablesPaise), finance.receivable, finance.receivableBg, Icons.Rounded.ArrowUpward, Modifier.weight(1f))
                    MetricCard(s.outstandingPayables, Formatters.formatCompactInr(uSummary.outstandingPayablesPaise), finance.payable, finance.payableBg, Icons.Rounded.ArrowDownward, Modifier.weight(1f))
                }
            }
        }

        // Export PDF & Excel (.xlsx) Buttons
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val file = ReportExporter.generateCompleteReportPdf(
                            context = context,
                            title = if (s.isHindi) "Expense Manager रिपोर्ट" else "Expense Manager Report",
                            periodLabel = datePreset.label(s.isHindi),
                            personalSummary = pSummary,
                            udhaarSummary = uSummary,
                            transactions = filteredTransactions,
                            isHindi = s.isHindi
                        )
                        ReportExporter.shareFile(context, file, "application/pdf", s.exportPdf)
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("export_pdf_btn")
                ) {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.exportPdf, maxLines = 1, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        val file = ReportExporter.generateExcelWorkbook(
                            context = context,
                            personalSummary = pSummary,
                            udhaarSummary = uSummary,
                            transactions = filteredTransactions,
                            categories = uiState.categories,
                            isHindi = s.isHindi
                        )
                        ReportExporter.shareFile(
                            context,
                            file,
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            s.exportExcel
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("export_excel_btn")
                ) {
                    Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.exportExcel, maxLines = 1, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Monthly Trend Chart
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, finance.cardBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "${s.incomeVsExpenseChart} (${s.months6})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(10.dp))
                    IncomeExpenseBarChart(
                        data = pSummary.last6MonthsTrend,
                        incomeLabel = s.totalIncome,
                        expenseLabel = s.totalExpense
                    )
                }
            }
        }

        // Search & Filters Toggle
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(s.search) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = s.clearFilters)
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (showFilters || hasActiveFilter) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, finance.cardBorder)
                ) {
                    IconButton(
                        onClick = { showFilters = !showFilters },
                        modifier = Modifier.testTag("toggle_filters_btn")
                    ) {
                        Icon(
                            Icons.Rounded.FilterList,
                            contentDescription = s.filterBy,
                            tint = if (showFilters || hasActiveFilter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Date Range Preset Chips (Always quick-accessible!)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DateRangePreset.entries.forEach { preset ->
                    FilterChip(
                        selected = datePreset == preset,
                        onClick = { datePreset = preset },
                        label = { Text(preset.label(s.isHindi), maxLines = 1) }
                    )
                }
            }
        }

        if (datePreset == DateRangePreset.CUSTOM) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            showNativeDatePicker(context, customStartMillis ?: System.currentTimeMillis()) {
                                customStartMillis = it
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(customStartMillis?.let { Formatters.formatDate(it) } ?: s.customStart, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            showNativeDatePicker(context, customEndMillis ?: System.currentTimeMillis()) {
                                customEndMillis = it
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(customEndMillis?.let { Formatters.formatDate(it) } ?: s.customEnd, maxLines = 1)
                    }
                }
            }
        }

        // Expandable Advanced Filters
        if (showFilters) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, finance.cardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(s.filterBy, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            TextButton(onClick = {
                                datePreset = DateRangePreset.ALL
                                kindFilter = null
                                methodFilter = null
                                categoryFilterId = null
                                personFilterName = null
                                searchQuery = ""
                            }) {
                                Text(s.clearFilters)
                            }
                        }

                        Text(s.filterType, style = MaterialTheme.typography.labelSmall, color = finance.mutedText)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(selected = kindFilter == null, onClick = { kindFilter = null }, label = { Text(s.all) })
                            TransactionKind.entries.forEach { k ->
                                FilterChip(
                                    selected = kindFilter == k,
                                    onClick = { kindFilter = if (kindFilter == k) null else k },
                                    label = { Text(k.label(s.isHindi)) }
                                )
                            }
                        }

                        Text(s.filterPayment, style = MaterialTheme.typography.labelSmall, color = finance.mutedText)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(selected = methodFilter == null, onClick = { methodFilter = null }, label = { Text(s.all) })
                            PaymentMethod.entries.forEach { m ->
                                FilterChip(
                                    selected = methodFilter == m,
                                    onClick = { methodFilter = if (methodFilter == m) null else m },
                                    label = { Text(m.label(s.isHindi)) }
                                )
                            }
                        }

                        if (uiState.udhaarPersons.isNotEmpty()) {
                            Text(s.filterPerson, style = MaterialTheme.typography.labelSmall, color = finance.mutedText)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(selected = personFilterName == null, onClick = { personFilterName = null }, label = { Text(s.all) })
                                uiState.udhaarPersons.forEach { p ->
                                    FilterChip(
                                        selected = personFilterName == p.fullName,
                                        onClick = { personFilterName = if (personFilterName == p.fullName) null else p.fullName },
                                        label = { Text(p.fullName) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Combined History List
        item {
            SectionHeader(title = "${s.completeHistory} (${filteredTransactions.size})")
        }

        if (filteredTransactions.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.ReceiptLong,
                    title = s.noMatchingTx,
                    hint = datePreset.label(s.isHindi)
                )
            }
        } else {
            items(filteredTransactions, key = { it.id }) { tx ->
                TransactionRow(
                    tx = tx,
                    onClick = {
                        when {
                            tx.sourcePersonal != null -> onEditPersonal(tx.sourcePersonal)
                            tx.sourceUdhaar != null -> onEditUdhaar(tx.sourceUdhaar)
                        }
                    }
                )
            }
        }
    }
}
