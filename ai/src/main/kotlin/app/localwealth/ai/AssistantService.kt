package app.localwealth.ai

import app.localwealth.core.data.AccountBalances
import app.localwealth.core.data.PlanningService
import app.localwealth.core.database.LwDatabase
import app.localwealth.core.database.toModel
import app.localwealth.core.model.AccountType
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import app.localwealth.core.model.sum
import app.localwealth.engine.assistant.Answer
import app.localwealth.engine.assistant.DateRange
import app.localwealth.engine.assistant.FinanceData
import app.localwealth.engine.assistant.QueryExecutor
import app.localwealth.engine.assistant.QueryPlan
import app.localwealth.engine.assistant.RuleQuestionParser
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Ask LW". Rules understand most questions; the on-device model handles the rest by writing a
 * [QueryPlan]. Either way the numbers come from the database, computed in Kotlin.
 */
@Singleton
class AssistantService @Inject constructor(
    private val db: LwDatabase,
    private val balances: AccountBalances,
    private val planning: PlanningService,
    private val llm: LlmEngine,
) {
    private val zone = ZoneId.of("Asia/Kolkata")

    suspend fun ask(question: String, salaryDay: Int = 0): Answer {
        val cats = db.categoryDao().all().map { it.name }
        val merchants = db.merchantDao().allNames()
        val plan = RuleQuestionParser.parse(question, cats, merchants)
            ?: llm.ask(LlmTask.PLAN, "${QueryPlan.PROMPT_SPEC}\nQ: ${question.take(300)} ->") { out -> QueryPlan.fromModelOutput(out)?.takeIf { it.groundedIn(question) } }
            ?: return Answer(
                "I couldn't work that one out. I understand questions about spending, income, " +
                    "merchants, categories, bills, balances and affordability, like \"Swiggy last month\", \"biggest expenses this month\" " +
                    "or \"can I afford a ₹40,000 phone in March\".",
            )
        return QueryExecutor(Data(salaryDay)) { LocalDate.now(zone) }.run(plan)
    }

    private inner class Data(private val salaryDay: Int) : FinanceData {
        override suspend fun transactions(range: DateRange, credit: Boolean): List<FinanceData.Row> {
            val from = range.from.atStartOfDay(zone).toInstant(); val to = range.toInclusive.plusDays(1).atStartOfDay(zone).toInstant()
            return db.transactionQueryDao().spendableRows(if (credit) "CREDIT" else "DEBIT", from, to).map { r ->
                FinanceData.Row(
                    r.txn.id, r.txn.occurredAt.atZone(zone).toLocalDate(), r.merchantName ?: r.txn.counterpartyRaw ?: "Unknown",
                    r.categoryName, Money(r.txn.amountMinor, r.txn.currency), r.txn.direction == Direction.CREDIT,
                )
            }
        }

        override suspend fun categoryFamily(name: String): Set<String> {
            val all = db.categoryDao().all()
            val root = all.firstOrNull { it.name.equals(name, true) } ?: return setOf(name)
            return (listOf(root) + all.filter { it.parentId == root.id }).map { it.name }.toSet()
        }

        override suspend fun recurring(): List<FinanceData.Recurring> =
            db.recurringDao().observeActive().first().filter { it.direction == Direction.DEBIT }.map { s ->
                val recent = s.merchantId?.let { db.transactionQueryDao().recentAmountsForMerchant(it, 2) }.orEmpty()
                FinanceData.Recurring(
                    s.name, Money(recent.firstOrNull() ?: s.expectedAmountMinor), s.cadence.name, s.nextDueOn,
                    recent.getOrNull(1)?.let(::Money),
                )
            }

        override suspend fun liquidBalance(): Money {
            val accounts = db.accountDao().all().map { it.toModel() }
            return balances.compute(accounts).accounts
                .filter { it.account.isOwn && it.account.type in setOf(AccountType.SAVINGS, AccountType.CURRENT, AccountType.WALLET, AccountType.CASH) }
                .map { it.balance }.sum()
        }

        override suspend fun typicalMonthlySurplus(): Money? = planning.overview(salaryDay).profile?.medianSurplus

        override suspend fun committedBeforeMonth(month: YearMonth): Money {
            val o = planning.overview(salaryDay)
            val end = month.atDay(1)
            val bills = o.upcomingBills.filter { it.due.isBefore(end) }.map { it.amount }.sum()
            val goals = o.safeToSpend.goals
            return bills + goals
        }
    }
}
