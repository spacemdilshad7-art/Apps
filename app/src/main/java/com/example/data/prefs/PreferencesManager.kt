package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.security.AutoLockPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "expense_manager_prefs")

enum class AppLanguage(val code: String) {
    ENGLISH("en"),
    HINDI("hi");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            if (code == "hi") HINDI else ENGLISH
    }
}

enum class ThemeMode(val code: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromCode(code: String?): ThemeMode = when (code) {
            "light" -> LIGHT
            "dark" -> DARK
            else -> SYSTEM
        }
    }
}

enum class AutoBackupFrequency(val code: String) {
    MANUAL("manual"),
    DAILY("daily"),
    WEEKLY("weekly"),
    MONTHLY("monthly");

    companion object {
        fun fromCode(code: String?): AutoBackupFrequency = when (code) {
            "daily" -> DAILY
            "weekly" -> WEEKLY
            "monthly" -> MONTHLY
            else -> MANUAL
        }
    }
}

data class UserPreferences(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val pinEnabled: Boolean = false,
    val pinHash: String = "",
    val pinSalt: String = "",
    val pinLength: Int = 4,
    val biometricEnabled: Boolean = false,
    val deviceCredentialFallback: Boolean = false,
    val autoLockTimeoutSeconds: Int = AutoLockPolicy.IMMEDIATE,
    val biometricEnrollmentChanged: Boolean = false,
    val lastBackgroundTimestampMillis: Long = 0L,
    val remindersEnabled: Boolean = true,
    val autoBackupEnabled: Boolean = false,
    val autoBackupFrequency: AutoBackupFrequency = AutoBackupFrequency.MANUAL,
    val googleAccountEmail: String = "",
    val googleAccountName: String = "",
    val lastBackupTimestampMillis: Long = 0L,
    val lastBackupSizeBytes: Long = 0L,
    val lastBackupStatus: String = "",
    val lastBackupTarget: String = "",
    val updateDirectApkUrl: String = "",
    val updateManifestUrl: String = "",
    val updateDownloadPageUrl: String = "",
    val updateTrustedHosts: String = "",
    val lastUpdateCheckMillis: Long = 0L
)

