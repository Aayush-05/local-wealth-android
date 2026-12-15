package app.localwealth.core.database.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import app.localwealth.core.database.entity.AlertEntity
import app.localwealth.core.database.entity.BillSplitEntity
import app.localwealth.core.database.entity.BudgetEntity
import app.localwealth.core.database.entity.CardStatementEntity
import app.localwealth.core.database.entity.GoalContributionEntity
import app.localwealth.core.database.entity.PendingRefundEntity
import app.localwealth.core.database.entity.RecurringSeriesEntity
import app.localwealth.core.database.entity.RuleEntity
import app.localwealth.core.database.entity.TransactionEntity
import app.localwealth.core.database.entity.TransactionSplitEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

/** A transaction joined with the names the UI needs. */
data class TransactionRow(
    @Embedded val txn: TransactionEntity,
    @ColumnInfo(name = "merchant_name") val merchantName: String?,
    @ColumnInfo(name = "category_name") val categoryName: String?,
    @ColumnInfo(name = "category_icon") val categoryIcon: String?,
    @ColumnInfo(name = "category_type") val categoryType: String?,
    @ColumnInfo(name = "parent_category_id") val parentCategoryId: Long?,
    @ColumnInfo(name = "account_name") val accountName: String?,
)

/** Spend per top-level category in a period. */
data class CategoryTotal(
    @ColumnInfo(name = "category_id") val categoryId: Long?,
    val name: String?,
    val icon: String?,
    @ColumnInfo(name = "total_minor") val totalMinor: Long,
    val count: Int,
)

data class MerchantTotal(
    @ColumnInfo(name = "merchant_id") val merchantId: Long?,
    val name: String?,
    @ColumnInfo(name = "total_minor") val totalMinor: Long,
    val count: Int,
)

data class DailyTotal(val day: String, @ColumnInfo(name = "debit_minor") val debitMinor: Long, @ColumnInfo(name = "credit_minor") val creditMinor: Long)

private const val ROW_SELECT = """
    SELECT t.*, m.name AS merchant_name, c.name AS category_name, c.icon AS category_icon, c.type AS category_type,
           c.parent_id AS parent_category_id, a.display_name AS account_name
    FROM transactions t
    LEFT JOIN merchants m ON m.id = t.merchant_id
    LEFT JOIN categories c ON c.id = t.category_id
    LEFT JOIN accounts a ON a.id = t.account_id
"""

/** Spending excludes transfers, failed and reversed transactions. */
private const val SPEND_FILTER = "t.transfer_group_id IS NULL AND t.status = 'POSTED'"

data class UncategorizedMerchant(val merchantId: Long, val name: String, val count: Int)

