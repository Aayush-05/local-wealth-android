package app.localwealth.core.model

import java.time.Instant

enum class Direction { DEBIT, CREDIT }

enum class Channel { UPI, CARD, NETBANKING, ATM, CASH, AUTO_DEBIT, CHEQUE, WALLET, OTHER }

enum class TransactionStatus { POSTED, PENDING, FAILED, REVERSED }

data class Transaction(
    val id: Long = 0,
    val accountId: Long?,
    /** Always a positive magnitude; see [direction]. */
    val amount: Money,
    val direction: Direction,
    val occurredAt: Instant,
    val channel: Channel = Channel.OTHER,
    val merchantId: Long? = null,
    /** Counterparty exactly as seen in the source (VPA, card descriptor, payee name). */
    val counterpartyRaw: String? = null,
    val categoryId: Long? = null,
    val note: String? = null,
    /** UPI RRN / bank reference number, the strongest dedupe key. */
    val refNumber: String? = null,
    /** Both legs of a transfer between own accounts share this id. */
    val transferGroupId: String? = null,
    val recurringSeriesId: Long? = null,
    val status: TransactionStatus = TransactionStatus.POSTED,
    /** 0..1 confidence of the parser that produced it; 1 for manual entries. */
    val confidence: Float = 1f,
    val userEdited: Boolean = false,
) {
    init {
        require(!amount.isNegative) { "Transaction amount must be a positive magnitude" }
    }

    val isTransfer: Boolean get() = transferGroupId != null

    /** Signed effect on the account balance. */
    val signedAmount: Money get() = if (direction == Direction.CREDIT) amount else -amount
}

data class TransactionSplit(
    val id: Long = 0,
    val transactionId: Long,
    val categoryId: Long,
    val amount: Money,
)
