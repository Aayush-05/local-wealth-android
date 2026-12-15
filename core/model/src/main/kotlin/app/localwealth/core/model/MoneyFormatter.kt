package app.localwealth.core.model

/** Formats money for display. INR uses Indian digit grouping (1,23,45,678). */
object MoneyFormatter {
    const val MASK = "••••"

    fun format(
        money: Money,
        showFraction: Boolean = true,
        masked: Boolean = false,
        signed: Boolean = false,
    ): String {
        val c = money.currency
        if (masked) return "${c.symbol}$MASK"
        val absMinor = kotlin.math.abs(money.minor)
        val divisor = Money.pow10(c.minorDigits)
        val major = absMinor / divisor
        val fraction = absMinor % divisor
        val grouped = if (c == CurrencyCode.INR) groupIndian(major) else groupThousands(major)
        val sign = when {
            money.minor < 0 -> "−"
            signed && money.minor > 0 -> "+"
            else -> ""
        }
        val frac = if (showFraction && c.minorDigits > 0) "." + fraction.toString().padStart(c.minorDigits, '0') else ""
        return "$sign${c.symbol}$grouped$frac"
    }

    /** Compact form for charts and widgets: ₹1.2L, ₹3.4Cr, ₹950. */
    fun compact(money: Money): String {
        val c = money.currency
        val major = kotlin.math.abs(money.minor) / Money.pow10(c.minorDigits)
        val sign = if (money.minor < 0) "−" else ""
        val body = if (c == CurrencyCode.INR) when {
            major >= 1_00_00_000 -> trim(major / 1_00_00_000.0) + "Cr"
            major >= 1_00_000 -> trim(major / 1_00_000.0) + "L"
            major >= 1_000 -> trim(major / 1_000.0) + "K"
            else -> major.toString()
        } else when {
            major >= 1_000_000_000 -> trim(major / 1_000_000_000.0) + "B"
            major >= 1_000_000 -> trim(major / 1_000_000.0) + "M"
            major >= 1_000 -> trim(major / 1_000.0) + "K"
            else -> major.toString()
        }
        return "$sign${c.symbol}$body"
    }

    private fun trim(v: Double): String {
        val rounded = Math.round(v * 10) / 10.0
        return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString()
    }

    internal fun groupIndian(n: Long): String {
        val s = n.toString()
        if (s.length <= 3) return s
        val last3 = s.takeLast(3)
        val rest = s.dropLast(3)
        val groups = rest.reversed().chunked(2).joinToString(",").reversed()
        return "$groups,$last3"
    }

    internal fun groupThousands(n: Long): String =
        n.toString().reversed().chunked(3).joinToString(",").reversed()
}
