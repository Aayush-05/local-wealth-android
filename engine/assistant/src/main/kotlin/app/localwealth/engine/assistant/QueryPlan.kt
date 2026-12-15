package app.localwealth.engine.assistant

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The only thing a language model is allowed to produce: a structured plan. It's validated, then
 * executed by Kotlin against the database. The model never sees raw SQL and never does arithmetic.
 */
@Serializable
data class QueryPlan(
    val intent: Intent,
    val merchant: String? = null,
    val category: String? = null,
    val direction: Dir = Dir.DEBIT,
    /** A phrase for [DateResolver]: "last month", "diwali week", "2025-10", "last 30 days"… */
    val period: String? = null,
    /** Second period for comparisons. */
    val comparePeriod: String? = null,
    /** For affordability questions, in rupees. */
    val amountRupees: Long? = null,
    val limit: Int = 5,
) {
    @Serializable enum class Intent {
        @SerialName("sum") SUM, @SerialName("count") COUNT, @SerialName("average") AVERAGE, @SerialName("list") LIST, @SerialName("largest") LARGEST,
        @SerialName("top_merchants") TOP_MERCHANTS, @SerialName("top_categories") TOP_CATEGORIES,
        @SerialName("compare") COMPARE, @SerialName("subscriptions") SUBSCRIPTIONS, @SerialName("price_increases") PRICE_INCREASES,
        @SerialName("afford") AFFORD, @SerialName("balance") BALANCE, @SerialName("unknown") UNKNOWN,
    }

    @Serializable enum class Dir { @SerialName("debit") DEBIT, @SerialName("credit") CREDIT }

    /**
     * True when the plan only names things the question mentions: a merchant, a specific period ("diwali", "march") and
     * an amount can't be inferred, so a model that copies the prompt's examples instead of answering gets caught.
     * Categories may be inferred ("uber" → Transport), so they aren't checked.
     */
    fun groundedIn(question: String): Boolean {
        val q = question.lowercase()
        fun words(s: String) = s.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 3 }
        fun said(w: String) = q.contains(w.take(maxOf(3, w.length - 2)))   // light stemming: "groceries" ~ "grocery"
        val merchantOk = merchant.isNullOrBlank() || words(merchant).let { it.isEmpty() || it.any(::said) }
        fun periodOk(p: String?) = p.isNullOrBlank() || words(p).filter { it !in PERIOD_WORDS && it.any(Char::isLetter) }.all { said(it.take(3)) }
        val amountOk = amountRupees == null || q.any(Char::isDigit)
        return merchantOk && periodOk(period) && periodOk(comparePeriod) && amountOk
    }

    companion object {
        private val PERIOD_WORDS = setOf(
            "last", "this", "next", "past", "previous", "month", "months", "week", "weeks", "year", "years",
            "day", "days", "the", "since", "ago", "quarter", "far", "till", "date", "ytd", "current", "during", "until",
        )

        val json = Json { ignoreUnknownKeys = true; isLenient = true; explicitNulls = false; coerceInputValues = true }

        /** Parses model output leniently: takes the first {...} block, rejects anything invalid. */
        fun fromModelOutput(text: String): QueryPlan? {
            val start = text.indexOf('{'); val end = text.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            return runCatching { json.decodeFromString(serializer(), text.substring(start, end + 1)) }.getOrNull()
                ?.takeIf { it.intent != Intent.UNKNOWN && it.limit in 1..50 && (it.amountRupees == null || it.amountRupees >= 0) }
        }

        /** Shown to the model: the schema and a few examples. */
        const val PROMPT_SPEC = """You turn questions about personal finances into a JSON plan. Reply with JSON only.
Fields: intent (sum|count|average|list|largest|top_merchants|top_categories|compare|subscriptions|price_increases|afford|balance),
merchant (string), category (string), direction (debit|credit), period (phrase like "last month", "this year", "diwali week", "last 30 days", "2025-10"),
comparePeriod (phrase), amountRupees (number), limit (number).
Examples:
Q: How much did I spend on Zomato during Diwali week? -> {"intent":"sum","merchant":"Zomato","period":"diwali week"}
Q: Top 3 categories last month -> {"intent":"top_categories","period":"last month","limit":3}
Q: Did I spend more on food this month than last month? -> {"intent":"compare","category":"Food & Dining","period":"this month","comparePeriod":"last month"}
Q: Can I afford a 60000 phone in March? -> {"intent":"afford","amountRupees":60000,"period":"march"}
Q: Which subscriptions got costlier? -> {"intent":"price_increases"}
Q: How much salary did I get this year? -> {"intent":"sum","category":"Salary","direction":"credit","period":"this year"}"""
    }
}
