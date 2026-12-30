package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.backup.AutoBackupWorker
import com.example.backup.BackupSerializer
import com.example.backup.DriveBackupFile
import com.example.backup.GoogleDriveBackupClient
import com.example.data.AccountingEngine
import com.example.data.db.BillAttachmentEntity
import com.example.data.db.CategoryEntity
import com.example.data.db.PersonalTransactionEntity
import com.example.data.db.UdhaarEntryEntity
import com.example.data.db.UdhaarPersonEntity
import com.example.data.model.BackupPayload
import com.example.data.model.CombinedTransaction
import com.example.data.model.PersonalSummary
import com.example.data.model.UdhaarSummary
import com.example.data.prefs.AppLanguage
import com.example.data.prefs.AutoBackupFrequency
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.UserPreferences
import com.example.BuildConfig
import com.example.notifications.ReminderCheckWorker
import com.example.security.AutoLockPolicy
import com.example.security.BackupCrypto
import com.example.security.BiometricAuthHelper
import com.example.security.PinSecurity
import com.example.update.ApkVerificationResult
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateUiState
import com.example.update.GoogleDriveUrlHelper
import com.example.update.UpdateCheckResult
import com.example.update.UpdateNotificationHelper
import com.example.update.UpdateUrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class AppUiState(
    val prefs: UserPreferences = UserPreferences(),
    val categories: List<CategoryEntity> = emptyList(),
    val personalTransactions: List<PersonalTransactionEntity> = emptyList(),
    val udhaarPersons: List<UdhaarPersonEntity> = emptyList(),
    val udhaarEntries: List<UdhaarEntryEntity> = emptyList(),
    val billAttachments: List<BillAttachmentEntity> = emptyList(),
    val personalSummary: PersonalSummary = PersonalSummary(),
    val udhaarSummary: UdhaarSummary = UdhaarSummary(),
    val combinedTransactions: List<CombinedTransaction> = emptyList()
)

data class BackupUiState(
    val isBusy: Boolean = false,
    val progressLabel: String = "",
    val driveFiles: List<DriveBackupFile> = emptyList(),
    val pendingRestorePayload: BackupPayload? = null,
    val showDriveFilesDialog: Boolean = false
)

