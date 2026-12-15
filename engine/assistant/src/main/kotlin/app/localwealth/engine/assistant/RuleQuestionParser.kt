package app.localwealth.engine.assistant

/**
 * Understands common questions without any model, so "Ask LW" works on every phone.
 * The on-device LLM is used only when this returns null.
 */
object RuleQuestionParser {
    private val periodWords = Regex(
        """(today|yesterday|this week|last week|this month|last month|this year|last year|this financial year|last \d+ (?:day|week|month)s?|(?:diwali|holi|eid|christmas|new year|durga puja|onam|pongal|ganesh chaturthi)(?: week)?|(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*(?: 20\d{2})?)""",
    )

    fun parse(question: String, knownCategories: List<String>, knownMerchants: List<String> = emptyList()): QueryPlan? {
        val q = " " + question.lowercase().replace(Regex("""[?!]|,(?!\d)|\.(?!\d)"""), " ").replace(Regex("\\s+"), " ").trim() + " "
        val period = periodWords.find(q)?.value
        val category = knownCategories.sortedByDescending { it.length }.firstOrNull { c -> q.contains(c.lowercase()) || singular(c.lowercase())?.let { q.contains(it) } == true }
            ?: synonyms.entries.firstOrNull { (k, _) -> Regex("\\b$k\\b").containsMatchIn(q) }?.value
        val limit = Regex("""top (\d+)""").find(q)?.groupValues?.get(1)?.toInt() ?: 5

        // A merchant the user actually paid, named anywhere in the question.
        val known = knownMerchants.filter { it.length >= 3 }.sortedByDescending { it.length }
            .firstOrNull { m -> Regex("""\b${Regex.escape(m.lowercase())}\b""").containsMatchIn(q) }?.lowercase()

        when {
            Regex("""\b(biggest|largest|highest|most expensive|costliest)\b.*\b(expense|payment|transaction|purchase|spend|bill|debit)s?\b""").containsMatchIn(q) ->
                return QueryPlan(QueryPlan.Intent.LARGEST, known ?: merchantIn(q, category), category, QueryPlan.Dir.DEBIT, period ?: "this month", limit = Regex("""top (\d+)""").find(q)?.groupValues?.get(1)?.toInt() ?: 5)
            Regex("""\b(last|latest|recent|newest)\b.*\b(transactions?|payments?|expenses?|spends?)\b""").containsMatchIn(q) && period == null ->
                return QueryPlan(QueryPlan.Intent.LIST, known, category, QueryPlan.Dir.DEBIT, "last 30 days", limit = 10)
            Regex("""\b(summary|overview|breakdown|how am i doing|where.*money.*go)""").containsMatchIn(q) ->
                return QueryPlan(QueryPlan.Intent.TOP_CATEGORIES, period = period ?: "this month", limit = 5)
            Regex("""price|costlier|more expensive|went up|increase""").containsMatchIn(q) && q.contains("subscri") -> return QueryPlan(QueryPlan.Intent.PRICE_INCREASES)
            Regex("""subscriptions?|recurring|emis?\b""").containsMatchIn(q) && !q.contains("how much") -> return QueryPlan(QueryPlan.Intent.SUBSCRIPTIONS)
            Regex("""afford|can i buy|should i buy""").containsMatchIn(q) -> {
                val amt = amountRupees(q) ?: return null
                return QueryPlan(QueryPlan.Intent.AFFORD, amountRupees = amt, period = period)
            }
            Regex("""balance|how much (?:money )?(?:do i have|is left|have i got)|money (?:left|do i have)|in my (?:bank|account)""").containsMatchIn(q) && !Regex("""spen[dt]""").containsMatchIn(q) -> return QueryPlan(QueryPlan.Intent.BALANCE)
            Regex("""top|biggest|most|where did (?:my )?money go""").containsMatchIn(q) && Regex("""merchant|shop|store|place|where""").containsMatchIn(q) ->
                return QueryPlan(QueryPlan.Intent.TOP_MERCHANTS, period = period, limit = limit)
            Regex("""top|biggest|most""").containsMatchIn(q) && Regex("""categor|spend|spent""").containsMatchIn(q) && category == null ->
                return QueryPlan(QueryPlan.Intent.TOP_CATEGORIES, period = period, limit = limit)
        }
        val compare = Regex("""(this month|this week|this year)(?: so far)? (?:than|vs|versus|compared to|compared with) (last month|last week|last year)""").find(q)
        if (compare != null || q.contains(" vs ") && period != null) {
            return QueryPlan(QueryPlan.Intent.COMPARE, category = category, merchant = merchantIn(q, category),
                period = compare?.groupValues?.get(1) ?: period, comparePeriod = compare?.groupValues?.get(2) ?: "last month")
        }
        val direction = if (Regex("""earn|earned|income|salary|received|got paid|credited""").containsMatchIn(q)) QueryPlan.Dir.CREDIT else QueryPlan.Dir.DEBIT
        val merchant = known ?: merchantIn(q.trim(), category)
        return when {
            Regex("""how many|number of|count""").containsMatchIn(q) -> QueryPlan(QueryPlan.Intent.COUNT, merchant, category, direction, period)
            Regex("""average|usually|typical""").containsMatchIn(q) -> QueryPlan(QueryPlan.Intent.AVERAGE, merchant, category, direction, period)
            Regex("""show|list|which|what did i""").containsMatchIn(q) && (merchant != null || category != null) -> QueryPlan(QueryPlan.Intent.LIST, merchant, category, direction, period, limit = limit.coerceAtLeast(10))
            Regex("""how much|total|spen[dt]|spending|expense|expenditure|earn|paid|pay|cost|bought|buy|purchase|bill""").containsMatchIn(q) -> QueryPlan(QueryPlan.Intent.SUM, merchant, category, direction, period)
            // "swiggy last month", "food this week", "salary": a subject on its own means "how much".
            merchant != null || category != null -> QueryPlan(QueryPlan.Intent.SUM, merchant, category, direction, period)
            period != null -> QueryPlan(QueryPlan.Intent.SUM, direction = direction, period = period)
            else -> null
        }
    }

