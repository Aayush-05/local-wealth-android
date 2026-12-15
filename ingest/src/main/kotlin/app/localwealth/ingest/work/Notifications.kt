package app.localwealth.ingest.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo

/** Notification channels. Expedited work on Android 11 and below needs a foreground notification. */
object Notifications {
    const val CHANNEL_WORK = "lw.work"
    const val CHANNEL_ALERTS = "lw.alerts"
    const val CHANNEL_DIGEST = "lw.digest"

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_WORK, "Reading messages", NotificationManager.IMPORTANCE_MIN),
                NotificationChannel(CHANNEL_ALERTS, "Money alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Bills due, refunds overdue, unusual charges"
                },
                NotificationChannel(CHANNEL_DIGEST, "Weekly summary", NotificationManager.IMPORTANCE_LOW),
            ),
        )
    }

    fun scanning(context: Context): ForegroundInfo {
        ensureChannels(context)
        val n = NotificationCompat.Builder(context, CHANNEL_WORK)
            .setSmallIcon(app.localwealth.ingest.R.drawable.ic_stat_lw)
            .setContentTitle("Reading your bank messages")
            .setContentText("On this phone only")
            .setOngoing(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ForegroundInfo(4201, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(4201, n)
    }
}
