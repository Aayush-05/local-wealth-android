package app.localwealth.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.localwealth.AppPrefs
import app.localwealth.core.data.Overview
import app.localwealth.core.data.PlanningService
import app.localwealth.core.database.dao.AlertDao
import app.localwealth.core.database.dao.GoalDao
import app.localwealth.core.database.dao.TransactionDao
import app.localwealth.core.database.dao.TransactionQueryDao
import app.localwealth.core.database.dao.TransactionRow
import app.localwealth.core.database.entity.AlertEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    planning: PlanningService,
    prefs: AppPrefs,
    txDao: TransactionDao,
    queries: TransactionQueryDao,
    goalDao: GoalDao,
    private val alertDao: AlertDao,
) : ViewModel() {
    /** Recomputed whenever transactions, goals or settings change. */
    val overview: StateFlow<Overview?> = combine(prefs.prefs, queries.observeCount(), txDao.observeLatestChange(), goalDao.observeAll()) { p, _, _, _ -> p.salaryDay }
        .debounce(300)
        .mapLatest { planning.overview(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val recent: StateFlow<List<TransactionRow>> = queries.observeRecent(5).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val alerts: StateFlow<List<AlertEntity>> = alertDao.observeUnseen().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun dismiss(id: Long) = viewModelScope.launch { alertDao.markSeen(id) }
}
