package app.localwealth.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import app.localwealth.core.database.entity.AccountEntity
import app.localwealth.core.database.entity.BalanceSnapshotEntity
import app.localwealth.core.database.entity.CategoryEntity
import app.localwealth.core.database.entity.GoalEntity
import app.localwealth.core.database.entity.MerchantAliasEntity
import app.localwealth.core.database.entity.MerchantEntity
import app.localwealth.core.database.entity.RawMessageEntity
import app.localwealth.core.database.entity.TransactionEntity
import app.localwealth.core.database.entity.TransactionSourceEntity
import app.localwealth.core.model.ParseStatus
import kotlinx.coroutines.flow.Flow
import java.time.Instant

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts WHERE archived = 0 ORDER BY display_name")
    fun observeActive(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun get(id: Long): AccountEntity?

    @Query("SELECT * FROM accounts WHERE masked_number = :masked")
    suspend fun findByMaskedNumber(masked: String): List<AccountEntity>

    @Query("SELECT * FROM accounts") suspend fun all(): List<AccountEntity>
    @Query("SELECT * FROM accounts") fun observeAll(): Flow<List<AccountEntity>>
    @Upsert suspend fun upsert(account: AccountEntity): Long
    @Update suspend fun update(account: AccountEntity)
}

/** Sum of signed amounts, per account, for balance computation. */
data class AccountNet(val accountId: Long, val netMinor: Long)

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE occurred_at BETWEEN :from AND :to ORDER BY occurred_at DESC")
    fun observeBetween(from: Instant, to: Instant): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun get(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE ref_number = :ref")
    suspend fun findByRef(ref: String): List<TransactionEntity>

    /** Candidates for duplicate detection: same amount and direction within a time window. */
    @Query(
        """SELECT * FROM transactions WHERE amount_minor = :amountMinor AND direction = :direction
           AND occurred_at BETWEEN :from AND :to"""
    )
    suspend fun findCandidates(amountMinor: Long, direction: String, from: Instant, to: Instant): List<TransactionEntity>

    @Query(
        """SELECT account_id AS accountId,
           SUM(CASE WHEN direction = 'CREDIT' THEN amount_minor ELSE -amount_minor END) AS netMinor
           FROM transactions WHERE account_id IS NOT NULL AND status = 'POSTED' GROUP BY account_id"""
    )
    fun observeNetByAccount(): Flow<List<AccountNet>>

    /** Signed sum of posted transactions on an account after a point in time. */
    @Query(
        """SELECT COALESCE(SUM(CASE WHEN direction = 'CREDIT' THEN amount_minor ELSE -amount_minor END), 0)
           FROM transactions WHERE account_id = :accountId AND status = 'POSTED' AND occurred_at > :since"""
    )
    suspend fun netSince(accountId: Long, since: Instant): Long

    @Query("SELECT MAX(occurred_at) FROM transactions")
    fun observeLatestChange(): Flow<Instant?>

    @Insert suspend fun insert(transaction: TransactionEntity): Long
    @Update suspend fun update(transaction: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun linkSource(source: TransactionSourceEntity)

    @Transaction
    suspend fun insertWithSources(transaction: TransactionEntity, rawMessageIds: List<Long>): Long {
        val id = insert(transaction)
        rawMessageIds.forEach { linkSource(TransactionSourceEntity(id, it)) }
        return id
    }
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY parent_id IS NOT NULL, name")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Query("SELECT * FROM categories")
    suspend fun all(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun get(id: Long): CategoryEntity?

    @Insert suspend fun insert(category: CategoryEntity): Long
}

@Dao
interface MerchantDao {
    @Query("SELECT name FROM merchants")
    suspend fun allNames(): List<String>

    @Query("SELECT m.* FROM merchants m JOIN merchant_aliases a ON a.merchant_id = m.id WHERE a.alias = :alias")
    suspend fun findByAlias(alias: String): MerchantEntity?

    /** Merchants with a category, from the dictionary or the user's own corrections. */
    @Query("SELECT * FROM merchants WHERE default_category_id IS NOT NULL") suspend fun withCategory(): List<MerchantEntity>

    @Query("SELECT * FROM merchants WHERE name = :name") suspend fun findByName(name: String): MerchantEntity?
    @Query("SELECT * FROM merchants WHERE id = :id") suspend fun get(id: Long): MerchantEntity?
    @Query("UPDATE merchants SET default_category_id = :categoryId WHERE id = :id") suspend fun setDefaultCategory(id: Long, categoryId: Long?)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(merchant: MerchantEntity): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertAlias(alias: MerchantAliasEntity): Long
}

@Dao
interface RawMessageDao {
    /** Returns -1 when the message was already ingested (same hash). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(message: RawMessageEntity): Long

    @Query("SELECT * FROM raw_messages WHERE parse_status = :status ORDER BY received_at LIMIT :limit")
    suspend fun byStatus(status: ParseStatus, limit: Int = 500): List<RawMessageEntity>

    @Query("SELECT * FROM raw_messages WHERE id IN (:ids)")
    suspend fun byIds(ids: List<Long>): List<RawMessageEntity>

    @Query("SELECT COUNT(*) FROM raw_messages")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM raw_messages WHERE parse_status = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("UPDATE raw_messages SET parse_status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: ParseStatus)

    /** Privacy option: drop original text once parsed. */
    @Query("UPDATE raw_messages SET body = '' WHERE parse_status IN ('PARSED', 'IGNORED')")
    suspend fun purgeParsedBodies(): Int
}

@Dao
interface BalanceSnapshotDao {
    @Query("SELECT * FROM balance_snapshots WHERE account_id = :accountId ORDER BY at DESC LIMIT 1")
    suspend fun latest(accountId: Long): BalanceSnapshotEntity?

    @Query("SELECT s.* FROM balance_snapshots s WHERE s.at = (SELECT MAX(at) FROM balance_snapshots x WHERE x.account_id = s.account_id)")
    fun observeLatestPerAccount(): Flow<List<BalanceSnapshotEntity>>

    @Query("SELECT * FROM balance_snapshots WHERE account_id = :accountId ORDER BY at")
    fun observeHistory(accountId: Long): Flow<List<BalanceSnapshotEntity>>

    @Insert suspend fun insert(snapshot: BalanceSnapshotEntity): Long
}

@Dao
interface GoalDao {
    @Query("SELECT * FROM goals WHERE status = 'ACTIVE' ORDER BY priority")
    fun observeActive(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals ORDER BY status, priority") fun observeAll(): Flow<List<GoalEntity>>
    @Query("SELECT * FROM goals WHERE id = :id") suspend fun get(id: Long): GoalEntity?
    @Query("SELECT * FROM goals WHERE status = 'ACTIVE' ORDER BY priority") suspend fun active(): List<GoalEntity>
    @Upsert suspend fun upsert(goal: GoalEntity): Long
    @Query("DELETE FROM goals WHERE id = :id") suspend fun delete(id: Long)
}
