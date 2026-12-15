package app.localwealth.core.data

import androidx.room.withTransaction
import app.localwealth.core.database.LwDatabase
import app.localwealth.core.database.entity.AlertEntity
import app.localwealth.core.database.entity.CategoryEntity
import app.localwealth.core.database.entity.RecurringSeriesEntity
import app.localwealth.core.database.toModel
import app.localwealth.core.model.AccountType
import app.localwealth.core.model.AlertType
import app.localwealth.core.model.Direction
import app.localwealth.core.model.MoneyFormatter
import app.localwealth.core.model.RecurringKind
import app.localwealth.core.model.RefundStatus
import app.localwealth.core.model.Transaction
import app.localwealth.engine.goals.MonthSummary
import app.localwealth.engine.insights.AnomalyDetector
import app.localwealth.engine.insights.Cycle
import app.localwealth.engine.insights.PeriodMath
import app.localwealth.engine.insights.RecurringDetector
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Runs the analysis engines over the ledger and stores what they find. */
@Singleton
class InsightsService @Inject constructor(private val db: LwDatabase) {
    val zone: ZoneId = ZoneId.of("Asia/Kolkata")

    /** Category path ("Parent/Child" or "Name") per category id. */
    suspend fun categoryPaths(): Map<Long, String> {
        val all = db.categoryDao().all()
        val byId = all.associateBy(CategoryEntity::id)
        return all.associate { c -> c.id to (c.parentId?.let(byId::get)?.let { "${it.name}/${c.name}" } ?: c.name) }
    }

    suspend fun refreshRecurring(today: LocalDate = LocalDate.now(zone)) = db.withTransaction {
        val from = today.minusMonths(15).atStartOfDay(zone).toInstant()
        val txns = db.transactionQueryDao().spendable(from, Instant.now()).map { it.toModel() }
        val paths = categoryPaths()
        val names = txns.mapNotNull { it.merchantId }.distinct().mapNotNull { id -> db.merchantDao().get(id)?.let { id to it.name } }.toMap()
        val detected = RecurringDetector.detect(txns, names, txns.mapNotNull { t -> t.categoryId?.let { paths[it] }?.let { t.id to it } }.toMap(), today, zone)

        val existing = db.recurringDao().all()
        val keep = mutableSetOf<Long>()
        for (s in detected) {
            val match = existing.firstOrNull { e -> (s.merchantId != null && e.merchantId == s.merchantId && e.direction == s.direction) || (s.merchantId == null && e.name == s.name) }
            val id = db.recurringDao().upsert(
                RecurringSeriesEntity(
                    id = match?.id ?: 0, kind = s.kind, name = s.name, merchantId = s.merchantId, accountId = s.accountId,
                    expectedAmountMinor = s.expectedAmount.minor, currency = s.expectedAmount.currency, direction = s.direction,
                    cadence = s.cadence, nextDueOn = s.nextDueOn, active = true,
                ),
            ).let { if (it == -1L) match!!.id else it }
            keep += id
            db.transactionQueryDao().setRecurringSeries(s.transactionIds, id)
            s.priceIncrease?.let { (old, new) ->
                alertOnce(AlertType.PRICE_INCREASE, buildJsonObject {
                    put("series", s.name); put("old", old.minor); put("new", new.minor)
                    put("text", "${s.name} went up from ${fmt(old.minor)} to ${fmt(new.minor)}")
                }.toString())
            }
        }
        existing.filter { it.id !in keep && it.active }.forEach { db.recurringDao().deactivate(it.id) }
    }

    /** Daily alert pass: refunds, card dues, unusual charges, low balance. */
    suspend fun runAlerts(balances: NetWorth, today: LocalDate = LocalDate.now(zone)) {
        val now = Instant.now()
        // Refunds that haven't arrived.
        db.pendingRefundDao().open().filter { it.status == RefundStatus.WAITING && it.expectedBy.isBefore(now) }.forEach { r ->
            db.pendingRefundDao().update(r.copy(status = RefundStatus.OVERDUE))
            alertOnce(AlertType.REFUND_OVERDUE, buildJsonObject {
                put("refundId", r.id); put("text", "Refund of ${fmt(r.amountMinor)} hasn't arrived. You can raise a complaint with your bank or the UPI app.")
            }.toString())
        }
        // Card bills due within 3 days and not fully paid.
        db.accountDao().all().filter { it.type == AccountType.CREDIT_CARD }.forEach { card ->
            val st = db.cardStatementDao().latest(card.id) ?: return@forEach
            val left = st.totalDueMinor - st.paidMinor
            val days = st.dueDate.toEpochDay() - today.toEpochDay()
            if (left > 0 && days in 0..3) alertOnce(AlertType.CARD_DUE, buildJsonObject {
                put("statementId", st.id); put("text", "${card.displayName}: ${fmt(left)} due ${if (days == 0L) "today" else "in $days days"} (minimum ${fmt(st.minimumDueMinor)})")
            }.toString())
        }
        // Unusual activity in the last two days.
        val recent = db.transactionQueryDao().allBetween(now.minus(Duration.ofDays(2)), now).map { it.toModel() }
        if (recent.isNotEmpty()) {
            val history = db.transactionQueryDao().allBetween(now.minus(Duration.ofDays(180)), now).map { it.toModel() }
            recent.forEach { t ->
                val name = t.merchantId?.let { db.merchantDao().get(it)?.name }
                AnomalyDetector.check(t, history, name, zone).forEach { f ->
                    alertOnce(f.type, buildJsonObject { put("transactionId", f.transactionId); put("text", f.message) }.toString())
                }
            }
        }
        // Bills before the next salary that the bank balance can't cover.
        val upcoming = db.recurringDao().all().filter { it.active && it.direction == Direction.DEBIT && it.nextDueOn != null && !it.nextDueOn!!.isBefore(today) && it.nextDueOn!!.isBefore(today.plusDays(8)) }
        upcoming.groupBy { it.accountId }.forEach { (accountId, bills) ->
            val bal = balances.accounts.firstOrNull { it.account.id == accountId && !it.account.type.isLiability } ?: return@forEach
            val due = bills.sumOf { it.expectedAmountMinor }
            if (bal.balance.minor < due) alertOnce(AlertType.LOW_BALANCE_RISK, buildJsonObject {
                put("accountId", accountId ?: 0); put("week", today.toString().take(8))
                put("text", "${bal.account.displayName} has ${fmt(bal.balance.minor)} but ${fmt(due)} of bills are due this week")
            }.toString())
        }
    }

