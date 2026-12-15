package app.localwealth.parser

import app.localwealth.core.model.Money
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

/** Small, independent field readers. Each works on the lower-cased or original text as noted. */
internal object Fields {
    private const val AMT = """(?:rs\.?|inr|₹)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
    val amountRegex = Regex(AMT, RegexOption.IGNORE_CASE)

    /** All amounts in order of appearance, with their start index. */
    /** SBI-style amounts without a currency marker: "debited by 1250.00". Requires decimals to avoid refs. */
    private val bareAmountRegex = Regex(
        """(?:debited|credited|withdrawn|spent|paid|sent|deposited)\s+(?:by|with|for|of)?\s*([0-9][0-9,]*\.[0-9]{1,2})\b""",
        RegexOption.IGNORE_CASE,
    )

    fun amounts(text: String): List<Pair<Int, Money>> {
        val marked = amountRegex.findAll(text).mapNotNull { m -> Money.parse(m.groupValues[1])?.let { m.range.first to it } }.toList()
        if (marked.isNotEmpty()) return marked
        return bareAmountRegex.findAll(text).mapNotNull { m -> Money.parse(m.groupValues[1])?.let { m.groups[1]!!.range.first to it } }.toList()
    }

    private val balanceRegex = Regex(
        """(?:(?:avl\.?\s*bal(?:ance)?|available\s+bal(?:ance)?|avail\.?\s*bal|clear\s+bal(?:ance)?)(?:[^.₹]|\.(?!\s)){0,60}?|(?:a/c\s+)?bal(?:ance)?\s*)(?:is|:|-|of)?\s*(?:rs\.?|inr|₹)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE,
    )

    fun balance(text: String): Pair<IntRange, Money>? =
        balanceRegex.find(text)?.let { m -> Money.parse(m.groupValues[1])?.let { m.range to it } }

    private val accountRegexes = listOf(
        Regex("""(?:a/c|acct|account|ac|a/c\s+no\.?)\s*(?:no\.?|number)?\s*(?:ending\s*(?:with|in)?\s*)?[:\s]*[xX*.\-]*\s*([0-9]{3,6})\b""", RegexOption.IGNORE_CASE),
        Regex("""card\s*(?:no\.?)?\s*(?:ending\s*(?:with|in)?\s*)?[xX*.\-]*\s*([0-9]{4})\b""", RegexOption.IGNORE_CASE),
        Regex("""\b[xX*]{2,}([0-9]{3,6})\b"""),
    )

    fun accountHint(text: String): String? =
        accountRegexes.firstNotNullOfOrNull { it.find(text)?.groupValues?.get(1) }

    /**
     * What the hinted number belongs to, from the ~25 characters before it: "card" or "account".
     * "Debited from A/c XX4521 towards Credit Card XX9087" is about the account, not the card.
     */
    fun hintContext(text: String, hint: String): String? {
        val idx = Regex("""(?<![0-9])${Regex.escape(hint)}(?![0-9])""").find(text)?.range?.first ?: return null
        val before = text.substring((idx - 25).coerceAtLeast(0), idx).lowercase()
        val card = before.lastIndexOf("card"); val acct = maxOf(before.lastIndexOf("a/c"), before.lastIndexOf("acct"), before.lastIndexOf("account"), before.lastIndexOf(" ac "))
        return when { card < 0 && acct < 0 -> null; card > acct -> "card"; else -> "account" }
    }

    private val refRegexes = listOf(
        Regex("""(?:upi\s*ref(?:erence)?|upi\s*txn(?:\s*id)?|rrn|utr|imps\s*ref|neft\s*ref)\.?\s*(?:no\.?|number|id)?\s*[:#\-]?\s*([A-Za-z0-9]{6,22})""", RegexOption.IGNORE_CASE),
        Regex("""(?:ref(?:erence)?|txn\s*id|transaction\s*id|txn)\.?\s*(?:no\.?|number)?\s*[:#\-]?\s*([0-9]{6,22})""", RegexOption.IGNORE_CASE),
        Regex("""\bupi[:/]([0-9]{9,14})\b""", RegexOption.IGNORE_CASE),
    )

    fun ref(text: String): String? = refRegexes.firstNotNullOfOrNull { it.find(text)?.groupValues?.get(1) }

    private val vpaRegex = Regex("""\b([a-zA-Z0-9.\-_]{2,64}@[a-zA-Z]{2,32})\b""")

    private val counterpartyRegexes = listOf(
        // ICICI: "Acct XX812 debited for Rs 500.00 on 07-Dec-26; RAHUL SHARMA credited."
        Regex("""debited\s+(?:for|with)\s+(?:rs\.?|inr|₹)\s*[0-9,.]+\s+on\s+[0-9A-Za-z\-/]+;\s*([A-Za-z][A-Za-z0-9 .&'\-]{1,40}?)\s+credited""", RegexOption.IGNORE_CASE),
        // "to VPA abc@okhdfc", "from VPA x@ybl"
        Regex("""(?:to|from|by)\s+vpa\s+([a-zA-Z0-9.\-_]+@[a-zA-Z]+)""", RegexOption.IGNORE_CASE),
        // "Info: UPI/P2M/123/SWIGGY"
        Regex("""info[:\s]+(?:upi/)?(?:p2[am]/)?(?:[0-9]+/)?([A-Za-z][A-Za-z0-9 &.\-]{1,40})""", RegexOption.IGNORE_CASE),
        // "at AMAZON on", "at SWIGGY."
        Regex("""\bat\s+([A-Za-z0-9][A-Za-z0-9 &*.'\-]{1,40}?)(?:\s+on\b|\s+via\b|\.\s|\s*\(|,|\.$|$)""", RegexOption.IGNORE_CASE),
        // "trf to ZOMATO Refno", "to RAHUL SHARMA on"
        Regex("""(?:trf\s+to|transfer(?:red)?\s+to|paid\s+to|sent\s+to|to)\s+([A-Za-z][A-Za-z0-9 &.'\-]{1,40}?)(?:\s+on\b|\s+ref|\s+upi|\s+via|\.\s|,|\(|$)""", RegexOption.IGNORE_CASE),
        Regex("""(?:received\s+from|from|by)\s+([A-Za-z][A-Za-z0-9 &.'\-]{1,40}?)(?:\s+on\b|\s+ref|\s+upi|\s+via|\.\s|,|\(|$)""", RegexOption.IGNORE_CASE),
        Regex("""towards\s+([A-Za-z][A-Za-z0-9 &.'\-]{1,40}?)(?:\s+on\b|\.\s|,|$)""", RegexOption.IGNORE_CASE),
    )

    private val notCounterparty = Regex(
        """^(?:your|you|a/?c|acct|account|card|bank|the|beneficiary|vpa|upi|rs|inr|inb|net\s*banking|ac|self|xx.*|[0-9 ]+)$""",
        RegexOption.IGNORE_CASE,
    )

    fun counterparty(text: String): String? {
        vpaRegex.find(text)?.let { return it.groupValues[1].lowercase() }
        for (r in counterpartyRegexes) {
            for (m in r.findAll(text)) {
                val c = m.groupValues[1].trim().trimEnd('.', '-', ' ')
                if (c.length >= 2 && !notCounterparty.matches(c) && !c.contains(Regex("(?i)a/c|xx[0-9]|bank a/?c"))) return c
            }
        }
        return null
    }

    private val formatters: List<DateTimeFormatter> = listOf(
        "dd-MM-yy", "dd-MM-yyyy", "dd/MM/yy", "dd/MM/yyyy", "dd.MM.yy", "dd.MM.yyyy",
        "dd-MMM-yy", "dd-MMM-yyyy", "dd MMM yy", "dd MMM yyyy", "ddMMMyy", "ddMMMyyyy", "yyyy-MM-dd", "d-MMM-yy", "d MMM yyyy",
    ).map {
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH)
    }

    private val dateRegex = Regex(
        """\b(\d{1,2}[-/.]\d{1,2}[-/.]\d{2,4}|\d{1,2}[- ]?[A-Za-z]{3}[- ]?\d{2,4}|\d{4}-\d{2}-\d{2})\b"""
    )

    fun dates(text: String): List<LocalDate> = dateRegex.findAll(text).mapNotNull { m ->
        val raw = m.groupValues[1]
        formatters.firstNotNullOfOrNull { f -> runCatching { LocalDate.parse(raw, f) }.getOrNull() }
    }.toList()
}
