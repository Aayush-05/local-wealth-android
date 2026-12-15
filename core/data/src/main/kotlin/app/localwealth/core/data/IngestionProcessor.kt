package app.localwealth.core.data

import app.localwealth.core.database.dao.RawMessageDao
import app.localwealth.core.database.entity.RawMessageEntity
import app.localwealth.core.model.MessageSource
import app.localwealth.core.model.ParseStatus
import app.localwealth.parser.MessageParser
import app.localwealth.parser.ParseResult
import java.security.MessageDigest
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** Stores raw messages idempotently and turns pending ones into ledger entries. */
@Singleton
class IngestionProcessor @Inject constructor(
    private val rawDao: RawMessageDao,
    private val writer: LedgerWriter,
    private val fallback: FallbackExtractor,
) {
    private val parser = MessageParser()

    data class Stats(var created: Int = 0, var merged: Int = 0, var ignored: Int = 0, var review: Int = 0, var other: Int = 0) {
        val total get() = created + merged + ignored + review + other
    }

    /** Returns the new row id, or null if this exact message was stored before. */
    suspend fun store(source: MessageSource, sender: String?, body: String, receivedAt: Instant): Long? {
        val id = rawDao.insert(
            RawMessageEntity(
                source = source, sender = sender, body = body, receivedAt = receivedAt,
                hash = hash(source, sender, body, receivedAt), parseStatus = ParseStatus.PENDING,
            ),
        )
        return id.takeIf { it > 0 }
    }

    /** Processes every pending message, oldest first, so balances and transfers build up in order. */
    suspend fun processPending(onProgress: suspend (Stats) -> Unit = {}): Stats {
        val stats = Stats()
        while (true) {
            val batch = rawDao.byStatus(ParseStatus.PENDING, 200)
            if (batch.isEmpty()) break
            for (raw in batch) {
                var result = parser.parse(raw.sender, raw.body, raw.receivedAt)
                if (result is ParseResult.Unreadable) result = fallback.extract(raw) ?: result
                when (writer.apply(raw, result)) {
                    LedgerWriter.Outcome.CREATED -> stats.created++
                    LedgerWriter.Outcome.MERGED -> stats.merged++
                    LedgerWriter.Outcome.IGNORED -> stats.ignored++
                    LedgerWriter.Outcome.NEEDS_REVIEW -> stats.review++
                    else -> stats.other++
                }
            }
            onProgress(stats)
        }
        return stats
    }

    companion object {
        fun hash(source: MessageSource, sender: String?, body: String, receivedAt: Instant): String {
            val md = MessageDigest.getInstance("SHA-256")
            // Notifications repost often: bucket them to the minute so reposts collapse.
            val time = if (source == MessageSource.NOTIFICATION) receivedAt.epochSecond / 60 else receivedAt.toEpochMilli()
            md.update("$source|${sender.orEmpty()}|$body|$time".toByteArray())
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

/**
 * Second chance for messages the rules can't read: the on-device model (phase 8).
 * Returns null when it can't do better.
 */
interface FallbackExtractor {
    suspend fun extract(raw: RawMessageEntity): ParseResult?
}
