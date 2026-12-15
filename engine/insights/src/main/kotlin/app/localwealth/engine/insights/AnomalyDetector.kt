package app.localwealth.engine.insights

import app.localwealth.core.model.AlertType
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Transaction
import java.time.Duration
import java.time.ZoneId
import kotlin.math.abs

/** Flags transactions worth a second look. Conservative: a noisy alert feed gets ignored. */
object AnomalyDetector {
    data class Finding(val type: AlertType, val transactionId: Long, val message: String)

    fun check(txn: Transaction, history: List<Transaction>, merchantName: String?, zone: ZoneId = ZoneId.of("Asia/Kolkata")): List<Finding> {
        if (txn.direction != Direction.DEBIT || txn.transferGroupId != null || txn.status.name != "POSTED") return emptyList()
        val out = mutableListOf<Finding>()
        val name = merchantName ?: txn.counterpartyRaw ?: "a merchant"
        val sameParty = history.filter { it.id != txn.id && it.direction == Direction.DEBIT && samePartyAs(txn, it) }

        // Same amount, same party, minutes apart, different references: likely charged twice.
        sameParty.firstOrNull {
            it.amount == txn.amount && Duration.between(it.occurredAt, txn.occurredAt).abs() <= Duration.ofMinutes(10) &&
                it.refNumber != null && txn.refNumber != null && it.refNumber != txn.refNumber
        }?.let { out += Finding(AlertType.DUPLICATE_CHARGE, txn.id, "Charged ${txn.amount.rupees()} twice at $name within minutes") }

        val amounts = sameParty.map { it.amount.minor }.sorted()
        if (amounts.size >= 4) {
            val median = amounts[amounts.size / 2]
            val mad = amounts.map { abs(it - median) }.sorted()[amounts.size / 2].coerceAtLeast(median / 10)
            if (txn.amount.minor > median * 3 && txn.amount.minor > median + 4 * mad && txn.amount.minor >= 100_000) {
                out += Finding(AlertType.UNUSUAL_AMOUNT, txn.id, "${txn.amount.rupees()} at $name is much more than usual (${app.localwealth.core.model.Money(median).rupees()})")
            }
        } else if (sameParty.isEmpty() && txn.merchantId != null && txn.amount.minor >= 500_000) {
            out += Finding(AlertType.NEW_MERCHANT, txn.id, "First payment to $name: ${txn.amount.rupees()}")
        }

        val hour = txn.occurredAt.atZone(zone).hour
        if (hour in 0..4 && txn.amount.minor >= 200_000) {
            out += Finding(AlertType.LATE_NIGHT_DEBIT, txn.id, "${txn.amount.rupees()} paid to $name at night")
        }
        return out
    }

    private fun samePartyAs(a: Transaction, b: Transaction): Boolean =
        (a.merchantId != null && a.merchantId == b.merchantId) ||
            (a.merchantId == null && a.counterpartyRaw != null && a.counterpartyRaw.equals(b.counterpartyRaw, ignoreCase = true))

    private fun app.localwealth.core.model.Money.rupees() = app.localwealth.core.model.MoneyFormatter.format(this, showFraction = false)
}
