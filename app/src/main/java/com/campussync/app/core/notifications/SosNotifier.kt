package com.campussync.app.core.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.campussync.app.MainActivity
import com.campussync.app.R
import com.campussync.app.data.model.SosAlert

/**
 * High-priority notifications for new SOS alerts, for security staff who have the
 * app open. This is not background push: without a server the listener lives in
 * the running app (or the optional push relay described in docs/PUSH.md).
 */
object SosNotifier {

    const val CHANNEL_ID = "sos_alerts"

    private const val MAX_TITLE_LENGTH = 80
    private const val MAX_BODY_LENGTH = 160

    fun createChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "SOS alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Campus SOS alerts from students at your college."
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun show(context: Context, alert: SosAlert) {
        // SOS ignores quiet hours: it is the one notification that must break
        // through. Only the explicit SOS switch can silence it.
        if (!NotificationGate.sosEnabled()) return
        createChannel(context)

        // High-importance notifications sound and vibrate; when the student has
        // turned notifications off, at least vibrate while the app is open.
        if (!canNotify(context)) {
            vibrate(context)
            return
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            alert.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = "SOS alert: ${alert.userName.ifBlank { "A student" }}"
        val body = buildString {
            append(alert.locationNote.ifBlank { "No location note" })
            if (alert.phone.isNotBlank()) {
                append(" • ")
                append(alert.phone)
            }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title.take(MAX_TITLE_LENGTH))
            .setContentText(body.take(MAX_BODY_LENGTH))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.take(MAX_BODY_LENGTH)))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(alert.id.hashCode(), notification)
        } catch (_: SecurityException) {
            // Keep the foreground SOS fallback if notification permission changes.
            vibrate(context)
        }
    }

    private fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    @Suppress("DEPRECATION")
    private fun vibrate(context: Context) {
        val vibrator = context.getSystemService(Vibrator::class.java) ?: return
        if (!vibrator.hasVibrator()) return
        vibrator.vibrate(VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}
