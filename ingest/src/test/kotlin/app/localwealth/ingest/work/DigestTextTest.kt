package app.localwealth.ingest.work

import app.localwealth.core.model.Money
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class DigestTextTest {
    private val today = LocalDate.of(2026, 12, 13)

    @Test fun `summary with comparison, top category and bills`() = runTest {
        val text = DigestText.build(
            today,
            spent = { from, _ -> if (from == today.minusDays(7)) Money.ofMajor(6_600) else Money.ofMajor(6_000) },
            topCategory = { _, _ -> "Food & Dining" to Money.ofMajor(2_400) },
            dueSoon = { _, _ -> listOf("Netflix" to Money.ofMajor(649)) },
            hideAmounts = false,
        )
        assertEquals(
            "You spent ₹6,600 in the last 7 days, 10% more than the week before.\nMost went on Food & Dining (₹2,400).\nDue this week: Netflix ₹649.",
            text,
        )
    }

    @Test fun `privacy mode and quiet weeks`() = runTest {
        val hidden = DigestText.build(today, { _, _ -> Money.ofMajor(100) }, { _, _ -> null }, { _, _ -> emptyList() }, hideAmounts = true)
        assertEquals("You spent ₹•••• in the last 7 days, about the same as the week before.", hidden)
        assertNull(DigestText.build(today, { _, _ -> Money.zero() }, { _, _ -> null }, { _, _ -> emptyList() }, hideAmounts = false))
    }
}
