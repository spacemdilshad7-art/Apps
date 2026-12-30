package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.UdhaarEntryEntity
import com.example.data.db.UdhaarPersonEntity
import com.example.data.model.PaymentMethod
import com.example.data.model.PersonLedger
import com.example.data.model.TransactionKind
import com.example.export.ReportExporter
import com.example.ui.AppUiState
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.UdhaarExcelExportDialog
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalFinanceColors
import com.example.util.Formatters

@Composable
fun UdhaarKhataScreen(
    uiState: AppUiState,
    onAddUdhaarEntry: (entryType: String, presetPerson: UdhaarPersonEntity?) -> Unit,
    onEditUdhaarEntry: (UdhaarEntryEntity) -> Unit,
    onDeletePerson: (String) -> Unit,
    onFeedback: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val finance = LocalFinanceColors.current
    val summary = uiState.udhaarSummary
    var selectedPersonId by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var showUdhaarExcelDialog by remember { mutableStateOf(false) }

    val selectedLedger = remember(selectedPersonId, summary.personLedgers) {
        selectedPersonId?.let { id -> summary.personLedgers.find { it.person.id == id } }
    }

    if (selectedLedger != null) {
        BackHandler { selectedPersonId = null }
        PersonLedgerDetailScreen(
            ledger = selectedLedger,
            onBack = { selectedPersonId = null },
            onAddEntry = { entryType -> onAddUdhaarEntry(entryType, selectedLedger.person) },
            onEditEntry = onEditUdhaarEntry,
            onDeletePerson = {
                onDeletePerson(selectedLedger.person.id)
                selectedPersonId = null
            },
            onFeedback = onFeedback,
            modifier = modifier
        )
        return
    }

    val filteredLedgers = remember(summary.personLedgers, searchQuery) {
        if (searchQuery.isBlank()) summary.personLedgers
        else summary.personLedgers.filter {
            it.person.fullName.contains(searchQuery, ignoreCase = true) ||
                it.person.mobileNumber.contains(searchQuery, ignoreCase = true)
        }
    }

    val personMap = remember(uiState.udhaarPersons) { uiState.udhaarPersons.associateBy { it.id } }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = s.tabUdhaar,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = s.udhaarSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = finance.mutedText
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, finance.cardBorder)
                ) {
                    IconButton(
                        onClick = { showUdhaarExcelDialog = true },
                        modifier = Modifier.testTag("udhaar_excel_export_btn")
                    ) {
                        Icon(
                            Icons.Rounded.TableChart,
                            contentDescription = s.exportExcel,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // 6 Summary Cards Dashboard
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        label = s.outstandingReceivables,
                        value = Formatters.formatInr(summary.outstandingReceivablesPaise, hideZeroDecimals = true),
                        accentColor = finance.receivable,
                        iconBg = finance.receivableBg,
                        icon = Icons.Rounded.ArrowUpward,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = s.outstandingPayables,
                        value = Formatters.formatInr(summary.outstandingPayablesPaise, hideZeroDecimals = true),
                        accentColor = finance.payable,
                        iconBg = finance.payableBg,
                        icon = Icons.Rounded.ArrowDownward,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        label = s.totalGiven,
                        value = Formatters.formatInr(summary.totalGivenPaise, hideZeroDecimals = true),
                        accentColor = finance.receivable,
                        iconBg = finance.receivableBg,
                        icon = Icons.Rounded.ArrowUpward,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = s.totalBorrowed,
                        value = Formatters.formatInr(summary.totalBorrowedPaise, hideZeroDecimals = true),
                        accentColor = finance.payable,
                        iconBg = finance.payableBg,
                        icon = Icons.Rounded.ArrowDownward,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        label = s.totalReceivedBack,
                        value = Formatters.formatInr(summary.totalReceivedBackPaise, hideZeroDecimals = true),
                        accentColor = finance.income,
                        iconBg = finance.incomeBg,
                        icon = Icons.Rounded.ArrowDownward,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = s.totalRepaid,
                        value = Formatters.formatInr(summary.totalRepaidPaise, hideZeroDecimals = true),
                        accentColor = finance.expense,
                        iconBg = finance.expenseBg,
                        icon = Icons.Rounded.ArrowUpward,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Two Prominent Action Buttons: पैसे दिए & पैसे लिए
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onAddUdhaarEntry("GIVEN", null) },
                    colors = ButtonDefaults.buttonColors(containerColor = finance.receivable),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("udhaar_given_btn")
                ) {
                    Text(s.moneyGivenBtn, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Button(
                    onClick = { onAddUdhaarEntry("BORROWED", null) },
                    colors = ButtonDefaults.buttonColors(containerColor = finance.payable),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("udhaar_borrowed_btn")
                ) {
                    Text(s.moneyBorrowedBtn, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }

        // Overdue Alerts
        if (summary.overdueReminders.isNotEmpty()) {
            item {
                SectionHeader(title = s.overduePayments)
            }
            items(summary.overdueReminders.take(3), key = { "od_${it.entry.id}" }) { rem ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedPersonId = rem.person.id },
                    shape = RoundedCornerShape(14.dp),
                    color = finance.expenseBg,
                    border = BorderStroke(1.dp, finance.expense.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = finance.expense)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rem.person.fullName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "${s.overdueByDays(rem.daysDelta)} • ${Formatters.formatDate(rem.dueDateMillis)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = finance.expense
                            )
                        }
                        Text(
                            Formatters.formatInr(rem.remainingForSidePaise, hideZeroDecimals = true),
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                            color = finance.expense
                        )
                    }
                }
            }
        }

        // Upcoming Reminders
        if (summary.upcomingReminders.isNotEmpty()) {
            item {
                SectionHeader(title = s.upcomingPayments)
            }
            items(summary.upcomingReminders.take(3), key = { "up_${it.entry.id}" }) { rem ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedPersonId = rem.person.id },
                    shape = RoundedCornerShape(14.dp),
                    color = finance.payableBg,
                    border = BorderStroke(1.dp, finance.payable.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = finance.payable)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rem.person.fullName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                if (rem.daysDelta == 0L) s.dueToday else s.dueInDays(rem.daysDelta),
                                style = MaterialTheme.typography.labelSmall,
                                color = finance.payable
                            )
                        }
                        Text(
                            Formatters.formatInr(rem.remainingForSidePaise, hideZeroDecimals = true),
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                            color = finance.payable
                        )
                    }
                }
            }
        }

        // Search Person
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(s.searchPersonHint) },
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
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("udhaar_search_input")
            )
        }

        item {
            SectionHeader(title = "${s.personWiseBalances} (${filteredLedgers.size})")
        }

        if (filteredLedgers.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.MenuBook,
                    title = s.noUdhaarTitle,
                    hint = s.noUdhaarHint
                )
            }
        } else {
            items(filteredLedgers, key = { it.person.id }) { ledger ->
                PersonLedgerCard(
                    ledger = ledger,
                    onClick = { selectedPersonId = ledger.person.id }
                )
            }
        }

        // Recent Udhaar Entries
        if (uiState.udhaarEntries.isNotEmpty()) {
            item {
                SectionHeader(title = s.recentUdhaar)
            }
            items(uiState.udhaarEntries.take(6), key = { "re_${it.id}" }) { entry ->
                val pName = personMap[entry.personId]?.fullName ?: ""
                UdhaarEntryRow(
                    entry = entry,
                    personName = pName,
                    onClick = { onEditUdhaarEntry(entry) }
                )
            }
        }
    }

    if (showUdhaarExcelDialog) {
        UdhaarExcelExportDialog(
            ledgers = summary.personLedgers,
            singlePerson = null,
            onFeedback = onFeedback,
            onDismiss = { showUdhaarExcelDialog = false }
        )
    }
}

