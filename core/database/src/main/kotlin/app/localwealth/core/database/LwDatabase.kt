package app.localwealth.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import app.localwealth.core.database.dao.AccountDao
import app.localwealth.core.database.dao.BalanceSnapshotDao
import app.localwealth.core.database.dao.CategoryDao
import app.localwealth.core.database.dao.GoalDao
import app.localwealth.core.database.dao.MerchantDao
import app.localwealth.core.database.dao.RawMessageDao
import app.localwealth.core.database.dao.TransactionDao
import app.localwealth.core.database.entity.AccountEntity
import app.localwealth.core.database.entity.AlertEntity
import app.localwealth.core.database.entity.BalanceSnapshotEntity
import app.localwealth.core.database.entity.BillSplitEntity
import app.localwealth.core.database.entity.BudgetEntity
import app.localwealth.core.database.entity.CardStatementEntity
import app.localwealth.core.database.entity.CategoryEntity
import app.localwealth.core.database.entity.GoalContributionEntity
import app.localwealth.core.database.entity.GoalEntity
import app.localwealth.core.database.entity.MerchantAliasEntity
import app.localwealth.core.database.entity.MerchantEntity
import app.localwealth.core.database.entity.PendingRefundEntity
import app.localwealth.core.database.entity.RawMessageEntity
import app.localwealth.core.database.entity.RecurringSeriesEntity
import app.localwealth.core.database.entity.RuleEntity
import app.localwealth.core.database.entity.TransactionEntity
import app.localwealth.core.database.entity.TransactionSourceEntity
import app.localwealth.core.database.entity.TransactionSplitEntity
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    version = 1,
    exportSchema = true,
    entities = [
        AccountEntity::class, RawMessageEntity::class, TransactionEntity::class, TransactionSourceEntity::class,
        TransactionSplitEntity::class, BalanceSnapshotEntity::class, CategoryEntity::class, MerchantEntity::class,
        MerchantAliasEntity::class, RuleEntity::class, RecurringSeriesEntity::class, CardStatementEntity::class,
        PendingRefundEntity::class, BudgetEntity::class, GoalEntity::class, GoalContributionEntity::class,
        BillSplitEntity::class, AlertEntity::class,
    ],
)
@TypeConverters(Converters::class)
abstract class LwDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun transactionDao(): TransactionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun merchantDao(): MerchantDao
    abstract fun rawMessageDao(): RawMessageDao
    abstract fun balanceSnapshotDao(): BalanceSnapshotDao
    abstract fun goalDao(): GoalDao
    abstract fun transactionQueryDao(): app.localwealth.core.database.dao.TransactionQueryDao
    abstract fun ruleDao(): app.localwealth.core.database.dao.RuleDao
    abstract fun cardStatementDao(): app.localwealth.core.database.dao.CardStatementDao
    abstract fun pendingRefundDao(): app.localwealth.core.database.dao.PendingRefundDao
    abstract fun alertDao(): app.localwealth.core.database.dao.AlertDao
    abstract fun recurringDao(): app.localwealth.core.database.dao.RecurringDao
    abstract fun budgetDao(): app.localwealth.core.database.dao.BudgetDao
    abstract fun goalContributionDao(): app.localwealth.core.database.dao.GoalContributionDao
    abstract fun billSplitDao(): app.localwealth.core.database.dao.BillSplitDao

    companion object {
        const val NAME = "lw.db"

        internal val seedCallback = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) = DefaultCategories.insertInto(db)
        }

        /** The on-device database, encrypted with SQLCipher (AES-256) using [passphrase]. */
        fun encrypted(context: Context, passphrase: ByteArray): LwDatabase {
            System.loadLibrary("sqlcipher")
            return Room.databaseBuilder(context, LwDatabase::class.java, NAME)
                .openHelperFactory(SupportOpenHelperFactory(passphrase))
                .addCallback(seedCallback)
                .build()
        }

        /** Unencrypted in-memory database for JVM tests only. */
        fun inMemory(context: Context): LwDatabase =
            Room.inMemoryDatabaseBuilder(context, LwDatabase::class.java)
                .addCallback(seedCallback)
                .allowMainThreadQueries()
                .build()
    }
}
