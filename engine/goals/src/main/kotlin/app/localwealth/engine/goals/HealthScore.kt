package app.localwealth.engine.goals

import kotlin.math.roundToInt

/** 0–100 score made of five transparent parts, each with the reason behind it. */
object HealthScore {
    data class Part(val name: String, val score: Int, val max: Int, val explanation: String)
    data class Score(val total: Int, val parts: List<Part>) {
        val label: String get() = when { total >= 80 -> "Strong"; total >= 60 -> "Healthy"; total >= 40 -> "Needs attention"; else -> "At risk" }
    }

    fun compute(profile: FinancialProfile, liquidAssetsMinor: Long, creditUtilization: Double?): Score {
        fun scale(x: Double, zeroAt: Double, fullAt: Double): Double =
            ((x - zeroAt) / (fullAt - zeroAt)).coerceIn(0.0, 1.0)

        val sr = profile.savingsRate
        val buffer = if (profile.avgExpense.minor > 0) liquidAssetsMinor.toDouble() / profile.avgExpense.minor else 0.0
        val dti = profile.debtToIncome
        val parts = listOf(
            Part("Savings rate", (25 * scale(sr, 0.0, 0.30)).roundToInt(), 25, "You keep ${(sr * 100).roundToInt()}% of what you earn (30% or more scores full)"),
            Part("Emergency buffer", (25 * scale(buffer, 0.0, 6.0)).roundToInt(), 25, "Your cash covers ${"%.1f".format(buffer)} months of spending (6 months scores full)"),
            Part("Debt load", (20 * (1 - scale(dti, 0.10, 0.50))).roundToInt(), 20, "EMIs take ${(dti * 100).roundToInt()}% of your income (10% or less scores full)"),
            creditUtilization?.let { u ->
                Part("Credit card use", (15 * (1 - scale(u, 0.30, 0.90))).roundToInt(), 15, "Your card dues are ${(u * 100).roundToInt()}% of your limits (30% or less scores full)")
            } ?: Part("Credit card use", 15, 15, "Card limits unknown, so this isn't counted against you"),
            Part("Spending steadiness", (15 * (1 - scale(profile.expenseVolatility, 0.15, 0.60))).roundToInt(), 15, "Monthly spending varies by ${(profile.expenseVolatility * 100).roundToInt()}% (15% or less scores full)"),
        )
        return Score(parts.sumOf { it.score }, parts)
    }
}