class MainViewModel(
    application: Application,
    private val container: AppContainer
) : AndroidViewModel(application) {

    private val repo = container.repository
    private val prefsManager = container.preferencesManager

    private val _events = MutableSharedFlow<String>()
    val events = _events.asSharedFlow()

    private val _backupState = MutableStateFlow(BackupUiState())
    val backupState: StateFlow<BackupUiState> = _backupState.asStateFlow()

    private val _pinUnlocked = MutableStateFlow(false)
    val pinUnlocked: StateFlow<Boolean> = _pinUnlocked.asStateFlow()

    private val _pinInitialized = MutableStateFlow(false)
    val pinInitialized: StateFlow<Boolean> = _pinInitialized.asStateFlow()

    private val _updateState = MutableStateFlow(AppUpdateUiState())
    val updateState: StateFlow<AppUpdateUiState> = _updateState.asStateFlow()

    private var downloadJob: Job? = null
    @Volatile
    private var downloadCancelRequested = false

    private val baseFlow = combine(
        prefsManager.preferencesFlow,
        repo.categories,
        repo.personalTransactions,
        repo.udhaarPersons,
        repo.udhaarEntries
    ) { prefs, categories, personal, persons, entries ->
        Tuple5(prefs, categories, personal, persons, entries)
    }

    val uiState: StateFlow<AppUiState> = combine(
        baseFlow,
        repo.billAttachments
    ) { (prefs, categories, personal, persons, entries), attachments ->
        val isHi = prefs.language == AppLanguage.HINDI
        val pSummary = AccountingEngine.computePersonalSummary(personal, categories)
        val uSummary = AccountingEngine.computeUdhaarSummary(persons, entries)
        val combined = AccountingEngine.combineTransactions(personal, categories, persons, entries, isHi)
        AppUiState(
            prefs = prefs,
            categories = categories,
            personalTransactions = personal,
            udhaarPersons = persons,
            udhaarEntries = entries,
            billAttachments = attachments,
            personalSummary = pSummary,
            udhaarSummary = uSummary,
            combinedTransactions = combined
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppUiState()
    )

    init {
        viewModelScope.launch {
            repo.ensureDefaultCategories()
            val snap = prefsManager.getSnapshot()
            if (snap.biometricEnabled && BiometricAuthHelper.isBiometricEnrollmentChanged()) {
                // Device fingerprint was changed or removed -> require PIN verification before re-enabling
                prefsManager.setBiometricEnabled(enabled = false, enrollmentChanged = true)
            }
            _pinUnlocked.value = !snap.pinEnabled
            _pinInitialized.value = true
            ReminderCheckWorker.schedule(getApplication(), snap.remindersEnabled)

            val installed = AppUpdateManager.getInstalledAppInfo(getApplication())
            _updateState.value = _updateState.value.copy(
                installedVersionName = installed.versionName,
                installedVersionCode = installed.versionCode,
                installedPackageName = installed.packageName,
                installedCertSha256 = installed.primaryCertFingerprint,
                configuredDirectApkUrl = snap.updateDirectApkUrl.ifBlank { BuildConfig.UPDATE_DIRECT_APK_URL },
                configuredManifestUrl = snap.updateManifestUrl.ifBlank { BuildConfig.UPDATE_MANIFEST_URL },
                configuredDownloadPageUrl = snap.updateDownloadPageUrl.ifBlank { BuildConfig.UPDATE_DOWNLOAD_PAGE_URL },
                configuredTrustedHostsRaw = snap.updateTrustedHosts.ifBlank { BuildConfig.UPDATE_TRUSTED_HOSTS },
                lastCheckedMillis = snap.lastUpdateCheckMillis
            )
        }
    }

    fun emitMessage(msg: String) {
        viewModelScope.launch { _events.emit(msg) }
    }

    private fun isHindi(): Boolean = uiState.value.prefs.language == AppLanguage.HINDI

    // --- Advanced App Lock (PIN + Biometrics + Auto-Lock) ---
    fun unlockWithPin(pin: String): Boolean {
        val prefs = uiState.value.prefs
        val ok = PinSecurity.verifyPin(pin, prefs.pinHash, prefs.pinSalt)
        if (ok) {
            _pinUnlocked.value = true
            viewModelScope.launch { prefsManager.setLastBackgroundTimestamp(0L) }
        }
        return ok
    }

    fun unlockViaBiometric() {
        if (BiometricAuthHelper.isBiometricEnrollmentChanged()) {
            viewModelScope.launch {
                prefsManager.setBiometricEnabled(enabled = false, enrollmentChanged = true)
                emitMessage(
                    if (isHindi()) "फिंगरप्रिंट बदला गया है। कृपया पिन से अनलॉक करें।"
                    else "Biometrics changed. Please unlock with PIN."
                )
            }
            return
        }
        _pinUnlocked.value = true
        viewModelScope.launch { prefsManager.setLastBackgroundTimestamp(0L) }
    }

    fun enablePin(pin: String) {
        viewModelScope.launch {
            val salt = PinSecurity.generateSalt()
            val hash = PinSecurity.hashPin(pin, salt)
            prefsManager.setPin(enabled = true, hash = hash, salt = salt, length = pin.length)
            _pinUnlocked.value = true
            emitMessage(if (isHindi()) "पिन लॉक सक्रिय हो गया" else "PIN lock enabled")
        }
    }

    fun disablePin() {
        viewModelScope.launch {
            prefsManager.disablePin()
            _pinUnlocked.value = true
            emitMessage(if (isHindi()) "ऐप लॉक बंद कर दिया गया" else "App lock disabled")
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                BiometricAuthHelper.resetEnrollmentGuardKey()
            }
            prefsManager.setBiometricEnabled(enabled = enabled, enrollmentChanged = false)
            emitMessage(
                if (enabled) {
                    if (isHindi()) "फिंगरप्रिंट अनलॉक चालू हो गया" else "Fingerprint unlock enabled"
                } else {
                    if (isHindi()) "फिंगरप्रिंट अनलॉक बंद हो गया" else "Fingerprint unlock disabled"
                }
            )
        }
    }

    fun setDeviceCredentialFallback(enabled: Boolean) {
        viewModelScope.launch {
            prefsManager.setDeviceCredentialFallback(enabled)
        }
    }

    fun setAutoLockTimeout(seconds: Int) {
        viewModelScope.launch {
            prefsManager.setAutoLockTimeout(seconds)
        }
    }

    fun onAppBackgrounded() {
        val prefs = uiState.value.prefs
        if (!prefs.pinEnabled) return
        viewModelScope.launch {
            prefsManager.setLastBackgroundTimestamp(System.currentTimeMillis())
        }
    }

    fun onAppForegrounded() {
        viewModelScope.launch {
            val prefs = prefsManager.getSnapshot()
            if (!prefs.pinEnabled) return@launch
            if (prefs.biometricEnabled && BiometricAuthHelper.isBiometricEnrollmentChanged()) {
                prefsManager.setBiometricEnabled(enabled = false, enrollmentChanged = true)
                _pinUnlocked.value = false
                return@launch
            }
            if (AutoLockPolicy.shouldLock(
                    appLockEnabled = prefs.pinEnabled,
                    timeoutSeconds = prefs.autoLockTimeoutSeconds,
                    lastBackgroundMillis = prefs.lastBackgroundTimestampMillis,
                    nowMillis = System.currentTimeMillis()
                )
            ) {
                _pinUnlocked.value = false
            }
        }
    }

    // --- Language & Theme ---
    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { prefsManager.setLanguage(language) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsManager.setThemeMode(mode) }
    }

    fun setRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsManager.setRemindersEnabled(enabled)
            ReminderCheckWorker.schedule(getApplication(), enabled)
        }
    }

    // --- Personal Transactions + Bill Attachments CRUD ---
    fun savePersonalTransaction(
        existingId: String?,
        type: String,
        amountPaise: Long,
        categoryId: String,
        paymentMethod: String,
        timestampMillis: Long,
        description: String,
        notes: String,
        merchantName: String = "",
        billNumber: String = "",
        taxPaise: Long = 0L,
        ocrStatus: String = "NONE",
        pendingAttachments: List<BillAttachmentEntity> = emptyList(),
        removedAttachmentIds: List<String> = emptyList()
    ) {
        viewModelScope.launch {
            val entity = PersonalTransactionEntity(
                id = existingId ?: UUID.randomUUID().toString(),
                type = type,
                amountPaise = amountPaise,
                categoryId = categoryId,
                paymentMethod = paymentMethod,
                timestampMillis = timestampMillis,
                description = description.trim(),
                notes = notes.trim(),
                merchantName = merchantName.trim(),
                billNumber = billNumber.trim(),
                taxPaise = taxPaise,
                ocrStatus = ocrStatus
            )
            repo.savePersonalTransactionWithAttachments(entity, pendingAttachments, removedAttachmentIds)
            emitMessage(
                if (isHindi()) {
                    if (existingId == null) "प्रविष्टि सेव हो गई" else "प्रविष्टि अपडेट हो गई"
                } else {
                    if (existingId == null) "Transaction saved" else "Transaction updated"
                }
            )
        }
    }

    fun deletePersonalTransaction(id: String) {
        viewModelScope.launch {
            repo.deletePersonalTransaction(id)
            emitMessage(if (isHindi()) "प्रविष्टि हटा दी गई" else "Transaction deleted")
        }
    }

    fun deleteAttachment(attachment: BillAttachmentEntity) {
        viewModelScope.launch {
            repo.deleteAttachment(attachment)
            emitMessage(if (isHindi()) "बिल हटा दिया गया" else "Bill attachment removed")
        }
    }

    // --- Categories CRUD ---
    fun saveCategory(
        id: String?,
        nameEn: String,
        nameHi: String,
        type: String,
        iconKey: String,
        colorHex: Long
    ) {
        viewModelScope.launch {
            repo.saveCategory(id, nameEn, nameHi, type, iconKey, colorHex)
            emitMessage(if (isHindi()) "श्रेणी सेव हो गई" else "Category saved")
        }
    }

    fun deleteCategory(categoryId: String) {
        viewModelScope.launch {
            val deleted = repo.deleteCategoryIfUnused(categoryId)
            if (!deleted) {
                emitMessage(
                    if (isHindi()) "यह श्रेणी उपयोग में है, हटाया नहीं जा सकता"
                    else "Cannot delete: category has existing transactions"
                )
            } else {
                emitMessage(if (isHindi()) "श्रेणी हटा दी गई" else "Category deleted")
            }
        }
    }

    // --- Udhaar CRUD ---
    fun saveUdhaarEntry(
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
    ) {
        viewModelScope.launch {
            val person = if (existingPersonId != null) {
                val p = uiState.value.udhaarPersons.find { it.id == existingPersonId }
                if (p != null) {
                    if (mobileNumber.isNotBlank() && p.mobileNumber != mobileNumber.trim()) {
                        val updated = p.copy(mobileNumber = mobileNumber.trim())
                        repo.savePerson(updated)
                        updated
                    } else p
                } else {
                    repo.findOrCreatePerson(personName, mobileNumber)
                }
            } else {
                repo.findOrCreatePerson(personName, mobileNumber)
            }

            val entry = UdhaarEntryEntity(
                id = existingEntryId ?: UUID.randomUUID().toString(),
                personId = person.id,
                entryType = entryType,
                amountPaise = amountPaise,
                timestampMillis = timestampMillis,
                expectedDueDateMillis = expectedDueDateMillis,
                interestRatePercent = interestRatePercent,
                paymentMethod = paymentMethod,
                referenceNumber = referenceNumber.trim(),
                description = description.trim(),
                notes = notes.trim()
            )
            repo.saveUdhaarEntry(entry)
            emitMessage(if (isHindi()) "उधार खाता अपडेट हो गया" else "Udhaar entry saved")
        }
    }

    fun deleteUdhaarEntry(entryId: String) {
        viewModelScope.launch {
            repo.deleteUdhaarEntry(entryId)
            emitMessage(if (isHindi()) "प्रविष्टि हटा दी गई" else "Entry deleted")
        }
    }

    fun deletePerson(personId: String) {
        viewModelScope.launch {
            repo.deletePerson(personId)
            emitMessage(if (isHindi()) "खाता हटा दिया गया" else "Account deleted")
        }
    }

    // --- Google Account & Drive Backup ---
    fun setGoogleAccount(email: String, displayName: String) {
        viewModelScope.launch {
            prefsManager.setGoogleAccount(email, displayName)
            emitMessage(if (isHindi()) "जुड़ा: $email" else "Connected: $email")
        }
    }

    fun disconnectGoogleAccount() {
        viewModelScope.launch {
            prefsManager.clearGoogleAccount()
            prefsManager.setAutoBackup(false, AutoBackupFrequency.MANUAL)
            AutoBackupWorker.schedule(getApplication(), false, AutoBackupFrequency.MANUAL)
            emitMessage(if (isHindi()) "गूगल अकाउंट हटा दिया गया" else "Google account disconnected")
        }
    }

    fun setAutoBackup(enabled: Boolean, frequency: AutoBackupFrequency) {
        viewModelScope.launch {
            val effectiveFreq = if (enabled && frequency == AutoBackupFrequency.MANUAL) {
                AutoBackupFrequency.DAILY
            } else frequency
            prefsManager.setAutoBackup(enabled, effectiveFreq)
            AutoBackupWorker.schedule(getApplication(), enabled, effectiveFreq)
        }
    }

    fun performGoogleDriveBackup() {
        val prefs = uiState.value.prefs
        if (prefs.googleAccountEmail.isBlank()) {
            emitMessage(if (isHindi()) "कृपया पहले गूगल अकाउंट जोड़ें" else "Connect a Google Account first")
            return
        }
        viewModelScope.launch {
            _backupState.value = _backupState.value.copy(
                isBusy = true,
                progressLabel = if (isHindi()) "बिल और डेटा एन्क्रिप्ट हो रहा है..." else "Encrypting data & bill attachments..."
            )
            try {
                val payload = repo.buildBackupSnapshot(
                    languageCode = prefs.language.code,
                    themeCode = prefs.themeMode.code,
                    remindersEnabled = prefs.remindersEnabled
                )
                val passphrase = BackupCrypto.deriveAccountKey(prefs.googleAccountEmail)
                val encrypted = withContext(Dispatchers.Default) {
                    BackupSerializer.serializeEncrypted(payload, passphrase)
                }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ENGLISH).format(Date())
                val fileName = "expense_manager_backup_$stamp.exmbak"

                val token = GoogleDriveBackupClient.getAccessToken(getApplication(), prefs.googleAccountEmail)
                val uploaded = GoogleDriveBackupClient.uploadEncryptedBackup(token, fileName, encrypted)
                prefsManager.recordBackupMetadata(
                    timestampMillis = System.currentTimeMillis(),
                    sizeBytes = uploaded.sizeBytes,
                    status = "SUCCESS",
                    target = "Google Drive (${payload.billAttachments.size} bills)"
                )
                emitMessage(if (isHindi()) "गूगल ड्राइव बैकअप सफल!" else "Google Drive backup complete!")
            } catch (e: Exception) {
                prefsManager.recordBackupMetadata(
                    timestampMillis = System.currentTimeMillis(),
                    sizeBytes = 0L,
                    status = "FAILED",
                    target = "Google Drive"
                )
                emitMessage(
                    if (isHindi()) "बैकअप विफल: ${e.localizedMessage ?: "OAuth सेटअप जांचें"}"
                    else "Drive backup failed: ${e.localizedMessage ?: "Check Google OAuth setup"}"
                )
            } finally {
                _backupState.value = _backupState.value.copy(isBusy = false, progressLabel = "")
            }
        }
    }

    fun fetchGoogleDriveBackups() {
        val prefs = uiState.value.prefs
        if (prefs.googleAccountEmail.isBlank()) {
            emitMessage(if (isHindi()) "कृपया पहले गूगल अकाउंट जोड़ें" else "Connect a Google Account first")
            return
        }
        viewModelScope.launch {
            _backupState.value = _backupState.value.copy(
                isBusy = true,
                progressLabel = if (isHindi()) "बैकअप फ़ाइलें लोड हो रही हैं..." else "Listing Google Drive backups..."
            )
            try {
                val token = GoogleDriveBackupClient.getAccessToken(getApplication(), prefs.googleAccountEmail)
                val files = GoogleDriveBackupClient.listBackups(token)
                _backupState.value = _backupState.value.copy(
                    isBusy = false,
                    progressLabel = "",
                    driveFiles = files,
                    showDriveFilesDialog = true
                )
            } catch (e: Exception) {
                _backupState.value = _backupState.value.copy(isBusy = false, progressLabel = "")
                emitMessage(
                    if (isHindi()) "फ़ाइलें नहीं मिलीं: ${e.localizedMessage ?: "OAuth जांचें"}"
                    else "Could not list Drive backups: ${e.localizedMessage ?: "Check OAuth setup"}"
                )
            }
        }
    }

    fun dismissDriveFilesDialog() {
        _backupState.value = _backupState.value.copy(showDriveFilesDialog = false)
    }

    fun downloadDriveBackupForRestore(file: DriveBackupFile) {
        val prefs = uiState.value.prefs
        viewModelScope.launch {
            _backupState.value = _backupState.value.copy(
                isBusy = true,
                showDriveFilesDialog = false,
                progressLabel = if (isHindi()) "बैकअप डाउनलोड व सत्यापित हो रहा है..." else "Downloading & verifying backup..."
            )
            try {
                val token = GoogleDriveBackupClient.getAccessToken(getApplication(), prefs.googleAccountEmail)
                val raw = GoogleDriveBackupClient.downloadBackup(token, file.id)
                val passphrase = BackupCrypto.deriveAccountKey(prefs.googleAccountEmail)
                val payload = withContext(Dispatchers.Default) {
                    BackupSerializer.deserializeAndVerify(raw, passphrase)
                }
                _backupState.value = _backupState.value.copy(
                    isBusy = false,
                    progressLabel = "",
                    pendingRestorePayload = payload
                )
            } catch (e: Exception) {
                _backupState.value = _backupState.value.copy(isBusy = false, progressLabel = "")
                emitMessage(
                    if (isHindi()) "बैकअप सत्यापन विफल: ${e.localizedMessage}"
                    else "Backup verification failed: ${e.localizedMessage}"
                )
            }
        }
    }

    fun exportEncryptedBackupToUri(uri: Uri, passphrase: String) {
        val prefs = uiState.value.prefs
        viewModelScope.launch {
            _backupState.value = _backupState.value.copy(
                isBusy = true,
                progressLabel = if (isHindi()) "एन्क्रिप्टेड फ़ाइल सेव हो रही है..." else "Saving encrypted backup + bills..."
            )
            try {
                val payload = repo.buildBackupSnapshot(
                    languageCode = prefs.language.code,
                    themeCode = prefs.themeMode.code,
                    remindersEnabled = prefs.remindersEnabled
                )
                val bytes = withContext(Dispatchers.Default) {
                    BackupSerializer.serializeEncrypted(payload, passphrase)
                }
                withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use {
                        it.write(bytes)
                    } ?: error("Cannot open destination file")
                }
                prefsManager.recordBackupMetadata(
                    timestampMillis = System.currentTimeMillis(),
                    sizeBytes = bytes.size.toLong(),
                    status = "SUCCESS",
                    target = "Encrypted File (${payload.billAttachments.size} bills)"
                )
                emitMessage(if (isHindi()) "एन्क्रिप्टेड बैकअप फ़ाइल सेव हो गई" else "Encrypted backup file saved")
            } catch (e: Exception) {
                emitMessage(
                    if (isHindi()) "फ़ाइल सेव नहीं हुई: ${e.localizedMessage}"
                    else "Export failed: ${e.localizedMessage}"
                )
            } finally {
                _backupState.value = _backupState.value.copy(isBusy = false, progressLabel = "")
            }
        }
    }

    fun importEncryptedBackupFromUri(uri: Uri, passphrase: String) {
        viewModelScope.launch {
            _backupState.value = _backupState.value.copy(
                isBusy = true,
                progressLabel = if (isHindi()) "बैकअप फ़ाइल की जांच हो रही है..." else "Verifying backup file..."
            )
            try {
                val raw = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use {
                        it.readBytes()
                    } ?: error("Cannot read selected file")
                }
                val payload = withContext(Dispatchers.Default) {
                    BackupSerializer.deserializeAndVerify(raw, passphrase)
                }
                _backupState.value = _backupState.value.copy(
                    isBusy = false,
                    progressLabel = "",
                    pendingRestorePayload = payload
                )
            } catch (e: Exception) {
                _backupState.value = _backupState.value.copy(isBusy = false, progressLabel = "")
                emitMessage(
                    if (isHindi()) "गलत पासवर्ड या खराब फ़ाइल: ${e.localizedMessage}"
                    else "Invalid passphrase or corrupted file"
                )
            }
        }
    }

    fun dismissPendingRestore() {
        _backupState.value = _backupState.value.copy(pendingRestorePayload = null)
    }

    fun confirmRestore(replaceExisting: Boolean) {
        val payload = _backupState.value.pendingRestorePayload ?: return
        viewModelScope.launch {
            _backupState.value = _backupState.value.copy(
                isBusy = true,
                pendingRestorePayload = null,
                progressLabel = if (isHindi()) "डेटा और बिल वापस लाए जा रहे हैं..." else "Restoring records & bills..."
            )
            try {
                repo.restoreFromBackup(payload, replaceExisting, getApplication())
                prefsManager.setLanguage(AppLanguage.fromCode(payload.language))
                prefsManager.setThemeMode(ThemeMode.fromCode(payload.themeMode))
                prefsManager.setRemindersEnabled(payload.remindersEnabled)
                emitMessage(
                    if (isHindi()) "बैकअप और ${payload.billAttachments.size} बिल वापस आ गए!"
                    else "Restored data & ${payload.billAttachments.size} bill attachments!"
                )
            } catch (e: Exception) {
                emitMessage(
                    if (isHindi()) "रिस्टोर विफल: ${e.localizedMessage}"
                    else "Restore failed: ${e.localizedMessage}"
                )
            } finally {
                _backupState.value = _backupState.value.copy(isBusy = false, progressLabel = "")
            }
        }
    }

    // --- App Update & APK Download ---
    fun saveUpdateServerConfig(
        directApkUrl: String,
        manifestUrl: String,
        downloadPageUrl: String,
        trustedHostsRaw: String
    ) {
        val rawDirect = directApkUrl.trim()
        val cleanManifest = manifestUrl.trim()
        val cleanPage = downloadPageUrl.trim()
        val cleanHosts = trustedHostsRaw.trim()

        var normalizedDirect = rawDirect
        if (rawDirect.isNotEmpty()) {
            if (GoogleDriveUrlHelper.isDriveFolderUrl(rawDirect)) {
                emitMessage(
                    if (isHindi()) "यह Google Drive फ़ोल्डर लिंक है। डायरेक्ट डाउनलोड के लिए APK फ़ाइल का शेयर लिंक पेस्ट करें।"
                    else "That is a Google Drive folder link. Paste the APK file share link (uc?export=download&id=FILE_ID or /file/d/FILE_ID/view)."
                )
                return
            }
            if (GoogleDriveUrlHelper.isGoogleDriveUrl(rawDirect)) {
                val fileId = GoogleDriveUrlHelper.extractFileId(rawDirect)
                if (fileId == null) {
                    emitMessage(
                        if (isHindi()) "मान्य Google Drive APK फ़ाइल लिंक दर्ज करें।"
                        else "Enter a valid Google Drive APK file link with a file ID."
                    )
                    return
                }
                normalizedDirect = GoogleDriveUrlHelper.toUcDownloadUrl(rawDirect)
            } else {
                val valid = UpdateUrlValidator.validateHttpsUrl(rawDirect)
                if (valid.isFailure) {
                    emitMessage(
                        if (isHindi()) "केवल सुरक्षित HTTPS APK लिंक अनुमति है: ${valid.exceptionOrNull()?.message}"
                        else "Invalid APK URL: ${valid.exceptionOrNull()?.message}"
                    )
                    return
                }
            }
        }

        if (cleanManifest.isNotEmpty()) {
            if (GoogleDriveUrlHelper.isDriveFolderUrl(cleanManifest)) {
                emitMessage(
                    if (isHindi()) "यह Google Drive फ़ोल्डर लिंक है। कृपया version.json फ़ाइल का लिंक डालें, या इसे डाउनलोड पेज में डालें।"
                    else "That is a Google Drive folder link. Paste the version.json file link in Manifest URL, or put the folder link in Download Page."
                )
                return
            }
            val allowedHosts = UpdateUrlValidator.buildEffectiveTrustedHosts(cleanManifest, cleanHosts)
            val valid = UpdateUrlValidator.validateHttpsUrl(cleanManifest, allowedHosts)
            if (valid.isFailure) {
                emitMessage(
                    if (isHindi()) "केवल सुरक्षित HTTPS Google Drive या आधिकारिक URL अनुमति है: ${valid.exceptionOrNull()?.message}"
                    else "Invalid manifest URL: ${valid.exceptionOrNull()?.message}"
                )
                return
            }
        }
        if (cleanPage.isNotEmpty()) {
            val allowedHosts = UpdateUrlValidator.buildEffectiveTrustedHosts(
                cleanManifest.ifBlank { cleanPage },
                cleanHosts
            ).let { base ->
                if (GoogleDriveUrlHelper.isGoogleDriveUrl(cleanPage)) base + GoogleDriveUrlHelper.DRIVE_TRUSTED_HOSTS else base
            }
            val valid = UpdateUrlValidator.validateHttpsUrl(cleanPage, allowedHosts)
            if (valid.isFailure) {
                emitMessage(
                    if (isHindi()) "केवल सुरक्षित HTTPS Google Drive डाउनलोड पेज URL अनुमति है।"
                    else "Invalid download page URL: ${valid.exceptionOrNull()?.message}"
                )
                return
            }
        }

        viewModelScope.launch {
            prefsManager.saveUpdateServerConfig(normalizedDirect, cleanManifest, cleanPage, cleanHosts)
            _updateState.value = _updateState.value.copy(
                configuredDirectApkUrl = normalizedDirect.ifBlank { BuildConfig.UPDATE_DIRECT_APK_URL },
                configuredManifestUrl = cleanManifest.ifBlank { BuildConfig.UPDATE_MANIFEST_URL },
                configuredDownloadPageUrl = cleanPage.ifBlank { BuildConfig.UPDATE_DOWNLOAD_PAGE_URL },
                configuredTrustedHostsRaw = cleanHosts.ifBlank { BuildConfig.UPDATE_TRUSTED_HOSTS },
                driveFallbackBrowserUrl = "",
                statusMessage = if (normalizedDirect.isNotEmpty()) {
                    if (isHindi()) "पब्लिक Google Drive APK लिंक सेव हो गया! बिना लॉगिन के डाउनलोड करने के लिए 'Download Latest APK' दबाएँ।"
                    else "Public Google Drive APK link saved! Tap Download Latest APK to download without login."
                } else if (cleanManifest.isNotEmpty() || cleanPage.isNotEmpty()) {
                    if (isHindi()) "Google Drive अपडेट लिंक सेव हो गया!"
                    else "Google Drive update link saved!"
                } else "",
                isError = false,
                isUpToDate = false
            )
            emitMessage(if (isHindi()) "Google Drive अपडेट लिंक सेव हो गए" else "Google Drive APK link saved")
        }
    }

    fun checkForAppUpdates() {
        val state = _updateState.value
        if (state.isChecking || state.isDownloading) return
        val manifestUrl = state.configuredManifestUrl.trim()
        if (manifestUrl.isEmpty()) {
            val hasDirect = state.configuredDirectApkUrl.isNotBlank()
            _updateState.value = state.copy(
                isError = false,
                isUpToDate = false,
                statusMessage = if (hasDirect) {
                    if (isHindi()) "सीधा पब्लिक Google Drive APK लिंक सेट है। बिना लॉगिन के 'Download Latest APK' दबाएँ।"
                    else "Direct public Google Drive APK link is ready. Tap Download Latest APK to download without login."
                } else {
                    if (isHindi()) "अपडेट जांचने के लिए पब्लिक Google Drive APK या version.json लिंक जोड़ें।"
                    else "Add a public Google Drive APK link (or optional version.json link) to check and download updates."
                }
            )
            return
        }

        viewModelScope.launch {
            _updateState.value = _updateState.value.copy(
                isChecking = true,
                isError = false,
                isUpToDate = false,
                statusMessage = if (isHindi()) "अपडेट जांच रहा है..." else "Checking official server for updates..."
            )
            val result = AppUpdateManager.checkForUpdates(
                context = getApplication(),
                manifestUrl = manifestUrl,
                trustedHostsRaw = state.configuredTrustedHostsRaw
            )
            val now = System.currentTimeMillis()
            prefsManager.recordUpdateCheckTimestamp(now)

            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    val m = result.manifest
                    UpdateNotificationHelper.notifyUpdateAvailable(
                        context = getApplication(),
                        currentVersion = state.installedVersionName,
                        newVersion = m.versionName,
                        isHindi = isHindi()
                    )
                    _updateState.value = _updateState.value.copy(
                        isChecking = false,
                        isError = false,
                        isUpToDate = false,
                        availableManifest = m,
                        lastCheckedMillis = now,
                        statusMessage = if (isHindi()) {
                            "नया अपडेट उपलब्ध है: v${m.versionName} (${m.versionCode})"
                        } else {
                            "Update available: v${m.versionName} (code ${m.versionCode})"
                        }
                    )
                }
                is UpdateCheckResult.UpToDate -> {
                    _updateState.value = _updateState.value.copy(
                        isChecking = false,
                        isError = false,
                        isUpToDate = true,
                        availableManifest = null,
                        verifiedApk = null,
                        lastCheckedMillis = now,
                        statusMessage = if (isHindi()) {
                            "आप नवीनतम संस्करण का उपयोग कर रहे हैं"
                        } else {
                            "You are using the latest version"
                        }
                    )
                    emitMessage(if (isHindi()) "आप नवीनतम संस्करण का उपयोग कर रहे हैं" else "You are using the latest version")
                }
                UpdateCheckResult.NotConfigured -> {
                    _updateState.value = _updateState.value.copy(
                        isChecking = false,
                        isError = true,
                        isUpToDate = false,
                        statusMessage = if (isHindi()) {
                            "आधिकारिक अपडेट सर्वर URL सेट नहीं है।"
                        } else {
                            "Official update server URL is not configured."
                        }
                    )
                }
                is UpdateCheckResult.Error -> {
                    val msg = if (isHindi()) result.messageHi else result.messageEn
                    _updateState.value = _updateState.value.copy(
                        isChecking = false,
                        isError = true,
                        isUpToDate = false,
                        lastCheckedMillis = now,
                        statusMessage = msg
                    )
                }
            }
        }
    }

    fun downloadLatestApk() {
        val state = _updateState.value
        if (state.isDownloading) return

        val manifest = state.availableManifest
        val directApkUrl = state.configuredDirectApkUrl.trim()
        val pageUrl = manifest?.downloadPageUrl?.ifBlank { state.configuredDownloadPageUrl }
            ?: state.configuredDownloadPageUrl

        // 1) Manifest-backed verified APK download (when Check for Updates found a newer release)
        if (manifest != null && manifest.apkUrl.isNotBlank()) {
            startApkDownloadTask(
                labelVersion = manifest.versionName,
                initialTotalBytes = manifest.sizeBytes,
                fallbackUrl = manifest.downloadPageUrl.ifBlank { manifest.apkUrl }
            ) { onProgress, isCancelled ->
                AppUpdateManager.downloadAndVerifyApk(
                    context = getApplication(),
                    manifest = manifest,
                    manifestUrl = state.configuredManifestUrl,
                    trustedHostsRaw = state.configuredTrustedHostsRaw,
                    onProgress = onProgress,
                    isCancelled = isCancelled
                )
            }
            return
        }

        // 2) Direct public Google Drive APK download — NO Google login, NO OAuth, NO manifest required!
        if (directApkUrl.isNotBlank()) {
            startApkDownloadTask(
                labelVersion = "latest",
                initialTotalBytes = 0L,
                fallbackUrl = GoogleDriveUrlHelper.toBrowserViewUrl(directApkUrl)
            ) { onProgress, isCancelled ->
                AppUpdateManager.downloadDirectApkFromGoogleDrive(
                    context = getApplication(),
                    directUrl = directApkUrl,
                    trustedHostsRaw = state.configuredTrustedHostsRaw,
                    onProgress = onProgress,
                    isCancelled = isCancelled
                )
            }
            return
        }

        // 3) Manifest URL configured but not fetched yet -> check it
        if (state.configuredManifestUrl.isNotBlank()) {
            checkForAppUpdates()
            return
        }

        // 4) Download page / folder link only -> open in browser (no login required for public link)
        if (pageUrl.isNotBlank()) {
            openOfficialDownloadPage()
            return
        }

        // 5) Nothing configured yet -> honest prompt, never fake a download
        _updateState.value = state.copy(
            isError = false,
            statusMessage = if (isHindi()) {
                "अभी कोई पब्लिक Google Drive APK लिंक सेट नहीं है। 'Set Google Drive Link' दबाएँ।"
            } else {
                "No public Google Drive APK link is configured yet. Paste your Anyone-with-the-link URL in settings."
            }
        )
    }

    private fun startApkDownloadTask(
        labelVersion: String,
        initialTotalBytes: Long,
        fallbackUrl: String,
        execute: suspend (
            onProgress: (downloadedBytes: Long, totalBytes: Long, percent: Int) -> Unit,
            isCancelled: () -> Boolean
        ) -> ApkVerificationResult
    ) {
        downloadCancelRequested = false
        downloadJob = viewModelScope.launch {
            _updateState.value = _updateState.value.copy(
                isDownloading = true,
                downloadProgressPercent = 0,
                downloadedBytes = 0L,
                totalBytes = initialTotalBytes,
                verifiedApk = null,
                driveFallbackBrowserUrl = "",
                isError = false,
                statusMessage = if (isHindi()) {
                    "Google Drive से बिना लॉगिन APK डाउनलोड हो रहा है..."
                } else {
                    "Downloading APK directly from Google Drive (no login)..."
                }
            )
            UpdateNotificationHelper.notifyDownloadProgress(
                context = getApplication(),
                percent = 0,
                versionName = labelVersion,
                isHindi = isHindi()
            )

            val result = execute(
                { downloaded, total, pct ->
                    _updateState.value = _updateState.value.copy(
                        downloadedBytes = downloaded,
                        totalBytes = total,
                        downloadProgressPercent = pct
                    )
                    UpdateNotificationHelper.notifyDownloadProgress(
                        context = getApplication(),
                        percent = pct,
                        versionName = labelVersion,
                        isHindi = isHindi()
                    )
                },
                { downloadCancelRequested }
            )

            when (result) {
                is ApkVerificationResult.Verified -> {
                    UpdateNotificationHelper.notifyDownloadComplete(
                        context = getApplication(),
                        versionName = result.versionName,
                        isHindi = isHindi()
                    )
                    val isSameVer = result.versionCode == _updateState.value.installedVersionCode
                    _updateState.value = _updateState.value.copy(
                        isDownloading = false,
                        downloadProgressPercent = 100,
                        verifiedApk = result,
                        driveFallbackBrowserUrl = "",
                        isError = false,
                        statusMessage = if (isSameVer) {
                            if (isHindi()) "APK डाउनलोड व सत्यापित (v${result.versionName} • वर्तमान संस्करण के बराबर)। इंस्टॉल करने के लिए तैयार।"
                            else "APK downloaded & signature verified (v${result.versionName} • matches installed version). Ready to install."
                        } else {
                            if (isHindi()) "डाउनलोड व हस्ताक्षर सत्यापन पूर्ण! (v${result.versionName}) इंस्टॉल करने के लिए तैयार।"
                            else "Download complete & signing certificate verified! (v${result.versionName}) Ready to install."
                        }
                    )
                    emitMessage(if (isHindi()) "APK सत्यापित हो गया — इंस्टॉल करने के लिए तैयार" else "APK verified — ready to install")
                }
                is ApkVerificationResult.Failed -> {
                    UpdateNotificationHelper.cancelDownloadNotification(getApplication())
                    val msg = if (isHindi()) result.messageHi else result.messageEn
                    _updateState.value = _updateState.value.copy(
                        isDownloading = false,
                        downloadProgressPercent = 0,
                        verifiedApk = null,
                        driveFallbackBrowserUrl = fallbackUrl,
                        isError = true,
                        statusMessage = msg
                    )
                    emitMessage(msg)
                }
            }
        }
    }

    fun cancelApkDownload() {
        downloadCancelRequested = true
        downloadJob?.cancel()
        UpdateNotificationHelper.cancelDownloadNotification(getApplication())
        _updateState.value = _updateState.value.copy(
            isDownloading = false,
            downloadProgressPercent = 0,
            statusMessage = if (isHindi()) "डाउनलोड रद्द किया गया।" else "Download cancelled."
        )
    }

    fun openOfficialDownloadPage() {
        val state = _updateState.value
        val targetUrl = state.driveFallbackBrowserUrl
            .ifBlank { state.availableManifest?.downloadPageUrl.orEmpty() }
            .ifBlank { state.configuredDirectApkUrl }
            .ifBlank { state.configuredDownloadPageUrl }
        if (targetUrl.isBlank()) {
            emitMessage(if (isHindi()) "डाउनलोड लिंक सेट नहीं है" else "Public Google Drive download link is not set yet")
            return
        }
        val res = AppUpdateManager.openOfficialDownloadPage(
            context = getApplication(),
            url = if (GoogleDriveUrlHelper.isGoogleDriveUrl(targetUrl)) {
                GoogleDriveUrlHelper.toBrowserViewUrl(targetUrl)
            } else targetUrl,
            manifestUrl = state.configuredManifestUrl,
            trustedHostsRaw = state.configuredTrustedHostsRaw
        )
        res.onFailure { err ->
            emitMessage(
                if (isHindi()) "डाउनलोड पेज नहीं खुला: ${err.localizedMessage}"
                else "Cannot open download page: ${err.localizedMessage}"
            )
        }
    }

    fun requestInstallVerifiedApk() {
        val verified = _updateState.value.verifiedApk ?: return
        if (!AppUpdateManager.canRequestPackageInstalls(getApplication())) {
            _updateState.value = _updateState.value.copy(
                needsUnknownSourcePermission = true,
                showInstallConfirmDialog = false
            )
            return
        }
        _updateState.value = _updateState.value.copy(
            needsUnknownSourcePermission = false,
            showInstallConfirmDialog = true
        )
    }

    fun dismissInstallDialogs() {
        _updateState.value = _updateState.value.copy(
            showInstallConfirmDialog = false,
            needsUnknownSourcePermission = false
        )
    }

    fun openUnknownSourceSettings() {
        _updateState.value = _updateState.value.copy(needsUnknownSourcePermission = false)
        val opened = AppUpdateManager.launchUnknownAppSourcesSettings(getApplication())
        if (!opened) {
            emitMessage(
                if (isHindi()) "कृपया सेटिंग्स में 'अज्ञात ऐप्स इंस्टॉल करें' अनुमति चालू करें।"
                else "Enable 'Install unknown apps' in Android Settings for Expense Manager."
            )
        }
    }

    fun confirmAndLaunchApkInstaller() {
        val verified = _updateState.value.verifiedApk ?: return
        _updateState.value = _updateState.value.copy(showInstallConfirmDialog = false)
        if (!AppUpdateManager.canRequestPackageInstalls(getApplication())) {
            _updateState.value = _updateState.value.copy(needsUnknownSourcePermission = true)
            return
        }
        val res = AppUpdateManager.launchOfficialPackageInstaller(getApplication(), verified)
        res.onFailure { err ->
            emitMessage(
                if (isHindi()) "पैकेज इंस्टॉलर नहीं खुला: ${err.localizedMessage}"
                else "Could not open package installer: ${err.localizedMessage}"
            )
        }
    }

    fun refreshInstallPermissionStatus() {
        val state = _updateState.value
        if (state.needsUnknownSourcePermission && AppUpdateManager.canRequestPackageInstalls(getApplication())) {
            _updateState.value = state.copy(
                needsUnknownSourcePermission = false,
                showInstallConfirmDialog = state.verifiedApk != null
            )
        }
    }

    private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
}
