package app.localwealth.importer

import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

data class ImportedRow(
    val date: LocalDate,
    val description: String,
    val amount: Money,
    val direction: Direction,
    val balance: Money? = null,
)

internal object Dates {
    private val patterns = listOf(
        "dd/MM/yyyy", "dd-MM-yyyy", "dd.MM.yyyy", "dd/MM/yy", "dd-MM-yy", "d/M/yyyy", "d-M-yyyy",
        "dd MMM yyyy", "dd-MMM-yyyy", "dd MMM yy", "dd-MMM-yy", "d MMM yyyy", "yyyy-MM-dd", "dd/MMM/yyyy", "MMM dd, yyyy",
    ).map { DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH) }

    val regex = Regex("""\b(\d{1,2}[/\-. ](?:\d{1,2}|[A-Za-z]{3})[/\-. ]\d{2,4}|\d{4}-\d{2}-\d{2}|[A-Za-z]{3} \d{1,2}, \d{4})\b""")

    fun parse(s: String): LocalDate? {
        val t = s.trim()
        for (f in patterns) runCatching { return LocalDate.parse(t, f) }
        return null
    }
}

private val AMOUNT = Regex("""(?<![\w.])-?(?:\d{1,3}(?:,\d{2,3})+|\d+)\.\d{2}(?:\s?(?:Cr|Dr|CR|DR))?(?![\w])""")

private fun money(s: String): Money? = Money.parse(s.replace(Regex("(?i)\\s?(cr|dr)$"), "").removePrefix("-"))

/** Bank statement text (from a PDF) to rows. Works on the common "date, description, amount, balance" layout. */
object StatementTextParser {
    fun parse(text: String): List<ImportedRow> {
        val out = mutableListOf<ImportedRow>()
        var prevBalance: Money? = null
        var pendingDesc: StringBuilder? = null
        for (raw in text.lines()) {
            val line = raw.trim().replace(Regex("\\s+"), " ")
            if (line.isEmpty()) continue
            val dm = Dates.regex.find(line)
            val date = dm?.takeIf { it.range.first <= 3 }?.let { Dates.parse(it.value) }
            val amounts = AMOUNT.findAll(line).toList()
            if (date == null || amounts.isEmpty()) {
                // Wrapped description lines belong to the row above.
                if (out.isNotEmpty() && pendingDesc != null && amounts.isEmpty() && line.length < 80 && !line.contains("page", true)) {
                    val last = out.removeAt(out.lastIndex)
                    out += last.copy(description = (last.description + " " + line).take(120))
                }
                if (Regex("(?i)opening balance").containsMatchIn(line)) amounts.lastOrNull()?.let { prevBalance = money(it.value) }
                continue
            }
            val desc = line.substring(dm.range.last + 1, amounts.first().range.first)
                .replace(Dates.regex, "").replace(Regex("\\s+"), " ").trim().trim('-', '|')
            if (Regex("(?i)opening balance|b/f|brought forward").containsMatchIn(desc)) { prevBalance = money(amounts.last().value); continue }
            val balance = if (amounts.size >= 2) money(amounts.last().value) else null
            val amountTok = if (amounts.size >= 2) amounts[amounts.size - 2] else amounts.last()
            val amount = money(amountTok.value) ?: continue
            if (amount.isZero) continue
            val direction = when {
                amountTok.value.endsWith("Cr", true) -> Direction.CREDIT
                amountTok.value.endsWith("Dr", true) || amountTok.value.startsWith("-") -> Direction.DEBIT
                balance != null && prevBalance != null -> if (balance.minor > prevBalance!!.minor) Direction.CREDIT else Direction.DEBIT
                Regex("(?i)\\b(salary|neft cr|imps cr|credit|refund|interest|deposit|by transfer)\\b").containsMatchIn(desc) -> Direction.CREDIT
                else -> Direction.DEBIT
            }
            if (balance != null) prevBalance = balance
            out += ImportedRow(date, desc.ifEmpty { "Statement entry" }, amount, direction, balance)
            pendingDesc = StringBuilder(desc)
        }
        return out
    }
}

