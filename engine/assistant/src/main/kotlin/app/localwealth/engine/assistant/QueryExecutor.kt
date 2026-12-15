package app.localwealth.engine.assistant

import app.localwealth.core.model.Money
import app.localwealth.core.model.MoneyFormatter
import java.time.LocalDate

/** What the executor needs from the app. Implemented over the database in :ai. */
interface FinanceData {
    data class Row(val id: Long, val date: LocalDate, val title: String, val category: String?, val amount: Money, val isCredit: Boolean)
    data class Recurring(val name: String, val amount: Money, val cadence: String, val nextDue: LocalDate?, val previousAmount: Money?)

    suspend fun transactions(range: DateRange, credit: Boolean): List<Row>
    /** Category names that belong to [name], including itself (parent → children). */
    suspend fun categoryFamily(name: String): Set<String>
    suspend fun recurring(): List<Recurring>
    suspend fun liquidBalance(): Money
    suspend fun typicalMonthlySurplus(): Money?
    suspend fun committedBeforeMonth(month: java.time.YearMonth): Money
}

data class Answer(val text: String, val transactionIds: List<Long> = emptyList(), val plan: QueryPlan? = null)

/** Runs a [QueryPlan]. Every number in the answer is computed here, never by a model. */
class QueryExecutor(private val data: FinanceData, private val today: () -> LocalDate) {

    suspend fun run(plan: QueryPlan): Answer {
        val range = DateResolver.resolve(plan.period, today())
        return when (plan.intent) {
            QueryPlan.Intent.SUM, QueryPlan.Intent.COUNT, QueryPlan.Intent.AVERAGE, QueryPlan.Intent.LIST -> aggregate(plan, range)
            QueryPlan.Intent.LARGEST -> largest(plan, range)
            QueryPlan.Intent.TOP_MERCHANTS -> top(plan, range) { it.title }
            QueryPlan.Intent.TOP_CATEGORIES -> top(plan, range) { it.category ?: "Uncategorized" }
            QueryPlan.Intent.COMPARE -> compare(plan, range)
            QueryPlan.Intent.SUBSCRIPTIONS -> subscriptions()
            QueryPlan.Intent.PRICE_INCREASES -> priceIncreases()
            QueryPlan.Intent.AFFORD -> afford(plan)
            QueryPlan.Intent.BALANCE -> Answer("You have ${fmt(data.liquidBalance())} across your bank accounts, wallets and cash.", plan = plan)
            QueryPlan.Intent.UNKNOWN -> Answer("I couldn't work that out. Try asking about spending, a merchant, a category or a goal.")
        }
    }

    private suspend fun matching(plan: QueryPlan, range: DateRange): List<FinanceData.Row> {
        val credit = plan.direction == QueryPlan.Dir.CREDIT
        val family = plan.category?.let { data.categoryFamily(it) }
        val m = plan.merchant?.lowercase()?.replace(Regex("[^a-z0-9]"), "")
        return data.transactions(range, credit).filter { r ->
            (family == null || r.category in family) &&
                (m == null || r.title.lowercase().replace(Regex("[^a-z0-9]"), "").contains(m))
        }
    }

    private fun subject(plan: QueryPlan): String = listOfNotNull(plan.merchant?.let { "at ${it.replaceFirstChar(Char::titlecase)}" }, plan.category?.let { "on $it" }).joinToString(" ").ifEmpty { "in total" }

    private suspend fun aggregate(plan: QueryPlan, range: DateRange): Answer {
        val rows = matching(plan, range)
        val total = Money(rows.sumOf { it.amount.minor })
        val verb = if (plan.direction == QueryPlan.Dir.CREDIT) "received" else "spent"
        val text = when (plan.intent) {
            QueryPlan.Intent.COUNT -> "${rows.size} ${if (rows.size == 1) "payment" else "payments"} ${subject(plan)} ${during(range)}."
            QueryPlan.Intent.AVERAGE -> if (rows.isEmpty()) "No payments ${subject(plan)} ${during(range)}." else "On average ${fmt(Money(total.minor / rows.size))} per payment ${subject(plan)} ${during(range)} (${rows.size} payments)."
            QueryPlan.Intent.LIST -> if (rows.isEmpty()) "Nothing ${subject(plan)} ${during(range)}." else "${rows.size} payments ${subject(plan)} ${during(range)}, ${fmt(total)} in all:"
            else -> if (rows.isEmpty()) "You haven't $verb anything ${subject(plan)} ${during(range)}." else "You $verb ${fmt(total)} ${subject(plan)} ${during(range)}, across ${rows.size} ${if (rows.size == 1) "payment" else "payments"}."
        }
        return Answer(text, rows.sortedByDescending { it.date }.take(if (plan.intent == QueryPlan.Intent.LIST) plan.limit else 10).map { it.id }, plan)
    }

