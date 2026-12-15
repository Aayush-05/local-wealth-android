package app.localwealth.core.database.di

import android.content.Context
import app.localwealth.core.database.LwDatabase
import app.localwealth.core.security.DatabasePassphraseProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context, passphrase: DatabasePassphraseProvider): LwDatabase =
        LwDatabase.encrypted(context, passphrase.get())

    @Provides fun accountDao(db: LwDatabase) = db.accountDao()
    @Provides fun transactionDao(db: LwDatabase) = db.transactionDao()
    @Provides fun categoryDao(db: LwDatabase) = db.categoryDao()
    @Provides fun merchantDao(db: LwDatabase) = db.merchantDao()
    @Provides fun rawMessageDao(db: LwDatabase) = db.rawMessageDao()
    @Provides fun balanceSnapshotDao(db: LwDatabase) = db.balanceSnapshotDao()
    @Provides fun goalDao(db: LwDatabase) = db.goalDao()
    @Provides fun transactionQueryDao(db: LwDatabase) = db.transactionQueryDao()
    @Provides fun ruleDao(db: LwDatabase) = db.ruleDao()
    @Provides fun cardStatementDao(db: LwDatabase) = db.cardStatementDao()
    @Provides fun pendingRefundDao(db: LwDatabase) = db.pendingRefundDao()
    @Provides fun alertDao(db: LwDatabase) = db.alertDao()
    @Provides fun recurringDao(db: LwDatabase) = db.recurringDao()
    @Provides fun budgetDao(db: LwDatabase) = db.budgetDao()
    @Provides fun goalContributionDao(db: LwDatabase) = db.goalContributionDao()
    @Provides fun billSplitDao(db: LwDatabase) = db.billSplitDao()
}
