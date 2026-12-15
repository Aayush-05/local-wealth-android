package app.localwealth.engine.assistant

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

data class DateRange(val from: LocalDate, val toInclusive: LocalDate, val label: String)

/** Turns everyday phrases into date ranges, deterministically. Indian festivals included. */
object DateResolver {
    /** Main festival day per year. Week = 3 days either side. */
    private val festivals: Map<String, Map<Int, LocalDate>> = mapOf(
        "diwali" to mapOf(2023 to LocalDate.of(2023, 11, 12), 2024 to LocalDate.of(2024, 11, 1), 2025 to LocalDate.of(2025, 10, 20), 2026 to LocalDate.of(2026, 11, 8), 2027 to LocalDate.of(2027, 10, 29)),
        "holi" to mapOf(2024 to LocalDate.of(2024, 3, 25), 2025 to LocalDate.of(2025, 3, 14), 2026 to LocalDate.of(2026, 3, 4), 2027 to LocalDate.of(2027, 3, 22)),
        "eid" to mapOf(2024 to LocalDate.of(2024, 4, 11), 2025 to LocalDate.of(2025, 3, 31), 2026 to LocalDate.of(2026, 3, 20), 2027 to LocalDate.of(2027, 3, 10)),
        "christmas" to (2023..2027).associateWith { LocalDate.of(it, 12, 25) },
        "new year" to (2023..2027).associateWith { LocalDate.of(it, 12, 31) },
        "durga puja" to mapOf(2024 to LocalDate.of(2024, 10, 10), 2025 to LocalDate.of(2025, 9, 30), 2026 to LocalDate.of(2026, 10, 18), 2027 to LocalDate.of(2027, 10, 7)),
        "onam" to mapOf(2024 to LocalDate.of(2024, 9, 15), 2025 to LocalDate.of(2025, 9, 5), 2026 to LocalDate.of(2026, 8, 26), 2027 to LocalDate.of(2027, 9, 14)),
        "pongal" to (2023..2027).associateWith { LocalDate.of(it, 1, 14) },
        "ganesh chaturthi" to mapOf(2024 to LocalDate.of(2024, 9, 7), 2025 to LocalDate.of(2025, 8, 27), 2026 to LocalDate.of(2026, 9, 14), 2027 to LocalDate.of(2027, 9, 4)),
    )

    fun resolve(phrase: String?, today: LocalDate): DateRange {
        val p = phrase?.lowercase()?.trim().orEmpty()
        if (p.isEmpty() || p == "this month" || p == "month") return thisMonth(today)
        Regex("""^(\d{4})-(\d{2})$""").matchEntire(p)?.let { m -> return month(YearMonth.of(m.groupValues[1].toInt(), m.groupValues[2].toInt())) }
        Regex("""last (\d+) (day|week|month)s?""").find(p)?.let { m ->
            val n = m.groupValues[1].toLong()
            val from = when (m.groupValues[2]) { "day" -> today.minusDays(n - 1); "week" -> today.minusWeeks(n).plusDays(1); else -> today.minusMonths(n).plusDays(1) }
            return DateRange(from, today, "the last $n ${m.groupValues[2]}s")
        }
        festivals.entries.firstOrNull { p.contains(it.key) }?.let { (name, byYear) ->
            val day = byYear.values.filter { !it.minusDays(3).isAfter(today) }.maxOrNull() ?: byYear.values.min()
            val label = name.replaceFirstChar(Char::titlecase)
            return if (p.contains("week")) DateRange(day.minusDays(3), day.plusDays(3), "$label week ${day.year}") else DateRange(day, day, "$label ${day.year}")
        }
        return when {
            p.contains("today") -> DateRange(today, today, "today")
            p.contains("yesterday") -> today.minusDays(1).let { DateRange(it, it, "yesterday") }
            p.contains("last week") -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1).let { DateRange(it, it.plusDays(6), "last week") }
            p.contains("this week") -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { DateRange(it, today, "this week") }
            p.contains("last month") -> month(YearMonth.from(today).minusMonths(1)).copy(label = "last month")
            p.contains("last year") -> DateRange(LocalDate.of(today.year - 1, 1, 1), LocalDate.of(today.year - 1, 12, 31), "last year")
            p.contains("this year") || p.contains("year") -> DateRange(LocalDate.of(today.year, 1, 1), today, "this year")
            p.contains("financial year") || p == "fy" -> {
                val start = if (today.monthValue >= 4) LocalDate.of(today.year, 4, 1) else LocalDate.of(today.year - 1, 4, 1)
                DateRange(start, today, "this financial year")
            }
            else -> Month.entries.firstOrNull { p.contains(it.name.lowercase()) || p.contains(it.name.lowercase().take(3) + " ") || p == it.name.lowercase().take(3) }?.let { m ->
                val year = Regex("""\b(20\d{2})\b""").find(p)?.value?.toInt() ?: if (m.value > today.monthValue) today.year - 1 else today.year
                month(YearMonth.of(year, m))
            } ?: thisMonth(today)
        }
    }

    /** For "can I afford X in March": the month it refers to, in the future if needed. */
    fun futureMonth(phrase: String?, today: LocalDate): YearMonth? {
        val p = phrase?.lowercase() ?: return null
        if (p.contains("next month")) return YearMonth.from(today).plusMonths(1)
        val m = Month.entries.firstOrNull { p.contains(it.name.lowercase()) || p.contains(it.name.lowercase().take(3)) } ?: return null
        val ym = YearMonth.of(today.year, m)
        return if (ym.isBefore(YearMonth.from(today))) ym.plusYears(1) else ym
    }

    private fun thisMonth(today: LocalDate) = DateRange(today.withDayOfMonth(1), today, "this month")
    private fun month(ym: YearMonth) = DateRange(ym.atDay(1), ym.atEndOfMonth(), "${ym.month.name.lowercase().replaceFirstChar(Char::titlecase)} ${ym.year}")
}
