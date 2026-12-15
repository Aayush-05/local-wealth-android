package app.localwealth.engine.categorize

/** Turns raw counterparties ("ZOMATO*ORDER 8823", "zomato@hdfcbank", "UPI-SWIGGY LTD") into a clean name. */
object MerchantNormalizer {
    private val prefixes = Regex(
        """^(?:upi[-/ ]|pos[-/ ]|ecom[-/ ]|ind\*|payu\*|razorpay\*|rzp\*|billdesk\*|ccavenue\*|paytm\*|cashfree\*|phonepe\*|bharatpe\*|vpa[- ]|neft[-/ ]|imps[-/ ]|nach[-/ ]|ach[-/ ])+""",
        RegexOption.IGNORE_CASE,
    )
    private val suffixes = Regex(
        """\b(?:pvt|private|ltd|limited|llp|inc|india|in|technologies|technology|tech|retail|internet|online|services|service|solutions|payments|digital|order|orders|bill|bills|app|www|com|co)\b\.?""",
        RegexOption.IGNORE_CASE,
    )

    /** Key used to look merchants up: lower-case, letters and digits only. */
    fun key(raw: String): String {
        val c = clean(raw)
        MerchantDictionary.lookup(c)?.let { return it.name.lowercase().replace(Regex("[^a-z0-9]"), "") }
        return c.lowercase().replace(Regex("[^a-z]"), "")
    }

    /** Display name: the dictionary's canonical name when known. */
    fun displayName(raw: String): String = MerchantDictionary.lookup(clean(raw))?.name ?: clean(raw)

    fun clean(raw: String): String {
        var s = raw.trim()
        if ('@' in s) {
            // VPA: keep the handle, drop the bank. "swiggy.instamart@icici" → "swiggy instamart"
            s = s.substringBefore('@').replace(Regex("[._\\-]"), " ").replace(Regex("\\d{4,}"), "")
        }
        s = s.replace(prefixes, "")
            .replace(Regex("[*#_/]"), " ")
            .replace(Regex("\\b\\d+\\b"), " ")
            .replace(suffixes, " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '.', '-', ',')
        return s.split(' ').filter { it.isNotBlank() }.joinToString(" ") { w ->
            if (w.length <= 3 && w.all(Char::isUpperCase)) w else w.lowercase().replaceFirstChar(Char::titlecase)
        }
    }

    /** True for counterparties that look like a person (two or three plain words, no brand). */
    fun looksLikePerson(raw: String): Boolean {
        val c = clean(raw)
        val words = c.split(' ')
        return words.size in 2..4 && words.all { it.all(Char::isLetter) } && MerchantDictionary.lookup(c) == null
    }
}
