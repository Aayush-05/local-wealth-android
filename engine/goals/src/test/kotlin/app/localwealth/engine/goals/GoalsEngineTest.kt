package app.localwealth.engine.goals

import app.localwealth.core.model.Goal
import app.localwealth.core.model.GoalType
import app.localwealth.core.model.Money
import app.localwealth.engine.insights.PeriodMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class GoalsEngineTest {
    private val today = LocalDate.of(2025, 12, 13)
    private fun rupees(r: Long) = Money.ofMajor(r)
    private val months = listOf(
        MonthSummary(income = 10_000_000, expense = 7_000_000, fixed = 3_500_000, emi = 1_000_000, byCategory = mapOf("Food & Dining/Food Delivery" to 800_000, "Shopping" to 600_000)),
        MonthSummary(income = 10_000_000, expense = 7_500_000, fixed = 3_500_000, emi = 1_000_000, byCategory = mapOf("Food & Dining/Food Delivery" to 900_000, "Shopping" to 500_000)),
        MonthSummary(income = 10_000_000, expense = 6_500_000, fixed = 3_500_000, emi = 1_000_000, byCategory = mapOf("Food & Dining/Food Delivery" to 700_000, "Shopping" to 700_000)),
    )
    private val profile = FinancialProfile.from(months)

    @Test fun `profile numbers`() {
        assertEquals(rupees(100_000), profile.avgIncome)
        assertEquals(rupees(70_000), profile.avgExpense)
        assertEquals(rupees(30_000), profile.medianSurplus)
        assertEquals(0.3, profile.savingsRate, 0.001)
        assertEquals(0.1, profile.debtToIncome, 0.001)
        assertEquals(1.0, profile.incomeStability, 0.001)
    }

    @Test fun `safe to spend`() {
        val cycle = PeriodMath.cycleContaining(today, 0) // Dec 1–31, 19 days left including today
        val r = SafeToSpend.compute(SafeToSpend.Inputs(cycle, today, incomeReceived = rupees(100_000), incomeExpected = Money.zero(),
            spentSoFar = rupees(40_000), billsStillDue = rupees(15_000), goalSetAside = rupees(20_000)))
        // 100000 − 40000 − 15000 − 20000 − 5000 buffer = 20000 over 19 days
        assertEquals(rupees(20_000), r.remainingThisCycle)
        assertEquals(19, r.daysLeft)
        assertEquals(Money(2_000_000L / 19), r.perDay)
    }

    private fun goal(id: Long, target: Long, date: LocalDate?, priority: Int) =
        Goal(id = id, type = GoalType.SAVE_BY_DATE, name = "G$id", target = rupees(target), targetDate = date, priority = priority, inflationBps = 0, createdAt = Instant.EPOCH)

    @Test fun `allocation by priority and feasibility`() {
        val plans = GoalPlanner.plan(
            listOf(goal(1, 120_000, today.plusMonths(12), 1), goal(2, 240_000, today.plusMonths(12), 2), goal(3, 1_000_000, today.plusMonths(10), 3)),
            emptyMap(), profile.medianSurplus, today,
        )
        assertEquals(Feasibility.ON_TRACK, plans[0].feasibility)       // needs 10k, gets 10k
        assertEquals(rupees(10_000), plans[0].allocatedMonthly)
        assertEquals(Feasibility.ON_TRACK, plans[1].feasibility)       // needs 20k, gets the remaining 20k
        assertEquals(Feasibility.NOT_FEASIBLE, plans[2].feasibility)   // needs 100k/month
    }

    @Test fun `suggested cuts close the gap from discretionary spend only`() {
        val cuts = GoalPlanner.suggestCuts(rupees(3_000), profile.avgByCategory)
        assertEquals("Food & Dining/Food Delivery", cuts.first().categoryPath)
        assertTrue(cuts.sumOf { it.saves.minor } >= rupees(3_000).minor)
    }

    @Test fun `what if cuts and raises`() {
        val g = listOf(goal(1, 540_000, today.plusMonths(12), 1)) // needs 45k/month
        val out = WhatIf.run(profile, g, emptyMap(), Scenario(incomeChangePct = 15.0, categoryCutPct = mapOf("Food & Dining/Food Delivery" to 30.0)), today)
        assertEquals(rupees(30_000), out.surplusBefore)
        assertEquals(rupees(30_000 + 15_000 + 2_400), out.surplusAfter)
        assertEquals(Feasibility.NOT_FEASIBLE, out.before.single().feasibility)
        assertEquals(Feasibility.ON_TRACK, out.after.single().feasibility)
    }

    @Test fun `avalanche saves interest over snowball`() {
        val debts = listOf(
            DebtPayoff.Debt("Card", rupees(50_000), 42.0, rupees(2_500)),
            DebtPayoff.Debt("Personal loan", rupees(20_000), 14.0, rupees(1_000)),
        )
        val a = DebtPayoff.simulate(debts, rupees(10_000), DebtPayoff.Strategy.AVALANCHE)
        val s = DebtPayoff.simulate(debts, rupees(10_000), DebtPayoff.Strategy.SNOWBALL)
        assertTrue(a.feasible && s.feasible)
        assertTrue(a.totalInterest.minor < s.totalInterest.minor)
        assertEquals("Card", a.order.first())
        assertEquals("Personal loan", s.order.first())
    }

    @Test fun `health score`() {
        val score = HealthScore.compute(profile, liquidAssetsMinor = rupees(210_000).minor, creditUtilization = 0.2)
        assertEquals(25, score.parts[0].score) // 30% savings rate
        assertEquals(13, score.parts[1].score) // 3 months buffer of 6
        assertEquals(20, score.parts[2].score) // 10% DTI
        assertTrue(score.total in 80..100)
    }
}
