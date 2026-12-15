package app.localwealth.ingest.work

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.localwealth.core.data.IngestionProcessor
import app.localwealth.core.model.MessageSource
import app.localwealth.ingest.IngestState
import app.localwealth.ingest.sms.SmsReader
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.runBlocking

@HiltWorker
class SmsBackfillWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val reader: SmsReader,
    private val processor: IngestionProcessor,
    private val state: IngestState,
    private val scheduler: IngestScheduler,
    private val transactions: app.localwealth.core.database.dao.TransactionQueryDao,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return Result.failure(workDataOf(KEY_PHASE to "no-permission"))
        }
        // The system may stop this worker and restart it later; counts include what earlier runs already read.
        val since = state.smsCheckpoint()
        val before = state.messagesRead().toInt()
        val total = before + reader.count(since)
        var done = before
        var saved = before
        var checkpoint = since
        setProgress(workDataOf(KEY_PHASE to "reading", KEY_DONE to done, KEY_TOTAL to total))
        reader.forEachSince(since) { sms ->
            runBlocking { processor.store(MessageSource.SMS, sms.address, sms.body, sms.receivedAt) }
            done++
            checkpoint = sms.receivedAt.toEpochMilli()
            if (done % 250 == 0) runBlocking {
                state.setSmsCheckpoint(checkpoint)
                state.addMessagesRead(done - saved); saved = done
                setProgress(workDataOf(KEY_PHASE to "reading", KEY_DONE to done, KEY_TOTAL to total))
            }
        }
        state.setSmsCheckpoint(checkpoint)
        state.addMessagesRead(done - saved)

        val existing = transactions.count()
        processor.processPending { s ->
            setProgress(workDataOf(KEY_PHASE to "understanding", KEY_DONE to s.total, KEY_TOTAL to total, KEY_TXNS to existing + s.created))
        }
        state.setBackfillDone()
        scheduler.refreshInsights()
        scheduler.categorizeSoon()
        return Result.success(workDataOf(KEY_PHASE to "done", KEY_DONE to done, KEY_TOTAL to total, KEY_TXNS to transactions.count()))
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = Notifications.scanning(applicationContext)

    companion object {
        const val KEY_PHASE = "phase"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_TXNS = "txns"
    }
}

@HiltWorker
class ProcessWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val processor: IngestionProcessor,
    private val scheduler: IngestScheduler,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val stats = processor.processPending()
        if (stats.created > 0 || stats.other > 0) scheduler.refreshInsights()
        if (stats.created > 0) scheduler.categorizeSoon()
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = Notifications.scanning(applicationContext)
}
