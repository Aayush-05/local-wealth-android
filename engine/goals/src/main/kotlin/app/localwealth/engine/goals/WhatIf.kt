package app.localwealth.engine.goals

import app.localwealth.core.model.Goal
import app.localwealth.core.model.Money
import java.time.LocalDate

/** "What if I cut eating out by 30%?", "What if my salary goes up 15%?", "What if I move the trip to 2028?" */
data class Scenario(
    val incomeChangePct: Double = 0.0,
    val categoryCutPct: Map<String, Double> = emptyMap(),
    val goalDateOverrides: Map<Long, LocalDate> = emptyMap(),
    val extraMonthlySaving: Money = Money.zero(),
)

object WhatIf {
    data class Outcome(val surplusBefore: Money, val surplusAfter: Money, val before: List<GoalPlan>, val after: List<GoalPlan>)

    fun run(profile: FinancialProfile, goals: List<Goal>, saved: Map<Long, Money>, scenario: Scenario, today: LocalDate): Outcome {
        val base = profile.medianSurplus
        val incomeDelta = (profile.avgIncome.minor * scenario.incomeChangePct / 100).toLong()
        val cutDelta = scenario.categoryCutPct.entries.sumOf { (path, pct) -> ((profile.avgByCategory[path]?.minor ?: 0L) * pct / 100).toLong() }
        val after = Money(base.minor + incomeDelta + cutDelta + scenario.extraMonthlySaving.minor)
        val changedGoals = goals.map { g -> scenario.goalDateOverrides[g.id]?.let { g.copy(targetDate = it) } ?: g }
        return Outcome(base, after, GoalPlanner.plan(goals, saved, base, today), GoalPlanner.plan(changedGoals, saved, after, today))
    }
}
