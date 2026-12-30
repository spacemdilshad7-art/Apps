package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.backup.DriveBackupFile
import com.example.backup.GoogleDriveBackupClient
import com.example.data.prefs.AppLanguage
import com.example.data.prefs.AutoBackupFrequency
import com.example.data.prefs.ThemeMode
import com.example.security.AutoLockPolicy
import com.example.security.BiometricAuthHelper
import com.example.security.BiometricStatus
import com.example.ui.AppUiState
import com.example.ui.BackupUiState
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.components.AppUpdateSectionCard
import com.example.update.AppUpdateUiState
import com.example.util.Formatters
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: AppUiState,
    backupState: BackupUiState,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onRemindersToggle: (Boolean) -> Unit,
    onEnablePin: (String) -> Unit,
    onDisablePin: () -> Unit,
    onBiometricToggle: (Boolean) -> Unit = {},
    onDeviceCredentialToggle: (Boolean) -> Unit = {},
    onAutoLockTimeoutChange: (Int) -> Unit = {},
    onGoogleAccountConnected: (email: String, name: String) -> Unit,
    onGoogleAccountDisconnected: () -> Unit,
    onAutoBackupChange: (enabled: Boolean, frequency: AutoBackupFrequency) -> Unit,
    onDriveBackupNow: () -> Unit,
    onDriveListBackups: () -> Unit,
    onSelectDriveBackup: (DriveBackupFile) -> Unit,
    onDismissDriveList: () -> Unit,
    onExportEncryptedFile: (android.net.Uri, String) -> Unit,
    onImportEncryptedFile: (android.net.Uri, String) -> Unit,
    onConfirmRestore: (replaceExisting: Boolean) -> Unit,
    onDismissPendingRestore: () -> Unit,
    updateState: AppUpdateUiState = AppUpdateUiState(),
    onCheckForUpdates: () -> Unit = {},
    onDownloadLatestApk: () -> Unit = {},
    onCancelApkDownload: () -> Unit = {},
    onOpenOfficialDownloadPage: () -> Unit = {},
    onRequestInstallApk: () -> Unit = {},
    onConfirmInstallApk: () -> Unit = {},
    onOpenUnknownSourceSettings: () -> Unit = {},
    onDismissInstallDialogs: () -> Unit = {},
    onSaveUpdateServerConfig: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onNotify: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val finance = LocalFinanceColors.current
    val context = LocalContext.current
    val prefs = uiState.prefs

    var showPinSetupDialog by remember { mutableStateOf(false) }
    var showBackupConfirm by remember { mutableStateOf(false) }
    var showExportPassDialog by remember { mutableStateOf(false) }
    var showImportPassDialog by remember { mutableStateOf(false) }
    var pendingPassphrase by remember { mutableStateOf("") }
    var googleErrorText by remember { mutableStateOf<String?>(null) }

    // Real Google Sign-In launcher requesting least-privilege drive.appdata scope
    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            val account = task.getResult(ApiException::class.java)
            val email = account.email
            if (!email.isNullOrBlank()) {
                googleErrorText = null
                onGoogleAccountConnected(email, account.displayName.orEmpty())
            }
        } catch (e: ApiException) {
            googleErrorText = "Google Sign-In error (${e.statusCode}). Check OAuth SHA-1 configuration in Google Cloud Console."
        }
    }

    // SAF Create Document for local encrypted backup export
    val createBackupDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null && pendingPassphrase.isNotBlank()) {
            onExportEncryptedFile(uri, pendingPassphrase)
            pendingPassphrase = ""
        }
    }

    // SAF Open Document for local encrypted backup restore
    val openBackupDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && pendingPassphrase.isNotBlank()) {
            onImportEncryptedFile(uri, pendingPassphrase)
            pendingPassphrase = ""
        }
    }

    // Runtime notification permission for Android 13+
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onRemindersToggle(granted)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = s.tabSettings,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = s.settingsSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = finance.mutedText
                )
            }
        }

        // Google Account & Drive Backup Section
        item {
            SettingsCard(title = s.cloudBackupSection, icon = Icons.Rounded.Backup) {
                // Google Account Connection row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (prefs.googleAccountEmail.isNotBlank()) Icons.Rounded.CloudDone else Icons.Rounded.AccountCircle,
                            contentDescription = s.googleAccount,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (prefs.googleAccountEmail.isNotBlank()) {
                                prefs.googleAccountName.ifBlank { s.googleAccount }
                            } else s.googleAccount,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = prefs.googleAccountEmail.ifBlank { s.notConnected },
                            style = MaterialTheme.typography.bodySmall,
                            color = finance.mutedText
                        )
                    }
                    if (prefs.googleAccountEmail.isNotBlank()) {
                        TextButton(onClick = {
                            val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build()
                            GoogleSignIn.getClient(context, gso).signOut()
                            onGoogleAccountDisconnected()
                        }) {
                            Text(s.disconnectGoogle, color = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        Button(
                            onClick = {
                                val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                                    .requestEmail()
                                    .requestScopes(Scope(GoogleDriveBackupClient.DRIVE_APPDATA_SCOPE_RAW))
                                    .build()
                                val client = GoogleSignIn.getClient(context, gso)
                                googleSignInLauncher.launch(client.signInIntent)
                            },
                            modifier = Modifier.testTag("connect_google_btn")
                        ) {
                            Text(if (s.isHindi) "जोड़ें" else "Connect")
                        }
                    }
                }

                if (googleErrorText != null) {
                    Text(
                        text = googleErrorText!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                HorizontalDivider(color = finance.cardBorder)

                // Prominent Backup Now & Restore Backup Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { showBackupConfirm = true },
                        enabled = !backupState.isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("backup_now_btn")
                    ) {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.backupNow, maxLines = 1, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onDriveListBackups,
                        enabled = !backupState.isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("restore_backup_btn")
                    ) {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.restoreBackup, maxLines = 1, fontWeight = FontWeight.Bold)
                    }
                }

                if (backupState.isBusy) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(backupState.progressLabel, style = MaterialTheme.typography.bodySmall)
                    }
                }

                // Last Backup Status metadata
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "${s.lastBackup}: " + if (prefs.lastBackupTimestampMillis > 0L) {
                                Formatters.formatDateTime(prefs.lastBackupTimestampMillis)
                            } else s.neverBackedUp,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (prefs.lastBackupTimestampMillis > 0L) {
                            Text(
                                text = "${prefs.lastBackupTarget} • ${Formatters.formatFileSize(prefs.lastBackupSizeBytes)} • ${prefs.lastBackupStatus}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (prefs.lastBackupStatus == "SUCCESS") finance.income else finance.expense
                            )
                        }
                    }
                }

                // Auto Backup Schedule
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(s.autoBackup, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Switch(
                        checked = prefs.autoBackupEnabled,
                        onCheckedChange = { enabled ->
                            onAutoBackupChange(enabled, prefs.autoBackupFrequency)
                        }
                    )
                }

                if (prefs.autoBackupEnabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            AutoBackupFrequency.DAILY to (if (s.isHindi) "दैनिक" else "Daily"),
                            AutoBackupFrequency.WEEKLY to (if (s.isHindi) "साप्ताहिक" else "Weekly"),
                            AutoBackupFrequency.MONTHLY to (if (s.isHindi) "मासिक" else "Monthly")
                        ).forEach { (freq, lbl) ->
                            FilterChip(
                                selected = prefs.autoBackupFrequency == freq,
                                onClick = { onAutoBackupChange(true, freq) },
                                label = { Text(lbl) }
                            )
                        }
                    }
                }

                HorizontalDivider(color = finance.cardBorder)

                // Offline Encrypted File Backup / Restore (Works immediately without OAuth setup!)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { showExportPassDialog = true },
                        modifier = Modifier.weight(1f).testTag("export_encrypted_btn")
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.localEncryptedExport, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { showImportPassDialog = true },
                        modifier = Modifier.weight(1f).testTag("import_encrypted_btn")
                    ) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.localEncryptedImport, maxLines = 1)
                    }
                }

                Text(
                    text = s.driveSetupHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = finance.mutedText
                )
            }
        }

        // Language & Theme
        item {
            SettingsCard(title = s.appearanceLanguage, icon = Icons.Rounded.Palette) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(s.languageLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(
                        selected = prefs.language == AppLanguage.ENGLISH,
                        onClick = { onLanguageChange(AppLanguage.ENGLISH) },
                        label = { Text("English") },
                        modifier = Modifier.testTag("lang_en_chip")
                    )
                    FilterChip(
                        selected = prefs.language == AppLanguage.HINDI,
                        onClick = { onLanguageChange(AppLanguage.HINDI) },
                        label = { Text("हिन्दी (Hindi)") },
                        modifier = Modifier.testTag("lang_hi_chip")
                    )
                }
                HorizontalDivider(color = finance.cardBorder)
                Text(s.themeMode, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = prefs.themeMode == ThemeMode.SYSTEM,
                        onClick = { onThemeChange(ThemeMode.SYSTEM) },
                        label = { Text(s.systemTheme) }
                    )
                    FilterChip(
                        selected = prefs.themeMode == ThemeMode.LIGHT,
                        onClick = { onThemeChange(ThemeMode.LIGHT) },
                        label = { Text(s.lightMode) }
                    )
                    FilterChip(
                        selected = prefs.themeMode == ThemeMode.DARK,
                        onClick = { onThemeChange(ThemeMode.DARK) },
                        label = { Text(s.darkMode) }
                    )
                }
            }
        }

        // Security & Notifications
        item {
            SettingsCard(title = s.securitySection, icon = Icons.Rounded.Security) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(s.pinLock, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (prefs.pinEnabled) "${prefs.pinLength}-digit PIN active" else (if (s.isHindi) "बंद" else "Off"),
                                style = MaterialTheme.typography.labelSmall,
                                color = finance.mutedText
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (prefs.pinEnabled) {
                            TextButton(onClick = onDisablePin) {
                                Text(s.disablePin, color = MaterialTheme.colorScheme.error)
                            }
                        }
                        OutlinedButton(onClick = { showPinSetupDialog = true }) {
                            Text(if (prefs.pinEnabled) s.changePin else s.setPin)
                        }
                    }
                }
                if (prefs.pinEnabled) {
                    val bioStatus = remember(context, prefs.deviceCredentialFallback) {
                        BiometricAuthHelper.checkStatus(context, prefs.deviceCredentialFallback)
                    }
                    HorizontalDivider(color = finance.cardBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text(
                                    if (s.isHindi) "फिंगरप्रिंट से अनलॉक करें" else "Unlock with Fingerprint",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    when {
                                        prefs.biometricEnrollmentChanged -> if (s.isHindi) "फिंगरप्रिंट बदला गया — पुनः चालू करें" else "Fingerprint changed — re-enable after PIN"
                                        bioStatus == BiometricStatus.AVAILABLE -> if (s.isHindi) "फिंगरप्रिंट / फेस अनलॉक समर्थित" else "Fingerprint / Face supported"
                                        bioStatus == BiometricStatus.NOT_ENROLLED -> if (s.isHindi) "फ़ोन सेटिंग्स में फिंगरप्रिंट जोड़ें" else "Enroll fingerprint in device Settings"
                                        else -> if (s.isHindi) "इस डिवाइस पर अनुपलब्ध" else "Unavailable on this device"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (prefs.biometricEnrollmentChanged) MaterialTheme.colorScheme.error else finance.mutedText
                                )
                            }
                        }
                        Switch(
                            checked = prefs.biometricEnabled && !prefs.biometricEnrollmentChanged,
                            enabled = bioStatus == BiometricStatus.AVAILABLE || prefs.biometricEnabled,
                            onCheckedChange = { onBiometricToggle(it) },
                            modifier = Modifier.testTag("fingerprint_toggle_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            if (s.isHindi) "डिवाइस पिन/पैटर्न फ़ॉलबैक" else "Allow Device PIN / Password Fallback",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = prefs.deviceCredentialFallback,
                            onCheckedChange = { onDeviceCredentialToggle(it) }
                        )
                    }

                    Text(
                        if (s.isHindi) "ऑटोमैटिक ऐप लॉक" else "Automatic App Lock",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            AutoLockPolicy.IMMEDIATE to (if (s.isHindi) "तुरंत" else "Immediately"),
                            AutoLockPolicy.ONE_MINUTE to (if (s.isHindi) "1 मिनट" else "1 min"),
                            AutoLockPolicy.FIVE_MINUTES to (if (s.isHindi) "5 मिनट" else "5 min"),
                            AutoLockPolicy.TEN_MINUTES to (if (s.isHindi) "10 मिनट" else "10 min")
                        ).forEach { (secs, lbl) ->
                            FilterChip(
                                selected = prefs.autoLockTimeoutSeconds == secs,
                                onClick = { onAutoLockTimeoutChange(secs) },
                                label = { Text(lbl) }
                            )
                        }
                    }
                }
                HorizontalDivider(color = finance.cardBorder)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(s.remindersLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(s.remindersSub, style = MaterialTheme.typography.labelSmall, color = finance.mutedText)
                        }
                    }
                    Switch(
                        checked = prefs.remindersEnabled,
                        onCheckedChange = { enable ->
                            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onRemindersToggle(enable)
                            }
                        }
                    )
                }
            }
        }

        // App Update & APK Download
        item {
            AppUpdateSectionCard(
                updateState = updateState,
                onCheckForUpdates = onCheckForUpdates,
                onDownloadLatestApk = onDownloadLatestApk,
                onCancelDownload = onCancelApkDownload,
                onOpenDownloadPage = onOpenOfficialDownloadPage,
                onRequestInstallApk = onRequestInstallApk,
                onConfirmInstallApk = onConfirmInstallApk,
                onOpenUnknownSourceSettings = onOpenUnknownSourceSettings,
                onDismissInstallDialogs = onDismissInstallDialogs,
                onSaveServerConfig = onSaveUpdateServerConfig,
                onNotify = onNotify
            )
        }

        // About Card
        item {
            SettingsCard(title = s.appInfoSection, icon = Icons.Rounded.Info) {
                Text(s.appName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    if (updateState.installedVersionName.isNotBlank()) {
                        val suffix = if (s.isHindi) "Room ऑफ़लाइन-फर्स्ट" else "Room Offline-First"
                        "v${updateState.installedVersionName} (${updateState.installedVersionCode}) • $suffix"
                    } else s.appVersionLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(s.offlineFirstNote, style = MaterialTheme.typography.bodySmall, color = finance.mutedText)
            }
        }
    }

    // Confirm Drive Backup Dialog
    if (showBackupConfirm) {
        AlertDialog(
            onDismissRequest = { showBackupConfirm = false },
            title = { Text(s.backupConfirmTitle, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (s.isHindi) "सभी व्यक्तिगत खर्च, आय, श्रेणियाँ, उधार खाते और भुगतान इतिहास एन्क्रिप्ट होकर गूगल ड्राइव में सेव होंगे।"
                    else "All personal income, expenses, custom categories, Udhaar accounts, and payment history will be encrypted and uploaded to Google Drive."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showBackupConfirm = false
                    onDriveBackupNow()
                }) { Text(s.backupNow) }
            },
            dismissButton = {
                TextButton(onClick = { showBackupConfirm = false }) { Text(s.cancel) }
            }
        )
    }

    // Drive Backup File Picker Dialog
    if (backupState.showDriveFilesDialog) {
        AlertDialog(
            onDismissRequest = onDismissDriveList,
            title = { Text(s.restoreBackup, fontWeight = FontWeight.Bold) },
            text = {
                if (backupState.driveFiles.isEmpty()) {
                    Text(if (s.isHindi) "गूगल ड्राइव में कोई बैकअप नहीं मिला।" else "No backups found in Google Drive appDataFolder.")
                } else {
                    LazyColumn(
                        modifier = Modifier.height(240.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(backupState.driveFiles, key = { it.id }) { file ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectDriveBackup(file) }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(file.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${file.createdTime} • ${Formatters.formatFileSize(file.sizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = finance.mutedText
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismissDriveList) { Text(s.close) } }
        )
    }

    // Confirm Restore Strategy (Merge vs Replace)
    if (backupState.pendingRestorePayload != null) {
        val payload = backupState.pendingRestorePayload
        AlertDialog(
            onDismissRequest = onDismissPendingRestore,
            title = { Text(s.restoreConfirmTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s.restoreConfirmMsg)
                    Text(
                        "${payload.personalTransactions.size} personal • ${payload.udhaarPersons.size} persons • ${payload.udhaarEntries.size} udhaar • ${payload.billAttachments.size} bills",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = {
                Button(onClick = { onConfirmRestore(false) }) {
                    Text(s.mergeRecords)
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = onDismissPendingRestore) { Text(s.cancel) }
                    TextButton(onClick = { onConfirmRestore(true) }) {
                        Text(s.replaceExisting, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        )
    }

    // Local Encrypted Export Passphrase Dialog
    if (showExportPassDialog) {
        var pass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showExportPassDialog = false },
            title = { Text(s.localEncryptedExport, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text(if (s.isHindi) "बैकअप पासवर्ड (न्यूनतम 4 अक्षर)" else "Backup Passphrase (min 4 chars)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = pass.length >= 4,
                    onClick = {
                        pendingPassphrase = pass
                        showExportPassDialog = false
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.ENGLISH).format(Date())
                        createBackupDocLauncher.launch("ExpenseManager_$stamp.exmbak")
                    }
                ) { Text(s.save) }
            },
            dismissButton = { TextButton(onClick = { showExportPassDialog = false }) { Text(s.cancel) } }
        )
    }

    // Local Encrypted Import Passphrase Dialog
    if (showImportPassDialog) {
        var pass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportPassDialog = false },
            title = { Text(s.localEncryptedImport, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text(if (s.isHindi) "बैकअप पासवर्ड दर्ज करें" else "Enter Backup Passphrase") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = pass.length >= 4,
                    onClick = {
                        pendingPassphrase = pass
                        showImportPassDialog = false
                        openBackupDocLauncher.launch(arrayOf("*/*"))
                    }
                ) { Text(s.restoreBackup) }
            },
            dismissButton = { TextButton(onClick = { showImportPassDialog = false }) { Text(s.cancel) } }
        )
    }

    // Set/Change 4-digit or 6-digit PIN Dialog
    if (showPinSetupDialog) {
        var pin1 by remember { mutableStateOf("") }
        var pin2 by remember { mutableStateOf("") }
        var pinErr by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showPinSetupDialog = false },
            title = { Text(s.setPin, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pin1,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pin1 = it; pinErr = null },
                        label = { Text("${s.enterPinTitle} (4 or 6 digits)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pin2,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pin2 = it; pinErr = null },
                        label = { Text(s.confirmPinTitle) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (pinErr != null) {
                        Text(pinErr!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    when {
                        pin1.length != 4 && pin1.length != 6 -> pinErr = "Use exactly 4 or 6 digits"
                        pin1 != pin2 -> pinErr = s.pinMismatch
                        else -> {
                            onEnablePin(pin1)
                            showPinSetupDialog = false
                        }
                    }
                }) { Text(s.save) }
            },
            dismissButton = { TextButton(onClick = { showPinSetupDialog = false }) { Text(s.cancel) } }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val finance = LocalFinanceColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, finance.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            content()
        }
    }
}
