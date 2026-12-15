package app.localwealth.engine.assistant

import app.localwealth.core.model.Money
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class AssistantTest {
    private val today = LocalDate.of(2025, 12, 13)
    private val cats = listOf("Food & Dining", "Food Delivery", "Groceries", "Shopping", "Salary", "Travel", "Cafes")

    @Test fun `parses common questions`() {
        val p = RuleQuestionParser.parse("How much did I spend on Zomato during Diwali week?", cats)!!
        assertEquals(QueryPlan.Intent.SUM, p.intent); assertEquals("zomato", p.merchant); assertEquals("diwali week", p.period)
        assertEquals(QueryPlan.Intent.TOP_CATEGORIES, RuleQuestionParser.parse("top 3 categories last month", cats)!!.intent)
        val a = RuleQuestionParser.parse("Can I afford a ₹60,000 phone in March?", cats)!!
        assertEquals(QueryPlan.Intent.AFFORD, a.intent); assertEquals(60_000L, a.amountRupees)
        assertEquals(QueryPlan.Intent.PRICE_INCREASES, RuleQuestionParser.parse("Which subscription got costlier?", cats)!!.intent)
        val s = RuleQuestionParser.parse("how much salary did I get this year", cats)!!
        assertEquals(QueryPlan.Dir.CREDIT, s.direction); assertEquals("Salary", s.category)
        assertEquals("Food & Dining", RuleQuestionParser.parse("how much did I spend on food last month", cats)!!.category)
        assertEquals(1_50_000L, RuleQuestionParser.parse("can i afford a 1.5 lakh trip", cats)!!.amountRupees)
        assertEquals(25_000L, RuleQuestionParser.parse("can I afford 25k headphones", cats)!!.amountRupees)
    }

    @Test fun `dates`() {
        assertEquals(DateRange(LocalDate.of(2025, 10, 17), LocalDate.of(2025, 10, 23), "Diwali week 2025"), DateResolver.resolve("diwali week", today))
        assertEquals(LocalDate.of(2025, 11, 1), DateResolver.resolve("last month", today).from)
        assertEquals(LocalDate.of(2025, 10, 31), DateResolver.resolve("october", today).toInclusive)
        assertEquals(LocalDate.of(2025, 12, 4), DateResolver.resolve("last 10 days", today).from)
        assertEquals(YearMonth.of(2026, 3), DateResolver.futureMonth("in march", today))
    }

    @Test fun `model output is validated`() {
        assertNotNull(QueryPlan.fromModelOutput("""Sure! {"intent":"sum","merchant":"Swiggy","period":"last month"}"""))
        assertEquals(null, QueryPlan.fromModelOutput("""{"intent":"drop_tables"}"""))
        assertEquals(null, QueryPlan.fromModelOutput("no json here"))
    }

    private val data = object : FinanceData {
        val rows = listOf(
            FinanceData.Row(1, LocalDate.of(2025, 10, 19), "Zomato", "Food Delivery", Money.ofMajor(650), false),
            FinanceData.Row(2, LocalDate.of(2025, 10, 21), "Zomato", "Food Delivery", Money.ofMajor(420), false),
            FinanceData.Row(3, LocalDate.of(2025, 10, 30), "Zomato", "Food Delivery", Money.ofMajor(300), false),
            FinanceData.Row(4, LocalDate.of(2025, 10, 20), "Amazon", "Shopping", Money.ofMajor(5000), false),
        )
        override suspend fun transactions(range: DateRange, credit: Boolean) = rows.filter { !it.date.isBefore(range.from) && !it.date.isAfter(range.toInclusive) && it.isCredit == credit }
        override suspend fun categoryFamily(name: String) = if (name == "Food & Dining") setOf("Food & Dining", "Food Delivery", "Groceries", "Cafes") else setOf(name)
        override suspend fun recurring() = listOf(FinanceData.Recurring("Netflix", Money.ofMajor(799), "MONTHLY", today.plusDays(5), Money.ofMajor(649)))
        override suspend fun liquidBalance() = Money.ofMajor(40_000)
        override suspend fun typicalMonthlySurplus() = Money.ofMajor(15_000)
        override suspend fun committedBeforeMonth(month: YearMonth) = Money.ofMajor(10_000)
    }

    @Test fun `executes plans exactly`() = runTest {
        val ex = QueryExecutor(data) { today }
        val a = ex.run(RuleQuestionParser.parse("How much did I spend on Zomato during Diwali week?", cats)!!)
        assertEquals("You spent ₹1,070 at Zomato in Diwali week 2025, across 2 payments.", a.text)
        assertEquals(listOf(2L, 1L), a.transactionIds)
        assertTrue(ex.run(QueryPlan(QueryPlan.Intent.PRICE_INCREASES)).text.contains("₹649 → ₹799"))
        // 40k cash − 10k bills + 3 months × 15k = 75k
        assertTrue(ex.run(QueryPlan(QueryPlan.Intent.AFFORD, amountRupees = 60_000, period = "march")).text.startsWith("Just about"))
        assertTrue(ex.run(QueryPlan(QueryPlan.Intent.SUM, category = "Food & Dining", period = "october")).text.contains("₹1,370"))
    }

    @Test fun `understands looser phrasings`() {
        val merchants = listOf("Swiggy", "Uber", "Ramesh Kumar", "Amazon Pay")
        fun p(q: String) = RuleQuestionParser.parse(q, cats, merchants)
        assertEquals(QueryPlan(QueryPlan.Intent.SUM, merchant = "swiggy", period = "last month"), p("swiggy last month"))
        assertEquals(QueryPlan.Intent.SUM, p("what are my expenses this week")!!.intent)
        assertEquals("food & dining", p("food this month")!!.category!!.lowercase())
        assertEquals(QueryPlan.Intent.LARGEST, p("what was my biggest expense this month")!!.intent)
        assertEquals(QueryPlan.Intent.BALANCE, p("how much money do I have")!!.intent)
        assertEquals(QueryPlan.Intent.TOP_CATEGORIES, p("where did my money go")!!.intent)
        assertEquals(QueryPlan.Intent.TOP_CATEGORIES, p("give me a summary")!!.intent)
        assertEquals(QueryPlan.Intent.LIST, p("show my recent transactions")!!.intent)
        assertEquals(QueryPlan.Dir.CREDIT, p("salary")!!.direction)
        assertEquals("uber", p("how much on Uber rides in november?")!!.merchant)
        assertEquals(QueryPlan.Intent.SUM, p("total spending today")!!.intent)
        assertEquals("amazon pay", p("amazon pay this year")!!.merchant)
    }

    @Test fun `largest payments`() = runTest {
        val a = QueryExecutor(data) { today }.run(QueryPlan(QueryPlan.Intent.LARGEST, period = "october", limit = 2))
        assertEquals("Your biggest 2 payments in October 2025:\n1. Amazon: ₹5,000 on 20 Oct\n2. Zomato: ₹650 on 19 Oct", a.text)
    }

    @Test fun `model plans must come from the question`() {
        val copied = QueryPlan.fromModelOutput("""{"intent":"sum","merchant":"Zomato","period":"diwali week"}""")!!
        assertFalse(copied.groundedIn("which of my outgoings could I cut back on"))
        assertTrue(copied.groundedIn("zomato in diwali week?"))
        assertTrue(QueryPlan.fromModelOutput("""{"intent":"compare","category":"Food & Dining","period":"this month","comparePeriod":"last month"}""")!!
            .groundedIn("am I eating out more than before"))
        assertTrue(QueryPlan.fromModelOutput("""{"intent":"sum","category":"Groceries","period":"october"}""")!!.groundedIn("grocery spend in oct"))
        assertFalse(QueryPlan.fromModelOutput("""{"intent":"afford","amountRupees":60000,"period":"march"}""")!!.groundedIn("can I buy a phone"))
    }
}
