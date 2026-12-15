package app.localwealth.core.data

import androidx.room.withTransaction
import app.localwealth.core.database.LwDatabase
import app.localwealth.core.database.entity.AlertEntity
import app.localwealth.core.database.entity.BalanceSnapshotEntity
import app.localwealth.core.database.entity.CardStatementEntity
import app.localwealth.core.database.entity.MerchantAliasEntity
import app.localwealth.core.database.entity.MerchantEntity
import app.localwealth.core.database.entity.PendingRefundEntity
import app.localwealth.core.database.entity.RawMessageEntity
import app.localwealth.core.database.entity.TransactionSourceEntity
import app.localwealth.core.database.toEntity
import app.localwealth.core.database.toModel
import app.localwealth.core.model.Account
import app.localwealth.core.model.AccountType
import app.localwealth.core.model.AlertType
import app.localwealth.core.model.BalanceSource
import app.localwealth.core.model.Direction
import app.localwealth.core.model.MessageSource
import app.localwealth.core.model.ParseStatus
import app.localwealth.core.model.RefundStatus
import app.localwealth.core.model.Rule
import app.localwealth.core.model.Transaction
import app.localwealth.core.model.TransactionStatus
import app.localwealth.engine.categorize.Categorizer
import app.localwealth.engine.categorize.MerchantNormalizer
import app.localwealth.engine.ledger.AccountResolver
import app.localwealth.engine.ledger.DuplicateMatcher
import app.localwealth.engine.ledger.TransferMatcher
import app.localwealth.parser.EventKind
import app.localwealth.parser.ParseResult
import app.localwealth.parser.ParsedEvent
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Duration
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Applies parse results to the ledger, atomically per message: resolves/creates the account,
 * merges duplicates, resolves the merchant, categorizes, links transfers, tracks refunds,
 * records balances and card statements.
 */
