package app.localwealth.core.data

import app.localwealth.core.database.LwDatabase
import app.localwealth.core.database.toModel
import app.localwealth.core.model.Account
import app.localwealth.core.model.AccountType
import app.localwealth.core.model.Money
import app.localwealth.core.model.sum
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

data class AccountBalance(
    val account: Account,
    /** Assets: money you have. Liabilities (cards, loans): money you owe, as a positive number. */
    val balance: Money,
    val asOf: Instant?,
    /** True when anchored on a balance the bank reported, false when computed from transactions only. */
    val reported: Boolean,
)

data class NetWorth(val assets: Money, val liabilities: Money, val accounts: List<AccountBalance>) {
    val net: Money get() = assets - liabilities
}

@Singleton
class AccountBalances @Inject constructor(private val db: LwDatabase) {
    private val zone = ZoneId.of("Asia/Kolkata")

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(): Flow<NetWorth> = combine(
        db.accountDao().observeAll(),
        db.balanceSnapshotDao().observeLatestPerAccount(),
        db.transactionDao().observeLatestChange(),
        db.transactionQueryDao().observeCount(),
        db.cardStatementDao().observeLatestPerCard(),
    ) { accounts, _, _, _, _ -> accounts }
        .mapLatest { accounts -> compute(accounts.map { it.toModel() }.filter { !it.archived }) }

    suspend fun compute(accounts: List<Account>): NetWorth {
        val balances = accounts.map { a -> balanceOf(a) }
        val assets = balances.filter { !it.account.type.isLiability && it.account.isOwn }.map { it.balance }.sum()
        val liabilities = balances.filter { it.account.type.isLiability && it.account.isOwn }.map { it.balance }.sum()
        return NetWorth(assets, liabilities, balances)
    }

    private suspend fun balanceOf(a: Account): AccountBalance {
        val tx = db.transactionDao()
        if (a.type == AccountType.CREDIT_CARD) {
            val st = db.cardStatementDao().latest(a.id)
            if (st != null) {
                val since = st.periodEnd.plusDays(1).atStartOfDay(zone).toInstant()
                // Card: debits raise what you owe, credits (payments, refunds) lower it.
                val owed = st.totalDueMinor - st.paidMinor - tx.netSince(a.id, since)
                return AccountBalance(a, Money(owed.coerceAtLeast(0)), since, true)
            }
            return AccountBalance(a, Money((-tx.netSince(a.id, Instant.EPOCH)).coerceAtLeast(0)), null, false)
        }
        val snap = db.balanceSnapshotDao().latest(a.id)
        return if (snap != null) {
            AccountBalance(a, Money(snap.balanceMinor + tx.netSince(a.id, snap.at), a.currency), snap.at, true)
        } else {
            val net = a.openingBalance.minor + tx.netSince(a.id, Instant.EPOCH)
            AccountBalance(a, Money(if (a.type.isLiability) -net else net, a.currency), null, false)
        }
    }
}
