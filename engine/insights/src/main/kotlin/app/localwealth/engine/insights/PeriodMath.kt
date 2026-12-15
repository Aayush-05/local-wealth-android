package app.localwealth.engine.insights

import java.time.LocalDate
import java.time.YearMonth

/**
 * The "money month": runs from salary day to the day before the next salary, so a salary on the
 * 28th starts the new month. salaryDay 0 or 1 means calendar months.
 */
data class Cycle(val start: LocalDate, val endInclusive: LocalDate) {
    val days: Int get() = (endInclusive.toEpochDay() - start.toEpochDay() + 1).toInt()
    fun daysLeft(today: LocalDate): Int = (endInclusive.toEpochDay() - today.toEpochDay() + 1).toInt().coerceAtLeast(1)
    fun daysElapsed(today: LocalDate): Int = (today.toEpochDay() - start.toEpochDay() + 1).toInt().coerceIn(1, days)
    fun previous(salaryDay: Int): Cycle = PeriodMath.cycleContaining(start.minusDays(1), salaryDay)
}

object PeriodMath {
    fun cycleContaining(date: LocalDate, salaryDay: Int): Cycle {
        if (salaryDay <= 1) {
            val ym = YearMonth.from(date)
            return Cycle(ym.atDay(1), ym.atEndOfMonth())
        }
        fun dayIn(ym: YearMonth) = ym.atDay(minOf(salaryDay, ym.lengthOfMonth()))
        val thisMonth = YearMonth.from(date)
        val start = if (date >= dayIn(thisMonth)) dayIn(thisMonth) else dayIn(thisMonth.minusMonths(1))
        val end = dayIn(YearMonth.from(start).plusMonths(1)).minusDays(1)
        return Cycle(start, end)
    }

    /** The most common day of month salary arrived on, or 0 if unclear. */
    fun detectSalaryDay(salaryDates: List<LocalDate>): Int {
        if (salaryDates.size < 2) return 0
        val day = salaryDates.groupingBy { it.dayOfMonth.coerceAtMost(28) }.eachCount().maxByOrNull { it.value }!!.key
        // Salaries on the 1st–3rd effectively follow calendar months.
        return if (day <= 3) 0 else day
    }
}
