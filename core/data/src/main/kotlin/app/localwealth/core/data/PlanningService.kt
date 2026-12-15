package app.localwealth.core.data

import app.localwealth.core.database.LwDatabase
import app.localwealth.core.database.toModel
import app.localwealth.core.model.AccountType
import app.localwealth.core.model.Direction
import app.localwealth.core.model.GoalStatus
import app.localwealth.core.model.Money
import app.localwealth.core.model.RecurringKind
import app.localwealth.engine.goals.FinancialProfile
import app.localwealth.engine.goals.GoalPlan
import app.localwealth.engine.goals.GoalPlanner
import app.localwealth.engine.goals.HealthScore
import app.localwealth.engine.goals.SafeToSpend
import app.localwealth.engine.goals.Scenario
import app.localwealth.engine.goals.Suggestion
import app.localwealth.engine.goals.WhatIf
import app.localwealth.engine.insights.Cycle
import app.localwealth.engine.insights.PeriodMath
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

data class Overview(
    val cycle: Cycle,
    val salaryDay: Int,
    val safeToSpend: SafeToSpend.Result,
    val profile: FinancialProfile?,
    val plans: List<GoalPlan>,
    val health: HealthScore.Score?,
    val netWorth: NetWorth,
    val upcomingBills: List<Bill>,
)

data class Bill(val name: String, val amount: Money, val due: LocalDate, val kind: String)

/** Everything the planning screens need, computed from the ledger in one place. */
@Singleton
class PlanningService @Inject constructor(
    private val db: LwDatabase,
    private val insights: InsightsService,
    private val balances: AccountBalances,
) {
    private val zone = insights.zone

    suspend fun overview(salaryDaySetting: Int, today: LocalDate = LocalDate.now(zone)): Overview {
        val salaryDay = if (salaryDaySetting > 0) salaryDaySetting else insights.detectSalaryDay()
        val cycle = PeriodMath.cycleContaining(today, salaryDay)
        val months = insights.monthSummaries(salaryDay, 6, today)
        val profile = months.takeIf { it.isNotEmpty() }?.let(FinancialProfile::from)
        val netWorth = balances.compute(db.accountDao().all().map { it.toModel() }.filter { !it.archived })

        val goals = db.goalDao().active().map { it.toModel() }
        val saved = savedByGoal()
        val surplus = profile?.medianSurplus ?: Money.zero()
        val plans = GoalPlanner.plan(goals, saved, surplus, today)

        val paths = insights.categoryPaths()
        val recurring = db.recurringDao().all().associateBy { it.id }
        val thisCycle = insights.summarize(cycle, paths, recurring)
        val series = db.recurringDao().all().filter { it.active && it.nextDueOn != null }
        val bills = series.filter { it.direction == Direction.DEBIT && !it.nextDueOn!!.isBefore(today) && !it.nextDueOn!!.isAfter(cycle.endInclusive) }
            .map { Bill(it.name, Money(it.expectedAmountMinor), it.nextDueOn!!, it.kind.name) }
        val cardBills = db.accountDao().all().filter { it.type == AccountType.CREDIT_CARD }.mapNotNull { c ->
            db.cardStatementDao().latest(c.id)?.takeIf { it.totalDueMinor > it.paidMinor && !it.dueDate.isBefore(today) }
                ?.let { Bill(c.displayName, Money(it.totalDueMinor - it.paidMinor), it.dueDate, "CARD") }
        }
        val salary = series.firstOrNull { it.kind == RecurringKind.SALARY && it.direction == Direction.CREDIT }
        val incomeExpected = when {
            salary != null && !salary.nextDueOn!!.isBefore(today) && !salary.nextDueOn!!.isAfter(cycle.endInclusive) -> Money(salary.expectedAmountMinor)
            thisCycle.income == 0L && profile != null -> profile.avgIncome
            else -> Money.zero()
        }
        val setAside = plans.filter { it.goal.targetDate != null }.sumOf { it.allocatedMonthly.minor }
        val sts = SafeToSpend.compute(
            SafeToSpend.Inputs(
                cycle = cycle, today = today, incomeReceived = Money(thisCycle.income), incomeExpected = incomeExpected,
                spentSoFar = Money(thisCycle.expense),
                // Card dues are not added: the card spends are already in "spent".
                billsStillDue = Money(bills.sumOf { it.amount.minor }),
                goalSetAside = Money(setAside),
            ),
        )
        val liquid = netWorth.accounts.filter { it.account.isOwn && it.account.type in setOf(AccountType.SAVINGS, AccountType.CURRENT, AccountType.WALLET, AccountType.CASH) }.sumOf { it.balance.minor }
        val health = profile?.let { HealthScore.compute(it, liquid, null) }
        return Overview(cycle, salaryDay, sts, profile, plans, health, netWorth, (bills + cardBills).sortedBy { it.due })
    }

    suspend fun savedByGoal(): Map<Long, Money> {
        val totals = db.goalContributionDao().observeTotals().first().associate { it.goalId to Money(it.total) }
        // A goal linked to an account counts that account's balance as saved.
        val linked = db.goalDao().active().filter { it.linkedAccountId != null }
        if (linked.isEmpty()) return totals
        val bal = balances.compute(db.accountDao().all().map { it.toModel() })
        return totals + linked.associate { g -> g.id to (bal.accounts.firstOrNull { it.account.id == g.linkedAccountId }?.balance ?: Money.zero()) }
    }

    suspend fun suggestions(plan: GoalPlan, profile: FinancialProfile): List<Suggestion> {
        val need = plan.requiredMonthly ?: return emptyList()
        return GoalPlanner.suggestCuts(Money(need.minor - plan.allocatedMonthly.minor), profile.avgByCategory)
    }

    suspend fun whatIf(profile: FinancialProfile, scenario: Scenario, today: LocalDate = LocalDate.now(zone)): WhatIf.Outcome {
        val goals = db.goalDao().active().map { it.toModel() }.filter { it.status == GoalStatus.ACTIVE }
        return WhatIf.run(profile, goals, savedByGoal(), scenario, today)
    }
}
