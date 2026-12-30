package com.example.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.notifications.ReminderHelper

object UpdateNotificationHelper {
    const val CHANNEL_ID = "app_updates"
    private const val NOTIF_UPDATE_AVAILABLE = 2001
    private const val NOTIF_DOWNLOAD = 2002

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "App Updates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "App update availability and APK download progress notifications"
            }
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun openSettingsPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, 3)
        }
        return PendingIntent.getActivity(
            context,
            200,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun notifyUpdateAvailable(
        context: Context,
        currentVersion: String,
        newVersion: String,
        isHindi: Boolean
    ) {
        if (!ReminderHelper.hasNotificationPermission(context)) return
        ensureChannel(context)
        val title = if (isHindi) "नया अपडेट उपलब्ध है (v$newVersion)" else "Update Available (v$newVersion)"
        val text = if (isHindi) {
            "वर्तमान संस्करण v$currentVersion से v$newVersion पर अपडेट करने के लिए टैप करें।"
        } else {
            "Tap to download v$newVersion (installed: v$currentVersion)."
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openSettingsPendingIntent(context))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIF_UPDATE_AVAILABLE, notification)
    }

    fun notifyDownloadProgress(
        context: Context,
        percent: Int,
        versionName: String,
        isHindi: Boolean
    ) {
        if (!ReminderHelper.hasNotificationPermission(context)) return
        ensureChannel(context)
        val title = if (isHindi) "अपडेट डाउनलोड हो रहा है (v$versionName)" else "Downloading Update (v$versionName)"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText("$percent%")
            .setProgress(100, percent.coerceIn(0, 100), percent <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openSettingsPendingIntent(context))
            .build()
        NotificationManagerCompat.from(context).notify(NOTIF_DOWNLOAD, notification)
    }

    fun notifyDownloadComplete(
        context: Context,
        versionName: String,
        isHindi: Boolean
    ) {
        if (!ReminderHelper.hasNotificationPermission(context)) return
        ensureChannel(context)
        val title = if (isHindi) "डाउनलोड पूर्ण — इंस्टॉल करने के लिए तैयार" else "Download Complete — Ready to Install"
        val text = if (isHindi) {
            "Expense Manager v$versionName सत्यापित हो चुका है। इंस्टॉल करने के लिए टैप करें।"
        } else {
            "Expense Manager v$versionName passed signature verification. Tap to install."
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openSettingsPendingIntent(context))
            .setAutoCancel(true)
            .setOngoing(false)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIF_DOWNLOAD, notification)
    }

    fun cancelDownloadNotification(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIF_DOWNLOAD)
    }
}
