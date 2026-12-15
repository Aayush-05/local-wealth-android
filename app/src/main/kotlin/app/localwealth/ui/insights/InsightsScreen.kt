package app.localwealth.ui.insights

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.localwealth.AppPrefs
import app.localwealth.core.data.InsightsService
import app.localwealth.core.database.dao.CategoryTotal
import app.localwealth.core.database.dao.MerchantTotal
import app.localwealth.core.database.dao.PendingRefundDao
import app.localwealth.core.database.dao.RecurringDao
import app.localwealth.core.database.dao.TransactionQueryDao
import app.localwealth.core.database.entity.PendingRefundEntity
import app.localwealth.core.database.entity.RecurringSeriesEntity
import app.localwealth.core.model.Money
import app.localwealth.core.model.RecurringKind
import app.localwealth.core.ui.Format
import app.localwealth.core.ui.component.BarDatum
import app.localwealth.core.ui.component.LwCard
import app.localwealth.core.ui.component.MoneyText
import app.localwealth.core.ui.component.RankedBars
import app.localwealth.core.ui.component.SectionHeader
import app.localwealth.core.ui.component.TimeBars
import app.localwealth.core.ui.theme.MoneyType
import app.localwealth.engine.insights.Cycle
import app.localwealth.engine.insights.PeriodMath
import app.localwealth.ui.common.ScreenTitle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

data class Period(val cycle: Cycle, val offset: Int)
data class PeriodTotals(val spent: Money, val earned: Money, val categories: List<CategoryTotal>, val merchants: List<MerchantTotal>)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InsightsViewModel @Inject constructor(
    prefs: AppPrefs,
    private val dao: TransactionQueryDao,
    private val insights: InsightsService,
    recurringDao: RecurringDao,
    refundDao: PendingRefundDao,
) : ViewModel() {
    val offset = MutableStateFlow(0)
    private val zone = insights.zone

    private val salaryDay = prefs.prefs.mapLatest { if (it.salaryDay > 0) it.salaryDay else insights.detectSalaryDay() }

    val period: StateFlow<Period?> = combine(salaryDay, offset) { day, off ->
        var c = PeriodMath.cycleContaining(LocalDate.now(zone), day)
        repeat(off) { c = c.previous(day) }
        Period(c, off)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val totals: StateFlow<PeriodTotals?> = period.flatMapLatest { p ->
        if (p == null) return@flatMapLatest kotlinx.coroutines.flow.flowOf(null)
        val from = p.cycle.start.atStartOfDay(zone).toInstant()
        val to = p.cycle.endInclusive.plusDays(1).atStartOfDay(zone).toInstant()
        combine(
            dao.observeTotal("DEBIT", from, to), dao.observeTotal("CREDIT", from, to),
            dao.observeCategoryTotals("DEBIT", from, to), dao.observeTopMerchants(from, to, 8),
        ) { s, e, c, m -> PeriodTotals(Money(s), Money(e), c, m) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Spend for the last 6 cycles, oldest first. */
    val trend: StateFlow<List<Pair<String, Money>>> = salaryDay.mapLatest { day ->
        val paths = insights.categoryPaths()
        var c = PeriodMath.cycleContaining(LocalDate.now(zone), day)
        val out = mutableListOf<Pair<String, Money>>()
        repeat(6) {
            val s = insights.summarize(c, paths, emptyMap())
            out += Format.shortMonth(c.start.plusDays(10)) to Money(s.expense)
            c = c.previous(day)
        }
        out.reversed()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recurring: StateFlow<List<RecurringSeriesEntity>> = recurringDao.observeActive().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val refunds: StateFlow<List<PendingRefundEntity>> = refundDao.observeOpen().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@Composable
fun InsightsScreen(onBudgets: () -> Unit, onBills: () -> Unit, onTax: () -> Unit, modifier: Modifier = Modifier, vm: InsightsViewModel = hiltViewModel()) {
    val period by vm.period.collectAsStateWithLifecycle()
    val totals by vm.totals.collectAsStateWithLifecycle()
    val trend by vm.trend.collectAsStateWithLifecycle()
    val recurring by vm.recurring.collectAsStateWithLifecycle()
    val refunds by vm.refunds.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        ScreenTitle("Insights")
        val p = period ?: return@Column
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.offset.value = p.offset + 1 }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous month") }
            Text("${Format.date(p.cycle.start)} – ${Format.date(p.cycle.endInclusive)}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            IconButton(onClick = { if (p.offset > 0) vm.offset.value = p.offset - 1 }, enabled = p.offset > 0) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next month") }
        }
        val t = totals
        LwCard {
            Row {
                Column(Modifier.weight(1f)) {
                    Text("Spent", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MoneyText(t?.spent ?: Money.zero(), style = MoneyType.large, showFraction = false)
                }
                Column(Modifier.weight(1f)) {
                    Text("Earned", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MoneyText(t?.earned ?: Money.zero(), style = MoneyType.large, showFraction = false)
                }
            }
        }
        if (trend.isNotEmpty()) {
            SectionHeader("Spending by month")
            LwCard { TimeBars(trend.map { it.first }, trend.map { it.second }) }
        }
        if (!t?.categories.isNullOrEmpty()) {
            SectionHeader("Where it went")
            LwCard { RankedBars(t!!.categories.take(8).map { BarDatum(it.name ?: "Uncategorized", Money(it.totalMinor), it.icon ?: "category", it.categoryId ?: -1) }) }
        }
        if (!t?.merchants.isNullOrEmpty()) {
            SectionHeader("Top merchants")
            LwCard { RankedBars(t!!.merchants.map { BarDatum(it.name ?: "Unknown", Money(it.totalMinor)) }) }
        }
        val subs = recurring.filter { it.kind != RecurringKind.SALARY }
        if (subs.isNotEmpty()) {
            SectionHeader("Recurring")
            LwCard {
                Text("${MoneyFormatterShort(Money(subs.filter { it.cadence.name == "MONTHLY" }.sumOf { it.expectedAmountMinor }))} every month across ${subs.size} payments",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
                subs.forEachIndexed { i, s ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.bodyLarge)
                            Text("${s.kind.name.lowercase().replaceFirstChar(Char::titlecase)} · ${s.cadence.name.lowercase()} · next ${s.nextDueOn?.let(Format::day) ?: "?"}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        MoneyText(Money(s.expectedAmountMinor), showFraction = false)
                    }
                }
            }
        }
        if (refunds.isNotEmpty()) {
            SectionHeader("Refunds on the way")
            LwCard {
                refunds.forEach { r ->
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (r.status.name == "OVERDUE") "Overdue" else "Expected by ${Format.day(r.expectedBy)}", style = MaterialTheme.typography.bodyMedium)
                        }
                        MoneyText(Money(r.amountMinor), showFraction = false)
                    }
                }
            }
        }
        SectionHeader("Plan")
        LwCard {
            listOf("Budgets" to onBudgets, "Bills & cards" to onBills, "Tax summary" to onTax).forEachIndexed { i, (label, go) ->
                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth().clickable(onClick = go))
            }
        }
        Spacer(Modifier.height(24.dp + app.localwealth.ui.common.LocalBottomInset.current))
    }
}

@Composable
private fun MoneyFormatterShort(m: Money): String =
    if (app.localwealth.core.ui.theme.LocalHideAmounts.current) "₹••••" else app.localwealth.core.model.MoneyFormatter.format(m, showFraction = false)
