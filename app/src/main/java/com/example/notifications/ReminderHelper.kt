package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.AccountingEngine
import com.example.data.db.AppDatabase
import com.example.data.prefs.PreferencesManager
import com.example.util.Formatters
import java.util.concurrent.TimeUnit

object ReminderHelper {
    const val CHANNEL_ID = "udhaar_reminders"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Udhaar Reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Collection and repayment due date reminders"
            }
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun notifyDue(context: Context, id: Int, title: String, message: String) {
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}

class ReminderCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = PreferencesManager(applicationContext).getSnapshot()
        if (!prefs.remindersEnabled) return Result.success()

        val db = AppDatabase.getInstance(applicationContext)
        val persons = db.udhaarPersonDao().getAll()
        val entries = db.udhaarEntryDao().getAll()
        val summary = AccountingEngine.computeUdhaarSummary(persons, entries)

        val isHi = prefs.language.code == "hi"
        if (summary.overdueReminders.isNotEmpty()) {
            val top = summary.overdueReminders.first()
            val title = if (isHi) "बकाया उधार अनुस्मारक" else "Overdue Udhaar Reminder"
            val msg = if (isHi) {
                "${top.person.fullName} — ${Formatters.formatInr(top.remainingForSidePaise)} (${summary.overdueReminders.size} बकाया)"
            } else {
                "${top.person.fullName} — ${Formatters.formatInr(top.remainingForSidePaise)} (${summary.overdueReminders.size} overdue)"
            }
            ReminderHelper.notifyDue(applicationContext, 1001, title, msg)
        } else if (summary.upcomingReminders.isNotEmpty()) {
            val top = summary.upcomingReminders.first()
            val title = if (isHi) "आगामी भुगतान अनुस्मारक" else "Upcoming Payment Reminder"
            val msg = if (isHi) {
                "${top.person.fullName} — ${Formatters.formatInr(top.remainingForSidePaise)} (${Formatters.formatShortDate(top.dueDateMillis)})"
            } else {
                "${top.person.fullName} — ${Formatters.formatInr(top.remainingForSidePaise)} due ${Formatters.formatShortDate(top.dueDateMillis)}"
            }
            ReminderHelper.notifyDue(applicationContext, 1002, title, msg)
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_NAME = "udhaar_reminder_check"

        fun schedule(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(UNIQUE_NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<ReminderCheckWorker>(1, TimeUnit.DAYS).build()
            wm.enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
