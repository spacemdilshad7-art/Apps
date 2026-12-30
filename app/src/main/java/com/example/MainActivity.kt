package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.db.PersonalTransactionEntity
import com.example.data.db.UdhaarEntryEntity
import com.example.data.db.UdhaarPersonEntity
import com.example.data.prefs.AppLanguage
import com.example.data.prefs.ThemeMode
import com.example.ui.MainViewModel
import com.example.ui.components.CategoryManagerDialog
import com.example.ui.components.PersonalTransactionSheet
import com.example.ui.components.UdhaarEntrySheet
import com.example.ui.i18n.EnglishStrings
import com.example.ui.i18n.HindiStrings
import com.example.ui.i18n.LocalStrings
import com.example.ui.screens.PinLockScreen
import com.example.ui.screens.SelfExpensesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TotalTransactionsScreen
import com.example.ui.screens.UdhaarKhataScreen
import com.example.ui.theme.ExpenseManagerTheme

private data class NavTab(
    val index: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

private data class PersonalSheetRequest(
    val initialType: String,
    val existing: PersonalTransactionEntity? = null
)

private data class UdhaarSheetRequest(
    val initialEntryType: String,
    val presetPerson: UdhaarPersonEntity? = null,
    val existing: UdhaarEntryEntity? = null
)

// FragmentActivity required for AndroidX BiometricPrompt
class MainActivity : FragmentActivity() {
    private var requestedTabState = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestedTabState.intValue = intent?.getIntExtra(EXTRA_OPEN_TAB, 0)?.coerceIn(0, 3) ?: 0
        val app = application as ExpenseManagerApp
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MainViewModel(app, app.container) as T
            }
        }
        setContent {
            val viewModel: MainViewModel = viewModel(factory = factory)
            val openTab by requestedTabState
            ExpenseManagerRoot(viewModel = viewModel, requestedTab = openTab)
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra(EXTRA_OPEN_TAB)) {
            requestedTabState.intValue = intent.getIntExtra(EXTRA_OPEN_TAB, 0).coerceIn(0, 3)
        }
    }

    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
    }
}

