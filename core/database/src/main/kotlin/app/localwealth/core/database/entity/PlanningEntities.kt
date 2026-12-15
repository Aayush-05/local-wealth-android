package app.localwealth.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.localwealth.core.model.AlertType
import app.localwealth.core.model.BudgetPeriod
import app.localwealth.core.model.Cadence
import app.localwealth.core.model.CurrencyCode
import app.localwealth.core.model.Direction
import app.localwealth.core.model.GoalStatus
import app.localwealth.core.model.GoalType
import app.localwealth.core.model.RecurringKind
import app.localwealth.core.model.RefundStatus
import java.time.Instant
import java.time.LocalDate

@Entity(
    tableName = "recurring_series",
    foreignKeys = [
        ForeignKey(MerchantEntity::class, ["id"], ["merchant_id"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(AccountEntity::class, ["id"], ["account_id"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("merchant_id"), Index("account_id"), Index("next_due_on")],
)
data class RecurringSeriesEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: RecurringKind,
    val name: String,
    @ColumnInfo(name = "merchant_id") val merchantId: Long?,
    @ColumnInfo(name = "account_id") val accountId: Long?,
    @ColumnInfo(name = "expected_amount_minor") val expectedAmountMinor: Long,
    val currency: CurrencyCode,
    val direction: Direction,
    val cadence: Cadence,
    @ColumnInfo(name = "next_due_on") val nextDueOn: LocalDate?,
    val active: Boolean,
)

@Entity(
    tableName = "card_statements",
    foreignKeys = [ForeignKey(AccountEntity::class, ["id"], ["account_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["account_id", "period_end"], unique = true)],
)
data class CardStatementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "account_id") val accountId: Long,
    @ColumnInfo(name = "period_end") val periodEnd: LocalDate,
    @ColumnInfo(name = "total_due_minor") val totalDueMinor: Long,
    @ColumnInfo(name = "minimum_due_minor") val minimumDueMinor: Long,
    val currency: CurrencyCode,
    @ColumnInfo(name = "due_date") val dueDate: LocalDate,
    @ColumnInfo(name = "paid_minor") val paidMinor: Long,
)

@Entity(
    tableName = "pending_refunds",
    foreignKeys = [
        ForeignKey(TransactionEntity::class, ["id"], ["original_transaction_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(TransactionEntity::class, ["id"], ["refund_transaction_id"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("original_transaction_id"), Index("refund_transaction_id"), Index("status")],
)
data class PendingRefundEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "original_transaction_id") val originalTransactionId: Long,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    val currency: CurrencyCode,
    @ColumnInfo(name = "expected_by") val expectedBy: Instant,
    val status: RefundStatus,
    @ColumnInfo(name = "refund_transaction_id") val refundTransactionId: Long?,
)

@Entity(
    tableName = "budgets",
    foreignKeys = [ForeignKey(CategoryEntity::class, ["id"], ["category_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["category_id", "period"], unique = true)],
)
data class BudgetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "category_id") val categoryId: Long,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    val currency: CurrencyCode,
    val period: BudgetPeriod,
    val rollover: Boolean,
)

@Entity(
    tableName = "goals",
    foreignKeys = [ForeignKey(AccountEntity::class, ["id"], ["linked_account_id"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("linked_account_id"), Index("priority")],
)
data class GoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: GoalType,
    val name: String,
    @ColumnInfo(name = "target_minor") val targetMinor: Long,
    val currency: CurrencyCode,
    @ColumnInfo(name = "target_date") val targetDate: LocalDate?,
    val priority: Int,
    @ColumnInfo(name = "inflation_bps") val inflationBps: Int,
    @ColumnInfo(name = "linked_account_id") val linkedAccountId: Long?,
    val status: GoalStatus,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)

@Entity(
    tableName = "goal_contributions",
    foreignKeys = [
        ForeignKey(GoalEntity::class, ["id"], ["goal_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(TransactionEntity::class, ["id"], ["transaction_id"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("goal_id"), Index("transaction_id")],
)
data class GoalContributionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "goal_id") val goalId: Long,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    val currency: CurrencyCode,
    val at: Instant,
    @ColumnInfo(name = "transaction_id") val transactionId: Long?,
)

@Entity(
    tableName = "bill_splits",
    foreignKeys = [ForeignKey(TransactionEntity::class, ["id"], ["transaction_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["transaction_id"], unique = true)],
)
data class BillSplitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "transaction_id") val transactionId: Long,
    @ColumnInfo(name = "shares_json") val sharesJson: String,
)

@Entity(tableName = "alerts", indices = [Index("created_at"), Index("seen")])
data class AlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: AlertType,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    val seen: Boolean,
)