    /** Past complete cycles for the profile, newest last. Investments count as saving, not spending. */
    suspend fun monthSummaries(salaryDay: Int, count: Int = 6, today: LocalDate = LocalDate.now(zone)): List<MonthSummary> {
        val paths = categoryPaths()
        val first = db.transactionQueryDao().firstTransactionAt()?.atZone(zone)?.toLocalDate() ?: return emptyList()
        val recurring = db.recurringDao().all().associateBy { it.id }
        val out = mutableListOf<MonthSummary>()
        var cycle = PeriodMath.cycleContaining(today, salaryDay).previous(salaryDay)
        while (out.size < count && !cycle.endInclusive.isBefore(first)) {
            // Skip a partially-covered first cycle: it would understate everything.
            if (cycle.start.isBefore(first.minusDays(3))) break
            out += summarize(cycle, paths, recurring)
            cycle = cycle.previous(salaryDay)
        }
        return out.reversed()
    }

    suspend fun summarize(cycle: Cycle, paths: Map<Long, String>, recurring: Map<Long, RecurringSeriesEntity>): MonthSummary {
        val txns = db.transactionQueryDao().spendable(cycle.start.atStartOfDay(zone).toInstant(), cycle.endInclusive.plusDays(1).atStartOfDay(zone).toInstant()).map { it.toModel() }
        fun path(t: Transaction) = t.categoryId?.let(paths::get).orEmpty()
        val income = txns.filter { it.direction == Direction.CREDIT && !path(it).startsWith("Refunds") }.sumOf { it.amount.minor }
        val refunds = txns.filter { it.direction == Direction.CREDIT && path(it).startsWith("Refunds") }.sumOf { it.amount.minor }
        val spend = txns.filter { it.direction == Direction.DEBIT && !path(it).startsWith("Investments") }
        val fixedKinds = setOf(RecurringKind.RENT, RecurringKind.EMI, RecurringKind.SUBSCRIPTION, RecurringKind.BILL, RecurringKind.INSURANCE)
        val fixed = spend.filter { t -> t.recurringSeriesId?.let(recurring::get)?.kind in fixedKinds || path(t).startsWith("EMI") || path(t).startsWith("Housing/Rent") }
        val byCat = HashMap<String, Long>()
        spend.forEach { t ->
            val p = path(t).ifEmpty { "Uncategorized" }
            byCat.merge(p, t.amount.minor, Long::plus)
            if ('/' in p) byCat.merge(p.substringBefore('/'), t.amount.minor, Long::plus)
        }
        return MonthSummary(
            income = income,
            expense = (spend.sumOf { it.amount.minor } - refunds).coerceAtLeast(0),
            fixed = fixed.sumOf { it.amount.minor },
            emi = spend.filter { path(it).startsWith("EMI") }.sumOf { it.amount.minor },
            byCategory = byCat,
        )
    }

    suspend fun detectSalaryDay(): Int {
        val paths = categoryPaths()
        val salaryIds = paths.filterValues { it == "Salary" }.keys
        val now = Instant.now()
        val credits = db.transactionQueryDao().spendable(now.minus(Duration.ofDays(200)), now)
            .filter { it.direction == Direction.CREDIT && it.categoryId in salaryIds }
            .map { it.occurredAt.atZone(zone).toLocalDate() }
        return PeriodMath.detectSalaryDay(credits)
    }

    private suspend fun alertOnce(type: AlertType, payload: String) {
        if (db.alertDao().countSame(type.name, payload) == 0) db.alertDao().insert(AlertEntity(type = type, payloadJson = payload, createdAt = Instant.now(), seen = false))
    }

    private fun fmt(minor: Long) = MoneyFormatter.format(app.localwealth.core.model.Money(minor), showFraction = false)
}
