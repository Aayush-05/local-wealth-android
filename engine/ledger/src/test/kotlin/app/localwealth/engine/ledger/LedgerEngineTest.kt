package app.localwealth.engine.ledger

import app.localwealth.core.model.Account
import app.localwealth.core.model.AccountType
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import app.localwealth.core.model.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class LedgerEngineTest {
    private val t0 = Instant.parse("2025-12-12T10:00:00Z")
    private fun txn(id: Long, amount: Long, dir: Direction, at: Instant = t0, account: Long? = 1, ref: String? = null, cp: String? = null) =
        Transaction(id = id, accountId = account, amount = Money(amount), direction = dir, occurredAt = at, refNumber = ref, counterpartyRaw = cp)

    private fun incoming(amount: Long, dir: Direction, at: Instant = t0, account: Long? = 1, ref: String? = null, cp: String? = null, dateOnly: Boolean = false) =
        DuplicateMatcher.Incoming(Money(amount), dir, at, account, ref, cp, dateOnly)

    @Test fun `same ref is a duplicate regardless of time`() {
        val existing = txn(1, 500, Direction.DEBIT, ref = "534612345678")
        assertEquals(existing, DuplicateMatcher.findDuplicate(incoming(500, Direction.DEBIT, t0.plus(Duration.ofDays(1)), ref = "534612345678"), listOf(existing)))
    }

    @Test fun `sms and notification within minutes merge`() {
        val sms = txn(1, 32000, Direction.DEBIT, cp = "CHAI POINT")
        val notif = incoming(32000, Direction.DEBIT, t0.plusSeconds(40), account = null, cp = "Chai Point")
        assertEquals(sms, DuplicateMatcher.findDuplicate(notif, listOf(sms)))
    }

    @Test fun `two coffees at the same shop with different refs stay separate`() {
        val first = txn(1, 20000, Direction.DEBIT, ref = "111111111")
        assertNull(DuplicateMatcher.findDuplicate(incoming(20000, Direction.DEBIT, t0.plusSeconds(120), ref = "222222222"), listOf(first)))
    }

    @Test fun `different counterparties are not duplicates`() {
        val a = txn(1, 50000, Direction.DEBIT, cp = "SWIGGY")
        assertNull(DuplicateMatcher.findDuplicate(incoming(50000, Direction.DEBIT, t0.plusSeconds(60), cp = "UBER"), listOf(a)))
    }

    @Test fun `statement lines match within two days`() {
        val sms = txn(1, 129900, Direction.DEBIT)
        assertEquals(sms, DuplicateMatcher.findDuplicate(incoming(129900, Direction.DEBIT, t0.plus(Duration.ofHours(30)), dateOnly = true), listOf(sms)))
        assertNull(DuplicateMatcher.findDuplicate(incoming(129900, Direction.DEBIT, t0.plus(Duration.ofHours(30))), listOf(sms)))
    }

    private val savings = Account(id = 1, type = AccountType.SAVINGS, institution = "HDFC Bank", displayName = "HDFC", maskedNumber = "1234")
    private val card = Account(id = 2, type = AccountType.CREDIT_CARD, institution = "Axis Bank", displayName = "Axis CC", maskedNumber = "4321")
    private val other = Account(id = 3, type = AccountType.SAVINGS, institution = "SBI", displayName = "SBI", maskedNumber = "5678")
    private val accounts = listOf(savings, card, other).associateBy { it.id }

    @Test fun `card bill payment links to card credit`() {
        val payment = txn(10, 1845000, Direction.DEBIT, account = 1, cp = "CRED")
        val cardCredit = txn(11, 1845000, Direction.CREDIT, t0.plus(Duration.ofDays(1)), account = 2)
        assertEquals(cardCredit, TransferMatcher.findCounterLeg(payment, listOf(cardCredit), accounts))
    }

    @Test fun `bank to bank needs same day`() {
        val out = txn(10, 1000000, Direction.DEBIT, account = 1)
        val inSameDay = txn(11, 1000000, Direction.CREDIT, t0.plus(Duration.ofHours(2)), account = 3)
        val inLater = txn(12, 1000000, Direction.CREDIT, t0.plus(Duration.ofDays(2)), account = 3)
        assertEquals(inSameDay, TransferMatcher.findCounterLeg(out, listOf(inLater, inSameDay), accounts))
        assertNull(TransferMatcher.findCounterLeg(out, listOf(inLater), accounts))
    }

    @Test fun `payment to a stranger is not a transfer`() {
        val out = txn(10, 50000, Direction.DEBIT, account = 1)
        val unrelated = txn(11, 50000, Direction.CREDIT, account = null)
        assertNull(TransferMatcher.findCounterLeg(out, listOf(unrelated), accounts))
    }

    @Test fun `account resolution`() {
        val all = accounts.values.toList()
        assertEquals(savings, (AccountResolver.resolve("HDFC Bank", "001234", null, all) as AccountResolver.Resolution.Existing).account)
        val created = AccountResolver.resolve("ICICI Bank", "9012", null, all)
        assertTrue(created is AccountResolver.Resolution.Create)
        assertEquals("ICICI Bank Account", (created as AccountResolver.Resolution.Create).account.displayName)
        val cc = AccountResolver.resolve("HDFC Bank", "7788", AccountType.CREDIT_CARD, all) as AccountResolver.Resolution.Create
        assertEquals(AccountType.CREDIT_CARD, cc.account.type)
        assertEquals(AccountResolver.Resolution.Unknown, AccountResolver.resolve(null, null, null, all))
    }

    @Test fun `shared reference with different amount or direction is not a duplicate`() {
        val at = java.time.Instant.parse("2026-12-07T10:00:00Z")
        val existing = app.localwealth.core.model.Transaction(id = 1, accountId = 1, amount = app.localwealth.core.model.Money.ofMajor(450),
            direction = app.localwealth.core.model.Direction.DEBIT, occurredAt = at, refNumber = "512000000123")
        fun incoming(amount: Long, dir: app.localwealth.core.model.Direction) = DuplicateMatcher.Incoming(
            app.localwealth.core.model.Money.ofMajor(amount), dir, at.plusSeconds(60), 2, "512000000123", null)
        org.junit.Assert.assertNull(DuplicateMatcher.findDuplicate(incoming(12_400, app.localwealth.core.model.Direction.DEBIT), listOf(existing)))
        org.junit.Assert.assertNull(DuplicateMatcher.findDuplicate(incoming(450, app.localwealth.core.model.Direction.CREDIT), listOf(existing)))
        org.junit.Assert.assertEquals(existing, DuplicateMatcher.findDuplicate(incoming(450, app.localwealth.core.model.Direction.DEBIT), listOf(existing)))
    }
}
