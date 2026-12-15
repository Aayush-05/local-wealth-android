package app.localwealth.core.data

import androidx.room.withTransaction
import app.localwealth.core.database.LwDatabase
import app.localwealth.core.database.entity.RuleEntity
import app.localwealth.core.database.toEntity
import app.localwealth.core.database.toModel
import app.localwealth.core.model.Account
import app.localwealth.core.model.AccountType
import app.localwealth.core.model.Transaction
import app.localwealth.engine.categorize.MerchantNormalizer
import app.localwealth.engine.categorize.RuleAction
import app.localwealth.engine.categorize.RuleCodec
import app.localwealth.engine.categorize.RuleMatcher
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** User edits. Every correction can teach a rule so the same mistake doesn't come back. */
@Singleton
class Corrections @Inject constructor(private val db: LwDatabase) {

    suspend fun setCategory(transactionId: Long, categoryId: Long, applyToMerchant: Boolean) = db.withTransaction {
        val q = db.transactionQueryDao()
        q.setCategory(transactionId, categoryId)
        if (!applyToMerchant) return@withTransaction
        val txn = db.transactionDao().get(transactionId) ?: return@withTransaction
        val merchantId = txn.merchantId ?: return@withTransaction
        db.merchantDao().setDefaultCategory(merchantId, categoryId)
        q.recategorizeMerchant(merchantId, categoryId)
        txn.counterpartyRaw?.let { cp ->
            db.ruleDao().insert(
                RuleEntity(
                    matcherJson = RuleCodec.encode(RuleMatcher(merchantKey = MerchantNormalizer.key(cp))),
                    actionJson = RuleCodec.encode(RuleAction(categoryId = categoryId)),
                    priority = 100, createdFromCorrection = true, enabled = true,
                ),
            )
        }
    }

    suspend fun markAsTransfer(transactionId: Long, isTransfer: Boolean) {
        db.transactionQueryDao().setTransferGroup(listOf(transactionId), if (isTransfer) UUID.randomUUID().toString() else null)
    }

    suspend fun setNote(transactionId: Long, note: String?) = db.transactionQueryDao().setNote(transactionId, note?.ifBlank { null })

    suspend fun delete(transactionId: Long) = db.transactionQueryDao().delete(transactionId)

    /** Manual entry (cash, or anything messages missed). */
    suspend fun addManual(txn: Transaction): Long = db.transactionDao().insert(txn.copy(userEdited = true, confidence = 1f).toEntity())

    /** The cash wallet: created on first use. ATM withdrawals can be mirrored into it. */
    suspend fun cashAccountId(): Long {
        val dao = db.accountDao()
        dao.all().firstOrNull { it.type == AccountType.CASH }?.let { return it.id }
        return dao.upsert(Account(type = AccountType.CASH, institution = null, displayName = "Cash", maskedNumber = null).toEntity())
    }

    suspend fun renameAccount(id: Long, name: String) {
        val a = db.accountDao().get(id) ?: return
        db.accountDao().update(a.copy(displayName = name))
    }

    suspend fun setAccountType(id: Long, type: AccountType) {
        val a = db.accountDao().get(id) ?: return
        db.accountDao().update(a.copy(type = type))
    }

    suspend fun setAccountOwn(id: Long, own: Boolean) {
        val a = db.accountDao().get(id)?.toModel() ?: return
        db.accountDao().update(a.copy(isOwn = own).toEntity())
    }
}
