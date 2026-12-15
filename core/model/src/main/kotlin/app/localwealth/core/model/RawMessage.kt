package app.localwealth.core.model

import java.time.Instant

enum class MessageSource { SMS, NOTIFICATION, STATEMENT, CSV, OCR, MANUAL }

enum class ParseStatus { PENDING, PARSED, IGNORED, NEEDS_REVIEW, FAILED }

/** An original message or record as received. Stored encrypted; may be purged after parsing. */
data class RawMessage(
    val id: Long = 0,
    val source: MessageSource,
    val sender: String?,
    val body: String,
    val receivedAt: Instant,
    /** SHA-256 of source+sender+body+time, makes ingestion idempotent. */
    val hash: String,
    val parseStatus: ParseStatus = ParseStatus.PENDING,
)
