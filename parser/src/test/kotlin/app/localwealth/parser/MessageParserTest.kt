package app.localwealth.parser

import app.localwealth.core.model.AccountType
import app.localwealth.core.model.Channel
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Golden corpus: synthetic messages written in the styles Indian banks and UPI apps use. */
class MessageParserTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val parser = MessageParser(zone)
    private val received = ZonedDateTime.of(2025, 12, 12, 18, 30, 0, 0, zone).toInstant()

    private fun parsed(sender: String, body: String): ParsedEvent {
        val r = parser.parse(sender, body, received)
        assertTrue("Expected Parsed for: $body but was $r", r is ParseResult.Parsed)
        return (r as ParseResult.Parsed).event
    }

    private fun ignored(sender: String?, body: String) {
        val r = parser.parse(sender, body, received)
        assertTrue("Expected Ignored for: $body but was $r", r is ParseResult.Ignored)
    }

    @Test fun `hdfc upi debit`() {
        val e = parsed("AX-HDFCBK-S", "Sent Rs.450.00 From HDFC Bank A/C *1234 To SWIGGY On 12/12/25 Ref 534612345678 Not You? Call 18002586161/SMS BLOCK UPI to 7308080808")
        assertEquals(EventKind.TRANSACTION, e.kind)
        assertEquals(Money(45000), e.amount)
        assertEquals(Direction.DEBIT, e.direction)
        assertEquals("1234", e.accountHint)
        assertEquals("HDFC Bank", e.institution)
        assertEquals("534612345678", e.refNumber)
        assertEquals("SWIGGY", e.counterparty)
    }

    @Test fun `sbi upi debit with vpa`() {
        val e = parsed("JD-SBIUPI-S", "Dear UPI user A/C X5678 debited by 1250.00 on date 12Dec25 trf to RAHUL SHARMA Refno 534698765432. If not u? call 1800111109. -SBI")
        // Amount without currency marker: SBI style "debited by 1250.00" needs the fallback below.
        assertEquals(Direction.DEBIT, e.direction)
        assertEquals("5678", e.accountHint)
        assertEquals("RAHUL SHARMA", e.counterparty)
    }

    @Test fun `icici credit`() {
        val e = parsed("VM-ICICIB", "Dear Customer, Acct XX9012 is credited with Rs 25,000.00 on 12-Dec-25 from ANITA VERMA. UPI:534655551111-ICICI Bank.")
        assertEquals(Direction.CREDIT, e.direction)
        assertEquals(Money(2500000), e.amount)
        assertEquals("9012", e.accountHint)
        assertEquals(Channel.UPI, e.channel)
        assertEquals("534655551111", e.refNumber)
    }

    @Test fun `card spend with balance excluded from amount`() {
        val e = parsed("AD-AXISBK", "Spent INR 2,349.00 on Axis Bank Card no. XX4321 at AMAZON on 12-12-25 18:20:11. Avl Lmt INR 1,45,230.50. Not you? SMS BLOCK 4321 to 919951860002")
        assertEquals(Money(234900), e.amount)
        assertEquals(Direction.DEBIT, e.direction)
        assertEquals("4321", e.accountHint)
        assertEquals(Channel.CARD, e.channel)
        assertEquals("AMAZON", e.counterparty)
    }

    @Test fun `credit card spend gives credit card hint`() {
        val e = parsed("VM-HDFCCC", "Rs.1,299.00 spent on HDFC Bank Credit Card xx7788 at NETFLIX on 2025-12-12:10:00:01. Avl bal: Rs.88,000.00")
        assertEquals(AccountType.CREDIT_CARD, e.accountTypeHint)
        assertEquals(Money(129900), e.amount)
        assertEquals(Money(8800000), e.balance)
        assertEquals("NETFLIX", e.counterparty)
    }

    @Test fun `atm withdrawal`() {
        val e = parsed("BZ-KOTAKB", "Rs 5000.00 withdrawn from Kotak Bank a/c XX3344 at ATM on 12-12-2025. Avl bal Rs 12,340.25")
        assertEquals(Channel.ATM, e.channel)
        assertEquals(Money(500000), e.amount)
        assertEquals(Money(1234025), e.balance)
    }

    @Test fun `salary credit via neft`() {
        val e = parsed("AX-HDFCBK", "Update! INR 85,000.00 deposited in HDFC Bank A/c XX1234 on 01-DEC-25 for NEFT Cr-ACME TECHNOLOGIES PVT LTD-SALARY DEC 2025. Avl bal INR 1,02,000.00")
        assertEquals(Direction.CREDIT, e.direction)
        assertEquals(Money(8500000), e.amount)
        assertEquals(Channel.NETBANKING, e.channel)
        assertTrue(e.isSalary)
        assertEquals(LocalDate.of(2025, 12, 1), e.occurredAt.atZone(zone).toLocalDate())
    }

    @Test fun `auto debit emi`() {
        val e = parsed("AX-ICICIT", "Your A/c XX9012 has been debited with INR 5,400.00 on 05-Dec-25 towards NACH for BAJAJ FINANCE LTD. Avl Bal INR 40,100.00")
        assertEquals(Channel.AUTO_DEBIT, e.channel)
        assertEquals(Direction.DEBIT, e.direction)
        assertEquals("BAJAJ FINANCE LTD", e.counterparty)
    }

    @Test fun `failed upi`() {
        val e = parsed("JD-SBIUPI", "Your UPI transaction of Rs.799.00 to zomato@hdfcbank has FAILED. If debited, amount will be refunded within 3 working days. Ref 534611112222")
        assertEquals(EventKind.FAILED, e.kind)
        assertEquals(Money(79900), e.amount)
        assertEquals("zomato@hdfcbank", e.counterparty)
    }

    @Test fun `refund`() {
        val e = parsed("AX-HDFCBK", "Rs.799.00 refund credited to your HDFC Bank A/c XX1234 for UPI txn Ref 534611112222 on 13-12-25")
        assertEquals(EventKind.REFUND, e.kind)
        assertEquals(Direction.CREDIT, e.direction)
        assertEquals("534611112222", e.refNumber)
    }

    @Test fun `credit card statement`() {
        val e = parsed("VM-AXISCC", "Statement for Axis Bank Credit Card XX4321 generated. Total Amt Due: Rs 18,450.00, Min Amt Due: Rs 925.00. Due Date: 02-Jan-26. Pay now to avoid charges.")
        assertEquals(EventKind.CARD_STATEMENT, e.kind)
        assertEquals(Money(1845000), e.statement!!.totalDue)
        assertEquals(Money(92500), e.statement!!.minimumDue)
        assertEquals(LocalDate.of(2026, 1, 2), e.statement!!.dueDate)
    }

    @Test fun `upcoming emi`() {
        val e = parsed("AX-ICICIB", "Reminder: EMI of Rs 5,400 for Loan A/c XX8899 will be debited on 05-Jan-26. Please maintain sufficient balance.")
        assertEquals(EventKind.UPCOMING_DEBIT, e.kind)
        assertEquals(LocalDate.of(2026, 1, 5), e.dueDate)
    }

    @Test fun `balance only`() {
        val e = parsed("AX-HDFCBK", "Available Bal in HDFC Bank A/c XX1234 as on 12-DEC-25 is INR 54,321.00. Cheques are subject to clearing.")
        assertEquals(EventKind.BALANCE, e.kind)
        assertEquals(Money(5432100), e.balance)
    }

    @Test fun `upi app notification`() {
        val e = parsed("com.google.android.apps.nbu.paisa.user", "Paid ₹320 to Chai Point")
        assertEquals(Direction.DEBIT, e.direction)
        assertEquals(Money(32000), e.amount)
        assertEquals("Chai Point", e.counterparty)
        val r = parsed("com.phonepe.app", "Received ₹1,500 from Priya Singh")
        assertEquals(Direction.CREDIT, r.direction)
        assertEquals("Priya Singh", r.counterparty)
    }

    @Test fun `mutual fund sip allotment`() {
        val e = parsed("VM-CAMSMF", "Your SIP purchase of Rs.5,000.00 in Parag Parikh Flexi Cap Fund has been processed. Units allotted 62.345 at NAV 80.20 on 10-Dec-25.")
        assertEquals(AccountType.INVESTMENT, e.accountTypeHint)
        assertEquals(Money(500000), e.amount)
    }

    @Test fun `ignores otp, promos and chatter`() {
        ignored("AX-HDFCBK", "OTP for txn of Rs 2,349.00 at AMAZON on card XX4321 is 482910. Valid for 5 mins. Do not share.")
        ignored("AX-HDFCBK-P", "Get a personal loan up to Rs 10,00,000 at 10.5%! Apply now.")
        ignored("VM-ICICIB", "Congratulations! You are pre-approved for a credit card with limit of Rs 2,00,000. Click here.")
        ignored("+919812345678", "Bro send me 500 for the cab")
        ignored("AX-AMAZON", "Your order of 2 items has been shipped and will arrive tomorrow.")
    }

    @Test fun `card payment received is a credit`() {
        val e = parsed("AD-AXISBK", "Payment of Rs 2,349.00 received towards your Axis Bank Credit Card XX4321. Thank you.")
        assertEquals(Direction.CREDIT, e.direction)
        assertEquals(AccountType.CREDIT_CARD, e.accountTypeHint)
    }

    @Test fun `unknown sender wallet style still parses`() {
        val e = parsed("AX-MYBANK", "Rs.200 debited from wallet for recharge. Bal Rs.50")
        assertEquals(Direction.DEBIT, e.direction)
        assertEquals(Money(20000), e.amount)
        assertEquals(Money(5000), e.balance)
    }

    @Test fun `card bill paid from savings is about the savings account`() {
        val r = parser.parse("AX-HDFCBK", "Rs.18742.00 debited from A/c XX4521 on 20-11-26 towards HDFC Bank Credit Card XX9087 payment. Avl bal Rs.40,100.00", java.time.Instant.parse("2026-11-20T10:00:00Z")) as ParseResult.Parsed
        assertEquals("4521", r.event.accountHint)
        assertEquals(null, r.event.accountTypeHint)
        val c = parser.parse("VM-HDFCBK", "Payment of Rs 18,742.00 received towards your HDFC Bank Credit Card XX9087 on 20-Nov-2026. Thank you.", java.time.Instant.parse("2026-11-20T10:02:00Z")) as ParseResult.Parsed
        assertEquals(app.localwealth.core.model.AccountType.CREDIT_CARD, c.event.accountTypeHint)
    }

    @Test fun `icici emi debit naming the payee as credited`() {
        val r = parser.parse("JD-ICICIT", "ICICI Bank Acct XX812 debited for Rs 12,400.00 on 07-Dec-26; HDFC LTD EMI credited. UPI:512000000123. Call 18002662 for dispute.", java.time.Instant.parse("2026-12-07T10:00:00Z"))
        val e = (r as ParseResult.Parsed).event
        assertEquals(app.localwealth.core.model.Direction.DEBIT, e.direction)
        assertEquals(app.localwealth.core.model.Money.ofMajor(12_400), e.amount)
        assertEquals("812", e.accountHint)
        assertEquals("HDFC LTD EMI", e.counterparty)
    }
}
