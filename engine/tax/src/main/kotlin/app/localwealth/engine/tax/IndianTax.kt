package app.localwealth.engine.tax

import app.localwealth.core.model.Money
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min

/** Indian financial year, April to March. */
data class FinancialYear(val startYear: Int) {
    val start: LocalDate get() = LocalDate.of(startYear, 4, 1)
    val endInclusive: LocalDate get() = LocalDate.of(startYear + 1, 3, 31)
    val label: String get() = "FY $startYear-${(startYear + 1) % 100}"

    companion object {
        fun containing(d: LocalDate) = FinancialYear(if (d.monthValue >= 4) d.year else d.year - 1)
    }
}

/**
 * Tax rules as data, so a budget change is a data update. Values are the latest rules LW ships with;
 * the screen says which year they are for. Estimates only: not tax advice.
 */
data class TaxRules(
    val label: String,
    val newSlabs: List<Pair<Long, Double>>, // (upper limit in rupees, rate); last limit = Long.MAX_VALUE
    val newStdDeduction: Long,
    val newRebateLimit: Long,
    val oldSlabs: List<Pair<Long, Double>>,
    val oldStdDeduction: Long,
    val oldRebateLimit: Long,
    val cess: Double = 0.04,
    val limit80C: Long = 150_000,
    val limit80D: Long = 25_000,
    val limit80CCD1B: Long = 50_000,
    val limitHomeLoanInterest: Long = 200_000,
) {
    companion object {
        /** Slabs from Budget 2025 (FY 2025-26). */
        val FY2025 = TaxRules(
            label = "FY 2025-26 rules",
            newSlabs = listOf(400_000L to 0.0, 800_000L to 0.05, 1_200_000L to 0.10, 1_600_000L to 0.15, 2_000_000L to 0.20, 2_400_000L to 0.25, Long.MAX_VALUE to 0.30),
            newStdDeduction = 75_000, newRebateLimit = 1_200_000,
            oldSlabs = listOf(250_000L to 0.0, 500_000L to 0.05, 1_000_000L to 0.20, Long.MAX_VALUE to 0.30),
            oldStdDeduction = 50_000, oldRebateLimit = 500_000,
        )
        val LATEST = FY2025
    }
}

data class Deductions(
    val section80C: Money = Money.zero(),
    val section80D: Money = Money.zero(),
    val section80CCD1B: Money = Money.zero(),
    val homeLoanInterest: Money = Money.zero(),
    val hraExempt: Money = Money.zero(),
)

data class RegimeResult(val taxableIncome: Money, val tax: Money, val deductionsUsed: Money)
data class Comparison(val oldRegime: RegimeResult, val newRegime: RegimeResult) {
    val better: String get() = if (newRegime.tax.minor <= oldRegime.tax.minor) "New regime" else "Old regime"
    val saving: Money get() = Money(kotlin.math.abs(newRegime.tax.minor - oldRegime.tax.minor))
}

object IndianTax {
    fun compare(grossSalary: Money, d: Deductions, rules: TaxRules = TaxRules.LATEST): Comparison {
        val gross = grossSalary.minor / 100
        val newTaxable = max(0, gross - rules.newStdDeduction)
        val newTax = slabTax(newTaxable, rules.newSlabs).let { if (newTaxable <= rules.newRebateLimit) 0.0 else marginalRelief(it, newTaxable, rules.newRebateLimit) }

        val used = min(d.section80C.minor / 100, rules.limit80C) + min(d.section80D.minor / 100, rules.limit80D) +
            min(d.section80CCD1B.minor / 100, rules.limit80CCD1B) + min(d.homeLoanInterest.minor / 100, rules.limitHomeLoanInterest) + d.hraExempt.minor / 100
        val oldTaxable = max(0, gross - rules.oldStdDeduction - used)
        val oldTax = slabTax(oldTaxable, rules.oldSlabs).let { if (oldTaxable <= rules.oldRebateLimit) 0.0 else it }

        return Comparison(
            oldRegime = RegimeResult(Money.ofMajor(oldTaxable), Money.ofMajor(Math.round(oldTax * (1 + rules.cess))), Money.ofMajor(used)),
            newRegime = RegimeResult(Money.ofMajor(newTaxable), Money.ofMajor(Math.round(newTax * (1 + rules.cess))), Money.zero()),
        )
    }

    internal fun slabTax(income: Long, slabs: List<Pair<Long, Double>>): Double {
        var tax = 0.0; var lower = 0L
        for ((upper, rate) in slabs) {
            if (income <= lower) break
            tax += (min(income, upper) - lower) * rate
            lower = upper
        }
        return tax
    }

    /** Just above the rebate limit, tax can't exceed the income above the limit. */
    private fun marginalRelief(tax: Double, income: Long, limit: Long): Double = min(tax, (income - limit).toDouble())
}
