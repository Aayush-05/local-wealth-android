package app.localwealth.engine.insights

import app.localwealth.core.model.Cadence
import app.localwealth.core.model.Channel
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import app.localwealth.core.model.RecurringKind
import app.localwealth.core.model.Transaction
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * Finds subscriptions, EMIs, rent, SIPs, bills and salary: payments to the same party at a regular
 * interval with a stable (or slowly changing) amount.
 */
object RecurringDetector {
    data class Series(
        val key: String,
        val name: String,
        val merchantId: Long?,
        val accountId: Long?,
        val kind: RecurringKind,
        val cadence: Cadence,
        val direction: Direction,
        val expectedAmount: Money,
        val lastOn: LocalDate,
        val nextDueOn: LocalDate,
        val transactionIds: List<Long>,
        /** Last amount vs the one before, when it went up by more than 3%. */
        val priceIncrease: Pair<Money, Money>? = null,
    )

    /** [names]: display name per merchant id; [categoryPaths]: category path per transaction id. */
    fun detect(
        txns: List<Transaction>,
        names: Map<Long, String>,
        categoryPaths: Map<Long, String>,
        today: LocalDate,
        zone: ZoneId = ZoneId.of("Asia/Kolkata"),
    ): List<Series> {
        val groups = txns
            .filter { it.transferGroupId == null && it.status.name == "POSTED" }
            .groupBy { keyOf(it) ?: return@groupBy null }
            .filterKeys { it != null }

        return groups.mapNotNull { (key, list) ->
            val sorted = list.sortedBy { it.occurredAt }
            if (sorted.size < 2) return@mapNotNull null
            // Collapse multiple payments on the same day (split payments) into one occurrence.
            val byDay = sorted.groupBy { it.occurredAt.atZone(zone).toLocalDate() }.toSortedMap()
            val days = byDay.keys.toList()
            if (days.size < 2) return@mapNotNull null
            val gaps = days.zipWithNext { a, b -> Duration.between(a.atStartOfDay(), b.atStartOfDay()).toDays().toInt() }
            val median = gaps.sorted()[gaps.size / 2]
            val cadence = cadenceFor(median) ?: return@mapNotNull null
            val tolerance = when (cadence) { Cadence.WEEKLY -> 2; Cadence.MONTHLY -> 6; Cadence.QUARTERLY -> 12; Cadence.HALF_YEARLY -> 20; Cadence.YEARLY -> 25 }
            val regular = gaps.count { abs(it - cadence.approxDays) <= tolerance }
            // Monthly needs ≥3 occurrences unless it's clearly a subscription/EMI; longer cadences accept 2.
            val minOccurrences = if (cadence == Cadence.MONTHLY || cadence == Cadence.WEEKLY) 3 else 2
            val amounts = byDay.values.map { d -> d.sumOf { it.amount.minor } }
            val stable = amountsStable(amounts)
            val first = sorted.first()
            val path = categoryPaths[first.id].orEmpty()
            val strongHint = path.startsWith("Entertainment/Subscriptions") || path.startsWith("EMI") || first.channel == Channel.AUTO_DEBIT
            if (regular < gaps.size * 0.6 || !stable) return@mapNotNull null
            if (days.size < minOccurrences && !strongHint) return@mapNotNull null

            val last = days.last()
            var next = last.plusDays(cadence.approxDays.toLong())
            if (cadence == Cadence.MONTHLY) next = last.plusMonths(1)
            if (cadence == Cadence.YEARLY) next = last.plusYears(1)
            // A series that has stopped (two cycles missed) isn't recurring any more.
            if (next.plusDays(cadence.approxDays.toLong() + tolerance).isBefore(today)) return@mapNotNull null

            val lastAmt = Money(amounts.last()); val prevAmt = Money(amounts[amounts.size - 2])
            Series(
                key = key!!, name = first.merchantId?.let(names::get) ?: first.counterpartyRaw ?: "Recurring payment",
                merchantId = first.merchantId, accountId = sorted.last().accountId,
                kind = kindOf(first, path), cadence = cadence, direction = first.direction,
                expectedAmount = lastAmt, lastOn = last, nextDueOn = next,
                transactionIds = sorted.map { it.id },
                priceIncrease = if (lastAmt.minor > prevAmt.minor * 103 / 100) prevAmt to lastAmt else null,
            )
        }.sortedBy { it.nextDueOn }
    }

    private fun keyOf(t: Transaction): String? {
        val party = t.merchantId?.let { "m$it" } ?: t.counterpartyRaw?.lowercase()?.replace(Regex("[^a-z]"), "")?.takeIf { it.length >= 3 } ?: return null
        return "${t.direction}:$party"
    }

    private fun cadenceFor(days: Int): Cadence? = when (days) {
        in 5..9 -> Cadence.WEEKLY
        in 25..36 -> Cadence.MONTHLY
        in 80..100 -> Cadence.QUARTERLY
        in 165..200 -> Cadence.HALF_YEARLY
        in 340..390 -> Cadence.YEARLY
        else -> null
    }

    /** Stable: every amount within 25% of the median (price rises of a few % still count). */
    private fun amountsStable(amounts: List<Long>): Boolean {
        val median = amounts.sorted()[amounts.size / 2].toDouble()
        if (median <= 0) return false
        return amounts.all { abs(it - median) / median <= 0.25 }
    }

    private fun kindOf(t: Transaction, path: String): RecurringKind = when {
        t.direction == Direction.CREDIT -> if (path == "Salary" || path.isEmpty()) RecurringKind.SALARY else RecurringKind.OTHER
        path.startsWith("Entertainment/Subscriptions") -> RecurringKind.SUBSCRIPTION
        path.startsWith("EMI") -> RecurringKind.EMI
        path.startsWith("Housing/Rent") -> RecurringKind.RENT
        path.startsWith("Investments") -> RecurringKind.SIP
        path.startsWith("Insurance") -> RecurringKind.INSURANCE
        path.startsWith("Bills") -> RecurringKind.BILL
        t.channel == Channel.AUTO_DEBIT -> RecurringKind.EMI
        else -> RecurringKind.OTHER
    }
}
