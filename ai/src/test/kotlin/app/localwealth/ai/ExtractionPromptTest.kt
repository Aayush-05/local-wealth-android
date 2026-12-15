package app.localwealth.ai

import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import app.localwealth.parser.ParseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ExtractionPromptTest {
    private val body = "Dear Customer, INR 2,450.00 spent at FRESHMART via card 4417 on 12-Dec. Ref 99812233. Bal 18,220.50"
    private val at = Instant.parse("2025-12-12T10:00:00Z")

    @Test fun `accepts values that appear in the message`() {
        val out = """Here you go: {"financial":true,"kind":"transaction","amount":"2,450.00","direction":"debit","account_last4":"4417","counterparty":"FRESHMART","reference":"99812233","balance":"18220.50"}"""
        val r = ExtractionPrompt.parse(out, "AX-HDFCBK", body, at, "HDFC Bank") as ParseResult.Parsed
        assertEquals(Money.ofMajor(2450), r.event.amount)
        assertEquals(Direction.DEBIT, r.event.direction)
        assertEquals("4417", r.event.accountHint)
        assertEquals("FRESHMART", r.event.counterparty)
        assertEquals(Money.parse("18220.50"), r.event.balance)
        assertTrue(r.event.confidence < 0.7f)
    }

    @Test fun `rejects hallucinated amounts and fields`() {
        assertNull(ExtractionPrompt.parse("""{"financial":true,"amount":"5000","direction":"debit"}""", null, body, at, null))
        val r = ExtractionPrompt.parse("""{"financial":true,"amount":"2450","direction":"debit","account_last4":"9999","counterparty":"Amazon"}""", null, body, at, null) as ParseResult.Parsed
        assertNull(r.event.accountHint); assertNull(r.event.counterparty)
        assertNull(ExtractionPrompt.parse("""{"financial":true,"amount":"450","direction":"debit"}""", null, body, at, null))
    }

    @Test fun `non financial and garbage`() {
        assertTrue(ExtractionPrompt.parse("""{"financial":false}""", null, "Your OTP is 4411", at, null) is ParseResult.Ignored)
        assertNull(ExtractionPrompt.parse("I cannot help", null, body, at, null))
        assertNull(ExtractionPrompt.parse("""{"financial":true,"amount":"2450"}""", null, body, at, null))
    }
}
