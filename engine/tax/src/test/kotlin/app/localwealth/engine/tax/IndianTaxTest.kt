package app.localwealth.engine.tax

import app.localwealth.core.model.Money
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class IndianTaxTest {
    @Test fun `financial year`() {
        assertEquals(2025, FinancialYear.containing(LocalDate.of(2026, 3, 31)).startYear)
        assertEquals(2026, FinancialYear.containing(LocalDate.of(2026, 4, 1)).startYear)
        assertEquals("FY 2026-27", FinancialYear(2026).label)
    }

    @Test fun `new regime rebate up to 12 lakh after standard deduction`() {
        val c = IndianTax.compare(Money.ofMajor(1_275_000), Deductions())
        assertEquals(Money.zero(), c.newRegime.tax)
    }

    @Test fun `new regime 20 lakh`() {
        // taxable 19,25,000: 0 + 20k + 40k + 60k + (3,25,000 × 20% = 65k) = 1,85,000; +4% cess = 1,92,400
        assertEquals(Money.ofMajor(192_400), IndianTax.compare(Money.ofMajor(2_000_000), Deductions()).newRegime.tax)
    }

    @Test fun `old regime with deductions`() {
        val c = IndianTax.compare(Money.ofMajor(1_000_000), Deductions(section80C = Money.ofMajor(150_000), section80D = Money.ofMajor(25_000)))
        // taxable 10L − 50k − 1.5L − 25k = 7,75,000: 12,500 + 2,75,000 × 20% = 67,500; +4% = 70,200
        assertEquals(Money.ofMajor(70_200), c.oldRegime.tax)
        assertEquals("New regime", c.better)
    }
}
