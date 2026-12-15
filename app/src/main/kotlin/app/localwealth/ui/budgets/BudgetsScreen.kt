package app.localwealth.ui.budgets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.localwealth.AppPrefs
import app.localwealth.core.data.InsightsService
import app.localwealth.core.data.PlanningService
import app.localwealth.core.database.dao.BudgetDao
import app.localwealth.core.database.dao.CategoryDao
import app.localwealth.core.database.dao.TransactionDao
import app.localwealth.core.database.dao.TransactionQueryDao
import app.localwealth.core.database.entity.BudgetEntity
import app.localwealth.core.database.toModel
import app.localwealth.core.model.BudgetPeriod
import app.localwealth.core.model.Category
import app.localwealth.core.model.CategoryType
import app.localwealth.core.model.CurrencyCode
import app.localwealth.core.model.Money
import app.localwealth.core.ui.component.CategoryBadge
import app.localwealth.core.ui.component.EmptyState
import app.localwealth.core.ui.component.LwCard
import app.localwealth.core.ui.component.MoneyText
import app.localwealth.core.ui.component.ThinProgress
import app.localwealth.engine.insights.PeriodMath
import app.localwealth.ui.common.CategoryPickerSheet
import app.localwealth.ui.common.LwTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class BudgetLine(val id: Long, val category: Category, val limit: Money, val spent: Money, val expectedFraction: Float)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BudgetsViewModel @Inject constructor(
    private val budgetDao: BudgetDao,
    private val categoryDao: CategoryDao,
    private val queries: TransactionQueryDao,
    private val insights: InsightsService,
    private val planning: PlanningService,
    private val prefs: AppPrefs,
    txDao: TransactionDao,
) : ViewModel() {
    val categories = categoryDao.observeAll().map { l -> l.map { it.toModel() } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val lines = combine(budgetDao.observeAll(), categoryDao.observeAll(), txDao.observeLatestChange(), prefs.prefs) { b, c, _, p -> Triple(b, c, p.salaryDay) }
        .mapLatest { (budgets, cats, day) ->
            val salaryDay = if (day > 0) day else insights.detectSalaryDay()
            val today = LocalDate.now(insights.zone)
            val cycle = PeriodMath.cycleContaining(today, salaryDay)
            val from = cycle.start.atStartOfDay(insights.zone).toInstant(); val to = cycle.endInclusive.plusDays(1).atStartOfDay(insights.zone).toInstant()
            budgets.mapNotNull { b ->
                val cat = cats.firstOrNull { it.id == b.categoryId }?.toModel() ?: return@mapNotNull null
                val ids = listOf(cat.id) + cats.filter { it.parentId == cat.id }.map { it.id }
                BudgetLine(b.id, cat, Money(b.amountMinor), Money(queries.spentInCategories(ids, from, to)), cycle.daysElapsed(today).toFloat() / cycle.days)
            }.sortedByDescending { it.spent.minor.toFloat() / it.limit.minor.coerceAtLeast(1) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun set(categoryId: Long, amount: Money) = viewModelScope.launch {
        val existing = budgetDao.all().firstOrNull { it.categoryId == categoryId }
        budgetDao.upsert(BudgetEntity(existing?.id ?: 0, categoryId, amount.minor, CurrencyCode.INR, BudgetPeriod.MONTHLY, false))
    }

    fun delete(id: Long) = viewModelScope.launch { budgetDao.delete(id) }

    /** Budgets for the top spending categories, set slightly under the recent average. */
    fun suggest() = viewModelScope.launch {
        val ov = planning.overview(prefs.prefs.first().salaryDay)
        val profile = ov.profile ?: return@launch
        val cats = categoryDao.all()
        profile.avgByCategory.filterKeys { '/' !in it && it != "Uncategorized" && !it.startsWith("EMI") && !it.startsWith("Housing") }
            .entries.sortedByDescending { it.value.minor }.take(6).forEach { (name, avg) ->
                val cat = cats.firstOrNull { it.parentId == null && it.name == name } ?: return@forEach
                val rounded = ((avg.minor * 0.9).toLong() / 50_000 + 1) * 50_000 // to the next ₹500
                set(cat.id, Money(rounded))
            }
    }
}

@Composable
fun BudgetsScreen(onBack: () -> Unit, vm: BudgetsViewModel = hiltViewModel()) {
    val lines by vm.lines.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Pair<Long, String>?>(null) }
    Scaffold(topBar = { LwTopBar("Budgets", onBack = onBack) { TextButton(onClick = { picking = true }) { Text("Add") } } }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val l = lines ?: return@Scaffold
        LazyColumn(Modifier.fillMaxSize().padding(pad).padding(horizontal = 20.dp)) {
            if (l.isEmpty()) item {
                LwCard {
                    EmptyState(Icons.Outlined.PieChart, "No budgets yet", "Let LW suggest budgets from what you usually spend, or add your own.")
                    OutlinedButton(onClick = vm::suggest, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Suggest budgets") }
                }
            }
            items(l, key = { it.id }) { b ->
                LwCard(Modifier.padding(bottom = 10.dp).clickable { editing = b.category.id to (b.limit.minor / 100).toString() }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CategoryBadge(b.category.icon, size = 34.dp)
                        Text(b.category.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(start = 12.dp))
                        MoneyText(b.spent, style = MaterialTheme.typography.bodyMedium, showFraction = false)
                        Text(" / ", style = MaterialTheme.typography.bodyMedium)
                        MoneyText(b.limit, style = MaterialTheme.typography.bodyMedium, showFraction = false)
                    }
                    Spacer(Modifier.height(10.dp))
                    val frac = b.spent.minor.toFloat() / b.limit.minor.coerceAtLeast(1)
                    ThinProgress(frac, warn = true)
                    val ahead = frac > b.expectedFraction + 0.1f
                    Text(
                        when { frac > 1f -> "Over budget"; ahead -> "Spending faster than the month is passing"; else -> "On pace" },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
    if (picking) CategoryPickerSheet(categories.filter { it.parentId == null }, CategoryType.EXPENSE, null, { picking = false }) { id, _ -> picking = false; editing = id to "" }
    editing?.let { (catId, initial) ->
        var amt by remember(catId) { mutableStateOf(initial) }
        AlertDialog(onDismissRequest = { editing = null }, title = { Text("Monthly budget for ${categories.firstOrNull { it.id == catId }?.name ?: ""}") },
            text = { OutlinedTextField(amt, { amt = it.filter(Char::isDigit) }, label = { Text("Amount (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
            confirmButton = { TextButton(onClick = { amt.toLongOrNull()?.takeIf { it > 0 }?.let { vm.set(catId, Money.ofMajor(it)) }; editing = null }) { Text("Save") } },
            dismissButton = {
                val line = lines?.firstOrNull { it.category.id == catId }
                if (line != null) TextButton(onClick = { vm.delete(line.id); editing = null }) { Text("Remove") }
                else TextButton(onClick = { editing = null }) { Text("Cancel") }
            })
    }
}
