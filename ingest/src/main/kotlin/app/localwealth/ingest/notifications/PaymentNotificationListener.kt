package app.localwealth.ingest.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.localwealth.core.data.IngestionProcessor
import app.localwealth.core.model.MessageSource
import app.localwealth.ingest.work.IngestScheduler
import app.localwealth.parser.SenderRegistry
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

/**
 * Reads payment notifications from UPI and bank apps only (a fixed allow-list). Everything else is
 * ignored without being stored. Also the fallback when SMS access isn't granted.
 */
@AndroidEntryPoint
class PaymentNotificationListener : NotificationListenerService() {
    @Inject lateinit var processor: IngestionProcessor
    @Inject lateinit var scheduler: IngestScheduler
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg !in SenderRegistry.notificationPackages) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val body = listOf(title, text).filter { it.isNotBlank() }.joinToString(". ")
        if (body.isBlank() || !MONEY.containsMatchIn(body)) return
        scope.launch {
            if (processor.store(MessageSource.NOTIFICATION, pkg, body, Instant.ofEpochMilli(sbn.postTime)) != null) scheduler.processNow()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        val MONEY = Regex("""₹|\brs\.?\s?\d|\binr\b""", RegexOption.IGNORE_CASE)
    }
}
