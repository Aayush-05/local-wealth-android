package app.localwealth.engine.ledger

import app.localwealth.core.model.Account
import app.localwealth.core.model.AccountType
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Transaction
import java.time.Duration

/**
 * Links the two legs of money moving between the user's own accounts (savings → credit card bill,
 * savings → wallet top-up, savings → mutual fund), so they don't count as spending or income.
 */
object TransferMatcher {
    val window: Duration = Duration.ofDays(3)

    private val cardPaymentHints = Regex("(?i)credit ?card|card ?bill|cc ?payment|cred|billdesk.*card|autopay.*card")

    fun findCounterLeg(txn: Transaction, candidates: List<Transaction>, accounts: Map<Long, Account>): Transaction? {
        val own = txn.accountId?.let(accounts::get)?.takeIf { it.isOwn } ?: return null
        return candidates
            .asSequence()
            .filter { it.id != txn.id && it.transferGroupId == null }
            .filter { it.amount == txn.amount && it.direction != txn.direction }
            .filter { Duration.between(it.occurredAt, txn.occurredAt).abs() <= window }
            .filter { c ->
                val other = c.accountId?.let(accounts::get) ?: return@filter false
                other.id != own.id && other.isOwn
            }
            .sortedBy { Duration.between(it.occurredAt, txn.occurredAt).abs() }
            .firstOrNull { c ->
                val other = accounts.getValue(c.accountId!!)
                val (debit, credit) = if (txn.direction == Direction.DEBIT) txn to c else c to txn
                val creditAccount = if (credit === txn) own else other
                // Card payments and investments are recognisable; plain bank-to-bank needs the same day.
                when (creditAccount.type) {
                    AccountType.CREDIT_CARD, AccountType.INVESTMENT, AccountType.WALLET, AccountType.RETIREMENT, AccountType.LOAN -> true
                    else -> Duration.between(debit.occurredAt, credit.occurredAt).abs() <= Duration.ofHours(24) ||
                        cardPaymentHints.containsMatchIn(debit.counterpartyRaw.orEmpty())
                }
            }
    }
}
