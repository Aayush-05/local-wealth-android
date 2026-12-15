package app.localwealth.ui.goals

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.localwealth.AppPrefs
import app.localwealth.core.data.Overview
import app.localwealth.core.data.PlanningService
import app.localwealth.core.database.dao.AccountDao
import app.localwealth.core.database.dao.GoalContributionDao
import app.localwealth.core.database.dao.GoalDao
import app.localwealth.core.database.entity.GoalContributionEntity
import app.localwealth.core.database.toEntity
import app.localwealth.core.database.toModel
import app.localwealth.core.model.Goal
import app.localwealth.core.model.GoalStatus
import app.localwealth.core.model.GoalType
import app.localwealth.core.model.Money
import app.localwealth.engine.goals.DebtPayoff
import app.localwealth.engine.goals.GoalPlan
import app.localwealth.engine.goals.Scenario
import app.localwealth.engine.goals.Suggestion
import app.localwealth.engine.goals.WhatIf
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GoalsViewModel @Inject constructor(
    private val planning: PlanningService,
    private val prefs: AppPrefs,
    private val goalDao: GoalDao,
    private val contributions: GoalContributionDao,
    accountDao: AccountDao,
) : ViewModel() {
    val overview: StateFlow<Overview?> = combine(prefs.prefs, goalDao.observeAll(), contributions.observeTotals()) { p, _, _ -> p.salaryDay }
        .mapLatest { planning.overview(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val allGoals = goalDao.observeAll().map { l -> l.map { it.toModel() } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val accounts = accountDao.observeActive().map { l -> l.map { it.toModel() } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun save(goal: Goal, then: () -> Unit) = viewModelScope.launch {
        val priority = if (goal.id == 0L) (goalDao.active().maxOfOrNull { it.priority } ?: 0) + 1 else goal.priority
        goalDao.upsert(goal.copy(priority = priority).toEntity()); then()
    }

    fun delete(id: Long, then: () -> Unit) = viewModelScope.launch { goalDao.delete(id); then() }
    fun contribute(goalId: Long, amount: Money) = viewModelScope.launch {
        contributions.insert(GoalContributionEntity(goalId = goalId, amountMinor = amount.minor, currency = amount.currency, at = Instant.now(), transactionId = null))
    }
    fun move(goal: Goal, up: Boolean) = viewModelScope.launch {
        val list = goalDao.active().sortedBy { it.priority }.toMutableList()
        val i = list.indexOfFirst { it.id == goal.id }; val j = if (up) i - 1 else i + 1
        if (i < 0 || j !in list.indices) return@launch
        java.util.Collections.swap(list, i, j)
        list.forEachIndexed { idx, g -> goalDao.upsert(g.copy(priority = idx + 1)) }
    }

    suspend fun suggestions(plan: GoalPlan): List<Suggestion> {
        val profile = overview.value?.profile ?: return emptyList()
        return planning.suggestions(plan, profile)
    }

    suspend fun whatIf(s: Scenario): WhatIf.Outcome? {
        val profile = overview.first { it != null }?.profile ?: return null
        return planning.whatIf(profile, s)
    }

    fun debtComparison(rates: Map<Long, Double>, budget: Money): Pair<DebtPayoff.Result, DebtPayoff.Result>? {
        val nw = overview.value?.netWorth ?: return null
        val debts = nw.accounts.filter { it.account.type.isLiability && it.account.isOwn && it.balance.minor > 0 }.map { b ->
            DebtPayoff.Debt(b.account.displayName, b.balance, rates[b.account.id] ?: if (b.account.type.name == "CREDIT_CARD") 42.0 else 14.0, Money((b.balance.minor * 0.05).toLong().coerceAtLeast(100_00)))
        }
        if (debts.isEmpty()) return null
        return DebtPayoff.simulate(debts, budget, DebtPayoff.Strategy.AVALANCHE) to DebtPayoff.simulate(debts, budget, DebtPayoff.Strategy.SNOWBALL)
    }

    companion object {
        fun newGoal(type: GoalType) = Goal(type = type, name = "", target = Money.zero(), targetDate = LocalDate.now().plusYears(1), priority = 0, createdAt = Instant.now(), status = GoalStatus.ACTIVE)
    }
}

@HiltViewModel
class GoalIdHolder @Inject constructor(handle: SavedStateHandle) : ViewModel() {
    val id: Long = handle.get<Long>("id") ?: 0L
}
