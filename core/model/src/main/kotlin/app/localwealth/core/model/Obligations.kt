package app.localwealth.core.model

import java.time.Instant
import java.time.LocalDate

enum class RecurringKind { SUBSCRIPTION, EMI, RENT, SIP, BILL, SALARY, INSURANCE, OTHER }

enum class Cadence(val approxDays: Int) { WEEKLY(7), MONTHLY(30), QUARTERLY(91), HALF_YEARLY(182), YEARLY(365) }

data class RecurringSeries(
    val id: Long = 0,
    val kind: RecurringKind,
    val name: String,
    val merchantId: Long?,
    val accountId: Long?,
    val expectedAmount: Money,
    val direction: Direction,
    val cadence: Cadence,
    val nextDueOn: LocalDate?,
    val active: Boolean = true,
)

data class CardStatement(
    val id: Long = 0,
    val accountId: Long,
    val periodEnd: LocalDate,
    val totalDue: Money,
    val minimumDue: Money,
    val dueDate: LocalDate,
    val paid: Money = Money.zero(totalDue.currency),
)

enum class RefundStatus { WAITING, RECEIVED, OVERDUE, DISMISSED }

/** A failed or reversed debit whose money hasn't come back yet. */
data class PendingRefund(
    val id: Long = 0,
    val originalTransactionId: Long,
    val amount: Money,
    val expectedBy: Instant,
    val status: RefundStatus = RefundStatus.WAITING,
    val refundTransactionId: Long? = null,
)
