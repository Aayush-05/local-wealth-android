package app.localwealth.engine.goals

import app.localwealth.core.model.Money
import kotlin.math.sqrt

/** One past month (cycle) of the user's money. All amounts are positive minor units. */
data class MonthSummary(
    val income: Long,
    val expense: Long,
    /** Recurring obligations inside [expense]: rent, EMIs, subscriptions, bills, insurance. */
    val fixed: Long,
    /** EMI part of [fixed]. */
    val emi: Long,
    /** Spend per top-level category path. */
    val byCategory: Map<String, Long> = emptyMap(),
)

/** The user's financial shape, computed from history. Every number is explainable. */
data class FinancialProfile(
    val months: Int,
    val avgIncome: Money,
    val avgExpense: Money,
    val avgFixed: Money,
    val avgVariable: Money,
    val avgEmi: Money,
    /** Typical monthly surplus (median) and a cautious one (25th percentile). */
    val medianSurplus: Money,
    val cautiousSurplus: Money,
    val savingsRate: Double,
    /** 0..1, 1 = identical income every month. */
    val incomeStability: Double,
    /** Coefficient of variation of monthly expense. */
    val expenseVolatility: Double,
    val debtToIncome: Double,
    val avgByCategory: Map<String, Money>,
) {
    companion object {
        fun from(months: List<MonthSummary>): FinancialProfile {
            require(months.isNotEmpty())
            val n = months.size
            fun avg(f: (MonthSummary) -> Long) = Money(months.sumOf(f) / n)
            val surpluses = months.map { it.income - it.expense }.sorted()
            val income = months.map { it.income.toDouble() }
            val expense = months.map { it.expense.toDouble() }
            val avgIncome = income.average()
            val cats = months.flatMap { it.byCategory.keys }.toSet().associateWith { k -> Money(months.sumOf { it.byCategory[k] ?: 0L } / n) }
            return FinancialProfile(
                months = n,
                avgIncome = Money(avgIncome.toLong()), avgExpense = avg { it.expense },
                avgFixed = avg { it.fixed }, avgVariable = avg { it.expense - it.fixed }, avgEmi = avg { it.emi },
                medianSurplus = Money(surpluses[n / 2]), cautiousSurplus = Money(surpluses[(n - 1) / 4]),
                savingsRate = if (avgIncome > 0) ((avgIncome - expense.average()) / avgIncome).coerceIn(-1.0, 1.0) else 0.0,
                incomeStability = if (avgIncome > 0) (1 - cv(income)).coerceIn(0.0, 1.0) else 0.0,
                expenseVolatility = cv(expense),
                debtToIncome = if (avgIncome > 0) months.sumOf { it.emi } / n / avgIncome else 0.0,
                avgByCategory = cats,
            )
        }

        private fun cv(xs: List<Double>): Double {
            val m = xs.average(); if (m <= 0) return 0.0
            return sqrt(xs.sumOf { (it - m) * (it - m) } / xs.size) / m
        }
    }
}
