package com.example.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.db.AppDatabase
import com.example.data.prefs.AutoBackupFrequency
import com.example.data.prefs.PreferencesManager
import com.example.data.repository.ExpenseRepository
import com.example.security.BackupCrypto
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class AutoBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefsManager = PreferencesManager(applicationContext)
        val prefs = prefsManager.getSnapshot()
        if (!prefs.autoBackupEnabled || prefs.autoBackupFrequency == AutoBackupFrequency.MANUAL) {
            return Result.success()
        }

        val repo = ExpenseRepository(AppDatabase.getInstance(applicationContext))
        return try {
            val payload = repo.buildBackupSnapshot(
                languageCode = prefs.language.code,
                themeCode = prefs.themeMode.code,
                remindersEnabled = prefs.remindersEnabled
            )
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ENGLISH).format(Date())
            val fileName = "expense_manager_auto_$stamp.exmbak"

            if (prefs.googleAccountEmail.isNotBlank()) {
                val passphrase = BackupCrypto.deriveAccountKey(prefs.googleAccountEmail)
                val encrypted = BackupSerializer.serializeEncrypted(payload, passphrase)

                // Always keep an encrypted local safety snapshot too
                val dir = File(applicationContext.filesDir, "backups").apply { mkdirs() }
                File(dir, "latest_auto.exmbak").writeBytes(encrypted)

                val token = GoogleDriveBackupClient.getAccessToken(applicationContext, prefs.googleAccountEmail)
                val uploaded = GoogleDriveBackupClient.uploadEncryptedBackup(token, fileName, encrypted)
                prefsManager.recordBackupMetadata(
                    timestampMillis = System.currentTimeMillis(),
                    sizeBytes = uploaded.sizeBytes,
                    status = "SUCCESS",
                    target = "Google Drive"
                )
            } else {
                // Local-only encrypted safety snapshot if no Google account linked
                val key = BackupCrypto.deriveAccountKey("local-device-backup")
                val encrypted = BackupSerializer.serializeEncrypted(payload, key)
                val dir = File(applicationContext.filesDir, "backups").apply { mkdirs() }
                val out = File(dir, "latest_auto.exmbak")
                out.writeBytes(encrypted)
                prefsManager.recordBackupMetadata(
                    timestampMillis = System.currentTimeMillis(),
                    sizeBytes = out.length(),
                    status = "SUCCESS",
                    target = "Local Encrypted"
                )
            }
            Result.success()
        } catch (_: Exception) {
            prefsManager.recordBackupMetadata(
                timestampMillis = System.currentTimeMillis(),
                sizeBytes = 0L,
                status = "FAILED",
                target = if (prefs.googleAccountEmail.isNotBlank()) "Google Drive" else "Local Encrypted"
            )
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "expense_manager_auto_backup"

        fun schedule(context: Context, enabled: Boolean, frequency: AutoBackupFrequency) {
            val wm = WorkManager.getInstance(context)
            if (!enabled || frequency == AutoBackupFrequency.MANUAL) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }
            val intervalDays = when (frequency) {
                AutoBackupFrequency.DAILY -> 1L
                AutoBackupFrequency.WEEKLY -> 7L
                AutoBackupFrequency.MONTHLY -> 30L
                AutoBackupFrequency.MANUAL -> return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(intervalDays, TimeUnit.DAYS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
