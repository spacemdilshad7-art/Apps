package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.CategoryEntity
import com.example.data.db.PersonalTransactionEntity
import com.example.data.model.CombinedTransaction
import com.example.data.model.PaymentMethod
import com.example.data.model.TransactionKind
import com.example.ui.AppUiState
import com.example.ui.components.CategoryDonutChart
import com.example.ui.components.CategoryIcons
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.IncomeExpenseBarChart
import com.example.ui.components.MetricCard
import com.example.ui.components.PersonalExcelExportDialog
import com.example.ui.components.BillsManagerDialog
import com.example.ui.components.SectionHeader
import com.example.ui.components.TransactionRow
import com.example.data.db.BillAttachmentEntity
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalFinanceColors
import com.example.util.Formatters

@Composable
fun SelfExpensesScreen(
    uiState: AppUiState,
    onAddExpense: () -> Unit,
    onAddIncome: () -> Unit,
    onEditTransaction: (PersonalTransactionEntity) -> Unit,
    onManageCategories: () -> Unit,
    onDeleteAttachment: (BillAttachmentEntity) -> Unit = {},
    onFeedback: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val finance = LocalFinanceColors.current
    val summary = uiState.personalSummary

    var showAll by remember { mutableStateOf(false) }
    var showExcelDialog by remember { mutableStateOf(false) }
    var showBillsManager by remember { mutableStateOf(false) }
    var chartMode by remember { mutableStateOf("7D") }
    var searchQuery by remember { mutableStateOf("") }
    var filterType by remember { mutableStateOf("ALL") } // ALL, EXPENSE, INCOME
    var filterCategoryId by remember { mutableStateOf<String?>(null) }

    val categoryMap = remember(uiState.categories) { uiState.categories.associateBy { it.id } }

    val personalCombined = remember(
        uiState.personalTransactions,
        categoryMap,
        s.isHindi,
        searchQuery,
        filterType,
        filterCategoryId
    ) {
        uiState.personalTransactions
            .filter { tx ->
                (filterType == "ALL" || tx.type == filterType) &&
                    (filterCategoryId == null || tx.categoryId == filterCategoryId) &&
                    (searchQuery.isBlank() ||
                        tx.description.contains(searchQuery, ignoreCase = true) ||
                        tx.notes.contains(searchQuery, ignoreCase = true) ||
                        (categoryMap[tx.categoryId]?.let {
                            it.nameEn.contains(searchQuery, ignoreCase = true) ||
                                it.nameHi.contains(searchQuery, ignoreCase = true)
                        } == true))
            }
            .map { tx ->
                val cat = categoryMap[tx.categoryId]
                val kind = if (tx.type == "INCOME") TransactionKind.INCOME else TransactionKind.EXPENSE
                CombinedTransaction(
                    id = "p_${tx.id}",
                    kind = kind,
                    amountPaise = tx.amountPaise,
                    timestampMillis = tx.timestampMillis,
                    paymentMethod = PaymentMethod.fromCode(tx.paymentMethod),
                    title = tx.description.ifBlank {
                        cat?.let { if (s.isHindi) it.nameHi else it.nameEn } ?: kind.label(s.isHindi)
                    },
                    personName = null,
                    category = cat,
                    description = tx.description,
                    notes = tx.notes,
                    sourcePersonal = tx
                )
            }
    }

    val displayedList = if (showAll) personalCombined else personalCombined.take(8)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = s.appName,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = s.selfSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = finance.mutedText
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, finance.cardBorder)
                    ) {
                        IconButton(
                            onClick = { showBillsManager = true },
                            modifier = Modifier.testTag("bills_manager_btn")
                        ) {
                            Icon(
                                Icons.Rounded.ReceiptLong,
                                contentDescription = if (s.isHindi) "अपलोड बिल" else "Bills Gallery",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, finance.cardBorder)
                    ) {
                        IconButton(
                            onClick = { showExcelDialog = true },
                            modifier = Modifier.testTag("self_excel_export_btn")
                        ) {
                            Icon(
                                Icons.Rounded.TableChart,
                                contentDescription = s.exportExcel,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, finance.cardBorder)
                    ) {
                        IconButton(
                            onClick = onManageCategories,
                            modifier = Modifier.testTag("manage_categories_btn")
                        ) {
                            Icon(
                                Icons.Rounded.Category,
                                contentDescription = s.manageCategories,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // Hero Personal Balance Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(finance.heroStart, finance.heroEnd)
                        )
                    )
                    .padding(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = s.availableBalance,
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.AccountBalanceWallet,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Text(
                        text = Formatters.formatInr(summary.availableBalancePaise),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color.White
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HeroStatPill(
                            label = s.thisMonthIncome,
                            value = Formatters.formatCompactInr(summary.monthIncomePaise),
                            accent = Color(0xFF7AF2BD),
                            modifier = Modifier.weight(1f)
                        )
                        HeroStatPill(
                            label = s.thisMonthExpense,
                            value = Formatters.formatCompactInr(summary.monthExpensePaise),
                            accent = Color(0xFFFFB4B4),
                            modifier = Modifier.weight(1f)
                        )
                        HeroStatPill(
                            label = s.monthlySavings,
                            value = Formatters.formatCompactInr(summary.monthlySavingsPaise),
                            accent = Color(0xFFFDE68A),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onAddExpense,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFFFEFEF),
                                contentColor = Color(0xFFB42318)
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("quick_add_expense_btn")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(s.addExpense, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        Button(
                            onClick = onAddIncome,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF1EB980),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("quick_add_income_btn")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(s.addIncome, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Strict Accounting Separation Note
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = s.separationNotice,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        // 2x2 Summary Cards: Today & All-Time
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        label = s.todayIncome,
                        value = Formatters.formatInr(summary.todayIncomePaise, hideZeroDecimals = true),
                        accentColor = finance.income,
                        iconBg = finance.incomeBg,
                        icon = Icons.Rounded.ArrowDownward,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = s.todayExpense,
                        value = Formatters.formatInr(summary.todayExpensePaise, hideZeroDecimals = true),
                        accentColor = finance.expense,
                        iconBg = finance.expenseBg,
                        icon = Icons.Rounded.ArrowUpward,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        label = s.totalIncome,
                        value = Formatters.formatInr(summary.totalIncomePaise, hideZeroDecimals = true),
                        accentColor = finance.income,
                        iconBg = finance.incomeBg,
                        icon = Icons.Rounded.TrendingUp,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = s.totalExpense,
                        value = Formatters.formatInr(summary.totalExpensePaise, hideZeroDecimals = true),
                        accentColor = finance.expense,
                        iconBg = finance.expenseBg,
                        icon = Icons.Rounded.TrendingDown,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        label = "${s.weeklySummary} (${if (s.isHindi) "खर्च" else "Exp"})",
                        value = Formatters.formatInr(summary.weekExpensePaise, hideZeroDecimals = true),
                        accentColor = finance.expense,
                        iconBg = finance.expenseBg,
                        icon = Icons.Rounded.TrendingDown,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = s.monthlySavings,
                        value = Formatters.formatInr(summary.monthlySavingsPaise, hideZeroDecimals = true),
                        accentColor = if (summary.monthlySavingsPaise >= 0) finance.income else finance.expense,
                        iconBg = if (summary.monthlySavingsPaise >= 0) finance.incomeBg else finance.expenseBg,
                        icon = Icons.Rounded.Savings,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Income vs Expense Chart
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, finance.cardBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = s.incomeVsExpenseChart,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = chartMode == "7D",
                                onClick = { chartMode = "7D" },
                                label = { Text(s.days7) }
                            )
                            FilterChip(
                                selected = chartMode == "6M",
                                onClick = { chartMode = "6M" },
                                label = { Text(s.months6) }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    IncomeExpenseBarChart(
                        data = if (chartMode == "7D") summary.last7DaysTrend else summary.last6MonthsTrend,
                        incomeLabel = s.totalIncome,
                        expenseLabel = s.totalExpense
                    )
                }
            }
        }

        // Category Breakdown Donut Chart + Top list
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, finance.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = s.categoryBreakdown,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    CategoryDonutChart(
                        items = summary.categoryBreakdown,
                        totalExpensePaise = summary.monthExpensePaise,
                        isHindi = s.isHindi,
                        centerSubtitle = if (s.isHindi) "इस माह" else "This month"
                    )
                    if (summary.categoryBreakdown.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            summary.categoryBreakdown.take(4).forEach { spend ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            if (s.isHindi) spend.category.nameHi else spend.category.nameEn,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            Formatters.formatInr(spend.totalPaise, hideZeroDecimals = true),
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { (spend.percentage / 100f).coerceIn(0f, 1f) },
                                        color = Color(spend.category.colorHex),
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Recent Transactions Header + Search/Filter toggle
        item {
            SectionHeader(
                title = if (showAll) s.viewAllExpenses else s.recentTransactions,
                actionLabel = if (showAll) s.close else s.viewAllExpenses,
                onAction = { showAll = !showAll }
            )
        }

        if (showAll) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = filterType == "ALL",
                            onClick = { filterType = "ALL" },
                            label = { Text(s.all) }
                        )
                        FilterChip(
                            selected = filterType == "EXPENSE",
                            onClick = { filterType = "EXPENSE" },
                            label = { Text(if (s.isHindi) "खर्च" else "Expenses") }
                        )
                        FilterChip(
                            selected = filterType == "INCOME",
                            onClick = { filterType = "INCOME" },
                            label = { Text(if (s.isHindi) "आय" else "Income") }
                        )
                        uiState.categories.filter { filterType == "ALL" || it.type == filterType }.take(8).forEach { cat ->
                            FilterChip(
                                selected = filterCategoryId == cat.id,
                                onClick = { filterCategoryId = if (filterCategoryId == cat.id) null else cat.id },
                                leadingIcon = {
                                    Icon(
                                        CategoryIcons.resolve(cat.iconKey),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(if (s.isHindi) cat.nameHi else cat.nameEn, maxLines = 1) }
                            )
                        }
                    }
                }
            }
        }

        if (displayedList.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.AccountBalanceWallet,
                    title = s.noPersonalTxTitle,
                    hint = s.noPersonalTxHint
                )
            }
        } else {
            items(displayedList, key = { it.id }) { tx ->
                TransactionRow(
                    tx = tx,
                    onClick = { tx.sourcePersonal?.let(onEditTransaction) }
                )
            }
        }
    }

    if (showExcelDialog) {
        PersonalExcelExportDialog(
            transactions = uiState.personalTransactions,
            categories = uiState.categories,
            onFeedback = onFeedback,
            onDismiss = { showExcelDialog = false }
        )
    }

    if (showBillsManager) {
        BillsManagerDialog(
            attachments = uiState.billAttachments,
            transactions = uiState.personalTransactions,
            categories = uiState.categories,
            onDeleteAttachment = onDeleteAttachment,
            onFeedback = onFeedback,
            onDismiss = { showBillsManager = false }
        )
    }
}

@Composable
private fun HeroStatPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.11f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.Bold
            ),
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
