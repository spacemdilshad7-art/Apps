package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.db.BillAttachmentEntity
import com.example.data.db.CategoryEntity
import com.example.data.db.PersonalTransactionEntity
import com.example.ocr.AttachmentStorage
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.LocalFinanceColors
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun BillPreviewDialog(
    attachment: BillAttachmentEntity,
    onDelete: (() -> Unit)? = null,
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val isPdf = attachment.mimeType.contains("pdf", true) || attachment.localFilePath.endsWith(".pdf", true)
    var pdfBitmaps by remember(attachment.localFilePath) { mutableStateOf<List<Bitmap>>(emptyList()) }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(attachment.mimeType)
    ) { uri ->
        if (uri != null) {
            val ok = AttachmentStorage.saveAttachmentToUri(context, attachment, uri)
            onFeedback(if (ok) (if (s.isHindi) "बिल सेव हो गया" else "Bill saved to phone") else "Save failed")
        }
    }

    LaunchedEffect(attachment.localFilePath, isPdf) {
        if (isPdf) {
            pdfBitmaps = withContext(Dispatchers.IO) {
                try {
                    val file = File(attachment.localFilePath)
                    if (!file.exists()) return@withContext emptyList()
                    buildList {
                        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                            PdfRenderer(pfd).use { renderer ->
                                val count = minOf(renderer.pageCount, 5)
                                for (i in 0 until count) {
                                    renderer.openPage(i).use { page ->
                                        val bmp = Bitmap.createBitmap(
                                            (page.width * 1.6f).toInt().coerceAtLeast(1),
                                            (page.height * 1.6f).toInt().coerceAtLeast(1),
                                            Bitmap.Config.ARGB_8888
                                        )
                                        bmp.eraseColor(android.graphics.Color.WHITE)
                                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                        add(bmp)
                                    }
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = attachment.extractedMerchant.ifBlank { attachment.originalFileName },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = s.close)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val file = File(attachment.localFilePath)
                if (!file.exists()) {
                    Text(if (s.isHindi) "बिल फ़ाइल उपलब्ध नहीं है।" else "Bill file not found on device.")
                } else if (isPdf) {
                    if (pdfBitmaps.isEmpty()) {
                        Text(if (s.isHindi) "PDF लोड हो रहा है..." else "Rendering PDF preview...")
                    } else {
                        pdfBitmaps.forEach { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = attachment.originalFileName,
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        }
                    }
                } else {
                    AsyncImage(
                        model = file,
                        contentDescription = attachment.originalFileName,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                    )
                }

                // Metadata strip
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            "${attachment.originalFileName} • ${Formatters.formatFileSize(attachment.fileSizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (attachment.extractedBillNumber.isNotBlank()) {
                            Text("Bill #: ${attachment.extractedBillNumber}", style = MaterialTheme.typography.labelSmall)
                        }
                        if (attachment.extractedTaxPaise > 0L) {
                            Text("Tax/GST: ${Formatters.formatInr(attachment.extractedTaxPaise)}", style = MaterialTheme.typography.labelSmall)
                        }
                        Text(
                            "OCR: ${attachment.ocrStatus} (${attachment.ocrConfidence})",
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalFinanceColors.current.mutedText
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { AttachmentStorage.shareAttachment(context, attachment) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.share, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { saveLauncher.launch(attachment.originalFileName) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (s.isHindi) "सेव" else "Save", maxLines = 1)
                    }
                }
                if (onDelete != null) {
                    OutlinedButton(
                        onClick = onDelete,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.delete, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(s.close) }
        }
    )
}

@Composable
fun BillsManagerDialog(
    attachments: List<BillAttachmentEntity>,
    transactions: List<PersonalTransactionEntity>,
    categories: List<CategoryEntity>,
    onDeleteAttachment: (BillAttachmentEntity) -> Unit,
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    val finance = LocalFinanceColors.current
    var query by remember { mutableStateOf("") }
    var previewing by remember { mutableStateOf<BillAttachmentEntity?>(null) }

    val txMap = remember(transactions) { transactions.associateBy { it.id } }
    val catMap = remember(categories) { categories.associateBy { it.id } }

    val filtered = remember(attachments, txMap, catMap, query) {
        if (query.isBlank()) attachments
        else attachments.filter { att ->
            val tx = txMap[att.transactionId]
            val cat = tx?.let { catMap[it.categoryId] }
            val dateStr = tx?.let { Formatters.formatDate(it.timestampMillis) } ?: Formatters.formatDate(att.createdAt)
            val amtStr = tx?.let { Formatters.formatPaiseForInput(it.amountPaise) } ?: ""
            att.extractedMerchant.contains(query, ignoreCase = true) ||
                att.extractedBillNumber.contains(query, ignoreCase = true) ||
                att.originalFileName.contains(query, ignoreCase = true) ||
                att.extractedText.contains(query, ignoreCase = true) ||
                dateStr.contains(query, ignoreCase = true) ||
                amtStr.contains(query, ignoreCase = true) ||
                (cat?.nameEn?.contains(query, ignoreCase = true) == true) ||
                (cat?.nameHi?.contains(query, ignoreCase = true) == true) ||
                (tx?.merchantName?.contains(query, ignoreCase = true) == true) ||
                (tx?.billNumber?.contains(query, ignoreCase = true) == true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (s.isHindi) "अपलोड किए गए बिल (${filtered.size})" else "Uploaded Bills (${filtered.size})",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            if (s.isHindi) "नाम, राशि, तारीख, श्रेणी, बिल नं..."
                            else "Merchant, amount, date, category, bill #..."
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (filtered.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Rounded.ReceiptLong,
                        title = if (s.isHindi) "कोई बिल नहीं मिला" else "No bills found",
                        hint = if (s.isHindi) "खर्च या आय जोड़ते समय बिल अपलोड करें।" else "Use Scan Bill & Auto Fill when adding income or expenses."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.id }) { att ->
                            val tx = txMap[att.transactionId]
                            val cat = tx?.let { catMap[it.categoryId] }
                            val isPdf = att.mimeType.contains("pdf", true)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, finance.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { previewing = att }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.surface),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isPdf) {
                                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = "PDF", tint = MaterialTheme.colorScheme.error)
                                        } else {
                                            AsyncImage(
                                                model = File(att.localFilePath),
                                                contentDescription = att.originalFileName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(48.dp)
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = att.extractedMerchant.ifBlank { tx?.description ?: att.originalFileName },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                cat?.let { append(if (s.isHindi) it.nameHi else it.nameEn).append(" • ") }
                                                append(tx?.let { Formatters.formatDate(it.timestampMillis) } ?: Formatters.formatDate(att.createdAt))
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = finance.mutedText,
                                            maxLines = 1
                                        )
                                        if (att.extractedBillNumber.isNotBlank()) {
                                            Text("Bill #${att.extractedBillNumber}", style = MaterialTheme.typography.labelSmall, color = finance.mutedText)
                                        }
                                    }
                                    if (tx != null) {
                                        Text(
                                            Formatters.formatInr(tx.amountPaise, hideZeroDecimals = true),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (tx.type == "INCOME") finance.income else finance.expense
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

    previewing?.let { att ->
        BillPreviewDialog(
            attachment = att,
            onDelete = {
                onDeleteAttachment(att)
                previewing = null
            },
            onFeedback = onFeedback,
            onDismiss = { previewing = null }
        )
    }
}