    /** "on zomato", "at starbucks", "to rahul": the word(s) after the preposition. */
    private fun merchantIn(q: String, category: String?): String? {
        val m = Regex("""\b(?:on|at|to|from|for)\s+([a-z0-9&.' ]{2,30}?)(?=\s+(?:in|during|this|last|since|over|between|on)\b|$)""").find(q) ?: return null
        val word = m.groupValues[1].trim()
        if (word.isEmpty() || category?.lowercase() == word || synonyms.containsKey(word) || periodWords.matches(word) || word in stop) return null
        return word
    }

    private fun amountRupees(q: String): Long? {
        val m = Regex("""(?:₹|rs\.?|inr)?\s*([0-9][0-9,]*(?:\.[0-9]+)?)\s*(k|thousand|lakhs?|lacs?|l|crore|cr)?\b""").findAll(q)
            .firstOrNull { val n = it.groupValues[1].replace(",", ""); n.length >= 2 || it.groupValues[2].isNotEmpty() } ?: return null
        val base = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
        val mult = when (m.groupValues[2]) { "k", "thousand" -> 1_000.0; "l", "lakh", "lakhs", "lac", "lacs" -> 100_000.0; "crore", "cr" -> 10_000_000.0; else -> 1.0 }
        return Math.round(base * mult)
    }

    private fun singular(s: String) = if (s.endsWith("s")) s.dropLast(1) else null

    private val stop = setOf("me", "it", "them", "that", "food", "things", "stuff", "everything")

    private val synonyms = mapOf(
        "food" to "Food & Dining", "eating out" to "Restaurants", "restaurants?" to "Restaurants", "groceries" to "Groceries",
        "food delivery" to "Food Delivery", "delivery" to "Food Delivery", "cabs?" to "Cabs & Autos", "uber|ola|rapido" to "Cabs & Autos",
        "fuel|petrol|diesel" to "Fuel", "shopping" to "Shopping", "rent" to "Rent", "bills?" to "Bills & Utilities",
        "travel|trips?" to "Travel", "movies?" to "Movies & Events", "medicine|medical|health" to "Health", "salary" to "Salary",
        "investments?|sip|mutual funds?" to "Investments", "emi|loans?" to "EMI & Loans", "coffee|cafe" to "Cafes",
    ).mapKeys { it.key }
}
