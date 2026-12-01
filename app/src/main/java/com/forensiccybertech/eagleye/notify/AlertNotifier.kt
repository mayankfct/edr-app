package com.forensiccybertech.eagleye.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.forensiccybertech.eagleye.MainActivity
import com.forensiccybertech.eagleye.data.Alert

object AlertNotifier {
    const val EXTRA_ALERT_ID = "alert_id"
    private const val CHANNEL = "alerts"
    private const val GROUP = "eagleye_alerts"
    private const val SUMMARY_ID = 1
    private const val MAX_INDIVIDUAL = 5

    fun ensureChannel(ctx: Context) {
        val ch = NotificationChannel(CHANNEL, "Security alerts", NotificationManager.IMPORTANCE_HIGH)
            .apply { description = "New EaglEye security alerts at or above your chosen severity" }
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    fun hasPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun canPost(ctx: Context) = hasPermission(ctx) && NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    @SuppressLint("MissingPermission")   // checked in canPost()
    fun post(ctx: Context, alerts: List<Alert>) {
        if (alerts.isEmpty() || !canPost(ctx)) return
        val nm = NotificationManagerCompat.from(ctx)
        fun openIntent(alertId: String?) = PendingIntent.getActivity(
            ctx, alertId?.hashCode() ?: 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .apply { if (alertId != null) putExtra(EXTRA_ALERT_ID, alertId) },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = openIntent(null)
        // On the lock screen show only a generic line; rule names and hostnames appear once the device is unlocked.
        val generic = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("EaglEye security alert").setContentText("Unlock to view").build()

        alerts.take(MAX_INDIVIDUAL).forEach { a ->
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("${a.severity.uppercase()} · ${a.ruleName.ifEmpty { "New alert" }}")
                .setContentText(listOf(a.hostname, a.processName).filter { it.isNotEmpty() }.joinToString(" · "))
                .setContentIntent(openIntent(a.id)).setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(generic)
                .setGroup(GROUP).build()
            nm.notify(a.id.hashCode(), n)
        }
        if (alerts.size > 1) {
            nm.notify(SUMMARY_ID, NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("${alerts.size} new alerts").setContentText("Tap to open EaglEye")
                .setContentIntent(open).setAutoCancel(true).setGroup(GROUP).setGroupSummary(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(generic).build())
        }
    }
}