@Dao
interface TransactionQueryDao {
    @Query("$ROW_SELECT ORDER BY t.occurred_at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TransactionRow>>

    @Query("$ROW_SELECT WHERE t.occurred_at BETWEEN :from AND :to ORDER BY t.occurred_at DESC")
    fun observeRows(from: Instant, to: Instant): Flow<List<TransactionRow>>

    @Query("$ROW_SELECT WHERE t.id = :id")
    fun observeRow(id: Long): Flow<TransactionRow?>

    @Query(
        """$ROW_SELECT WHERE (m.name LIKE '%' || :q || '%' OR t.counterparty_raw LIKE '%' || :q || '%'
           OR t.note LIKE '%' || :q || '%' OR c.name LIKE '%' || :q || '%') ORDER BY t.occurred_at DESC LIMIT 500"""
    )
    fun search(q: String): Flow<List<TransactionRow>>

    @Query("$ROW_SELECT WHERE t.confidence < :threshold AND t.user_edited = 0 ORDER BY t.occurred_at DESC")
    fun observeNeedsReview(threshold: Float = 0.7f): Flow<List<TransactionRow>>

    @Query("$ROW_SELECT WHERE t.category_id IS NULL AND $SPEND_FILTER ORDER BY t.occurred_at DESC")
    fun observeUncategorized(): Flow<List<TransactionRow>>

    @Query("$ROW_SELECT WHERE t.account_id = :accountId ORDER BY t.occurred_at DESC LIMIT 200")
    fun observeForAccount(accountId: Long): Flow<List<TransactionRow>>

    /** Totals per top-level category (children roll up into parents). */
    @Query(
        """SELECT COALESCE(c.parent_id, c.id) AS category_id, COALESCE(p.name, c.name) AS name, COALESCE(p.icon, c.icon) AS icon,
           SUM(t.amount_minor) AS total_minor, COUNT(*) AS count
           FROM transactions t LEFT JOIN categories c ON c.id = t.category_id LEFT JOIN categories p ON p.id = c.parent_id
           WHERE t.direction = :direction AND $SPEND_FILTER AND t.occurred_at BETWEEN :from AND :to
           GROUP BY COALESCE(c.parent_id, c.id) ORDER BY total_minor DESC"""
    )
    fun observeCategoryTotals(direction: String, from: Instant, to: Instant): Flow<List<CategoryTotal>>

    @Query(
        """SELECT t.merchant_id AS merchant_id, COALESCE(m.name, t.counterparty_raw) AS name, SUM(t.amount_minor) AS total_minor, COUNT(*) AS count
           FROM transactions t LEFT JOIN merchants m ON m.id = t.merchant_id
           WHERE t.direction = 'DEBIT' AND $SPEND_FILTER AND t.occurred_at BETWEEN :from AND :to
           GROUP BY COALESCE(CAST(t.merchant_id AS TEXT), t.counterparty_raw) ORDER BY total_minor DESC LIMIT :limit"""
    )
    fun observeTopMerchants(from: Instant, to: Instant, limit: Int = 10): Flow<List<MerchantTotal>>

    /** Sum of non-transfer debits/credits between two instants. */
    @Query("SELECT COALESCE(SUM(t.amount_minor), 0) FROM transactions t WHERE t.direction = :direction AND $SPEND_FILTER AND t.occurred_at BETWEEN :from AND :to")
    fun observeTotal(direction: String, from: Instant, to: Instant): Flow<Long>

    @Query("SELECT COALESCE(SUM(t.amount_minor), 0) FROM transactions t WHERE t.direction = :direction AND $SPEND_FILTER AND t.occurred_at BETWEEN :from AND :to")
    suspend fun total(direction: String, from: Instant, to: Instant): Long

    @Query("SELECT COALESCE(SUM(t.amount_minor), 0) FROM transactions t WHERE t.direction = 'DEBIT' AND $SPEND_FILTER AND t.category_id IN (:categoryIds) AND t.occurred_at BETWEEN :from AND :to")
    suspend fun spentInCategories(categoryIds: List<Long>, from: Instant, to: Instant): Long

    /** For analytics engines: every posted, non-transfer transaction in a range. */
    @Query("SELECT * FROM transactions t WHERE $SPEND_FILTER AND t.occurred_at BETWEEN :from AND :to ORDER BY t.occurred_at")
    suspend fun spendable(from: Instant, to: Instant): List<TransactionEntity>

    /** For the assistant: spendable rows with names, in a range. */
    @Query("$ROW_SELECT WHERE t.direction = :direction AND $SPEND_FILTER AND t.occurred_at BETWEEN :from AND :to ORDER BY t.occurred_at DESC")
    suspend fun spendableRows(direction: String, from: Instant, to: Instant): List<TransactionRow>

    /** Most recent amounts paid to a merchant, newest first (price-change detection). */
    @Query("SELECT amount_minor FROM transactions WHERE merchant_id = :merchantId AND direction = 'DEBIT' AND status = 'POSTED' ORDER BY occurred_at DESC LIMIT :limit")
    suspend fun recentAmountsForMerchant(merchantId: Long, limit: Int = 3): List<Long>

    @Query("SELECT * FROM transactions WHERE occurred_at BETWEEN :from AND :to ORDER BY occurred_at")
    suspend fun allBetween(from: Instant, to: Instant): List<TransactionEntity>

    @Query("SELECT MIN(occurred_at) FROM transactions")
    suspend fun firstTransactionAt(): Instant?

    @Query("SELECT COUNT(*) FROM transactions")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun count(): Int

    @Query("UPDATE transactions SET category_id = :categoryId, user_edited = 1 WHERE id = :id")
    suspend fun setCategory(id: Long, categoryId: Long?)

    @Query("UPDATE transactions SET category_id = :categoryId WHERE merchant_id = :merchantId AND user_edited = 0")
    suspend fun recategorizeMerchant(merchantId: Long, categoryId: Long): Int

    /** Spending at merchants nothing could categorise yet, busiest first. */
    @Query(
        """SELECT m.id AS merchantId, m.name AS name, COUNT(*) AS count FROM transactions t JOIN merchants m ON m.id = t.merchant_id
        WHERE t.category_id IS NULL AND t.user_edited = 0 AND t.transfer_group_id IS NULL AND t.direction = 'DEBIT'
        AND m.default_category_id IS NULL GROUP BY m.id ORDER BY count DESC LIMIT :limit""",
    )
    suspend fun uncategorizedMerchants(limit: Int): List<UncategorizedMerchant>

    /** Fills in a suggested category without marking anything as edited by the user. */
    @Query(
        """UPDATE transactions SET category_id = :categoryId WHERE merchant_id = :merchantId AND category_id IS NULL
        AND user_edited = 0 AND transfer_group_id IS NULL AND direction = 'DEBIT'""",
    )
    suspend fun suggestCategory(merchantId: Long, categoryId: Long): Int

    @Query("UPDATE transactions SET transfer_group_id = :group WHERE id IN (:ids)")
    suspend fun setTransferGroup(ids: List<Long>, group: String?)

    @Query("UPDATE transactions SET note = :note, user_edited = 1 WHERE id = :id")
    suspend fun setNote(id: Long, note: String?)

    @Query("UPDATE transactions SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: String)

    @Query("UPDATE transactions SET recurring_series_id = :seriesId WHERE id IN (:ids)")
    suspend fun setRecurringSeries(ids: List<Long>, seriesId: Long)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert suspend fun insertSplits(splits: List<TransactionSplitEntity>)
    @Query("DELETE FROM transaction_splits WHERE transaction_id = :id") suspend fun clearSplits(id: Long)
    @Query("SELECT * FROM transaction_splits WHERE transaction_id = :id") suspend fun splits(id: Long): List<TransactionSplitEntity>

    @Query("SELECT raw_message_id FROM transaction_sources WHERE transaction_id = :id")
    suspend fun sourceIds(id: Long): List<Long>
}

@Dao
interface RuleDao {
    @Query("SELECT * FROM rules WHERE enabled = 1 ORDER BY priority DESC") suspend fun enabled(): List<RuleEntity>
    @Query("SELECT * FROM rules ORDER BY priority DESC") fun observeAll(): Flow<List<RuleEntity>>
    @Insert suspend fun insert(rule: RuleEntity): Long
    @Delete suspend fun delete(rule: RuleEntity)
}

@Dao
interface CardStatementDao {
    @Upsert suspend fun upsert(s: CardStatementEntity): Long
    @Query("SELECT * FROM card_statements WHERE account_id = :accountId AND period_end = :periodEnd") suspend fun find(accountId: Long, periodEnd: LocalDate): CardStatementEntity?
    @Query("SELECT * FROM card_statements WHERE account_id = :accountId ORDER BY period_end DESC LIMIT 1") suspend fun latest(accountId: Long): CardStatementEntity?
    @Query("SELECT s.* FROM card_statements s WHERE s.period_end = (SELECT MAX(period_end) FROM card_statements x WHERE x.account_id = s.account_id)")
    fun observeLatestPerCard(): Flow<List<CardStatementEntity>>
    @Query("UPDATE card_statements SET paid_minor = paid_minor + :amount WHERE id = :id") suspend fun addPayment(id: Long, amount: Long)
}

@Dao
interface PendingRefundDao {
    @Insert suspend fun insert(r: PendingRefundEntity): Long
    @Update suspend fun update(r: PendingRefundEntity)
    @Query("SELECT * FROM pending_refunds WHERE status IN ('WAITING','OVERDUE') ORDER BY expected_by") fun observeOpen(): Flow<List<PendingRefundEntity>>
    @Query("SELECT * FROM pending_refunds WHERE status IN ('WAITING','OVERDUE')") suspend fun open(): List<PendingRefundEntity>
    @Query("SELECT * FROM pending_refunds WHERE original_transaction_id = :txnId") suspend fun forTransaction(txnId: Long): PendingRefundEntity?
}

@Dao
interface AlertDao {
    @Insert suspend fun insert(a: AlertEntity): Long
    @Query("SELECT * FROM alerts WHERE seen = 0 ORDER BY created_at DESC") fun observeUnseen(): Flow<List<AlertEntity>>
    @Query("SELECT * FROM alerts ORDER BY created_at DESC LIMIT 100") fun observeRecent(): Flow<List<AlertEntity>>
    @Query("UPDATE alerts SET seen = 1 WHERE id = :id") suspend fun markSeen(id: Long)
    @Query("SELECT COUNT(*) FROM alerts WHERE type = :type AND payload_json = :payload") suspend fun countSame(type: String, payload: String): Int
}

@Dao
interface RecurringDao {
    @Upsert suspend fun upsert(s: RecurringSeriesEntity): Long
    @Query("SELECT * FROM recurring_series WHERE active = 1 ORDER BY next_due_on") fun observeActive(): Flow<List<RecurringSeriesEntity>>
    @Query("SELECT * FROM recurring_series") suspend fun all(): List<RecurringSeriesEntity>
    @Query("UPDATE recurring_series SET active = 0 WHERE id = :id") suspend fun deactivate(id: Long)
}

@Dao
interface BudgetDao {
    @Upsert suspend fun upsert(b: BudgetEntity): Long
    @Query("SELECT * FROM budgets") fun observeAll(): Flow<List<BudgetEntity>>
    @Query("SELECT * FROM budgets") suspend fun all(): List<BudgetEntity>
    @Query("DELETE FROM budgets WHERE id = :id") suspend fun delete(id: Long)
}

@Dao
interface GoalContributionDao {
    @Insert suspend fun insert(c: GoalContributionEntity): Long
    @Query("SELECT * FROM goal_contributions WHERE goal_id = :goalId ORDER BY at") fun observe(goalId: Long): Flow<List<GoalContributionEntity>>
    @Query("SELECT goal_id AS goalId, SUM(amount_minor) AS total FROM goal_contributions GROUP BY goal_id") fun observeTotals(): Flow<List<GoalTotal>>
}

data class GoalTotal(val goalId: Long, val total: Long)

@Dao
interface BillSplitDao {
    @Upsert suspend fun upsert(s: BillSplitEntity): Long
    @Query("SELECT * FROM bill_splits") fun observeAll(): Flow<List<BillSplitEntity>>
    @Query("SELECT * FROM bill_splits WHERE transaction_id = :txnId") suspend fun forTransaction(txnId: Long): BillSplitEntity?
    @Query("DELETE FROM bill_splits WHERE transaction_id = :txnId") suspend fun delete(txnId: Long)
}
