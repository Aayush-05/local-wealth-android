package app.localwealth.ai

import app.localwealth.core.model.Channel
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import app.localwealth.parser.EventKind
import app.localwealth.parser.ParseResult
import app.localwealth.parser.ParsedEvent
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant

/**
 * Reads bank messages the rule parser couldn't. The model only extracts fields; every value is then
 * checked against the original text, so a made-up amount or account is thrown away.
 */
object ExtractionPrompt {
    @Serializable
    data class Extracted(
        val financial: Boolean = false,
        val kind: String? = null,
        val amount: String? = null,
        val direction: String? = null,
        val account_last4: String? = null,
        val counterparty: String? = null,
        val reference: String? = null,
        val balance: String? = null,
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    fun build(sender: String?, body: String): String = """Extract the transaction from this Indian bank or payment message. Reply with JSON only, no other text.
Fields: financial (true if money moved, failed, or a balance/bill is stated; false for OTPs and ads), kind (transaction|failed|refund|balance),
amount (number as written), direction (debit|credit), account_last4, counterparty (who was paid or who paid), reference, balance (number as written).
Use null when a field is missing. Never guess.
Sender: ${sender ?: "unknown"}
Message: ${body.take(600)}
JSON:"""

    fun parse(output: String?, sender: String?, body: String, receivedAt: Instant, institution: String?): ParseResult? {
        if (output == null) return null
        val start = output.indexOf('{'); val end = output.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val e = runCatching { json.decodeFromString(Extracted.serializer(), output.substring(start, end + 1)) }.getOrNull() ?: return null
        if (!e.financial) return ParseResult.Ignored("model: not financial")
        val digits = body.replace(",", "")

        fun verifiedMoney(v: String?): Money? {
            val clean = v?.replace(",", "")?.replace(Regex("[^0-9.]"), "")?.trimEnd('.') ?: return null
            if (clean.isEmpty()) return null
            // The number must literally appear in the message.
            val whole = clean.substringBefore('.')
            if (!Regex("(?<![0-9])${Regex.escape(whole)}(?:\\.[0-9]{1,2})?(?![0-9])").containsMatchIn(digits)) return null
            return runCatching { Money.parse(clean) }.getOrNull()?.takeIf { it.minor > 0 }
        }

        val amount = verifiedMoney(e.amount)
        val kind = when (e.kind?.lowercase()) {
            "failed" -> EventKind.FAILED; "refund" -> EventKind.REFUND; "balance" -> EventKind.BALANCE; else -> EventKind.TRANSACTION
        }
        if (kind != EventKind.BALANCE && amount == null) return null
        val direction = when (e.direction?.lowercase()) { "debit" -> Direction.DEBIT; "credit" -> Direction.CREDIT; else -> null }
        if (kind == EventKind.TRANSACTION && direction == null) return null
        val last4 = e.account_last4?.filter(Char::isDigit)?.takeLast(4)?.takeIf { it.length >= 3 && body.contains(it) }
        val counterparty = e.counterparty?.trim()?.takeIf { it.length in 2..60 && body.contains(it, ignoreCase = true) }
        val ref = e.reference?.trim()?.takeIf { it.length >= 6 && body.contains(it) }
        return ParseResult.Parsed(
            ParsedEvent(
                kind = kind, amount = amount, direction = direction, occurredAt = receivedAt, institution = institution,
                accountHint = last4, accountTypeHint = null, channel = Channel.OTHER, counterparty = counterparty, refNumber = ref,
                balance = verifiedMoney(e.balance),
                // Model reads always go to review until the user confirms one.
                confidence = 0.55f, parserId = "ai.v1",
            ),
        )
    }
}
