package app.localwealth.ingest.work

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.localwealth.core.data.AccountBalances
import app.localwealth.core.data.InsightsService
import app.localwealth.core.database.dao.AccountDao
import app.localwealth.core.database.dao.AlertDao
import app.localwealth.core.database.toModel
import app.localwealth.core.model.AlertType
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant

/** Re-detects recurring payments, runs alert checks and notifies about the important ones. */
@HiltWorker
class InsightsWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val insights: InsightsService,
    private val balances: AccountBalances,
    private val accountDao: AccountDao,
    private val alertDao: AlertDao,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val started = Instant.now()
        insights.refreshRecurring()
        insights.runAlerts(balances.compute(accountDao.all().map { it.toModel() }))
        notifyNew(started)
        return Result.success()
    }

    private suspend fun notifyNew(since: Instant) {
        if (ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33) return
        val important = setOf(AlertType.CARD_DUE, AlertType.REFUND_OVERDUE, AlertType.DUPLICATE_CHARGE, AlertType.LOW_BALANCE_RISK, AlertType.UNUSUAL_AMOUNT, AlertType.PRICE_INCREASE)
        val launch = applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName)
        val pi = launch?.let { PendingIntent.getActivity(applicationContext, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        alertDao.observeUnseen().first().filter { it.type in important && !it.createdAt.isBefore(since) }.forEach { a ->
            val text = runCatching { Json.parseToJsonElement(a.payloadJson).jsonObject["text"]?.jsonPrimitive?.content }.getOrNull() ?: return@forEach
            val n = NotificationCompat.Builder(applicationContext, Notifications.CHANNEL_ALERTS)
                .setSmallIcon(app.localwealth.ingest.R.drawable.ic_stat_lw)
                .setContentTitle(title(a.type))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            runCatching { NotificationManagerCompat.from(applicationContext).notify(a.id.toInt(), n) }
        }
    }

    private fun title(t: AlertType) = when (t) {
        AlertType.CARD_DUE -> "Card bill due"
        AlertType.REFUND_OVERDUE -> "Refund overdue"
        AlertType.DUPLICATE_CHARGE -> "Possible double charge"
        AlertType.LOW_BALANCE_RISK -> "Low balance ahead"
        AlertType.UNUSUAL_AMOUNT -> "Unusual payment"
        AlertType.PRICE_INCREASE -> "Price went up"
        else -> "Local Wealth"
    }
}
