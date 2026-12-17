package com.walkerpro.app.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.walkerpro.app.R

/** Local notifications for alerts; FCM can reuse the same channel later. */
object Notifications {
    private const val CHANNEL = "walker_alerts"

    private fun manager(c: Context) = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun ensureChannel(c: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager(c).createNotificationChannel(
                NotificationChannel(CHANNEL, "Walker alerts", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    fun show(c: Context, title: String, text: String, id: Int = 1001) {
        ensureChannel(c)
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .build()
        runCatching { manager(c).notify(id, n) }
    }

    /** Called from the background worker: notify when there are unseen alerts. */
    suspend fun maybeNotify(c: Context) {
        if (!c.notifMaster) return
        val token = runCatching { Walker.ensureToken(c, InstallationId.get(c)) }.getOrNull() ?: return
        val unseen = runCatching {
            Walker.api.alerts("Bearer $token").items.count { it.seen == 0 }
        }.getOrDefault(0)
        if (unseen > 0) show(c, "Walker pro", "You have $unseen new notification${if (unseen > 1) "s" else ""}")
    }
}