/** CSV exports from bank websites and apps. Finds the header row and maps its columns. */
object CsvStatementParser {
    fun parse(text: String): List<ImportedRow> {
        val rows = text.lines().filter { it.isNotBlank() }.map(::split)
        val headerIdx = rows.indexOfFirst { r -> r.any { it.contains("date", true) } && r.any { c -> listOf("debit", "withdrawal", "amount", "credit", "deposit").any { c.contains(it, true) } } }
        if (headerIdx < 0) return emptyList()
        val h = rows[headerIdx].map { it.lowercase().trim() }
        fun col(vararg names: String) = h.indexOfFirst { c -> names.any { c.contains(it) } }
        val date = col("txn date", "transaction date", "value date", "date")
        val desc = col("narration", "description", "particulars", "remarks", "details", "merchant")
        val debit = col("withdrawal", "debit", "dr amount")
        val credit = col("deposit", "credit", "cr amount")
        val amount = if (debit < 0 && credit < 0) col("amount") else -1
        val type = col("type", "cr/dr", "dr/cr")
        val bal = col("balance")
        return rows.drop(headerIdx + 1).mapNotNull { r ->
            fun at(i: Int) = r.getOrNull(i)?.trim().orEmpty()
            val d = Dates.parse(at(date)) ?: return@mapNotNull null
            fun num(i: Int) = at(i).replace(Regex("[^0-9.\\-]"), "").takeIf { it.isNotEmpty() && it != "-" }
            val (amt, dir) = when {
                num(debit)?.toDoubleOrNull()?.let { it != 0.0 } == true -> num(debit)!! to Direction.DEBIT
                num(credit)?.toDoubleOrNull()?.let { it != 0.0 } == true -> num(credit)!! to Direction.CREDIT
                amount >= 0 && num(amount) != null -> {
                    val v = num(amount)!!
                    val t = at(type).lowercase()
                    v.removePrefix("-") to when { t.startsWith("cr") || t.contains("credit") -> Direction.CREDIT; t.startsWith("dr") || t.contains("debit") -> Direction.DEBIT; v.startsWith("-") -> Direction.DEBIT; else -> Direction.CREDIT }
                }
                else -> return@mapNotNull null
            }
            val m = Money.parse(amt.removePrefix("-").let { if ('.' in it) it.substringBefore('.') + "." + it.substringAfter('.').take(2) else it }) ?: return@mapNotNull null
            ImportedRow(d, at(desc).ifEmpty { "Imported" }, m, dir, num(bal)?.let { Money.parse(it.removePrefix("-")) })
        }
    }

    internal fun split(line: String): List<String> {
        val out = mutableListOf<String>(); val cur = StringBuilder(); var quoted = false; var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && quoted && line.getOrNull(i + 1) == '"' -> { cur.append('"'); i++ }
                c == '"' -> quoted = !quoted
                (c == ',' || c == ';' || c == '\t') && !quoted -> { out += cur.toString(); cur.clear() }
                else -> cur.append(c)
            }
            i++
        }
        out += cur.toString()
        return out
    }
}

data class Receipt(val merchant: String?, val total: Money?, val date: LocalDate?)

/** Picks merchant, total and date out of OCR text from a paper bill. */
object ReceiptParser {
    private val totalLabels = listOf("grand total", "net payable", "amount payable", "total amount", "net amount", "bill amount", "total due", "total")

    fun parse(text: String): Receipt {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val anyAmount = Regex("""(?:₹|rs\.?|inr)?\s*((?:\d{1,3}(?:,\d{2,3})+|\d+)(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
        var total: Money? = null
        loop@ for (label in totalLabels) {
            for ((i, l) in lines.withIndex()) {
                if (!l.lowercase().contains(label) || l.lowercase().contains("sub total") || l.lowercase().contains("subtotal")) continue
                val after = l.lowercase().substringAfter(label)
                val m = anyAmount.findAll(after).lastOrNull() ?: lines.getOrNull(i + 1)?.let { anyAmount.find(it) }
                total = m?.groupValues?.get(1)?.let { Money.parse(it) }?.takeIf { it.minor > 0 }
                if (total != null) break@loop
            }
        }
        val merchant = lines.take(5).firstOrNull { l ->
            l.count(Char::isLetter) >= 3 && !Regex("(?i)tax invoice|invoice|bill|receipt|gstin|gst|phone|tel|date|cash memo").containsMatchIn(l)
        }?.take(40)
        val date = Dates.regex.findAll(text).firstNotNullOfOrNull { Dates.parse(it.value) }
        return Receipt(merchant, total, date)
    }
}
