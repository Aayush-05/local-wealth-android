package app.localwealth.engine.ledger

import app.localwealth.core.model.Account
import app.localwealth.core.model.AccountType

/** Finds the account a message refers to, or describes the one to create. */
object AccountResolver {
    sealed interface Resolution {
        data class Existing(val account: Account) : Resolution
        data class Create(val account: Account) : Resolution
        data object Unknown : Resolution
    }

    fun resolve(institution: String?, hint: String?, typeHint: AccountType?, accounts: List<Account>): Resolution {
        if (hint != null) {
            val byDigits = accounts.filter { a -> a.maskedNumber?.let { digitsMatch(it, hint) } == true }
            val best = byDigits.firstOrNull { it.institution == institution } ?: byDigits.singleOrNull()
            if (best != null) return Resolution.Existing(best)
        }
        if (institution == null) return Resolution.Unknown
        // Wallets and investment platforms often don't mention a number: one account per institution.
        if (hint == null) {
            accounts.firstOrNull { it.institution == institution && it.maskedNumber == null }?.let { return Resolution.Existing(it) }
            if (typeHint == null) return Resolution.Unknown
        }
        val type = typeHint ?: AccountType.SAVINGS
        val name = buildString {
            append(institution)
            when (type) {
                AccountType.CREDIT_CARD -> append(" Credit Card")
                AccountType.WALLET, AccountType.INVESTMENT, AccountType.RETIREMENT -> Unit
                else -> append(" Account")
            }
        }
        return Resolution.Create(
            Account(type = type, institution = institution, displayName = name, maskedNumber = hint?.takeLast(4)),
        )
    }

    /** "1234" matches "001234" and vice versa: banks show different numbers of trailing digits. */
    internal fun digitsMatch(a: String, b: String): Boolean {
        val n = minOf(a.length, b.length, 4)
        return n >= 3 && a.takeLast(n) == b.takeLast(n)
    }
}
