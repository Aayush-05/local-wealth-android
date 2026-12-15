package app.localwealth.importer

import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ParsersTest {
    @Test fun `pdf statement text`() {
        val text = """
            HDFC BANK LTD   Statement of account
            Date Narration Chq./Ref.No. Withdrawal Amt. Deposit Amt. Closing Balance
            Opening Balance 52,000.00
            01/11/25 UPI-SWIGGY-swiggy@icici-ICIC0000001 0000123456789 450.00 51,550.00
            03/11/25 NEFT CR-ACME CORP-SALARY NOV 0000N123 85,000.00 1,36,550.00
            05/11/25 POS 4417XXXXXX1234 DMART 2,310.50 1,34,239.50
            AVENUE SUPERMARTS
            Page 1 of 3
        """.trimIndent()
        val rows = StatementTextParser.parse(text)
        assertEquals(3, rows.size)
        assertEquals(ImportedRow(LocalDate.of(2025, 11, 1), "UPI-SWIGGY-swiggy@icici-ICIC0000001 0000123456789", Money.ofMajor(450), Direction.DEBIT, Money.ofMajor(51_550)), rows[0])
        assertEquals(Direction.CREDIT, rows[1].direction)
        assertEquals(Money.parse("2310.50"), rows[2].amount)
        assertEquals("POS 4417XXXXXX1234 DMART AVENUE SUPERMARTS", rows[2].description)
    }

    @Test fun `csv with debit credit columns`() {
        val csv = """
            Account statement,,,,
            Txn Date,Description,Debit,Credit,Balance
            02-Dec-2025,"AMAZON PAY, ORDER 123",1299.00,,10700.00
            03-Dec-2025,IMPS FROM RAHUL,,500.00,11200.00
            bad row,,,,
        """.trimIndent()
        val rows = CsvStatementParser.parse(csv)
        assertEquals(2, rows.size)
        assertEquals("AMAZON PAY, ORDER 123", rows[0].description)
        assertEquals(Money.ofMajor(1299), rows[0].amount)
        assertEquals(Direction.CREDIT, rows[1].direction)
    }

    @Test fun `csv with signed amount`() {
        val rows = CsvStatementParser.parse("Date,Merchant,Amount\n2025-12-01,Uber,-245.50\n2025-12-02,Cashback,25")
        assertEquals(Direction.DEBIT, rows[0].direction); assertEquals(Money.parse("245.50"), rows[0].amount)
        assertEquals(Direction.CREDIT, rows[1].direction)
    }

    @Test fun `receipt`() {
        val r = ReceiptParser.parse("""
            TAX INVOICE
            Cafe Mocha Koramangala
            GSTIN 29ABCDE1234F1Z5
            Date: 07/12/2025
            Cappuccino 2 x 180 360.00
            Sub Total 360.00
            CGST 2.5% 9.00
            SGST 2.5% 9.00
            Grand Total ₹ 378.00
        """.trimIndent())
        assertEquals("Cafe Mocha Koramangala", r.merchant)
        assertEquals(Money.ofMajor(378), r.total)
        assertEquals(LocalDate.of(2025, 12, 7), r.date)
    }
}
