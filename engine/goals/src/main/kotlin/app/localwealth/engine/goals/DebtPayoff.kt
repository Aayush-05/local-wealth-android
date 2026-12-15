package app.localwealth.engine.goals

import app.localwealth.core.model.Money

/** Avalanche (highest interest first) vs snowball (smallest balance first). */
object DebtPayoff {
    data class Debt(val name: String, val balance: Money, val annualRatePct: Double, val minimumPayment: Money)
    enum class Strategy { AVALANCHE, SNOWBALL }
    data class Result(val strategy: Strategy, val months: Int, val totalInterest: Money, val order: List<String>, val feasible: Boolean)

    fun simulate(debts: List<Debt>, monthlyBudget: Money, strategy: Strategy, maxMonths: Int = 600): Result {
        val bal = debts.associate { it.name to it.balance.minor.toDouble() }.toMutableMap()
        val order = when (strategy) {
            Strategy.AVALANCHE -> debts.sortedByDescending { it.annualRatePct }
            Strategy.SNOWBALL -> debts.sortedBy { it.balance.minor }
        }.map { it.name }
        val byName = debts.associateBy { it.name }
        var interest = 0.0
        var month = 0
        val paidOff = mutableListOf<String>()
        while (bal.values.any { it > 0.5 } && month < maxMonths) {
            month++
            bal.keys.forEach { k -> if (bal[k]!! > 0) { val i = bal[k]!! * byName[k]!!.annualRatePct / 1200; interest += i; bal[k] = bal[k]!! + i } }
            var budget = monthlyBudget.minor.toDouble()
            // Minimums first, then everything extra to the target debt.
            debts.forEach { d -> val pay = minOf(d.minimumPayment.minor.toDouble(), bal[d.name]!!, budget); bal[d.name] = bal[d.name]!! - pay; budget -= pay }
            for (name in order) {
                if (budget <= 0) break
                val pay = minOf(bal[name]!!, budget); bal[name] = bal[name]!! - pay; budget -= pay
            }
            order.filter { bal[it]!! <= 0.5 && it !in paidOff }.forEach { paidOff += it }
            if (budget >= monthlyBudget.minor && bal.values.any { it > 0.5 }) break // budget can't even cover interest
        }
        val feasible = bal.values.all { it <= 0.5 }
        return Result(strategy, month, Money(interest.toLong()), paidOff, feasible)
    }
}
