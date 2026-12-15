package app.localwealth.engine.categorize

import app.localwealth.core.model.Channel
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Rule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CategorizerTest {
    private fun input(cp: String?, dir: Direction = Direction.DEBIT, channel: Channel = Channel.UPI, salary: Boolean = false, key: String? = null, merchantCat: Long? = null) =
        Categorizer.Input(cp, key ?: cp?.let(MerchantNormalizer::key), merchantCat, dir, channel, 10_000, salary, isRefund = false, isTransfer = false)

    @Test fun `normalizes raw counterparties`() {
        assertEquals("Zomato", MerchantNormalizer.clean("ZOMATO*ORDER 8823"))
        assertEquals("Swiggy Instamart", MerchantNormalizer.clean("swiggy.instamart@icici"))
        assertEquals("Swiggy", MerchantNormalizer.clean("UPI-SWIGGY LTD"))
        assertEquals("Amazon", MerchantNormalizer.clean("AMAZON PAY INDIA PVT LTD").let { MerchantDictionary.lookup(it)!!.name })
        assertTrue(MerchantNormalizer.looksLikePerson("RAHUL SHARMA"))
        assertFalse(MerchantNormalizer.looksLikePerson("SWIGGY"))
    }

    @Test fun `dictionary categories`() {
        val c = Categorizer(emptyList())
        assertEquals(Categorizer.Decision.ByPath("Food & Dining/Food Delivery", "dictionary"), c.categorize(input("zomato@hdfcbank")))
        assertEquals("Food & Dining/Groceries", (c.categorize(input("swiggy.instamart@icici")) as Categorizer.Decision.ByPath).path)
        assertEquals("Entertainment/Subscriptions", (c.categorize(input("NETFLIX")) as Categorizer.Decision.ByPath).path)
        assertEquals("Transport/Cabs & Autos", (c.categorize(input("UBER INDIA SYSTEMS")) as Categorizer.Decision.ByPath).path)
        assertEquals("EMI & Loans", (c.categorize(input("BAJAJ FINANCE LTD")) as Categorizer.Decision.ByPath).path)
    }

    @Test fun `heuristics`() {
        val c = Categorizer(emptyList())
        assertEquals(Categorizer.Decision.ByPath(Categorizer.SALARY, "heuristic"), c.categorize(input("ACME", Direction.CREDIT, Channel.NETBANKING, salary = true)))
        assertEquals(Categorizer.Decision.ByPath(Categorizer.CASH, "heuristic"), c.categorize(input(null, channel = Channel.ATM)))
        assertEquals("Housing/Rent", (c.categorize(input("Rent for Dec")) as Categorizer.Decision.ByPath).path)
        assertEquals(Categorizer.Decision.None, c.categorize(input("RAHUL SHARMA")))
    }

    @Test fun `user rules win and merchant defaults beat the dictionary`() {
        val rule = Rule(id = 7, matcherJson = RuleCodec.encode(RuleMatcher(merchantKey = "zomato")), actionJson = RuleCodec.encode(RuleAction(categoryId = 42)), priority = 10)
        val c = Categorizer(listOf(rule))
        assertEquals(Categorizer.Decision.ById(42, "rule:7"), c.categorize(input("ZOMATO*ORDER 1")))
        assertEquals(Categorizer.Decision.ById(99, "merchant"), Categorizer(emptyList()).categorize(input("SWIGGY", merchantCat = 99)))
        val transferRule = Rule(id = 8, matcherJson = RuleCodec.encode(RuleMatcher(counterpartyContains = "mom")), actionJson = RuleCodec.encode(RuleAction(markAsTransfer = true)))
        assertEquals(Categorizer.Decision.MarkTransfer, Categorizer(listOf(transferRule)).categorize(input("To Mom")))
    }
}
