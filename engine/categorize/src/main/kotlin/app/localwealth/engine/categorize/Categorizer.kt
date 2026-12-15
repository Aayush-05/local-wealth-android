package app.localwealth.engine.categorize

import app.localwealth.core.model.Channel
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Rule

/**
 * Picks a category for a transaction. Order: user rules → the merchant's saved category →
 * built-in dictionary → simple heuristics. Returns category *paths* ("Food & Dining/Cafes") for
 * built-ins so the database layer can map them to ids; user rules carry ids directly.
 */
class Categorizer(rules: List<Rule>) {
    data class Input(
        val counterparty: String?,
        val merchantKey: String?,
        val merchantDefaultCategoryId: Long?,
        val direction: Direction,
        val channel: Channel,
        val amountMinor: Long,
        val isSalary: Boolean,
        val isRefund: Boolean,
        val isTransfer: Boolean,
    )

    sealed interface Decision {
        data class ById(val categoryId: Long, val source: String) : Decision
        data class ByPath(val path: String, val source: String) : Decision
        data object MarkTransfer : Decision
        data object None : Decision
    }

    private data class Compiled(val rule: Rule, val matcher: RuleMatcher, val action: RuleAction)

    private val compiled = rules.filter { it.enabled }.sortedByDescending { it.priority }.mapNotNull { r ->
        runCatching { Compiled(r, RuleCodec.matcher(r.matcherJson), RuleCodec.action(r.actionJson)) }.getOrNull()
    }

    fun categorize(i: Input): Decision {
        if (i.isTransfer) return Decision.ByPath(TRANSFER, "transfer")
        for (c in compiled) {
            if (matches(c.matcher, i)) {
                if (c.action.markAsTransfer) return Decision.MarkTransfer
                c.action.categoryId?.let { return Decision.ById(it, "rule:${c.rule.id}") }
            }
        }
        i.merchantDefaultCategoryId?.let { return Decision.ById(it, "merchant") }
        if (i.isRefund) return Decision.ByPath(REFUNDS, "heuristic")
        if (i.isSalary && i.direction == Direction.CREDIT) return Decision.ByPath(SALARY, "heuristic")
        i.counterparty?.let { cp ->
            MerchantDictionary.lookup(MerchantNormalizer.clean(cp))?.let { return Decision.ByPath(it.category, "dictionary") }
            val lower = cp.lowercase()
            KEYWORDS.firstOrNull { (re, _) -> re.containsMatchIn(lower) }?.let { return Decision.ByPath(it.second, "keyword") }
        }
        if (i.channel == Channel.ATM && i.direction == Direction.DEBIT) return Decision.ByPath(CASH, "heuristic")
        return Decision.None
    }

    private fun matches(m: RuleMatcher, i: Input): Boolean {
        if (m.merchantKey != null && m.merchantKey != i.merchantKey) return false
        if (m.counterpartyContains != null && i.counterparty?.contains(m.counterpartyContains, ignoreCase = true) != true) return false
        if (m.direction != null && m.direction != i.direction) return false
        if (m.channel != null && m.channel != i.channel) return false
        if (m.minAmountMinor != null && i.amountMinor < m.minAmountMinor) return false
        if (m.maxAmountMinor != null && i.amountMinor > m.maxAmountMinor) return false
        return true
    }

    companion object {
        const val TRANSFER = "Transfer"
        const val CARD_PAYMENT = "Credit Card Payment"
        const val SALARY = "Salary"
        const val REFUNDS = "Refunds & Cashback"
        const val CASH = "Cash Withdrawal"

        private val KEYWORDS: List<Pair<Regex, String>> = listOf(
            Regex("""\binterest\b|\bint\.? ?(?:cr|pd)\b|dividend""") to "Interest & Dividends",
            Regex("""cashback|refund""") to REFUNDS,
            Regex("""\brent\b""") to "Housing/Rent",
            Regex("""\bemi\b|\bloan\b""") to "EMI & Loans",
            Regex("""\bsip\b|mutual fund|\bmf\b""") to "Investments/Mutual Funds & SIP",
            Regex("""insurance|premium""") to "Insurance",
            Regex("""electricity|power|\beb\b""") to "Bills & Utilities/Electricity",
            Regex("""recharge|prepaid|postpaid|broadband|fiber""") to "Bills & Utilities/Mobile & Internet",
            Regex("""petrol|fuel|filling station""") to "Transport/Fuel",
            Regex("""hospital|clinic|pharma|medical|chemist""") to "Health",
            Regex("""school|college|university|tuition|fees""") to "Education",
            Regex("""restaurant|hotel|dhaba|biryani|cafe|bakery|sweets""") to "Food & Dining/Restaurants",
            Regex("""supermarket|mart\b|kirana|provision|grocer""") to "Food & Dining/Groceries",
            Regex("""bank charges|sms charges|annual fee|\bgst\b|penalty|late fee""") to "Taxes & Fees/Bank Charges",
        )
    }
}
