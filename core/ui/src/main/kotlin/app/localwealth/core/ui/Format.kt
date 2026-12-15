package app.localwealth.core.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Format {
    val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    private val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
    private val dayYearFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
    private val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
    private val shortMonthFmt = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

    fun day(date: LocalDate, today: LocalDate = LocalDate.now(zone)): String = when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> if (date.year == today.year) dayFmt.format(date) else dayYearFmt.format(date)
    }

    fun day(instant: Instant): String = day(instant.atZone(zone).toLocalDate())
    fun date(date: LocalDate): String = dayYearFmt.format(date)
    fun dateTime(instant: Instant): String = instant.atZone(zone).let { "${dayYearFmt.format(it)}, ${timeFmt.format(it)}" }
    fun month(date: LocalDate): String = monthFmt.format(date)
    fun shortMonth(date: LocalDate): String = shortMonthFmt.format(date)
    fun localDate(instant: Instant): LocalDate = instant.atZone(zone).toLocalDate()
}
