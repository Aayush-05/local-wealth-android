package app.localwealth.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
    @Test fun `parses bank message amounts`() {
        assertEquals(Money(12345678), Money.parse("1,23,456.78"))
        assertEquals(Money(50000), Money.parse("Rs.500"))
        assertEquals(Money(1250), Money.parse("INR 12.50"))
        assertEquals(Money(1270), Money.parse("₹12.7"))
        assertNull(Money.parse("12.345"))
        assertNull(Money.parse("abc"))
    }

    @Test fun `arithmetic is exact`() {
        assertEquals(Money(30), Money(10) + Money(20))
        assertEquals(Money(-10), Money(10) - Money(20))
        assertEquals(Money(33), Money(100) / 3)
        assertEquals(Money(13), Money(100) / 8)
        assertEquals(Money(50), Money(100) / 2)
        assertEquals(Money(60), listOf(Money(10), Money(20), Money(30)).sum())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `mixing currencies fails`() {
        Money(10) + Money(10, CurrencyCode.USD)
    }

    @Test fun `formats with indian grouping`() {
        assertEquals("₹1,23,45,678.90", MoneyFormatter.format(Money(1234567890)))
        assertEquals("₹999.00", MoneyFormatter.format(Money(99900)))
        assertEquals("−₹1,000", MoneyFormatter.format(Money(-100000), showFraction = false))
        assertEquals("+₹5.00", MoneyFormatter.format(Money(500), signed = true))
        assertEquals("₹••••", MoneyFormatter.format(Money(500), masked = true))
        assertEquals("$1,234,567.00", MoneyFormatter.format(Money(123456700, CurrencyCode.USD)))
    }

    @Test fun `compact form`() {
        assertEquals("₹1.2L", MoneyFormatter.compact(Money.ofMajor(123_456)))
        assertEquals("₹3Cr", MoneyFormatter.compact(Money.ofMajor(30_000_000)))
        assertEquals("₹950", MoneyFormatter.compact(Money.ofMajor(950)))
        assertEquals("₹12.5K", MoneyFormatter.compact(Money.ofMajor(12_500)))
    }

    @Test fun `transaction signed amount`() {
        val t = Transaction(accountId = 1, amount = Money(500), direction = Direction.DEBIT, occurredAt = java.time.Instant.EPOCH)
        assertEquals(Money(-500), t.signedAmount)
    }
}
