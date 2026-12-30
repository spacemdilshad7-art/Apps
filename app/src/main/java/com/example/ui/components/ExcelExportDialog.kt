package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AccountingEngine
import com.example.data.db.CategoryEntity
import com.example.data.db.PersonalTransactionEntity
import com.example.data.model.DateRangePreset
import com.example.data.model.PersonLedger
import com.example.export.AccountExcelExporter
import com.example.export.PersonalExcelMode
import com.example.export.ReportExporter
import com.example.export.UdhaarExcelMode
import com.example.ui.i18n.LocalStrings
import com.example.util.Formatters
import java.io.File

private const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonalExcelExportDialog(
    transactions: List<PersonalTransactionEntity>,
    categories: List<CategoryEntity>,
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    var mode by remember { mutableStateOf(PersonalExcelMode.COMPLETE) }
    var datePreset by remember { mutableStateOf(DateRangePreset.THIS_MONTH) }
    var customStart by remember { mutableStateOf<Long?>(null) }
    var customEnd by remember { mutableStateOf<Long?>(null) }
    var pendingSaveFile by remember { mutableStateOf<File?>(null) }

    val saveDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(XLSX_MIME)
    ) { uri ->
        val file = pendingSaveFile
        if (uri != null && file != null) {
            val ok = AccountExcelExporter.copyFileToUri(context, file, uri)
            onFeedback(if (ok) (if (s.isHindi) "Excel फ़ाइल सेव हो गई" else "Excel saved to phone") else "Save failed")
        }
        pendingSaveFile = null
    }

    fun generateFile(): File {
        val (start, end) = AccountingEngine.resolveDateRange(datePreset, customStart = customStart, customEnd = customEnd)
        val ranged = transactions.filter { tx ->
            (start == null || tx.timestampMillis >= start) && (end == null || tx.timestampMillis <= end)
        }
        return AccountExcelExporter.exportPersonalExcel(
            context = context,
            mode = mode,
            periodLabel = datePreset.label(s.isHindi),
            transactions = ranged,
            categories = categories,
            isHindi = s.isHindi
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (s.isHindi) "व्यक्तिगत Excel एक्सपोर्ट (.xlsx)" else "Personal Excel Export (.xlsx)",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (s.isHindi) "रिपोर्ट प्रकार चुनें" else "Select Export Type",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PersonalExcelMode.entries.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            label = { Text(m.label(s.isHindi)) }
                        )
                    }
                }
                Text(
                    if (s.isHindi) "तारीख सीमा" else "Date Range",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        DateRangePreset.ALL,
                        DateRangePreset.THIS_MONTH,
                        DateRangePreset.PREVIOUS_MONTH,
                        DateRangePreset.THIS_YEAR,
                        DateRangePreset.CUSTOM
                    ).forEach { p ->
                        FilterChip(
                            selected = datePreset == p,
                            onClick = { datePreset = p },
                            label = { Text(p.label(s.isHindi)) }
                        )
                    }
                }
                if (datePreset == DateRangePreset.CUSTOM) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showNativeDatePicker(context, customStart ?: System.currentTimeMillis()) { customStart = it } },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(customStart?.let { Formatters.formatShortDate(it) } ?: s.customStart, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { showNativeDatePicker(context, customEnd ?: System.currentTimeMillis()) { customEnd = it } },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(customEnd?.let { Formatters.formatShortDate(it) } ?: s.customEnd, maxLines = 1)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val f = generateFile()
                    pendingSaveFile = f
                    saveDocLauncher.launch(f.name)
                }) {
                    Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (s.isHindi) "सेव" else "Save")
                }
                Button(onClick = {
                    val f = generateFile()
                    ReportExporter.shareFile(context, f, XLSX_MIME, f.name)
                    onDismiss()
                }) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.share)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UdhaarExcelExportDialog(
    ledgers: List<PersonLedger>,
    singlePerson: PersonLedger? = null,
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    var mode by remember {
        mutableStateOf(if (singlePerson != null) UdhaarExcelMode.SINGLE_PERSON else UdhaarExcelMode.ALL_SEPARATE)
    }
    var datePreset by remember { mutableStateOf(DateRangePreset.ALL) }
    var customStart by remember { mutableStateOf<Long?>(null) }
    var customEnd by remember { mutableStateOf<Long?>(null) }
    var pendingSaveFile by remember { mutableStateOf<File?>(null) }

    val saveDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(XLSX_MIME)
    ) { uri ->
        val file = pendingSaveFile
        if (uri != null && file != null) {
            val ok = AccountExcelExporter.copyFileToUri(context, file, uri)
            onFeedback(if (ok) (if (s.isHindi) "Excel फ़ाइल सेव हो गई" else "Excel saved to phone") else "Save failed")
        }
        pendingSaveFile = null
    }

    fun generateFile(): File {
        val (start, end) = AccountingEngine.resolveDateRange(datePreset, customStart = customStart, customEnd = customEnd)
        val targets = if (singlePerson != null) listOf(singlePerson) else ledgers
        return AccountExcelExporter.exportUdhaarExcel(
            context = context,
            mode = if (singlePerson != null) UdhaarExcelMode.SINGLE_PERSON else mode,
            periodLabel = datePreset.label(s.isHindi),
            ledgers = targets,
            rangeStart = start,
            rangeEnd = end,
            isHindi = s.isHindi
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (singlePerson != null) {
                    "${singlePerson.person.fullName} — Excel (.xlsx)"
                } else {
                    if (s.isHindi) "उधार खाता Excel एक्सपोर्ट (.xlsx)" else "Udhaar Khata Excel Export (.xlsx)"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (singlePerson == null) {
                    Text(
                        if (s.isHindi) "एक्सपोर्ट विकल्प" else "Export Scope",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(UdhaarExcelMode.ALL_SEPARATE, UdhaarExcelMode.ALL_COMBINED).forEach { m ->
                            FilterChip(
                                selected = mode == m,
                                onClick = { mode = m },
                                label = { Text(m.label(s.isHindi)) }
                            )
                        }
                    }
                }
                Text(
                    if (s.isHindi) "तारीख सीमा" else "Date Range",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        DateRangePreset.ALL,
                        DateRangePreset.THIS_MONTH,
                        DateRangePreset.PREVIOUS_MONTH,
                        DateRangePreset.THIS_YEAR,
                        DateRangePreset.CUSTOM
                    ).forEach { p ->
                        FilterChip(
                            selected = datePreset == p,
                            onClick = { datePreset = p },
                            label = { Text(p.label(s.isHindi)) }
                        )
                    }
                }
                if (datePreset == DateRangePreset.CUSTOM) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showNativeDatePicker(context, customStart ?: System.currentTimeMillis()) { customStart = it } },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(customStart?.let { Formatters.formatShortDate(it) } ?: s.customStart, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { showNativeDatePicker(context, customEnd ?: System.currentTimeMillis()) { customEnd = it } },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(customEnd?.let { Formatters.formatShortDate(it) } ?: s.customEnd, maxLines = 1)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val f = generateFile()
                    pendingSaveFile = f
                    saveDocLauncher.launch(f.name)
                }) {
                    Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (s.isHindi) "सेव" else "Save")
                }
                Button(onClick = {
                    val f = generateFile()
                    ReportExporter.shareFile(context, f, XLSX_MIME, f.name)
                    onDismiss()
                }) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.share)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}