@Composable
private fun PersonLedgerCard(
    ledger: PersonLedger,
    onClick: () -> Unit
) {
    val s = LocalStrings.current
    val finance = LocalFinanceColors.current

    val statusText: String
    val statusColor: Color
    val statusBg: Color
    val amountDisplay: String

    when {
        ledger.netBalancePaise > 0 -> {
            statusText = s.toReceive
            statusColor = finance.receivable
            statusBg = finance.receivableBg
            amountDisplay = Formatters.formatInr(ledger.netBalancePaise, hideZeroDecimals = true)
        }
        ledger.netBalancePaise < 0 -> {
            statusText = s.toPay
            statusColor = finance.payable
            statusBg = finance.payableBg
            amountDisplay = Formatters.formatInr(-ledger.netBalancePaise, hideZeroDecimals = true)
        }
        else -> {
            statusText = s.settled
            statusColor = finance.income
            statusBg = finance.incomeBg
            amountDisplay = "₹0"
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("person_ledger_card_${ledger.person.id}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (ledger.hasOverdue) finance.expense.copy(alpha = 0.55f) else finance.cardBorder
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(statusBg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = ledger.person.fullName.take(1).uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = statusColor
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = ledger.person.fullName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (ledger.person.mobileNumber.isNotBlank()) {
                    Text(
                        text = ledger.person.mobileNumber,
                        style = MaterialTheme.typography.bodySmall,
                        color = finance.mutedText
                    )
                }
                Text(
                    text = "${ledger.entries.size} ${if (s.isHindi) "प्रविष्टियाँ" else "entries"} • ${Formatters.formatShortDate(ledger.lastTransactionMillis)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = finance.mutedText
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = amountDisplay,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = JetBrainsMono,
                        fontWeight = FontWeight.Bold
                    ),
                    color = statusColor
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = statusBg
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun UdhaarEntryRow(
    entry: UdhaarEntryEntity,
    personName: String,
    onClick: () -> Unit,
    onReceiptClick: (() -> Unit)? = null
) {
    val s = LocalStrings.current
    val finance = LocalFinanceColors.current
    val kind = TransactionKind.fromCode(entry.entryType)
    val (color, bg) = when (kind) {
        TransactionKind.GIVEN -> finance.receivable to finance.receivableBg
        TransactionKind.BORROWED -> finance.payable to finance.payableBg
        TransactionKind.RECEIVED_BACK -> finance.income to finance.incomeBg
        else -> finance.expense to finance.expenseBg
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, finance.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (kind == TransactionKind.RECEIVED_BACK || kind == TransactionKind.BORROWED)
                        Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                    contentDescription = kind.label(s.isHindi),
                    tint = color,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (personName.isNotBlank()) "$personName • ${kind.label(s.isHindi)}" else kind.label(s.isHindi),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${Formatters.formatDate(entry.timestampMillis)} • ${PaymentMethod.fromCode(entry.paymentMethod).label(s.isHindi)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = finance.mutedText
                )
                if (entry.description.isNotBlank()) {
                    Text(
                        text = entry.description,
                        style = MaterialTheme.typography.labelSmall,
                        color = finance.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = Formatters.formatInr(entry.amountPaise, hideZeroDecimals = true),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = JetBrainsMono,
                        fontWeight = FontWeight.Bold
                    ),
                    color = color
                )
                if (onReceiptClick != null) {
                    IconButton(onClick = onReceiptClick) {
                        Icon(Icons.Rounded.Receipt, contentDescription = s.paymentReceipt, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonLedgerDetailScreen(
    ledger: PersonLedger,
    onBack: () -> Unit,
    onAddEntry: (String) -> Unit,
    onEditEntry: (UdhaarEntryEntity) -> Unit,
    onDeletePerson: () -> Unit,
    onFeedback: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val finance = LocalFinanceColors.current
    val context = LocalContext.current
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showPersonExcelDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = s.close)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(ledger.person.fullName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (ledger.person.mobileNumber.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Rounded.Phone, contentDescription = null, modifier = Modifier.size(14.dp), tint = finance.mutedText)
                            Text(ledger.person.mobileNumber, style = MaterialTheme.typography.bodySmall, color = finance.mutedText)
                        }
                    }
                }
                IconButton(onClick = { showDeleteConfirm = true }) {
                    Icon(Icons.Rounded.Delete, contentDescription = s.delete, tint = MaterialTheme.colorScheme.error)
                }
            }
        }

        // Balance Overview Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, finance.cardBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LedgerMiniStat(s.totalGiven, ledger.totalGivenPaise, finance.receivable, Modifier.weight(1f))
                        LedgerMiniStat(s.totalReceivedBack, ledger.totalReceivedBackPaise, finance.income, Modifier.weight(1f))
                        LedgerMiniStat(s.outstandingReceivables, ledger.receivableRemainingPaise, finance.receivable, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LedgerMiniStat(s.totalBorrowed, ledger.totalBorrowedPaise, finance.payable, Modifier.weight(1f))
                        LedgerMiniStat(s.totalRepaid, ledger.totalRepaidPaise, finance.expense, Modifier.weight(1f))
                        LedgerMiniStat(s.outstandingPayables, ledger.payableRemainingPaise, finance.payable, Modifier.weight(1f))
                    }
                    // Statement export/share/print + independent Person Excel export row
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showPersonExcelDialog = true },
                            modifier = Modifier.weight(1f).testTag("person_excel_export_btn")
                        ) {
                            Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Excel", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                val pdf = ReportExporter.generatePersonStatementPdf(context, ledger, s.isHindi)
                                ReportExporter.shareFile(context, pdf, "application/pdf", "${ledger.person.fullName} Statement")
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("PDF", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                val pdf = ReportExporter.generatePersonStatementPdf(context, ledger, s.isHindi)
                                ReportExporter.printPdfFile(context, pdf, "Statement_${ledger.person.fullName}")
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(s.print, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Quick Partial Payment Buttons
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onAddEntry("RECEIVED_BACK") },
                        colors = ButtonDefaults.buttonColors(containerColor = finance.income),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text(s.receivedBackBtn, maxLines = 1, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onAddEntry("REPAID") },
                        colors = ButtonDefaults.buttonColors(containerColor = finance.expense),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text(s.repaidBtn, maxLines = 1, fontWeight = FontWeight.Bold)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onAddEntry("GIVEN") },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text(s.moneyGivenBtn, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onAddEntry("BORROWED") },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text(s.moneyBorrowedBtn, maxLines = 1)
                    }
                }
            }
        }

        item {
            SectionHeader(title = "${s.completeHistory} (${ledger.entries.size})")
        }

        items(ledger.entries, key = { it.id }) { entry ->
            UdhaarEntryRow(
                entry = entry,
                personName = "",
                onClick = { onEditEntry(entry) },
                onReceiptClick = {
                    val remaining = if (entry.entryType == "GIVEN" || entry.entryType == "RECEIVED_BACK") {
                        ledger.receivableRemainingPaise
                    } else ledger.payableRemainingPaise
                    val receiptPdf = ReportExporter.generateReceiptPdf(
                        context = context,
                        personName = ledger.person.fullName,
                        mobile = ledger.person.mobileNumber,
                        entry = entry,
                        remainingBalancePaise = remaining,
                        isHindi = s.isHindi
                    )
                    ReportExporter.shareFile(context, receiptPdf, "application/pdf", "Payment Receipt")
                }
            )
        }
    }

    if (showDeleteConfirm) {
        ConfirmDeleteDialog(
            title = s.confirmDelete,
            message = s.confirmDeleteMsg,
            confirmLabel = s.delete,
            cancelLabel = s.cancel,
            onConfirm = {
                showDeleteConfirm = false
                onDeletePerson()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    if (showPersonExcelDialog) {
        UdhaarExcelExportDialog(
            ledgers = listOf(ledger),
            singlePerson = ledger,
            onFeedback = onFeedback,
            onDismiss = { showPersonExcelDialog = false }
        )
    }
}

@Composable
private fun LedgerMiniStat(label: String, paise: Long, color: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = LocalFinanceColors.current.mutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = Formatters.formatCompactInr(paise),
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
            color = color,
            maxLines = 1
        )
    }
}
