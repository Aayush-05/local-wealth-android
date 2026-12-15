package app.localwealth.ingest.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import app.localwealth.core.data.IngestionProcessor
import app.localwealth.core.model.MessageSource
import app.localwealth.ingest.work.IngestScheduler
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

/** New SMS: store it immediately (fast, idempotent) and let a worker parse it. */
@AndroidEntryPoint
class SmsReceiver : BroadcastReceiver() {
    @Inject lateinit var processor: IngestionProcessor
    @Inject lateinit var scheduler: IngestScheduler

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        // Long SMS arrive in parts: join them per sender.
        val messages = parts.groupBy { it.originatingAddress }.map { (sender, ps) ->
            Triple(sender, ps.joinToString("") { it.messageBody.orEmpty() }, Instant.ofEpochMilli(ps.first().timestampMillis))
        }
        val pending = goAsync()
        scope.launch {
            try {
                messages.forEach { (sender, body, at) -> processor.store(MessageSource.SMS, sender, body, at) }
                scheduler.processNow()
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
