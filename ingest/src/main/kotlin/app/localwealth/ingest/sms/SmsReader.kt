package app.localwealth.ingest.sms

import android.content.Context
import android.provider.Telephony
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import javax.inject.Inject

/** Reads the SMS inbox. Only called after the user grants READ_SMS. */
class SmsReader @Inject constructor(@param:ApplicationContext private val context: Context) {
    data class Sms(val address: String?, val body: String, val receivedAt: Instant)

    fun count(sinceMs: Long): Int = context.contentResolver.query(
        Telephony.Sms.Inbox.CONTENT_URI, arrayOf(Telephony.Sms._ID), "${Telephony.Sms.DATE} > ?", arrayOf(sinceMs.toString()), null,
    )?.use { it.count } ?: 0

    /** Oldest first, so checkpoints only move forward. */
    fun forEachSince(sinceMs: Long, block: (Sms) -> Unit) {
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} > ?", arrayOf(sinceMs.toString()),
            "${Telephony.Sms.DATE} ASC",
        )?.use { c ->
            val a = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val b = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val d = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            while (c.moveToNext()) {
                val body = c.getString(b) ?: continue
                block(Sms(c.getString(a), body, Instant.ofEpochMilli(c.getLong(d))))
            }
        }
    }
}
