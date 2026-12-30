package com.example.ui.components

import android.Manifest
import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.data.db.BillAttachmentEntity
import com.example.data.db.CategoryEntity
import com.example.data.db.PersonalTransactionEntity
import com.example.data.db.UdhaarEntryEntity
import com.example.data.db.UdhaarPersonEntity
import com.example.data.model.PaymentMethod
import com.example.ocr.AttachmentStorage
import com.example.ocr.BillOcrEngine
import com.example.ocr.BillOcrResult
import com.example.ocr.OcrConfidence
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.LocalFinanceColors
import com.example.util.Formatters
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.UUID

fun showNativeDatePicker(context: android.content.Context, initialMillis: Long, onPicked: (Long) -> Unit) {
    val cal = Calendar.getInstance().apply { timeInMillis = initialMillis }
    DatePickerDialog(
        context,
        { _, year, month, day ->
            val updated = Calendar.getInstance().apply {
                timeInMillis = initialMillis
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month)
                set(Calendar.DAY_OF_MONTH, day)
            }
            onPicked(updated.timeInMillis)
        },
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH),
        cal.get(Calendar.DAY_OF_MONTH)
    ).show()
}

fun showNativeTimePicker(context: android.content.Context, initialMillis: Long, onPicked: (Long) -> Unit) {
    val cal = Calendar.getInstance().apply { timeInMillis = initialMillis }
    TimePickerDialog(
        context,
        { _, hour, minute ->
            val updated = Calendar.getInstance().apply {
                timeInMillis = initialMillis
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
            }
            onPicked(updated.timeInMillis)
        },
        cal.get(Calendar.HOUR_OF_DAY),
        cal.get(Calendar.MINUTE),
        false
    ).show()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PersonalTransactionSheet(
    initialType: String,
    existing: PersonalTransactionEntity? = null,
    existingAttachments: List<BillAttachmentEntity> = emptyList(),
    categories: List<CategoryEntity>,
    onSave: (
        existingId: String?,
        type: String,
        amountPaise: Long,
        categoryId: String,
        paymentMethod: String,
        timestampMillis: Long,
        description: String,
        notes: String,
        merchantName: String,
        billNumber: String,
        taxPaise: Long,
        ocrStatus: String,
        pendingAttachments: List<BillAttachmentEntity>,
        removedAttachmentIds: List<String>
    ) -> Unit,
    onDelete: ((String) -> Unit)? = null,
    onFeedback: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    val finance = LocalFinanceColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var type by remember { mutableStateOf(existing?.type ?: initialType) }
    val filteredCats = remember(categories, type) { categories.filter { it.type == type } }
    var selectedCategoryId by remember(type, categories) {
        mutableStateOf(
            existing?.categoryId?.takeIf { id -> filteredCats.any { it.id == id } }
                ?: filteredCats.firstOrNull()?.id
                ?: ""
        )
    }
    var amountText by remember { mutableStateOf(existing?.let { Formatters.formatPaiseForInput(it.amountPaise) } ?: "") }
    var paymentMethod by remember { mutableStateOf(existing?.paymentMethod ?: PaymentMethod.UPI.code) }
    var timestamp by remember { mutableLongStateOf(existing?.timestampMillis ?: System.currentTimeMillis()) }
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var merchantName by remember { mutableStateOf(existing?.merchantName ?: "") }
    var billNumber by remember { mutableStateOf(existing?.billNumber ?: "") }
    var taxText by remember { mutableStateOf(existing?.taxPaise?.takeIf { it > 0L }?.let { Formatters.formatPaiseForInput(it) } ?: "") }
    var ocrStatus by remember { mutableStateOf(existing?.ocrStatus ?: "NONE") }
    var ocrResult by remember { mutableStateOf<BillOcrResult?>(null) }
    var isScanning by remember { mutableStateOf(false) }
    var amountError by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var previewingAttachment by remember { mutableStateOf<BillAttachmentEntity?>(null) }

    val attachmentsList = remember { mutableStateListOf<BillAttachmentEntity>().apply { addAll(existingAttachments) } }
    val newlyAddedAttachments = remember { mutableStateListOf<BillAttachmentEntity>() }
    val removedAttachmentIds = remember { mutableStateListOf<String>() }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    fun processUploadedBill(sourceUri: Uri, preferredMime: String? = null) {
        scope.launch {
            isScanning = true
            try {
                val (savedFile, originalName, mime) = withContext(Dispatchers.IO) {
                    AttachmentStorage.copyUriToPrivateStorage(context, sourceUri, preferredMime)
                }
                val result = BillOcrEngine.extractFromFile(context, savedFile, mime, type)
                val attachment = BillAttachmentEntity(
                    id = UUID.randomUUID().toString(),
                    transactionId = existing?.id ?: "",
                    transactionScope = "PERSONAL",
                    localFilePath = savedFile.absolutePath,
                    originalFileName = originalName,
                    mimeType = mime,
                    fileSizeBytes = savedFile.length(),
                    extractedText = result.rawText.take(4000),
                    extractedMerchant = result.merchantName,
                    extractedBillNumber = result.billNumber,
                    extractedTaxPaise = result.taxAmountPaise,
                    ocrConfidence = result.overallConfidence.name,
                    ocrStatus = "VERIFIED"
                )
                attachmentsList.add(attachment)
                newlyAddedAttachments.add(attachment)
                ocrResult = result
                ocrStatus = "VERIFIED"

                // Auto-fill fields into EDITABLE form (never auto-saves!)
                result.totalAmountPaise?.let { amountText = Formatters.formatPaiseForInput(it) }
                if (result.merchantName.isNotBlank()) merchantName = result.merchantName
                if (result.billNumber.isNotBlank()) billNumber = result.billNumber
                if (result.taxAmountPaise > 0L) taxText = Formatters.formatPaiseForInput(result.taxAmountPaise)
                result.dateMillis?.let { timestamp = it }
                result.paymentMethodCode?.let { paymentMethod = it }
                result.suggestedCategoryId?.let { suggested ->
                    if (filteredCats.any { it.id == suggested }) {
                        selectedCategoryId = suggested
                    }
                }
                if (description.isBlank() && result.description.isNotBlank()) {
                    description = result.description
                }
                if (notes.isBlank() && result.itemDetails.isNotBlank()) {
                    notes = result.itemDetails
                }
                amountError = null
                onFeedback(
                    if (s.isHindi) "बिल स्कैन हुआ। कृपया जांचकर सेव करें।"
                    else "Bill scanned! Review highlighted fields before saving."
                )
            } catch (e: Exception) {
                onFeedback(
                    if (s.isHindi) "बिल स्कैन विफल: कृपया मैनुअल रूप से दर्ज करें।"
                    else "Could not read bill automatically. You can enter details manually."
                )
            } finally {
                isScanning = false
            }
        }
    }

    // 1. Camera Launcher (Take Photo)
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraFile
        if (success && file != null && file.exists()) {
            processUploadedBill(Uri.fromFile(file), "image/jpeg")
        }
        pendingCameraUri = null
        pendingCameraFile = null
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val (file, uri) = AttachmentStorage.tempCameraFile(context)
            pendingCameraFile = file
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        } else {
            onFeedback(if (s.isHindi) "कैमरा अनुमति आवश्यक है" else "Camera permission denied")
        }
    }

    // 2. Gallery Image Picker (Zero-permission Android Photo Picker)
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { processUploadedBill(it, null) }
    }

    // 3. PDF Picker (SAF OpenDocument)
    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { processUploadedBill(it, "application/pdf") }
    }

    // 4. ML Kit Document Scanner Launcher (with fallback to Camera)
    val scannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        if (activityResult.resultCode == Activity.RESULT_OK) {
            val result = GmsDocumentScanningResult.fromActivityResultIntent(activityResult.data)
            result?.pages?.firstOrNull()?.imageUri?.let { uri ->
                processUploadedBill(uri, "image/jpeg")
            } ?: result?.pdf?.uri?.let { pdfUri ->
                processUploadedBill(pdfUri, "application/pdf")
            }
        }
    }

    fun launchCamera() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            val (file, uri) = AttachmentStorage.tempCameraFile(context)
            pendingCameraFile = file
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun launchDocumentScanner() {
        val activity = context as? Activity
        if (activity == null) {
            launchCamera()
            return
        }
        try {
            val options = GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setPageLimit(3)
                .setResultFormats(
                    GmsDocumentScannerOptions.RESULT_FORMAT_JPEG,
                    GmsDocumentScannerOptions.RESULT_FORMAT_PDF
                )
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE)
                .build()
            GmsDocumentScanning.getClient(options)
                .getStartScanIntent(activity)
                .addOnSuccessListener { intentSender ->
                    scannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                }
                .addOnFailureListener {
                    // Graceful fallback to normal camera if Play Services scanner unavailable
                    launchCamera()
                }
        } catch (_: Exception) {
            launchCamera()
        }
    }

    val amberBorder = finance.payable

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (type == "EXPENSE") {
                        if (existing == null) s.addExpense else "${s.edit} • ${s.addExpense}"
                    } else {
                        if (existing == null) s.addIncome else "${s.edit} • ${s.addIncome}"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (existing != null && onDelete != null) {
                    IconButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.testTag("delete_personal_tx_btn")
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = s.delete, tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            // Type toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilterChip(
                    selected = type == "EXPENSE",
                    onClick = { type = "EXPENSE" },
                    label = { Text(s.addExpense) },
                    modifier = Modifier.weight(1f).testTag("type_expense_chip")
                )
                FilterChip(
                    selected = type == "INCOME",
                    onClick = { type = "INCOME" },
                    label = { Text(s.addIncome) },
                    modifier = Modifier.weight(1f).testTag("type_income_chip")
                )
            }

            // Scan Bill & Auto Fill Card (4 Real Options!)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.DocumentScanner, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (s.isHindi) "बिल स्कैन करें और ऑटो भरें (OCR)" else "Scan Bill & Auto Fill (Offline OCR)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        if (isScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = { launchCamera() }, enabled = !isScanning, modifier = Modifier.testTag("bill_camera_btn")) {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (s.isHindi) "कैमरा" else "Camera", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            enabled = !isScanning,
                            modifier = Modifier.testTag("bill_gallery_btn")
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (s.isHindi) "गैलरी" else "Gallery", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { pdfLauncher.launch(arrayOf("application/pdf")) },
                            enabled = !isScanning,
                            modifier = Modifier.testTag("bill_pdf_btn")
                        ) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("PDF", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { launchDocumentScanner() },
                            enabled = !isScanning,
                            modifier = Modifier.testTag("bill_scan_doc_btn")
                        ) {
                            Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (s.isHindi) "स्कैन डॉक" else "Scan Doc", maxLines = 1)
                        }
                    }

                    // Attachment thumbnails strip
                    if (attachmentsList.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            attachmentsList.forEach { att ->
                                val isPdf = att.mimeType.contains("pdf", true)
                                Box(modifier = Modifier.size(64.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, finance.cardBorder),
                                        modifier = Modifier
                                            .size(60.dp)
                                            .align(Alignment.BottomStart)
                                            .clickable { previewingAttachment = att }
                                    ) {
                                        if (isPdf) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = "PDF", tint = MaterialTheme.colorScheme.error)
                                            }
                                        } else {
                                            AsyncImage(
                                                model = File(att.localFilePath),
                                                contentDescription = att.originalFileName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(60.dp)
                                            )
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .align(Alignment.TopEnd)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.error)
                                            .clickable {
                                                attachmentsList.remove(att)
                                                newlyAddedAttachments.remove(att)
                                                if (existingAttachments.any { it.id == att.id }) {
                                                    removedAttachmentIds.add(att.id)
                                                } else {
                                                    AttachmentStorage.deleteFileQuietly(att.localFilePath)
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = s.delete, tint = Color.White, modifier = Modifier.size(13.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // OCR Review Banner (Mandatory confirmation!)
            ocrResult?.let { res ->
                val isLow = res.amountConfidence == OcrConfidence.LOW || res.dateConfidence == OcrConfidence.LOW || res.merchantConfidence == OcrConfidence.LOW
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isLow) finance.payableBg else finance.incomeBg,
                    border = BorderStroke(1.dp, if (isLow) finance.payable else finance.income)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = if (isLow) finance.payable else finance.income, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (isLow) {
                                if (s.isHindi) "कुछ जानकारी कम सटीक मिली। पीले बॉक्स वाली फ़ील्ड जाँचकर 'Confirm & Save' दबाएँ।"
                                else "Low-confidence OCR fields highlighted in amber. Please verify before tapping Confirm & Save."
                            } else {
                                if (s.isHindi) "OCR विवरण भर दिए गए हैं। पुष्टि के लिए जांचें और सेव करें।"
                                else "OCR fields extracted! Review and edit if needed before confirming."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            val amountLowConf = ocrResult?.amountConfidence == OcrConfidence.LOW
            OutlinedTextField(
                value = amountText,
                onValueChange = {
                    amountText = it
                    amountError = null
                },
                label = { Text(s.amount) },
                isError = amountError != null,
                supportingText = amountError?.let { { Text(it) } }
                    ?: if (amountLowConf) { { Text(if (s.isHindi) "राशि जांचें" else "Verify amount", color = amberBorder) } } else null,
                colors = if (amountLowConf) OutlinedTextFieldDefaults.colors(unfocusedBorderColor = amberBorder, focusedBorderColor = amberBorder) else OutlinedTextFieldDefaults.colors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("personal_amount_input")
            )

            // Merchant / Payer & Bill Number (OCR extracted or manual)
            val merchLowConf = ocrResult?.merchantConfidence == OcrConfidence.LOW
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = merchantName,
                    onValueChange = { merchantName = it },
                    label = { Text(if (type == "INCOME") (if (s.isHindi) "कंपनी / दाता" else "Payer / Company") else (if (s.isHindi) "दुकान / मर्चेंट" else "Merchant / Shop")) },
                    colors = if (merchLowConf) OutlinedTextFieldDefaults.colors(unfocusedBorderColor = amberBorder, focusedBorderColor = amberBorder) else OutlinedTextFieldDefaults.colors(),
                    singleLine = true,
                    modifier = Modifier.weight(1.2f)
                )
                OutlinedTextField(
                    value = billNumber,
                    onValueChange = { billNumber = it },
                    label = { Text(if (type == "INCOME") (if (s.isHindi) "रसीद नं." else "Receipt #") else (if (s.isHindi) "बिल नं." else "Bill #")) },
                    singleLine = true,
                    modifier = Modifier.weight(0.8f)
                )
            }

            // Category selector
            Text(s.category, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filteredCats.forEach { cat ->
                    val selected = cat.id == selectedCategoryId
                    val tint = Color(cat.colorHex)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) tint.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) tint else finance.cardBorder),
                        modifier = Modifier.clickable { selectedCategoryId = cat.id }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(CategoryIcons.resolve(cat.iconKey), contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                            Text(if (s.isHindi) cat.nameHi else cat.nameEn, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            // Date & Time
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val dateLowConf = ocrResult?.dateConfidence == OcrConfidence.LOW
                OutlinedButton(
                    onClick = { showNativeDatePicker(context, timestamp) { timestamp = it } },
                    border = if (dateLowConf) BorderStroke(1.5.dp, amberBorder) else ButtonDefaults.outlinedButtonBorder(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.CalendarToday, contentDescription = s.date, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(Formatters.formatDate(timestamp), maxLines = 1)
                }
                OutlinedButton(
                    onClick = { showNativeTimePicker(context, timestamp) { timestamp = it } },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = s.time, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(Formatters.formatTime(timestamp), maxLines = 1)
                }
            }

            // Payment methods
            Text(s.paymentMethod, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PaymentMethod.entries.forEach { method ->
                    FilterChip(
                        selected = paymentMethod == method.code,
                        onClick = { paymentMethod = method.code },
                        label = { Text(method.label(s.isHindi)) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(s.description) },
                    singleLine = true,
                    modifier = Modifier.weight(1.4f).testTag("personal_desc_input")
                )
                OutlinedTextField(
                    value = taxText,
                    onValueChange = { taxText = it },
                    label = { Text("GST/Tax ₹") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(0.7f)
                )
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("${s.notes} (${s.optional})") },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(s.cancel)
                }
                Button(
                    onClick = {
                        val paise = Formatters.parseRupeesToPaise(amountText)
                        if (paise == null) {
                            amountError = s.invalidAmount
                            return@Button
                        }
                        if (selectedCategoryId.isBlank()) return@Button
                        val taxPaise = Formatters.parseRupeesToPaise(taxText) ?: 0L
                        onSave(
                            existing?.id,
                            type,
                            paise,
                            selectedCategoryId,
                            paymentMethod,
                            timestamp,
                            description,
                            notes,
                            merchantName,
                            billNumber,
                            taxPaise,
                            ocrStatus,
                            newlyAddedAttachments.toList(),
                            removedAttachmentIds.toList()
                        )
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (type == "INCOME") finance.income else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("save_personal_tx_btn")
                ) {
                    Text(
                        if (ocrResult != null) (if (s.isHindi) "पुष्टि और सेव करें" else "Confirm & Save") else s.save,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showDeleteConfirm && existing != null && onDelete != null) {
        ConfirmDeleteDialog(
            title = s.confirmDelete,
            message = s.confirmDeleteMsg,
            confirmLabel = s.delete,
            cancelLabel = s.cancel,
            onConfirm = {
                onDelete(existing.id)
                showDeleteConfirm = false
                onDismiss()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    previewingAttachment?.let { att ->
        BillPreviewDialog(
            attachment = att,
            onDelete = {
                attachmentsList.remove(att)
                newlyAddedAttachments.remove(att)
                if (existingAttachments.any { it.id == att.id }) {
                    removedAttachmentIds.add(att.id)
                } else {
                    AttachmentStorage.deleteFileQuietly(att.localFilePath)
                }
                previewingAttachment = null
            },
            onFeedback = onFeedback,
            onDismiss = { previewingAttachment = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UdhaarEntrySheet(
    initialEntryType: String,
    presetPerson: UdhaarPersonEntity? = null,
    existing: UdhaarEntryEntity? = null,
    existingPersons: List<UdhaarPersonEntity>,
    onSave: (
        existingEntryId: String?,
        existingPersonId: String?,
        personName: String,
        mobileNumber: String,
        entryType: String,
        amountPaise: Long,
        timestampMillis: Long,
        expectedDueDateMillis: Long?,
        interestRatePercent: Double?,
        paymentMethod: String,
        referenceNumber: String,
        description: String,
        notes: String
    ) -> Unit,
    onDelete: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    val finance = LocalFinanceColors.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var entryType by remember { mutableStateOf(existing?.entryType ?: initialEntryType) }
    var selectedPersonId by remember { mutableStateOf(presetPerson?.id ?: existing?.personId) }
    var personName by remember { mutableStateOf(presetPerson?.fullName ?: existingPersons.find { it.id == existing?.personId }?.fullName ?: "") }
    var mobile by remember { mutableStateOf(presetPerson?.mobileNumber ?: existingPersons.find { it.id == existing?.personId }?.mobileNumber ?: "") }
    var amountText by remember { mutableStateOf(existing?.let { Formatters.formatPaiseForInput(it.amountPaise) } ?: "") }
    var timestamp by remember { mutableLongStateOf(existing?.timestampMillis ?: System.currentTimeMillis()) }
    var dueDate by remember { mutableStateOf(existing?.expectedDueDateMillis) }
    var interestText by remember { mutableStateOf(existing?.interestRatePercent?.takeIf { it > 0 }?.toString() ?: "") }
    var paymentMethod by remember { mutableStateOf(existing?.paymentMethod ?: PaymentMethod.CASH.code) }
    var refNo by remember { mutableStateOf(existing?.referenceNumber ?: "") }
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val matchingPersons = remember(personName, existingPersons, presetPerson) {
        if (presetPerson != null || personName.isBlank()) emptyList()
        else existingPersons.filter {
            it.fullName.contains(personName, ignoreCase = true) && !it.fullName.equals(personName, ignoreCase = true)
        }.take(4)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val heading = when (entryType) {
                    "GIVEN" -> s.moneyGivenBtn
                    "BORROWED" -> s.moneyBorrowedBtn
                    "RECEIVED_BACK" -> s.receivedBackBtn
                    else -> s.repaidBtn
                }
                Text(
                    text = if (existing == null) heading else "${s.edit} • $heading",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (existing != null && onDelete != null) {
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Rounded.Delete, contentDescription = s.delete, tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "GIVEN" to (if (s.isHindi) "पैसे दिए" else "Given"),
                    "BORROWED" to (if (s.isHindi) "पैसे लिए" else "Borrowed"),
                    "RECEIVED_BACK" to (if (s.isHindi) "वापस मिले" else "Received Back"),
                    "REPAID" to (if (s.isHindi) "वापस किए" else "Repaid")
                ).forEach { (code, lbl) ->
                    FilterChip(selected = entryType == code, onClick = { entryType = code }, label = { Text(lbl) })
                }
            }

            OutlinedTextField(
                value = personName,
                onValueChange = {
                    personName = it
                    if (presetPerson == null) selectedPersonId = existingPersons.find { p -> p.fullName.equals(it.trim(), ignoreCase = true) }?.id
                    errorMsg = null
                },
                enabled = presetPerson == null,
                label = { Text(s.personName) },
                leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("udhaar_person_name_input")
            )

            if (matchingPersons.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    matchingPersons.forEach { p ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.clickable {
                                personName = p.fullName
                                mobile = p.mobileNumber
                                selectedPersonId = p.id
                            }
                        ) {
                            Text(
                                text = p.fullName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = mobile,
                onValueChange = { mobile = it },
                label = { Text("${s.mobileNumber} (${s.optional})") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it; errorMsg = null },
                label = { Text(s.amount) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("udhaar_amount_input")
            )

            if (errorMsg != null) {
                Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { showNativeDatePicker(context, timestamp) { timestamp = it } },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.CalendarToday, contentDescription = s.date, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(Formatters.formatDate(timestamp), maxLines = 1)
                }
                OutlinedButton(
                    onClick = { showNativeTimePicker(context, timestamp) { timestamp = it } },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = s.time, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(Formatters.formatTime(timestamp), maxLines = 1)
                }
            }

            if (entryType == "GIVEN" || entryType == "BORROWED") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { showNativeDatePicker(context, dueDate ?: (timestamp + 7 * 86_400_000L)) { dueDate = it } },
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            dueDate?.let { Formatters.formatDate(it) }
                                ?: (if (entryType == "GIVEN") s.expectedReturnDate else s.expectedRepayDate),
                            maxLines = 1
                        )
                    }
                    OutlinedTextField(
                        value = interestText,
                        onValueChange = { interestText = it },
                        label = { Text("%") },
                        placeholder = { Text("0") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.6f)
                    )
                }
            }

            Text(s.paymentMethod, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaymentMethod.entries.forEach { method ->
                    FilterChip(
                        selected = paymentMethod == method.code,
                        onClick = { paymentMethod = method.code },
                        label = { Text(method.label(s.isHindi)) }
                    )
                }
            }

            OutlinedTextField(value = refNo, onValueChange = { refNo = it }, label = { Text("${s.referenceNumber} (${s.optional})") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("${s.description} (${s.optional})") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("${s.notes} (${s.optional})") }, maxLines = 3, modifier = Modifier.fillMaxWidth())

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(s.cancel) }
                Button(
                    onClick = {
                        if (personName.trim().isEmpty()) {
                            errorMsg = s.requiredField
                            return@Button
                        }
                        val paise = Formatters.parseRupeesToPaise(amountText)
                        if (paise == null) {
                            errorMsg = s.invalidAmount
                            return@Button
                        }
                        onSave(
                            existing?.id, selectedPersonId, personName, mobile, entryType, paise,
                            timestamp,
                            if (entryType == "GIVEN" || entryType == "BORROWED") dueDate else null,
                            interestText.toDoubleOrNull(), paymentMethod, refNo, description, notes
                        )
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = when (entryType) {
                            "RECEIVED_BACK" -> finance.income
                            "REPAID" -> finance.expense
                            "BORROWED" -> finance.payable
                            else -> finance.receivable
                        }
                    ),
                    modifier = Modifier.weight(1f).testTag("save_udhaar_entry_btn")
                ) {
                    Text(s.save, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showDeleteConfirm && existing != null && onDelete != null) {
        ConfirmDeleteDialog(
            title = s.confirmDelete,
            message = s.confirmDeleteMsg,
            confirmLabel = s.delete,
            cancelLabel = s.cancel,
            onConfirm = {
                onDelete(existing.id)
                showDeleteConfirm = false
                onDismiss()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}
