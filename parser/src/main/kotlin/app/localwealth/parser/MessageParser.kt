package app.localwealth.parser

import app.localwealth.core.model.AccountType
import app.localwealth.core.model.Channel
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Reads bank, card, wallet and UPI messages (SMS or app notifications) into [ParsedEvent]s.
 *
 * Rule-based and deterministic: it handles the common phrasing used by Indian banks without
 * per-bank templates. Messages it can't read reliably come back as [ParseResult.Unreadable] for
 * the on-device model fallback and the review queue.
 */
class MessageParser(private val zone: ZoneId = ZoneId.of("Asia/Kolkata")) {

    fun parse(sender: String?, rawBody: String, receivedAt: Instant): ParseResult {
        val body = rawBody.replace(Regex("\\s+"), " ").trim()
        val lower = body.lowercase()
        val institution = SenderRegistry.institution(sender)

        if (SenderRegistry.isPromotionalSender(sender)) return ParseResult.Ignored("promotional sender")
        if (OTP.containsMatchIn(lower)) return ParseResult.Ignored("otp")

        val amounts = Fields.amounts(body)
        val balance = Fields.balance(body)
        val hasVerb = DEBIT.containsMatchIn(lower) || CREDIT.containsMatchIn(lower)

        if (PROMO.containsMatchIn(lower) && !CONFIRMED.containsMatchIn(lower)) return ParseResult.Ignored("promotion")
        if (amounts.isEmpty()) return ParseResult.Ignored("no amount")
        if (institution == null && !hasVerb && !STATEMENT.containsMatchIn(lower)) return ParseResult.Ignored("not financial")

        val accountHint = Fields.accountHint(body)
        val channel = channel(lower)
        val hintIs = accountHint?.let { Fields.hintContext(body, it) }
        val typeHint = when {
            hintIs == "account" -> institution?.defaultType
            CREDIT_CARD.containsMatchIn(lower) -> AccountType.CREDIT_CARD
            institution?.defaultType != null -> institution.defaultType
            else -> null
        }
        val occurredAt = occurredAt(body, receivedAt)

        fun event(
            kind: EventKind, amount: Money?, direction: Direction?, confidence: Float,
            statement: CardStatementInfo? = null, dueDate: java.time.LocalDate? = null,
        ) = ParseResult.Parsed(
            ParsedEvent(
                kind = kind, amount = amount, direction = direction, occurredAt = occurredAt,
                institution = institution?.name, accountHint = accountHint, accountTypeHint = typeHint,
                channel = channel, counterparty = Fields.counterparty(body)?.let(::cleanCounterparty),
                refNumber = Fields.ref(body), balance = balance?.second, statement = statement, dueDate = dueDate,
                isSalary = SALARY.containsMatchIn(lower), confidence = confidence.coerceIn(0f, 1f),
                parserId = PARSER_ID,
            )
        )

        // Credit card statement: "Total Amt Due Rs 12,345, Min Amt Due Rs 620, due by 05-Jan-26"
        if (STATEMENT.containsMatchIn(lower) && TOTAL_DUE.containsMatchIn(lower)) {
            val total = amountAfter(body, TOTAL_DUE) ?: amounts.first().second
            val min = amountAfter(body, MIN_DUE)
            val due = dateAfter(body, DUE_DATE)
            return event(EventKind.CARD_STATEMENT, total, null, 0.85f, CardStatementInfo(total, min, due), due)
        }

        // Upcoming: "EMI of Rs 5,400 will be debited on 05-01-26", "bill of Rs 799 is due on"
        if (UPCOMING.containsMatchIn(lower) && !PAST.containsMatchIn(lower)) {
            return event(EventKind.UPCOMING_DEBIT, amounts.first().second, Direction.DEBIT, 0.7f, dueDate = dateAfter(body, DUE_DATE) ?: Fields.dates(body).firstOrNull())
        }

        val txnAmount = amounts.firstOrNull { (idx, _) -> balance == null || idx !in balance.first }?.second

        if (FAILED.containsMatchIn(lower)) {
            return if (txnAmount != null) event(EventKind.FAILED, txnAmount, Direction.DEBIT, 0.75f)
            else ParseResult.Unreadable("failed txn without amount")
        }

        if (REFUND.containsMatchIn(lower) && CREDIT.containsMatchIn(lower) || REVERSAL.containsMatchIn(lower)) {
            return if (txnAmount != null) event(EventKind.REFUND, txnAmount, Direction.CREDIT, 0.8f)
            else ParseResult.Unreadable("refund without amount")
        }

        val direction = direction(lower)
        if (direction == null) {
            if (balance != null) return event(EventKind.BALANCE, null, null, 0.8f)
            return ParseResult.Unreadable("no direction")
        }
        if (txnAmount == null) {
            return if (balance != null) event(EventKind.BALANCE, null, null, 0.7f) else ParseResult.Unreadable("no amount")
        }

        var confidence = 0.55f
        if (accountHint != null) confidence += 0.15f
        if (institution != null) confidence += 0.15f
        if (Fields.ref(body) != null) confidence += 0.05f
        if (Fields.counterparty(body) != null) confidence += 0.05f
        if (balance != null) confidence += 0.05f
        return event(EventKind.TRANSACTION, txnAmount, direction, confidence)
    }

