package app.localwealth.core.model

import java.time.Instant
import java.time.LocalDate

enum class BudgetPeriod { WEEKLY, MONTHLY }

data class Budget(
    val id: Long = 0,
    val categoryId: Long,
    val amount: Money,
    val period: BudgetPeriod = BudgetPeriod.MONTHLY,
    val rollover: Boolean = false,
)

enum class GoalType { SAVE_BY_DATE, EMERGENCY_FUND, DEBT_PAYOFF, BIG_PURCHASE, CUSTOM }

enum class GoalStatus { ACTIVE, PAUSED, ACHIEVED, ABANDONED }

data class Goal(
    val id: Long = 0,
    val type: GoalType,
    val name: String,
    val target: Money,
    val targetDate: LocalDate?,
    /** Lower number = funded first when the surplus is split. */
    val priority: Int,
    /** Annual inflation in basis points (600 = 6%) applied to the target. */
    val inflationBps: Int = 600,
    val linkedAccountId: Long? = null,
    val status: GoalStatus = GoalStatus.ACTIVE,
    val createdAt: Instant,
)

data class GoalContribution(
    val id: Long = 0,
    val goalId: Long,
    val amount: Money,
    val at: Instant,
    val transactionId: Long? = null,
)

/** Splitting a payment with friends. Kept local; participants are free-text names. */
data class BillSplit(
    val id: Long = 0,
    val transactionId: Long,
    val shares: List<Share>,
) {
    data class Share(val person: String, val amount: Money, val settled: Boolean = false)
}

enum class AlertType {
    DUPLICATE_CHARGE, UNUSUAL_AMOUNT, NEW_MERCHANT, LATE_NIGHT_DEBIT, FOREIGN_CHARGE,
    REFUND_OVERDUE, LOW_BALANCE_RISK, CARD_DUE, BUDGET_PACE, PRICE_INCREASE, BALANCE_MISMATCH,
    UPCOMING_DEBIT, GOAL_OFF_TRACK, WEEKLY_DIGEST,
}

data class Alert(
    val id: Long = 0,
    val type: AlertType,
    val payloadJson: String,
    val createdAt: Instant,
    val seen: Boolean = false,
)
