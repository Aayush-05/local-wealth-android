package app.localwealth.engine.goals

import app.localwealth.core.model.Money
import app.localwealth.engine.insights.Cycle
import java.time.LocalDate

/**
 * What you can spend today without hurting bills, EMIs or goals:
 *   (income this cycle − spent so far − bills still due − goal set-asides − buffer) ÷ days left.
 */
object SafeToSpend {
    data class Inputs(
        val cycle: Cycle,
        val today: LocalDate,
        val incomeReceived: Money,
        /** Income still expected this cycle (e.g. salary not yet credited). */
        val incomeExpected: Money,
        val spentSoFar: Money,
        val billsStillDue: Money,
        val goalSetAside: Money,
        /** Kept back for surprises, default 5% of income. */
        val bufferRate: Double = 0.05,
    )

    data class Result(
        val perDay: Money,
        val remainingThisCycle: Money,
        val daysLeft: Int,
        val income: Money,
        val spent: Money,
        val bills: Money,
        val goals: Money,
        val buffer: Money,
        /** Spending pace vs an even split of the cycle: >1 means ahead of budget. */
        val pace: Double,
        val overspent: Boolean,
    )

    fun compute(i: Inputs): Result {
        val income = i.incomeReceived + i.incomeExpected
        val buffer = Money((income.minor * i.bufferRate).toLong())
        val remaining = income - i.spentSoFar - i.billsStillDue - i.goalSetAside - buffer
        val daysLeft = i.cycle.daysLeft(i.today)
        val perDay = if (remaining.minor > 0) Money(remaining.minor / daysLeft) else Money.zero()
        val spendable = (income - i.billsStillDue - i.goalSetAside - buffer).minor.coerceAtLeast(1)
        val expectedByNow = spendable.toDouble() * i.cycle.daysElapsed(i.today) / i.cycle.days
        return Result(
            perDay = perDay, remainingThisCycle = remaining, daysLeft = daysLeft, income = income,
            spent = i.spentSoFar, bills = i.billsStillDue, goals = i.goalSetAside, buffer = buffer,
            pace = if (expectedByNow > 0) i.spentSoFar.minor / expectedByNow else 0.0,
            overspent = remaining.minor < 0,
        )
    }
}
