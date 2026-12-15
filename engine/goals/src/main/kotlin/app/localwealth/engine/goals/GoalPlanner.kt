package app.localwealth.engine.goals

import app.localwealth.core.model.Goal
import app.localwealth.core.model.Money
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.pow

enum class Feasibility { ACHIEVED, ON_TRACK, STRETCH, NOT_FEASIBLE, NO_DEADLINE }

data class GoalPlan(
    val goal: Goal,
    val saved: Money,
    /** Target adjusted for inflation up to the target date. */
    val adjustedTarget: Money,
    val remaining: Money,
    val monthsLeft: Int?,
    val requiredMonthly: Money?,
    val allocatedMonthly: Money,
    val feasibility: Feasibility,
    val projectedDate: LocalDate?,
    val reason: String,
)

/** A concrete change that would close a goal's gap. */
data class Suggestion(val categoryPath: String, val currentMonthly: Money, val suggestedMonthly: Money) {
    val saves: Money get() = currentMonthly - suggestedMonthly
}

/**
 * Splits the monthly surplus across goals by priority and judges each goal against reality.
 * Planning only: it never recommends specific investments.
 */
object GoalPlanner {
    /** Categories people can actually cut. Fixed obligations are excluded on purpose. */
    val discretionary = listOf(
        "Food & Dining/Food Delivery", "Food & Dining/Restaurants", "Food & Dining/Cafes", "Shopping", "Entertainment",
        "Travel", "Personal Care", "Transport/Cabs & Autos", "Food & Dining", "Shopping/Online Shopping", "Shopping/Clothing",
    )

    fun plan(
        goals: List<Goal>,
        savedByGoal: Map<Long, Money>,
        monthlySurplus: Money,
        today: LocalDate,
    ): List<GoalPlan> {
        var pool = monthlySurplus.minor.coerceAtLeast(0)
        val ordered = goals.sortedWith(compareBy({ it.priority }, { it.targetDate ?: LocalDate.MAX }))
        return ordered.map { g ->
            val saved = savedByGoal[g.id] ?: Money.zero()
            val months = g.targetDate?.let { ChronoUnit.MONTHS.between(today.withDayOfMonth(1), it.withDayOfMonth(1)).toInt().coerceAtLeast(1) }
            val years = (months ?: 12) / 12.0
            val adjusted = Money((g.target.minor * (1 + g.inflationBps / 10_000.0).pow(years)).toLong())
            val remaining = Money((adjusted.minor - saved.minor).coerceAtLeast(0))
            if (remaining.isZero) {
                return@map GoalPlan(g, saved, adjusted, remaining, months, Money.zero(), Money.zero(), Feasibility.ACHIEVED, today, "Target reached")
            }
            val required = months?.let { Money(ceil(remaining.minor.toDouble() / it).toLong()) }
            val give = minOf(pool, required?.minor ?: pool)
            pool -= give
            val allocated = Money(give)
            val projected = if (give > 0) today.plusMonths(ceil(remaining.minor.toDouble() / give).toLong()) else null
            val feasibility = when {
                required == null -> Feasibility.NO_DEADLINE
                allocated.minor >= required.minor -> Feasibility.ON_TRACK
                // Achievable if lower-priority goals waited, or within 30% of the need.
                monthlySurplus.minor >= required.minor || allocated.minor >= required.minor * 0.7 -> Feasibility.STRETCH
                else -> Feasibility.NOT_FEASIBLE
            }
            val reason = when (feasibility) {
                Feasibility.ON_TRACK -> "Needs ${fmt(required!!)}/month and your surplus covers it"
                Feasibility.STRETCH -> "Needs ${fmt(required!!)}/month; ${fmt(allocated)} is free after higher-priority goals"
                Feasibility.NOT_FEASIBLE -> "Needs ${fmt(required!!)}/month but you typically have ${fmt(monthlySurplus)} left over"
                Feasibility.NO_DEADLINE -> if (give > 0) "${fmt(allocated)}/month gets you there by ${projected}" else "No surplus left for this goal yet"
                Feasibility.ACHIEVED -> "Target reached"
            }
            GoalPlan(g, saved, adjusted, remaining, months, required, allocated, feasibility, projected, reason)
        }
    }

    /** Cuts (max 30% per category, biggest first) that close [gap] per month. */
    fun suggestCuts(gap: Money, avgByCategory: Map<String, Money>): List<Suggestion> {
        if (gap.minor <= 0) return emptyList()
        var left = gap.minor
        val out = mutableListOf<Suggestion>()
        val candidates = avgByCategory.filterKeys { k -> discretionary.any { k == it || k.startsWith("$it/") } }
            .entries.sortedByDescending { it.value.minor }
        for ((path, avg) in candidates) {
            if (left <= 0) break
            val cut = minOf((avg.minor * 0.3).toLong(), left)
            if (cut < 10_000) continue // under ₹100 isn't worth suggesting
            val rounded = ((cut + 9_999) / 10_000) * 10_000 // round up to ₹100
            out += Suggestion(path, avg, Money((avg.minor - rounded).coerceAtLeast(0)))
            left -= rounded
        }
        return out
    }

    private fun fmt(m: Money) = app.localwealth.core.model.MoneyFormatter.format(m, showFraction = false)
}