class PreferencesManager(private val context: Context) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PIN_ENABLED = booleanPreferencesKey("pin_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val PIN_LENGTH = stringPreferencesKey("pin_length")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val DEVICE_CRED_FALLBACK = booleanPreferencesKey("device_cred_fallback")
        val AUTO_LOCK_TIMEOUT = intPreferencesKey("auto_lock_timeout")
        val BIO_ENROLL_CHANGED = booleanPreferencesKey("bio_enroll_changed")
        val LAST_BG_TS = longPreferencesKey("last_bg_ts")
        val REMINDERS_ENABLED = booleanPreferencesKey("reminders_enabled")
        val AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        val AUTO_BACKUP_FREQUENCY = stringPreferencesKey("auto_backup_frequency")
        val GOOGLE_EMAIL = stringPreferencesKey("google_email")
        val GOOGLE_NAME = stringPreferencesKey("google_name")
        val LAST_BACKUP_TS = longPreferencesKey("last_backup_ts")
        val LAST_BACKUP_SIZE = longPreferencesKey("last_backup_size")
        val LAST_BACKUP_STATUS = stringPreferencesKey("last_backup_status")
        val LAST_BACKUP_TARGET = stringPreferencesKey("last_backup_target")
        val UPDATE_DIRECT_APK_URL = stringPreferencesKey("update_direct_apk_url")
        val UPDATE_MANIFEST_URL = stringPreferencesKey("update_manifest_url")
        val UPDATE_DOWNLOAD_PAGE_URL = stringPreferencesKey("update_download_page_url")
        val UPDATE_TRUSTED_HOSTS = stringPreferencesKey("update_trusted_hosts")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE]),
            themeMode = ThemeMode.fromCode(prefs[Keys.THEME_MODE]),
            pinEnabled = prefs[Keys.PIN_ENABLED] ?: false,
            pinHash = prefs[Keys.PIN_HASH] ?: "",
            pinSalt = prefs[Keys.PIN_SALT] ?: "",
            pinLength = prefs[Keys.PIN_LENGTH]?.toIntOrNull() ?: 4,
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            deviceCredentialFallback = prefs[Keys.DEVICE_CRED_FALLBACK] ?: false,
            autoLockTimeoutSeconds = prefs[Keys.AUTO_LOCK_TIMEOUT] ?: AutoLockPolicy.IMMEDIATE,
            biometricEnrollmentChanged = prefs[Keys.BIO_ENROLL_CHANGED] ?: false,
            lastBackgroundTimestampMillis = prefs[Keys.LAST_BG_TS] ?: 0L,
            remindersEnabled = prefs[Keys.REMINDERS_ENABLED] ?: true,
            autoBackupEnabled = prefs[Keys.AUTO_BACKUP_ENABLED] ?: false,
            autoBackupFrequency = AutoBackupFrequency.fromCode(prefs[Keys.AUTO_BACKUP_FREQUENCY]),
            googleAccountEmail = prefs[Keys.GOOGLE_EMAIL] ?: "",
            googleAccountName = prefs[Keys.GOOGLE_NAME] ?: "",
            lastBackupTimestampMillis = prefs[Keys.LAST_BACKUP_TS] ?: 0L,
            lastBackupSizeBytes = prefs[Keys.LAST_BACKUP_SIZE] ?: 0L,
            lastBackupStatus = prefs[Keys.LAST_BACKUP_STATUS] ?: "",
            lastBackupTarget = prefs[Keys.LAST_BACKUP_TARGET] ?: "",
            updateDirectApkUrl = prefs[Keys.UPDATE_DIRECT_APK_URL] ?: "",
            updateManifestUrl = prefs[Keys.UPDATE_MANIFEST_URL] ?: "",
            updateDownloadPageUrl = prefs[Keys.UPDATE_DOWNLOAD_PAGE_URL] ?: "",
            updateTrustedHosts = prefs[Keys.UPDATE_TRUSTED_HOSTS] ?: "",
            lastUpdateCheckMillis = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L
        )
    }

    suspend fun getSnapshot(): UserPreferences = preferencesFlow.first()

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.code }
    }

    suspend fun setPin(enabled: Boolean, hash: String, salt: String, length: Int) {
        context.dataStore.edit {
            it[Keys.PIN_ENABLED] = enabled
            it[Keys.PIN_HASH] = hash
            it[Keys.PIN_SALT] = salt
            it[Keys.PIN_LENGTH] = length.toString()
        }
    }

    suspend fun disablePin() {
        context.dataStore.edit {
            it[Keys.PIN_ENABLED] = false
            it[Keys.PIN_HASH] = ""
            it[Keys.PIN_SALT] = ""
            it[Keys.BIOMETRIC_ENABLED] = false
            it[Keys.BIO_ENROLL_CHANGED] = false
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean, enrollmentChanged: Boolean = false) {
        context.dataStore.edit {
            it[Keys.BIOMETRIC_ENABLED] = enabled
            it[Keys.BIO_ENROLL_CHANGED] = enrollmentChanged
        }
    }

    suspend fun setDeviceCredentialFallback(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DEVICE_CRED_FALLBACK] = enabled }
    }

    suspend fun setAutoLockTimeout(seconds: Int) {
        context.dataStore.edit { it[Keys.AUTO_LOCK_TIMEOUT] = seconds }
    }

    suspend fun setLastBackgroundTimestamp(ts: Long) {
        context.dataStore.edit { it[Keys.LAST_BG_TS] = ts }
    }

    suspend fun setRemindersEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REMINDERS_ENABLED] = enabled }
    }

    suspend fun setAutoBackup(enabled: Boolean, frequency: AutoBackupFrequency) {
        context.dataStore.edit {
            it[Keys.AUTO_BACKUP_ENABLED] = enabled
            it[Keys.AUTO_BACKUP_FREQUENCY] = frequency.code
        }
    }

    suspend fun setGoogleAccount(email: String, name: String) {
        context.dataStore.edit {
            it[Keys.GOOGLE_EMAIL] = email
            it[Keys.GOOGLE_NAME] = name
        }
    }

    suspend fun clearGoogleAccount() {
        context.dataStore.edit {
            it[Keys.GOOGLE_EMAIL] = ""
            it[Keys.GOOGLE_NAME] = ""
        }
    }

    suspend fun recordBackupMetadata(timestampMillis: Long, sizeBytes: Long, status: String, target: String) {
        context.dataStore.edit {
            it[Keys.LAST_BACKUP_TS] = timestampMillis
            it[Keys.LAST_BACKUP_SIZE] = sizeBytes
            it[Keys.LAST_BACKUP_STATUS] = status
            it[Keys.LAST_BACKUP_TARGET] = target
        }
    }

    suspend fun saveUpdateServerConfig(
        directApkUrl: String,
        manifestUrl: String,
        downloadPageUrl: String,
        trustedHosts: String
    ) {
        context.dataStore.edit {
            it[Keys.UPDATE_DIRECT_APK_URL] = directApkUrl.trim()
            it[Keys.UPDATE_MANIFEST_URL] = manifestUrl.trim()
            it[Keys.UPDATE_DOWNLOAD_PAGE_URL] = downloadPageUrl.trim()
            it[Keys.UPDATE_TRUSTED_HOSTS] = trustedHosts.trim()
        }
    }

    suspend fun recordUpdateCheckTimestamp(timestampMillis: Long) {
        context.dataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = timestampMillis }
    }
}
