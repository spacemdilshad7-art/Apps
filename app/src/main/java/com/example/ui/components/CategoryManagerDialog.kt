package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.db.CategoryEntity
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.LocalFinanceColors

@Composable
fun CategoryManagerDialog(
    categories: List<CategoryEntity>,
    onSave: (id: String?, nameEn: String, nameHi: String, type: String, iconKey: String, colorHex: Long) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    val finance = LocalFinanceColors.current
    var selectedType by remember { mutableStateOf("EXPENSE") }
    var editing by remember { mutableStateOf<CategoryEntity?>(null) }
    var showForm by remember { mutableStateOf(false) }

    val visibleCats = remember(categories, selectedType) {
        categories.filter { it.type == selectedType }
    }

    if (showForm) {
        var nameEn by remember { mutableStateOf(editing?.nameEn ?: "") }
        var nameHi by remember { mutableStateOf(editing?.nameHi ?: "") }
        var iconKey by remember { mutableStateOf(editing?.iconKey ?: "category") }
        var colorHex by remember { mutableLongStateOf(editing?.colorHex ?: CategoryIcons.paletteHexes.first()) }

        AlertDialog(
            onDismissRequest = {
                showForm = false
                editing = null
            },
            title = { Text(if (editing == null) s.addCategory else s.editCategory, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = nameEn,
                        onValueChange = { nameEn = it },
                        label = { Text(s.categoryNameEn) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = nameHi,
                        onValueChange = { nameHi = it },
                        label = { Text(s.categoryNameHi) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CategoryIcons.availableKeys.forEach { key ->
                            val selected = key == iconKey
                            Surface(
                                shape = CircleShape,
                                color = if (selected) Color(colorHex).copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
                                border = if (selected) BorderStroke(1.5.dp, Color(colorHex)) else null,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clickable { iconKey = key }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = CategoryIcons.resolve(key),
                                        contentDescription = key,
                                        tint = if (selected) Color(colorHex) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CategoryIcons.paletteHexes.forEach { hex ->
                            val selected = hex == colorHex
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .clickable { colorHex = hex },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (nameEn.trim().isNotEmpty()) {
                            onSave(editing?.id, nameEn, nameHi, selectedType, iconKey, colorHex)
                            showForm = false
                            editing = null
                        }
                    }
                ) { Text(s.save) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showForm = false
                    editing = null
                }) { Text(s.cancel) }
            }
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(s.manageCategories, fontWeight = FontWeight.Bold)
                    IconButton(onClick = {
                        editing = null
                        showForm = true
                    }) {
                        Icon(Icons.Rounded.Add, contentDescription = s.addCategory, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = selectedType == "EXPENSE",
                            onClick = { selectedType = "EXPENSE" },
                            label = { Text(s.expenseCategories, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = selectedType == "INCOME",
                            onClick = { selectedType = "INCOME" },
                            label = { Text(s.incomeCategories, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(visibleCats, key = { it.id }) { cat ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, finance.cardBorder)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(cat.colorHex).copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            CategoryIcons.resolve(cat.iconKey),
                                            contentDescription = null,
                                            tint = Color(cat.colorHex),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            if (s.isHindi) cat.nameHi else cat.nameEn,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            if (s.isHindi) cat.nameEn else cat.nameHi,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = finance.mutedText
                                        )
                                    }
                                    IconButton(onClick = {
                                        editing = cat
                                        showForm = true
                                    }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = s.edit, modifier = Modifier.size(18.dp))
                                    }
                                    if (!cat.isDefault) {
                                        IconButton(onClick = { onDelete(cat.id) }) {
                                            Icon(
                                                Icons.Rounded.Delete,
                                                contentDescription = s.delete,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text(s.close) }
            }
        )
    }
}
