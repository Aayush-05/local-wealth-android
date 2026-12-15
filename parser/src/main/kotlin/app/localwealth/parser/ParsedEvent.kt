package app.localwealth.parser

import app.localwealth.core.model.AccountType
import app.localwealth.core.model.Channel
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import java.time.Instant
import java.time.LocalDate

enum class EventKind {
    /** Money moved. */
    TRANSACTION,
    /** A payment that failed or was declined (money may or may not have left). */
    FAILED,
    /** Money coming back for an earlier debit. */
    REFUND,
    /** Only tells us a balance (e.g. "Avl bal in A/c XX12 is Rs 5,000"). */
    BALANCE,
    /** Credit card statement generated: total due, minimum due, due date. */
    CARD_STATEMENT,
    /** A bill or EMI that will be debited soon. */
    UPCOMING_DEBIT,
}

data class CardStatementInfo(val totalDue: Money, val minimumDue: Money?, val dueDate: LocalDate?)

/** Everything the parser could read from one message. Nullable fields simply weren't present. */
data class ParsedEvent(
    val kind: EventKind,
    val amount: Money?,
    val direction: Direction?,
    val occurredAt: Instant,
    val institution: String?,
    /** Last digits of the account/card, e.g. "1234". */
    val accountHint: String?,
    val accountTypeHint: AccountType?,
    val channel: Channel,
    val counterparty: String?,
    val refNumber: String?,
    val balance: Money?,
    val statement: CardStatementInfo? = null,
    val dueDate: LocalDate? = null,
    /** True when the message says this is salary. */
    val isSalary: Boolean = false,
    /** 0..1 */
    val confidence: Float,
    val parserId: String,
)

sealed interface ParseResult {
    data class Parsed(val event: ParsedEvent) : ParseResult
    /** Recognised as not financial (OTP, promotion, delivery update…). */
    data class Ignored(val reason: String) : ParseResult
    /** Looks financial but couldn't be read reliably: goes to the AI fallback / review queue. */
    data class Unreadable(val reason: String) : ParseResult
}