    /** Earliest direction keyword wins: "debited from A/c… credited to VPA…" is a debit. */
    private fun direction(lower: String): Direction? {
        // "Payment of Rs 2,349 received towards your credit card" is money coming in.
        if (PAYMENT_RECEIVED.containsMatchIn(lower)) return Direction.CREDIT
        val d = DEBIT.find(lower)?.range?.first
        val c = CREDIT.find(lower)?.range?.first
        return when {
            d == null && c == null -> null
            c == null -> Direction.DEBIT
            d == null -> Direction.CREDIT
            d <= c -> Direction.DEBIT
            else -> Direction.CREDIT
        }
    }

    private fun channel(lower: String): Channel = when {
        Regex("""\bupi\b|\bvpa\b|@ok|@ybl|@paytm|@ibl|@axl""").containsMatchIn(lower) -> Channel.UPI
        Regex("""\batm\b|cash withdrawal|withdrawn""").containsMatchIn(lower) -> Channel.ATM
        Regex("""\bnach\b|\becs\b|auto[- ]?debit|standing instruction|\bsi\b|mandate|autopay|e-?mandate""").containsMatchIn(lower) -> Channel.AUTO_DEBIT
        Regex("""\bcard\b|\bpos\b""").containsMatchIn(lower) -> Channel.CARD
        Regex("""\bneft\b|\bimps\b|\brtgs\b|net ?banking|\binb\b|\bift\b""").containsMatchIn(lower) -> Channel.NETBANKING
        Regex("""\bwallet\b""").containsMatchIn(lower) -> Channel.WALLET
        Regex("""\bcheque\b|\bchq\b""").containsMatchIn(lower) -> Channel.CHEQUE
        else -> Channel.OTHER
    }

    private fun occurredAt(body: String, receivedAt: Instant): Instant {
        val received = receivedAt.atZone(zone)
        val date = Fields.dates(body).firstOrNull { d ->
            // Plausible transaction dates: not in the future, not older than ~6 weeks.
            !d.isAfter(received.toLocalDate()) && !d.isBefore(received.toLocalDate().minusDays(45))
        } ?: return receivedAt
        return if (date == received.toLocalDate()) receivedAt else date.atTime(LocalTime.NOON).atZone(zone).toInstant()
    }

    private fun amountAfter(body: String, label: Regex): Money? {
        val m = label.find(body.lowercase()) ?: return null
        return Fields.amounts(body.substring(m.range.first)).firstOrNull()?.second
    }

    private fun dateAfter(body: String, label: Regex): java.time.LocalDate? {
        val m = label.find(body.lowercase()) ?: return null
        return Fields.dates(body.substring(m.range.first)).firstOrNull()
    }

    private fun cleanCounterparty(raw: String): String = raw
        .replace(Regex("""(?i)^(?:nach|ecs|ach|si|upi|imps|neft|rtgs|mandate)\s*(?:for|-|/)?\s*"""), "")
        .replace(Regex("""(?i)\b(on|ref|upi|via|avl|bal|info)\b.*$"""), "")
        .trim().trimEnd('.', ',', '-')

    companion object {
        const val PARSER_ID = "rules-v1"

        private val OTP = Regex("""\botp\b|one[- ]time password|verification code|\bcvv\b|do not share|don't share|never share""")
        private val PROMO = Regex("""pre-?approved|apply now|\boffer\b|eligible for|you have won|congratulations|limited period|click here|loan (?:of )?up ?to|instant loan|get up to|exclusive deal""")
        private val CONFIRMED = Regex("""debited|credited|spent|withdrawn|\bpaid\b""")
        private val DEBIT = Regex("""\bdebited\b|\bdebit(?:ed)?\s+(?:by|with|for)|\bspent\b|\bpaid\b|\bwithdrawn\b|\bsent\b|\bpurchase\b|\bdeducted\b|\btransferred\b|\bused\s+(?:at|for)\b|\bdr\b|\bdebit\b|\bpayment of\b|\btxn of\b|\bwithdrawal\b""")
        private val CREDIT = Regex("""\bcredited\b|\breceived\b|\bdeposited\b|\bcr\b|\badded\b|\bcredit of\b""")
        private val PAYMENT_RECEIVED = Regex("""payment (?:of )?(?:rs\.?|inr|₹)?\s*[0-9,.]* ?(?:has been |is )?received|received towards|received for your|thank you for (?:your )?payment""")
        private val REFUND = Regex("""\brefund""")
        private val REVERSAL = Regex("""\breversed\b|\breversal\b""")
        private val FAILED = Regex("""\bfailed\b|\bdeclined\b|\bunsuccessful\b|could not be processed|\bnot processed\b|insufficient (?:funds|balance)""")
        private val STATEMENT = Regex("""statement|\bstmt\b""")
        private val TOTAL_DUE = Regex("""total\s*(?:amt|amount)?\.?\s*due|\btot\.?\s*(?:amt\.?)?\s*due|total outstanding""")
        private val MIN_DUE = Regex("""min(?:imum)?\.?\s*(?:amt|amount)?\.?\s*due""")
        private val DUE_DATE = Regex("""due\s*date|due\s*(?:by|on)|pay\s*by|payable\s*by|will be debited on|debited on""")
        private val UPCOMING = Regex("""will be debited|is due on|due on|scheduled for|will be auto[- ]?debited|reminder""")
        private val PAST = Regex("""\bhas been debited\b|\bwas debited\b|\bis debited\b|\bdebited from\b|\bspent\b""")
        private val CREDIT_CARD = Regex("""credit card|\bcc\b""")
        private val SALARY = Regex("""\bsalary\b|\bsal\b.*\bcr""")
    }
}