@Singleton
class LedgerWriter @Inject constructor(
    private val db: LwDatabase,
    private val categories: CategoryDirectory,
) {
    enum class Outcome { CREATED, MERGED, BALANCE, STATEMENT, UPCOMING, IGNORED, NEEDS_REVIEW }

    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")

    suspend fun apply(raw: RawMessageEntity, result: ParseResult): Outcome = db.withTransaction {
        val outcome = when (result) {
            is ParseResult.Ignored -> Outcome.IGNORED
            is ParseResult.Unreadable -> Outcome.NEEDS_REVIEW
            is ParseResult.Parsed -> applyEvent(raw, result.event)
        }
        db.rawMessageDao().setStatus(
            raw.id,
            when (outcome) {
                Outcome.IGNORED -> ParseStatus.IGNORED
                Outcome.NEEDS_REVIEW -> ParseStatus.NEEDS_REVIEW
                else -> ParseStatus.PARSED
            },
        )
        outcome
    }

    private suspend fun applyEvent(raw: RawMessageEntity, e: ParsedEvent): Outcome {
        val account = resolveAccount(e)
        e.balance?.let { bal ->
            if (account != null) db.balanceSnapshotDao().insert(BalanceSnapshotEntity(accountId = account.id, balanceMinor = bal.minor, currency = bal.currency, at = e.occurredAt, source = BalanceSource.MESSAGE))
        }
        return when (e.kind) {
            EventKind.BALANCE -> if (account != null) Outcome.BALANCE else Outcome.NEEDS_REVIEW
            EventKind.CARD_STATEMENT -> recordStatement(e, account)
            EventKind.UPCOMING_DEBIT -> recordUpcoming(e, account)
            EventKind.TRANSACTION, EventKind.REFUND, EventKind.FAILED -> recordTransaction(raw, e, account)
        }
    }

    private suspend fun resolveAccount(e: ParsedEvent): Account? {
        val dao = db.accountDao()
        val accounts = dao.all().map { it.toModel() }
        return when (val r = AccountResolver.resolve(e.institution, e.accountHint, e.accountTypeHint, accounts)) {
            is AccountResolver.Resolution.Existing -> {
                val a = r.account
                // Learn the type: a "savings" account that receives credit card statements is a card.
                if (e.accountTypeHint == AccountType.CREDIT_CARD && a.type != AccountType.CREDIT_CARD) {
                    val fixed = a.copy(type = AccountType.CREDIT_CARD, displayName = "${a.institution ?: "Card"} Credit Card")
                    dao.update(fixed.toEntity()); fixed
                } else a
            }
            is AccountResolver.Resolution.Create -> r.account.copy(id = dao.upsert(r.account.toEntity()))
            AccountResolver.Resolution.Unknown -> null
        }
    }

    private suspend fun recordStatement(e: ParsedEvent, account: Account?): Outcome {
        val s = e.statement ?: return Outcome.NEEDS_REVIEW
        val card = account ?: return Outcome.NEEDS_REVIEW
        val periodEnd = e.occurredAt.atZone(zone).toLocalDate()
        val due = s.dueDate ?: periodEnd.plusDays(20)
        val existing = db.cardStatementDao().find(card.id, periodEnd)
        db.cardStatementDao().upsert(
            CardStatementEntity(
                id = existing?.id ?: 0, accountId = card.id, periodEnd = periodEnd,
                totalDueMinor = s.totalDue.minor, minimumDueMinor = s.minimumDue?.minor ?: 0, currency = s.totalDue.currency,
                dueDate = due, paidMinor = existing?.paidMinor ?: 0,
            ),
        )
        return Outcome.STATEMENT
    }

    private suspend fun recordUpcoming(e: ParsedEvent, account: Account?): Outcome {
        val amount = e.amount ?: return Outcome.NEEDS_REVIEW
        val payload = buildJsonObject {
            put("amountMinor", amount.minor)
            e.dueDate?.let { put("dueDate", it.toString()) }
            e.counterparty?.let { put("counterparty", it) }
            account?.let { put("accountId", it.id) }
        }.toString()
        if (db.alertDao().countSame(AlertType.UPCOMING_DEBIT.name, payload) == 0) {
            db.alertDao().insert(AlertEntity(type = AlertType.UPCOMING_DEBIT, payloadJson = payload, createdAt = e.occurredAt, seen = false))
        }
        return Outcome.UPCOMING
    }

    private suspend fun recordTransaction(raw: RawMessageEntity, e: ParsedEvent, account: Account?): Outcome {
        val amount = e.amount ?: return Outcome.NEEDS_REVIEW
        val direction = e.direction ?: return Outcome.NEEDS_REVIEW
        val txDao = db.transactionDao()

        val incoming = DuplicateMatcher.Incoming(
            amount = amount, direction = direction, occurredAt = e.occurredAt, accountId = account?.id,
            refNumber = e.refNumber, counterparty = e.counterparty, dateOnly = raw.source == MessageSource.STATEMENT,
        )
        val window = Duration.ofDays(3)
        val candidates = buildList {
            e.refNumber?.let { addAll(txDao.findByRef(it)) }
            addAll(txDao.findCandidates(amount.minor, direction.name, e.occurredAt.minus(window), e.occurredAt.plus(window)))
        }.distinctBy { it.id }.map { it.toModel() }
            // A failed attempt and the successful retry are different records.
            .filter { (it.status == TransactionStatus.FAILED) == (e.kind == EventKind.FAILED) }

        DuplicateMatcher.findDuplicate(incoming, candidates)?.let { dup ->
            txDao.linkSource(TransactionSourceEntity(dup.id, raw.id))
            val enriched = dup.copy(
                accountId = dup.accountId ?: account?.id,
                refNumber = dup.refNumber ?: e.refNumber,
                counterpartyRaw = dup.counterpartyRaw ?: e.counterparty,
                confidence = maxOf(dup.confidence, e.confidence),
            )
            if (enriched != dup) txDao.update(enriched.toEntity())
            return Outcome.MERGED
        }

        val merchantId = e.counterparty?.let { resolveMerchant(it) }
        val merchant = merchantId?.let { db.merchantDao().get(it) }
        val status = if (e.kind == EventKind.FAILED) TransactionStatus.FAILED else TransactionStatus.POSTED

        val rules = db.ruleDao().enabled().map { Rule(it.id, it.matcherJson, it.actionJson, it.priority, it.createdFromCorrection, it.enabled) }
        val decision = Categorizer(rules).categorize(
            Categorizer.Input(
                counterparty = e.counterparty, merchantKey = e.counterparty?.let(MerchantNormalizer::key),
                merchantDefaultCategoryId = merchant?.defaultCategoryId, direction = direction, channel = e.channel,
                amountMinor = amount.minor, isSalary = e.isSalary, isRefund = e.kind == EventKind.REFUND, isTransfer = false,
            ),
        )
        var markTransfer = false
        val categoryId = when (decision) {
            is Categorizer.Decision.ById -> decision.categoryId
            is Categorizer.Decision.ByPath -> categories.idFor(decision.path)
            Categorizer.Decision.MarkTransfer -> { markTransfer = true; categories.idFor(Categorizer.TRANSFER) }
            Categorizer.Decision.None -> null
        }

        val txn = Transaction(
            accountId = account?.id, amount = amount, direction = direction, occurredAt = e.occurredAt,
            channel = e.channel, merchantId = merchantId, counterpartyRaw = e.counterparty, categoryId = categoryId,
            refNumber = e.refNumber, status = status, confidence = e.confidence,
            transferGroupId = if (markTransfer) UUID.randomUUID().toString() else null,
        )
        val id = txDao.insertWithSources(txn.toEntity(), listOf(raw.id))
        val saved = txn.copy(id = id)

        when (e.kind) {
            EventKind.FAILED -> trackFailed(saved)
            EventKind.REFUND -> settleRefund(saved)
            else -> Unit
        }
        if (status == TransactionStatus.POSTED && !markTransfer) linkTransfer(saved)
        return Outcome.CREATED
    }

    private suspend fun resolveMerchant(counterparty: String): Long? {
        val key = MerchantNormalizer.key(counterparty)
        if (key.length < 2) return null
        val dao = db.merchantDao()
        dao.findByAlias(key)?.let { return it.id }
        val name = MerchantNormalizer.displayName(counterparty).ifBlank { return null }
        val id = dao.findByName(name)?.id ?: dao.insert(MerchantEntity(name = name, defaultCategoryId = null)).takeIf { it > 0 }
            ?: dao.findByName(name)?.id ?: return null
        dao.insertAlias(MerchantAliasEntity(merchantId = id, alias = key))
        return id
    }

    /** A failed payment whose money did leave: track the refund. */
    private suspend fun trackFailed(failed: Transaction) {
        val txDao = db.transactionDao()
        val debit = (failed.refNumber?.let { txDao.findByRef(it) }.orEmpty() +
            txDao.findCandidates(failed.amount.minor, Direction.DEBIT.name, failed.occurredAt.minus(Duration.ofHours(2)), failed.occurredAt.plus(Duration.ofHours(2))))
            .map { it.toModel() }
            .firstOrNull { it.id != failed.id && it.status == TransactionStatus.POSTED && it.direction == Direction.DEBIT && it.amount == failed.amount } ?: return
        if (db.pendingRefundDao().forTransaction(debit.id) != null) return
        db.pendingRefundDao().insert(
            PendingRefundEntity(
                originalTransactionId = debit.id, amountMinor = debit.amount.minor, currency = debit.amount.currency,
                expectedBy = debit.occurredAt.plus(Duration.ofDays(5)), status = RefundStatus.WAITING, refundTransactionId = null,
            ),
        )
    }

    private suspend fun settleRefund(refund: Transaction) {
        val open = db.pendingRefundDao().open()
        val match = open.firstOrNull { it.amountMinor == refund.amount.minor } ?: return
        db.pendingRefundDao().update(match.copy(status = RefundStatus.RECEIVED, refundTransactionId = refund.id))
    }

    private suspend fun linkTransfer(txn: Transaction) {
        val accounts = db.accountDao().all().map { it.toModel() }.associateBy { it.id }
        val opposite = if (txn.direction == Direction.DEBIT) Direction.CREDIT else Direction.DEBIT
        val window = TransferMatcher.window
        val candidates = db.transactionDao()
            .findCandidates(txn.amount.minor, opposite.name, txn.occurredAt.minus(window), txn.occurredAt.plus(window))
            .map { it.toModel() }.filter { it.status == TransactionStatus.POSTED }
        val leg = TransferMatcher.findCounterLeg(txn, candidates, accounts) ?: return
        val group = UUID.randomUUID().toString()
        db.transactionQueryDao().setTransferGroup(listOf(txn.id, leg.id), group)

        val creditLeg = if (txn.direction == Direction.CREDIT) txn else leg
        val creditAccount = creditLeg.accountId?.let(accounts::get)
        val path = if (creditAccount?.type == AccountType.CREDIT_CARD) Categorizer.CARD_PAYMENT else Categorizer.TRANSFER
        categories.idFor(path)?.let { cat ->
            listOf(txn, leg).filter { !it.userEdited }.forEach { db.transactionQueryDao().setCategory(it.id, cat) }
            // setCategory marks user_edited; transfers set by the system shouldn't count as edits.
            listOf(txn, leg).forEach { t -> db.transactionDao().get(t.id)?.let { db.transactionDao().update(it.copy(userEdited = t.userEdited)) } }
        }
        if (creditAccount?.type == AccountType.CREDIT_CARD) {
            db.cardStatementDao().latest(creditAccount.id)?.let { db.cardStatementDao().addPayment(it.id, creditLeg.amount.minor) }
        }
    }
}
