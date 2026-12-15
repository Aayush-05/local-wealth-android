package app.localwealth.engine.ledger

import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import app.localwealth.core.model.Transaction
import java.time.Duration
import java.time.Instant

/**
 * Decides whether an incoming record describes a transaction we already have. The same payment
 * often arrives three times: bank SMS, UPI app notification, and later the bank statement.
 */
object DuplicateMatcher {
    data class Incoming(
        val amount: Money,
        val direction: Direction,
        val occurredAt: Instant,
        val accountId: Long?,
        val refNumber: String?,
        val counterparty: String?,
        /** Statements carry dates only, so allow a wider window. */
        val dateOnly: Boolean = false,
    )

    val messageWindow: Duration = Duration.ofMinutes(15)
    val dateOnlyWindow: Duration = Duration.ofDays(2)

    fun findDuplicate(incoming: Incoming, candidates: List<Transaction>): Transaction? {
        if (incoming.refNumber != null) {
            // Same reference, same money, same side. The two legs of a transfer share a UPI reference
            // but go in opposite directions; those are linked as a transfer, never merged.
            candidates.firstOrNull { c ->
                c.refNumber?.let { sameRef(it, incoming.refNumber) } == true && c.amount == incoming.amount && c.direction == incoming.direction
            }?.let { return it }
        }
        val window = if (incoming.dateOnly) dateOnlyWindow else messageWindow
        return candidates
            .filter { it.amount == incoming.amount && it.direction == incoming.direction }
            .filter { Duration.between(it.occurredAt, incoming.occurredAt).abs() <= window }
            .filter { accountsCompatible(it.accountId, incoming.accountId) }
            // Two different refs means two different payments, even with the same amount.
            .filter { it.refNumber == null || incoming.refNumber == null }
            .filter { counterpartiesCompatible(it.counterpartyRaw, incoming.counterparty) }
            .minByOrNull { Duration.between(it.occurredAt, incoming.occurredAt).abs() }
    }

    private fun sameRef(a: String, b: String): Boolean {
        val x = a.trim().uppercase(); val y = b.trim().uppercase()
        // Some banks truncate RRNs; accept a long common suffix.
        return x == y || (x.length >= 8 && y.length >= 8 && (x.endsWith(y.takeLast(8)) && y.endsWith(x.takeLast(8))))
    }

    private fun accountsCompatible(a: Long?, b: Long?) = a == null || b == null || a == b

    internal fun counterpartiesCompatible(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return true
        val x = normalize(a); val y = normalize(b)
        if (x.isEmpty() || y.isEmpty()) return true
        return x.contains(y) || y.contains(x) || x.split(" ").first() == y.split(" ").first()
    }

    internal fun normalize(s: String) = s.lowercase()
        .substringBefore('@')
        .replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\b(pvt|ltd|private|limited|india|technologies|payments?|services?)\\b"), "")
        .replace(Regex("\\s+"), " ").trim()
}
