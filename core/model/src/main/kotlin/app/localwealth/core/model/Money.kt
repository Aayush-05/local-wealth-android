package app.localwealth.core.model

/** ISO 4217 currency with its number of minor-unit digits. */
enum class CurrencyCode(val symbol: String, val minorDigits: Int) {
    INR("₹", 2),
    USD("$", 2),
    EUR("€", 2),
    GBP("£", 2),
    AED("AED ", 2),
}

/**
 * An exact amount of money in minor units (paise for INR). Never use floating point for money.
 * Amounts are always non-negative magnitudes on transactions; direction is carried separately.
 */
data class Money(val minor: Long, val currency: CurrencyCode = CurrencyCode.INR) : Comparable<Money> {

    operator fun plus(other: Money): Money = Money(Math.addExact(minor, sameCurrency(other).minor), currency)
    operator fun minus(other: Money): Money = Money(Math.subtractExact(minor, sameCurrency(other).minor), currency)
    operator fun unaryMinus(): Money = Money(-minor, currency)
    operator fun times(factor: Int): Money = Money(Math.multiplyExact(minor, factor.toLong()), currency)

    /** Divides and rounds half-up to the nearest minor unit. */
    operator fun div(divisor: Int): Money {
        require(divisor != 0) { "Division by zero" }
        return Money(Math.floorDiv(minor * 2 + divisor, divisor.toLong() * 2), currency)
    }

    val isZero: Boolean get() = minor == 0L
    val isNegative: Boolean get() = minor < 0L
    fun abs(): Money = if (minor < 0) -this else this

    override fun compareTo(other: Money): Int = minor.compareTo(sameCurrency(other).minor)

    private fun sameCurrency(other: Money): Money {
        require(other.currency == currency) { "Currency mismatch: $currency vs ${other.currency}" }
        return other
    }

    companion object {
        fun zero(currency: CurrencyCode = CurrencyCode.INR) = Money(0, currency)
        fun ofMajor(major: Long, currency: CurrencyCode = CurrencyCode.INR) =
            Money(Math.multiplyExact(major, pow10(currency.minorDigits)), currency)

        /** Parses amounts as written in bank messages: "1,23,456.7", "Rs.500", "INR 12.50". */
        fun parse(text: String, currency: CurrencyCode = CurrencyCode.INR): Money? {
            val cleaned = text.replace(Regex("(?i)(rs\\.?|inr|₹)"), "").replace(",", "").trim()
            val match = Regex("^(\\d+)(?:\\.(\\d{1,2}))?$").matchEntire(cleaned) ?: return null
            val major = match.groupValues[1].toLongOrNull() ?: return null
            val fraction = match.groupValues[2].padEnd(currency.minorDigits, '0').ifEmpty { "0" }.toLong()
            return Money(major * pow10(currency.minorDigits) + fraction, currency)
        }

        internal fun pow10(n: Int): Long = (1..n).fold(1L) { acc, _ -> acc * 10 }
    }
}

fun Iterable<Money>.sum(currency: CurrencyCode = CurrencyCode.INR): Money =
    fold(Money.zero(currency)) { acc, m -> acc + m }
