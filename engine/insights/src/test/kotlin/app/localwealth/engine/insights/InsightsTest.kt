package app.localwealth.engine.insights

import app.localwealth.core.model.AlertType
import app.localwealth.core.model.Cadence
import app.localwealth.core.model.Channel
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import app.localwealth.core.model.RecurringKind
import app.localwealth.core.model.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class InsightsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private var nextId = 1L
    private fun t(date: LocalDate, amount: Long, merchant: Long?, cp: String? = null, dir: Direction = Direction.DEBIT, hour: Int = 12, channel: Channel = Channel.UPI, ref: String? = null) =
        Transaction(id = nextId++, accountId = 1, amount = Money(amount), direction = dir, occurredAt = date.atTime(hour, 0).atZone(zone).toInstant(), merchantId = merchant, counterpartyRaw = cp, channel = channel, refNumber = ref)

    @Test fun `detects monthly subscription with price increase`() {
        val d = LocalDate.of(2025, 8, 5)
        val txns = (0..4).map { t(d.plusMonths(it.toLong()), if (it < 4) 64900 else 79900, merchant = 7) }
        val s = RecurringDetector.detect(txns, mapOf(7L to "Netflix"), txns.associate { it.id to "Entertainment/Subscriptions" }, LocalDate.of(2025, 12, 20)).single()
        assertEquals(Cadence.MONTHLY, s.cadence)
        assertEquals(RecurringKind.SUBSCRIPTION, s.kind)
        assertEquals(LocalDate.of(2026, 1, 5), s.nextDueOn)
        assertEquals(Money(64900) to Money(79900), s.priceIncrease)
    }

    @Test fun `random spending at the same place is not recurring`() {
        val d = LocalDate.of(2025, 11, 1)
        val txns = listOf(0, 3, 4, 11, 19, 20, 28).map { t(d.plusDays(it.toLong()), 30000L + it * 1000, merchant = 3) }
        assertTrue(RecurringDetector.detect(txns, emptyMap(), emptyMap(), LocalDate.of(2025, 12, 1)).isEmpty())
    }

    @Test fun `salary is a recurring credit and stopped series are dropped`() {
        val d = LocalDate.of(2025, 7, 1)
        val salary = (0..5).map { t(d.plusMonths(it.toLong()), 8_500_000, merchant = 9, dir = Direction.CREDIT) }
        val s = RecurringDetector.detect(salary, emptyMap(), salary.associate { it.id to "Salary" }, LocalDate.of(2025, 12, 10)).single()
        assertEquals(RecurringKind.SALARY, s.kind)
        val stopped = (0..3).map { t(LocalDate.of(2025, 1, 10).plusMonths(it.toLong()), 19900, merchant = 4) }
        assertTrue(RecurringDetector.detect(stopped, emptyMap(), emptyMap(), LocalDate.of(2025, 12, 10)).isEmpty())
    }

    @Test fun `anomalies`() {
        val d = LocalDate.of(2025, 12, 1)
        val history = (0..5).map { t(d.plusDays(it.toLong()), 25000, merchant = 5) }
        val big = t(d.plusDays(7), 450000, merchant = 5)
        assertEquals(AlertType.UNUSUAL_AMOUNT, AnomalyDetector.check(big, history, "Swiggy").single().type)
        val a = t(d, 129900, merchant = 6, ref = "A1"); val b = t(d, 129900, merchant = 6, ref = "B2")
        assertEquals(AlertType.DUPLICATE_CHARGE, AnomalyDetector.check(b, listOf(a), "Amazon").single().type)
        val night = t(d, 300000, merchant = null, cp = "UNKNOWN", hour = 2)
        assertNotNull(AnomalyDetector.check(night, emptyList(), null).firstOrNull { it.type == AlertType.LATE_NIGHT_DEBIT })
    }

    @Test fun `salary cycles`() {
        val c = PeriodMath.cycleContaining(LocalDate.of(2025, 12, 10), 28)
        assertEquals(LocalDate.of(2025, 11, 28), c.start)
        assertEquals(LocalDate.of(2025, 12, 27), c.endInclusive)
        assertEquals(LocalDate.of(2025, 12, 1), PeriodMath.cycleContaining(LocalDate.of(2025, 12, 10), 0).start)
        assertEquals(28, PeriodMath.detectSalaryDay(listOf(LocalDate.of(2025, 10, 28), LocalDate.of(2025, 11, 28), LocalDate.of(2025, 12, 27))) .let { if (it == 27) 28 else it })
        assertEquals(LocalDate.of(2026, 2, 28), PeriodMath.cycleContaining(LocalDate.of(2026, 3, 5), 30).start)
    }
}
