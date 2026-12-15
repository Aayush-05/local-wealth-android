package app.localwealth.core.model

enum class AccountType(val isLiability: Boolean = false) {
    SAVINGS, CURRENT, CREDIT_CARD(isLiability = true), WALLET, CASH,
    LOAN(isLiability = true), INVESTMENT, RETIREMENT, OTHER,
}

data class Account(
    val id: Long = 0,
    val type: AccountType,
    val institution: String?,
    val displayName: String,
    /** Last digits as they appear in messages, e.g. "1234" from "XX1234". */
    val maskedNumber: String?,
    val currency: CurrencyCode = CurrencyCode.INR,
    val openingBalance: Money = Money.zero(currency),
    /** False for accounts that belong to someone else (e.g. a family card the user only tracks). */
    val isOwn: Boolean = true,
    val archived: Boolean = false,
)

data class BalanceSnapshot(
    val id: Long = 0,
    val accountId: Long,
    val balance: Money,
    val at: java.time.Instant,
    val source: BalanceSource,
)

enum class BalanceSource { MESSAGE, STATEMENT, MANUAL, COMPUTED }