    private suspend fun largest(plan: QueryPlan, range: DateRange): Answer {
        val rows = matching(plan, range).sortedByDescending { it.amount.minor }.take(plan.limit)
        if (rows.isEmpty()) return Answer("No payments ${subject(plan).removePrefix("in total").trim()} ${during(range)}.".replace("  ", " "), plan = plan)
        val lines = rows.mapIndexed { i, r -> "${i + 1}. ${r.title}: ${fmt(r.amount)} on ${r.date.dayOfMonth} ${r.date.month.name.lowercase().replaceFirstChar(Char::titlecase).take(3)}" }.joinToString("\n")
        return Answer("Your biggest ${if (rows.size == 1) "payment" else "${rows.size} payments"} ${during(range)}:\n$lines", rows.map { it.id }, plan)
    }

    private suspend fun top(plan: QueryPlan, range: DateRange, key: (FinanceData.Row) -> String): Answer {
        val groups = data.transactions(range, credit = false).groupBy(key).mapValues { (_, v) -> v.sumOf { it.amount.minor } }
            .entries.sortedByDescending { it.value }.take(plan.limit)
        if (groups.isEmpty()) return Answer("No spending ${during(range)} yet.", plan = plan)
        val lines = groups.mapIndexed { i, (k, v) -> "${i + 1}. $k: ${fmt(Money(v))}" }.joinToString("\n")
        return Answer("Your top ${groups.size} ${during(range)}:\n$lines", plan = plan)
    }

    private suspend fun compare(plan: QueryPlan, range: DateRange): Answer {
        val other = DateResolver.resolve(plan.comparePeriod ?: "last month", today())
        val a = Money(matching(plan, range).sumOf { it.amount.minor })
        val b = Money(matching(plan, other).sumOf { it.amount.minor })
        val diff = a - b
        val pct = if (b.minor > 0) " (${Math.round(diff.minor * 100.0 / b.minor)}%)" else ""
        val word = when { diff.minor > 0 -> "more"; diff.minor < 0 -> "less"; else -> "the same" }
        val text = if (diff.isZero) "You spent the same ${subject(plan)}: ${fmt(a)} in both ${range.label} and ${other.label}."
        else "You spent ${fmt(diff.abs())} $word ${subject(plan)} ${during(range)} (${fmt(a)}) than ${during(other)} (${fmt(b)})$pct."
        return Answer(text, plan = plan)
    }

    private suspend fun subscriptions(): Answer {
        val r = data.recurring()
        if (r.isEmpty()) return Answer("I haven't spotted any recurring payments yet. It takes two or three months of history.")
        val monthly = r.filter { it.cadence.equals("monthly", true) }.sumOf { it.amount.minor }
        val lines = r.joinToString("\n") { "• ${it.name}: ${fmt(it.amount)} ${it.cadence.lowercase()}" + (it.nextDue?.let { d -> ", next on $d" } ?: "") }
        return Answer("You have ${r.size} recurring payments, ${fmt(Money(monthly))} a month in monthly ones:\n$lines")
    }

    private suspend fun priceIncreases(): Answer {
        val up = data.recurring().filter { it.previousAmount != null && it.amount.minor > it.previousAmount.minor }
        if (up.isEmpty()) return Answer("None of your recurring payments went up recently.")
        return Answer(up.joinToString("\n") { "• ${it.name}: ${fmt(it.previousAmount!!)} → ${fmt(it.amount)}" })
    }

    private suspend fun afford(plan: QueryPlan): Answer {
        val price = Money.ofMajor(plan.amountRupees ?: return Answer("How much does it cost?"))
        val surplus = data.typicalMonthlySurplus()
        val month = DateResolver.futureMonth(plan.period, today())
        val cash = data.liquidBalance()
        val committed = month?.let { data.committedBeforeMonth(it) } ?: Money.zero()
        val monthsAhead = month?.let { (it.year - today().year) * 12 + it.monthValue - today().monthValue }?.coerceAtLeast(0) ?: 0
        val available = cash - committed + Money((surplus?.minor ?: 0) * monthsAhead)
        val whenText = month?.let { "by ${it.month.name.lowercase().replaceFirstChar(Char::titlecase)} ${it.year}" } ?: "right now"
        val text = when {
            available.minor >= price.minor * 2 -> "Yes. You'd have about ${fmt(available)} $whenText after bills, so ${fmt(price)} leaves a comfortable cushion."
            available.minor >= price.minor -> "Just about. You'd have about ${fmt(available)} $whenText after bills; buying it leaves ${fmt(available - price)}."
            surplus != null && surplus.minor > 0 -> {
                val months = Math.ceil((price.minor - available.minor).toDouble() / surplus.minor).toInt()
                "Not yet. You'd have about ${fmt(available)} $whenText. Saving your usual ${fmt(surplus)} a month, you could afford it about $months months later."
            }
            else -> "Not comfortably. You'd have about ${fmt(available)} $whenText and you're not saving each month yet."
        }
        return Answer(text, plan = plan)
    }

    /** "last month", "this year", but "in October 2025", "in Diwali week 2025". */
    private fun during(r: DateRange): String =
        if (Regex("^(this|last|the|today|yesterday)").containsMatchIn(r.label)) r.label else "in ${r.label}"

    private fun fmt(m: Money) = MoneyFormatter.format(m, showFraction = false)
}
