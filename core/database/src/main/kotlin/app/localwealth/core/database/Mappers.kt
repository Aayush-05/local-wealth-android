package app.localwealth.core.database

import app.localwealth.core.database.entity.AccountEntity
import app.localwealth.core.database.entity.BalanceSnapshotEntity
import app.localwealth.core.database.entity.CategoryEntity
import app.localwealth.core.database.entity.GoalEntity
import app.localwealth.core.database.entity.RawMessageEntity
import app.localwealth.core.database.entity.TransactionEntity
import app.localwealth.core.model.Account
import app.localwealth.core.model.BalanceSnapshot
import app.localwealth.core.model.Category
import app.localwealth.core.model.Goal
import app.localwealth.core.model.Money
import app.localwealth.core.model.RawMessage
import app.localwealth.core.model.Transaction

fun AccountEntity.toModel() = Account(
    id = id, type = type, institution = institution, displayName = displayName,
    maskedNumber = maskedNumber, currency = currency, openingBalance = Money(openingBalanceMinor, currency),
    isOwn = isOwn, archived = archived,
)

fun Account.toEntity() = AccountEntity(
    id = id, type = type, institution = institution, displayName = displayName,
    maskedNumber = maskedNumber, currency = currency, openingBalanceMinor = openingBalance.minor,
    isOwn = isOwn, archived = archived,
)

fun TransactionEntity.toModel() = Transaction(
    id = id, accountId = accountId, amount = Money(amountMinor, currency), direction = direction,
    occurredAt = occurredAt, channel = channel, merchantId = merchantId, counterpartyRaw = counterpartyRaw,
    categoryId = categoryId, note = note, refNumber = refNumber, transferGroupId = transferGroupId,
    recurringSeriesId = recurringSeriesId, status = status, confidence = confidence, userEdited = userEdited,
)

fun Transaction.toEntity() = TransactionEntity(
    id = id, accountId = accountId, amountMinor = amount.minor, currency = amount.currency, direction = direction,
    occurredAt = occurredAt, channel = channel, merchantId = merchantId, counterpartyRaw = counterpartyRaw,
    categoryId = categoryId, note = note, refNumber = refNumber, transferGroupId = transferGroupId,
    recurringSeriesId = recurringSeriesId, status = status, confidence = confidence, userEdited = userEdited,
)

fun CategoryEntity.toModel() = Category(id, parentId, name, icon, type, isSystem)
fun Category.toEntity() = CategoryEntity(id, parentId, name, icon, type, isSystem)

fun RawMessageEntity.toModel() = RawMessage(id, source, sender, body, receivedAt, hash, parseStatus)
fun RawMessage.toEntity() = RawMessageEntity(id, source, sender, body, receivedAt, hash, parseStatus)

fun BalanceSnapshotEntity.toModel() = BalanceSnapshot(id, accountId, Money(balanceMinor, currency), at, source)
fun BalanceSnapshot.toEntity() = BalanceSnapshotEntity(id, accountId, balance.minor, balance.currency, at, source)

fun GoalEntity.toModel() = Goal(
    id = id, type = type, name = name, target = Money(targetMinor, currency), targetDate = targetDate,
    priority = priority, inflationBps = inflationBps, linkedAccountId = linkedAccountId, status = status,
    createdAt = createdAt,
)

fun Goal.toEntity() = GoalEntity(
    id = id, type = type, name = name, targetMinor = target.minor, currency = target.currency,
    targetDate = targetDate, priority = priority, inflationBps = inflationBps, linkedAccountId = linkedAccountId,
    status = status, createdAt = createdAt,
)
