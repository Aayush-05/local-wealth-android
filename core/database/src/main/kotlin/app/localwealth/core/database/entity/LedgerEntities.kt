package app.localwealth.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.localwealth.core.model.AccountType
import app.localwealth.core.model.BalanceSource
import app.localwealth.core.model.Channel
import app.localwealth.core.model.CurrencyCode
import app.localwealth.core.model.Direction
import app.localwealth.core.model.MessageSource
import app.localwealth.core.model.ParseStatus
import app.localwealth.core.model.TransactionStatus
import java.time.Instant

@Entity(tableName = "accounts", indices = [Index("masked_number")])
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: AccountType,
    val institution: String?,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "masked_number") val maskedNumber: String?,
    val currency: CurrencyCode,
    @ColumnInfo(name = "opening_balance_minor") val openingBalanceMinor: Long,
    @ColumnInfo(name = "is_own") val isOwn: Boolean,
    val archived: Boolean,
)

@Entity(tableName = "raw_messages", indices = [Index(value = ["hash"], unique = true), Index("parse_status")])
data class RawMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: MessageSource,
    val sender: String?,
    val body: String,
    @ColumnInfo(name = "received_at") val receivedAt: Instant,
    val hash: String,
    @ColumnInfo(name = "parse_status") val parseStatus: ParseStatus,
)

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(AccountEntity::class, ["id"], ["account_id"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(MerchantEntity::class, ["id"], ["merchant_id"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(CategoryEntity::class, ["id"], ["category_id"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [
        Index("account_id"), Index("merchant_id"), Index("category_id"), Index("occurred_at"),
        Index("ref_number"), Index("transfer_group_id"), Index("recurring_series_id"),
    ],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "account_id") val accountId: Long?,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    val currency: CurrencyCode,
    val direction: Direction,
    @ColumnInfo(name = "occurred_at") val occurredAt: Instant,
    val channel: Channel,
    @ColumnInfo(name = "merchant_id") val merchantId: Long?,
    @ColumnInfo(name = "counterparty_raw") val counterpartyRaw: String?,
    @ColumnInfo(name = "category_id") val categoryId: Long?,
    val note: String?,
    @ColumnInfo(name = "ref_number") val refNumber: String?,
    @ColumnInfo(name = "transfer_group_id") val transferGroupId: String?,
    @ColumnInfo(name = "recurring_series_id") val recurringSeriesId: Long?,
    val status: TransactionStatus,
    val confidence: Float,
    @ColumnInfo(name = "user_edited") val userEdited: Boolean,
)

/** Which raw messages produced (or were merged into) a transaction. */
@Entity(
    tableName = "transaction_sources",
    primaryKeys = ["transaction_id", "raw_message_id"],
    foreignKeys = [
        ForeignKey(TransactionEntity::class, ["id"], ["transaction_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(RawMessageEntity::class, ["id"], ["raw_message_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("raw_message_id")],
)
data class TransactionSourceEntity(
    @ColumnInfo(name = "transaction_id") val transactionId: Long,
    @ColumnInfo(name = "raw_message_id") val rawMessageId: Long,
)

@Entity(
    tableName = "transaction_splits",
    foreignKeys = [
        ForeignKey(TransactionEntity::class, ["id"], ["transaction_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(CategoryEntity::class, ["id"], ["category_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("transaction_id"), Index("category_id")],
)
data class TransactionSplitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "transaction_id") val transactionId: Long,
    @ColumnInfo(name = "category_id") val categoryId: Long,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    val currency: CurrencyCode,
)

@Entity(
    tableName = "balance_snapshots",
    foreignKeys = [ForeignKey(AccountEntity::class, ["id"], ["account_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["account_id", "at"])],
)
data class BalanceSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "account_id") val accountId: Long,
    @ColumnInfo(name = "balance_minor") val balanceMinor: Long,
    val currency: CurrencyCode,
    val at: Instant,
    val source: BalanceSource,
)
