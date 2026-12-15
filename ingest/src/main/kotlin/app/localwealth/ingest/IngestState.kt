package app.localwealth.ingest

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.ingestStore by preferencesDataStore(name = "ingest")

/** Checkpoints so a scan interrupted halfway resumes instead of starting over. */
@Singleton
class IngestState @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val smsCheckpoint = longPreferencesKey("sms_checkpoint_ms")
    private val backfillDone = booleanPreferencesKey("sms_backfill_done")
    private val messagesRead = longPreferencesKey("sms_messages_read")

    suspend fun smsCheckpoint(): Long = context.ingestStore.data.first()[smsCheckpoint] ?: 0L
    suspend fun setSmsCheckpoint(ms: Long) { context.ingestStore.edit { it[smsCheckpoint] = ms } }

    /** Re-read the whole inbox. Already-stored messages are skipped by their hash. */
    suspend fun resetCheckpoint() { context.ingestStore.edit { it[smsCheckpoint] = 0L; it[messagesRead] = 0L } }

    /** Messages read across all runs of the scan, so a scan that was stopped and resumed still reports the full count. */
    suspend fun messagesRead(): Long = context.ingestStore.data.first()[messagesRead] ?: 0L
    suspend fun addMessagesRead(n: Int) { if (n > 0) context.ingestStore.edit { it[messagesRead] = (it[messagesRead] ?: 0L) + n } }

    val isBackfillDone: Flow<Boolean> = context.ingestStore.data.map { it[backfillDone] ?: false }
    suspend fun setBackfillDone() { context.ingestStore.edit { it[backfillDone] = true } }
}