@Composable
private fun ExpenseManagerRoot(viewModel: MainViewModel, requestedTab: Int = 0) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val backupState by viewModel.backupState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val pinUnlocked by viewModel.pinUnlocked.collectAsStateWithLifecycle()
    val pinInitialized by viewModel.pinInitialized.collectAsStateWithLifecycle()

    // Automatic App Lock when switching apps / returning from background
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                Lifecycle.Event.ON_START -> {
                    viewModel.onAppForegrounded()
                    viewModel.refreshInstallPermissionStatus()
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isHindi = uiState.prefs.language == AppLanguage.HINDI
    val darkTheme = when (uiState.prefs.themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val strings = if (isHindi) HindiStrings else EnglishStrings

    CompositionLocalProvider(LocalStrings provides strings) {
        ExpenseManagerTheme(darkTheme = darkTheme, isHindi = isHindi) {
            if (pinInitialized && uiState.prefs.pinEnabled && !pinUnlocked) {
                PinLockScreen(
                    pinLength = uiState.prefs.pinLength,
                    biometricEnabled = uiState.prefs.biometricEnabled,
                    allowDeviceCredential = uiState.prefs.deviceCredentialFallback,
                    biometricEnrollmentChanged = uiState.prefs.biometricEnrollmentChanged,
                    onSubmitPin = { viewModel.unlockWithPin(it) },
                    onBiometricUnlocked = { viewModel.unlockViaBiometric() }
                )
            } else {
                MainScaffold(
                    uiState = uiState,
                    backupState = backupState,
                    updateState = updateState,
                    requestedTab = requestedTab,
                    viewModel = viewModel
                )
            }
        }
    }
}

@Composable
private fun MainScaffold(
    uiState: com.example.ui.AppUiState,
    backupState: com.example.ui.BackupUiState,
    updateState: com.example.update.AppUpdateUiState,
    requestedTab: Int = 0,
    viewModel: MainViewModel
) {
    val s = LocalStrings.current
    var selectedTab by rememberSaveable { mutableIntStateOf(requestedTab) }
    LaunchedEffect(requestedTab) {
        if (requestedTab in 0..3 && requestedTab != selectedTab) {
            selectedTab = requestedTab
        }
    }
    var personalSheet by remember { mutableStateOf<PersonalSheetRequest?>(null) }
    var udhaarSheet by remember { mutableStateOf<UdhaarSheetRequest?>(null) }
    var showCategoryManager by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val tabs = remember {
        listOf(
            NavTab(0, Icons.Rounded.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, "nav_self"),
            NavTab(1, Icons.Rounded.MenuBook, Icons.Outlined.MenuBook, "nav_udhaar"),
            NavTab(2, Icons.Rounded.ReceiptLong, Icons.Outlined.ReceiptLong, "nav_total"),
            NavTab(3, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp
            ) {
                tabs.forEach { tab ->
                    val label = when (tab.index) {
                        0 -> s.tabSelf
                        1 -> s.tabUdhaar
                        2 -> s.tabTotal
                        else -> s.tabSettings
                    }
                    val selected = selectedTab == tab.index
                    NavigationBarItem(
                        selected = selected,
                        onClick = { selectedTab = tab.index },
                        icon = {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = label
                            )
                        },
                        label = {
                            Text(
                                text = label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier.testTag(tab.tag)
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Crossfade(targetState = selectedTab, label = "tab_crossfade") { tabIdx ->
                when (tabIdx) {
                    0 -> SelfExpensesScreen(
                        uiState = uiState,
                        onAddExpense = { personalSheet = PersonalSheetRequest("EXPENSE") },
                        onAddIncome = { personalSheet = PersonalSheetRequest("INCOME") },
                        onEditTransaction = { tx -> personalSheet = PersonalSheetRequest(tx.type, tx) },
                        onManageCategories = { showCategoryManager = true },
                        onDeleteAttachment = viewModel::deleteAttachment,
                        onFeedback = viewModel::emitMessage
                    )
                    1 -> UdhaarKhataScreen(
                        uiState = uiState,
                        onAddUdhaarEntry = { type, person ->
                            udhaarSheet = UdhaarSheetRequest(type, presetPerson = person)
                        },
                        onEditUdhaarEntry = { entry ->
                            udhaarSheet = UdhaarSheetRequest(entry.entryType, existing = entry)
                        },
                        onDeletePerson = { viewModel.deletePerson(it) },
                        onFeedback = viewModel::emitMessage
                    )
                    2 -> TotalTransactionsScreen(
                        uiState = uiState,
                        onEditPersonal = { tx -> personalSheet = PersonalSheetRequest(tx.type, tx) },
                        onEditUdhaar = { entry -> udhaarSheet = UdhaarSheetRequest(entry.entryType, existing = entry) }
                    )
                    3 -> SettingsScreen(
                        uiState = uiState,
                        backupState = backupState,
                        onLanguageChange = viewModel::setLanguage,
                        onThemeChange = viewModel::setThemeMode,
                        onRemindersToggle = viewModel::setRemindersEnabled,
                        onEnablePin = viewModel::enablePin,
                        onDisablePin = viewModel::disablePin,
                        onBiometricToggle = viewModel::setBiometricEnabled,
                        onDeviceCredentialToggle = viewModel::setDeviceCredentialFallback,
                        onAutoLockTimeoutChange = viewModel::setAutoLockTimeout,
                        onGoogleAccountConnected = viewModel::setGoogleAccount,
                        onGoogleAccountDisconnected = viewModel::disconnectGoogleAccount,
                        onAutoBackupChange = viewModel::setAutoBackup,
                        onDriveBackupNow = viewModel::performGoogleDriveBackup,
                        onDriveListBackups = viewModel::fetchGoogleDriveBackups,
                        onSelectDriveBackup = viewModel::downloadDriveBackupForRestore,
                        onDismissDriveList = viewModel::dismissDriveFilesDialog,
                        onExportEncryptedFile = viewModel::exportEncryptedBackupToUri,
                        onImportEncryptedFile = viewModel::importEncryptedBackupFromUri,
                        onConfirmRestore = viewModel::confirmRestore,
                        onDismissPendingRestore = viewModel::dismissPendingRestore,
                        updateState = updateState,
                        onCheckForUpdates = viewModel::checkForAppUpdates,
                        onDownloadLatestApk = viewModel::downloadLatestApk,
                        onCancelApkDownload = viewModel::cancelApkDownload,
                        onOpenOfficialDownloadPage = viewModel::openOfficialDownloadPage,
                        onRequestInstallApk = viewModel::requestInstallVerifiedApk,
                        onConfirmInstallApk = viewModel::confirmAndLaunchApkInstaller,
                        onOpenUnknownSourceSettings = viewModel::openUnknownSourceSettings,
                        onDismissInstallDialogs = viewModel::dismissInstallDialogs,
                        onSaveUpdateServerConfig = viewModel::saveUpdateServerConfig,
                        onNotify = viewModel::emitMessage
                    )
                }
            }
        }
    }

    personalSheet?.let { req ->
        val existingAtts = remember(req.existing?.id, uiState.billAttachments) {
            req.existing?.id?.let { txId -> uiState.billAttachments.filter { it.transactionId == txId } } ?: emptyList()
        }
        PersonalTransactionSheet(
            initialType = req.initialType,
            existing = req.existing,
            existingAttachments = existingAtts,
            categories = uiState.categories,
            onSave = viewModel::savePersonalTransaction,
            onDelete = viewModel::deletePersonalTransaction,
            onFeedback = viewModel::emitMessage,
            onDismiss = { personalSheet = null }
        )
    }

    udhaarSheet?.let { req ->
        UdhaarEntrySheet(
            initialEntryType = req.initialEntryType,
            presetPerson = req.presetPerson,
            existing = req.existing,
            existingPersons = uiState.udhaarPersons,
            onSave = viewModel::saveUdhaarEntry,
            onDelete = viewModel::deleteUdhaarEntry,
            onDismiss = { udhaarSheet = null }
        )
    }

    if (showCategoryManager) {
        CategoryManagerDialog(
            categories = uiState.categories,
            onSave = viewModel::saveCategory,
            onDelete = viewModel::deleteCategory,
            onDismiss = { showCategoryManager = false }
        )
    }
}
