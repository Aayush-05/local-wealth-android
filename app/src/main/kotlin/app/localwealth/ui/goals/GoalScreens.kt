package app.localwealth.ui.goals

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.localwealth.core.model.GoalType
import app.localwealth.core.model.Money
import app.localwealth.core.model.MoneyFormatter
import app.localwealth.core.ui.Format
import app.localwealth.core.ui.component.LwCard
import app.localwealth.core.ui.component.MoneyText
import app.localwealth.core.ui.component.ProgressRing
import app.localwealth.core.ui.component.SectionHeader
import app.localwealth.core.ui.theme.MoneyType
import app.localwealth.engine.goals.DebtPayoff
import app.localwealth.engine.goals.Scenario
import app.localwealth.engine.goals.Suggestion
import app.localwealth.engine.goals.WhatIf
import app.localwealth.ui.common.LwTopBar
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private val goalTypes = listOf(
    GoalType.SAVE_BY_DATE to "Save by a date", GoalType.EMERGENCY_FUND to "Emergency fund",
    GoalType.BIG_PURCHASE to "Big purchase", GoalType.DEBT_PAYOFF to "Pay off debt", GoalType.CUSTOM to "Other",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalEditScreen(onBack: () -> Unit, vm: GoalsViewModel = hiltViewModel(), ids: GoalIdHolder = hiltViewModel()) {
    val goals by vm.allGoals.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val ov by vm.overview.collectAsStateWithLifecycle()
    val existing = goals.firstOrNull { it.id == ids.id }
    if (ids.id != 0L && existing == null) return
    var type by rememberSaveable { mutableStateOf(existing?.type ?: GoalType.SAVE_BY_DATE) }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var amount by rememberSaveable { mutableStateOf(existing?.target?.let { (it.minor / 100).toString() } ?: "") }
    var date by rememberSaveable { mutableStateOf(existing?.targetDate ?: LocalDate.now(Format.zone).plusYears(1)) }
    var hasDate by rememberSaveable { mutableStateOf(existing?.targetDate != null || existing == null) }
    var inflation by rememberSaveable { mutableStateOf((existing?.inflationBps ?: 600) / 100f) }
    var linked by rememberSaveable { mutableStateOf(existing?.linkedAccountId) }
    var pickingDate by remember { mutableStateOf(false) }

    // Emergency fund default: six months of typical spending.
    LaunchedEffect(type, ov) {
        if (existing == null && type == GoalType.EMERGENCY_FUND && amount.isEmpty()) {
            ov?.profile?.let { amount = (it.avgExpense.minor * 6 / 100).toString(); if (name.isEmpty()) name = "Emergency fund" }
        }
    }

    Scaffold(topBar = { LwTopBar(if (existing == null) "New goal" else "Edit goal", onBack = onBack) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            SectionHeader("Kind")
            goalTypes.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { (t, label) -> FilterChip(type == t, { type = t }, { Text(label) }) } }
            }
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 16.dp), shape = MaterialTheme.shapes.medium)
            OutlinedTextField(amount, { amount = it.filter(Char::isDigit) }, label = { Text("Target (₹)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().padding(top = 12.dp), shape = MaterialTheme.shapes.medium)
            SectionHeader("Deadline")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(hasDate, { hasDate = true }, { Text(if (hasDate) Format.date(date) else "Pick a date") })
                FilterChip(!hasDate, { hasDate = false }, { Text("No deadline") })
            }
            if (hasDate) Text("Change date", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp).clickable { pickingDate = true })
            SectionHeader("Inflation ${"%.1f".format(inflation)}% a year")
            Slider(inflation, { inflation = it }, valueRange = 0f..12f, steps = 23)
            Text("Prices rise, so LW grows the target to keep its real value by the deadline.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SectionHeader("Saving into (optional)")
            Text("Its balance counts as saved", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(linked == null, { linked = null }, { Text("None") }) }
            accounts.filter { !it.type.isLiability }.chunked(2).forEach { row ->
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { a -> FilterChip(linked == a.id, { linked = a.id }, { Text(a.displayName) }) } }
            }
            Spacer(Modifier.height(24.dp))
            val target = amount.toLongOrNull()
            Button(
                onClick = {
                    val base = existing ?: GoalsViewModel.newGoal(type)
                    vm.save(base.copy(type = type, name = name.trim(), target = Money.ofMajor(target!!), targetDate = if (hasDate) date else null,
                        inflationBps = (inflation * 100).toInt(), linkedAccountId = linked), onBack)
                },
                enabled = name.isNotBlank() && (target ?: 0) > 0,
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = MaterialTheme.shapes.medium,
            ) { Text("Save goal") }
            Spacer(Modifier.height(32.dp))
        }
    }
    if (pickingDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(onDismissRequest = { pickingDate = false }, confirmButton = {
            TextButton(onClick = { state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }; pickingDate = false }) { Text("OK") }
        }) { DatePicker(state) }
    }
}

@Composable
fun GoalDetailScreen(onBack: () -> Unit, onEdit: (Long) -> Unit, vm: GoalsViewModel = hiltViewModel(), ids: GoalIdHolder = hiltViewModel()) {
    val ov by vm.overview.collectAsStateWithLifecycle()
    val plan = ov?.plans?.firstOrNull { it.goal.id == ids.id }
    var suggestions by remember { mutableStateOf<List<Suggestion>>(emptyList()) }
    var adding by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(plan) { if (plan != null) suggestions = vm.suggestions(plan) }
    Scaffold(topBar = {
        LwTopBar(plan?.goal?.name ?: "Goal", onBack = onBack) {
            TextButton(onClick = { onEdit(ids.id) }) { Text("Edit") }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.DeleteOutline, "Delete goal") }
        }
    }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val p = plan ?: return@Scaffold
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            LwCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ProgressRing(if (p.adjustedTarget.minor > 0) p.saved.minor.toFloat() / p.adjustedTarget.minor else 0f, size = 72.dp, stroke = 8.dp)
                    Column {
                        MoneyText(p.saved, style = MoneyType.large, showFraction = false)
                        Row { Text("of ", style = MaterialTheme.typography.bodySmall); MoneyText(p.adjustedTarget, style = MaterialTheme.typography.bodySmall, showFraction = false) }
                        FeasibilityChip(p.feasibility)
                    }
                }
                Text(p.reason, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 14.dp))
                if (p.adjustedTarget != p.goal.target) Text("Target grows from ${MoneyFormatter.format(p.goal.target, showFraction = false)} for inflation.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                p.projectedDate?.let { Text("At this pace: ${Format.date(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
                OutlinedButton(onClick = { adding = true }, modifier = Modifier.padding(top = 14.dp)) { Text("Add money") }
            }
            SectionHeader("Plan")
            LwCard {
                Line("Needed each month", p.requiredMonthly)
                Line("Set aside from your surplus", p.allocatedMonthly)
                p.monthsLeft?.let { Text("$it months left", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)) }
            }
            if (suggestions.isNotEmpty()) {
                SectionHeader("How to close the gap")
                LwCard {
                    suggestions.forEachIndexed { i, s ->
                        if (i > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        Text(s.categoryPath.substringAfterLast('/'), style = MaterialTheme.typography.titleSmall)
                        Text("${MoneyFormatter.format(s.currentMonthly, showFraction = false)} → ${MoneyFormatter.format(s.suggestedMonthly, showFraction = false)} a month (saves ${MoneyFormatter.format(s.saves, showFraction = false)})",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
        if (adding) {
            var amt by remember { mutableStateOf("") }
            AlertDialog(onDismissRequest = { adding = false }, title = { Text("Add money to ${p.goal.name}") },
                text = { OutlinedTextField(amt, { amt = it.filter(Char::isDigit) }, label = { Text("Amount (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
                confirmButton = { TextButton(onClick = { amt.toLongOrNull()?.let { vm.contribute(p.goal.id, Money.ofMajor(it)) }; adding = false }) { Text("Add") } },
                dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } })
        }
        if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("Delete this goal?") },
            text = { Text("Its plan and the money you logged towards it will be removed. Your transactions aren't affected.") },
            confirmButton = { TextButton(onClick = { vm.delete(p.goal.id, onBack) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } })
    }
}

@Composable
private fun Line(label: String, m: Money?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (m != null) MoneyText(m, showFraction = false) else Text("—")
    }
}

@Composable
fun WhatIfScreen(onBack: () -> Unit, vm: GoalsViewModel = hiltViewModel()) {
    val ov by vm.overview.collectAsStateWithLifecycle()
    var raise by remember { mutableFloatStateOf(0f) }
    var cut by remember { mutableFloatStateOf(0f) }
    var shift by remember { mutableFloatStateOf(0f) }
    var outcome by remember { mutableStateOf<WhatIf.Outcome?>(null) }
    val topCats = ov?.profile?.avgByCategory?.filterKeys { k -> app.localwealth.engine.goals.GoalPlanner.discretionary.any { k == it } && '/' in k }
        ?.entries?.sortedByDescending { it.value.minor }?.take(3)?.map { it.key }.orEmpty()
    LaunchedEffect(raise, cut, shift, ov) {
        val goals = ov?.plans?.map { it.goal }.orEmpty()
        outcome = vm.whatIf(Scenario(
            incomeChangePct = raise.toDouble(),
            categoryCutPct = topCats.associateWith { cut.toDouble() },
            goalDateOverrides = goals.filter { it.targetDate != null }.associate { it.id to it.targetDate!!.plusMonths(shift.toLong()) },
        ))
    }
    Scaffold(topBar = { LwTopBar("What if…", onBack = onBack) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            if (ov?.profile == null) { Text("LW needs at least one full month of history to run scenarios.", modifier = Modifier.padding(top = 24.dp)); return@Column }
            LwCard {
                Text("Income changes by ${raise.toInt()}%", style = MaterialTheme.typography.titleSmall)
                Slider(raise, { raise = it }, valueRange = -30f..50f, steps = 15)
                Text("Cut ${topCats.joinToString { it.substringAfterLast('/') }} by ${cut.toInt()}%", style = MaterialTheme.typography.titleSmall)
                Slider(cut, { cut = it }, valueRange = 0f..60f, steps = 11)
                Text("Move deadlines by ${shift.toInt()} months", style = MaterialTheme.typography.titleSmall)
                Slider(shift, { shift = it }, valueRange = -6f..24f, steps = 29)
            }
            outcome?.let { o ->
                SectionHeader("Monthly surplus")
                LwCard {
                    Row { MoneyText(o.surplusBefore, showFraction = false); Text("  →  "); MoneyText(o.surplusAfter, style = MoneyType.body, showFraction = false) }
                }
                SectionHeader("Goals")
                LwCard {
                    o.after.forEachIndexed { i, a ->
                        val b = o.before.getOrNull(i)
                        if (i > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(a.goal.name, style = MaterialTheme.typography.titleSmall)
                                Text(a.projectedDate?.let { "Done by ${Format.date(it)}" } ?: "Not reachable yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (b != null && b.feasibility != a.feasibility) { FeasibilityChip(b.feasibility); Text(" → ") }
                            FeasibilityChip(a.feasibility)
                        }
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
fun DebtScreen(onBack: () -> Unit, vm: GoalsViewModel = hiltViewModel()) {
    val ov by vm.overview.collectAsStateWithLifecycle()
    var budget by remember(ov) { mutableStateOf(((ov?.profile?.medianSurplus?.minor ?: 0) / 100).coerceAtLeast(0).toString()) }
    val result = budget.toLongOrNull()?.takeIf { it > 0 }?.let { vm.debtComparison(emptyMap(), Money.ofMajor(it)) }
    Scaffold(topBar = { LwTopBar("Pay off debt", onBack = onBack) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            OutlinedTextField(budget, { budget = it.filter(Char::isDigit) }, label = { Text("Monthly amount for debt (₹)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().padding(top = 8.dp), shape = MaterialTheme.shapes.medium)
            Text("Assumes 42% a year on cards and 14% on loans. Minimums are paid first.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            if (result == null) { Text("No card dues or loans found.", modifier = Modifier.padding(top = 24.dp)); return@Column }
            listOf(result.first to "Avalanche: highest interest first", result.second to "Snowball: smallest balance first").forEach { (r, title) ->
                SectionHeader(title)
                LwCard {
                    if (!r.feasible) Text("This amount doesn't cover the interest. Try more.", style = MaterialTheme.typography.bodyMedium)
                    else {
                        Text("Debt-free in ${r.months} months", style = MaterialTheme.typography.titleMedium)
                        Row { Text("Interest paid ", style = MaterialTheme.typography.bodySmall); MoneyText(r.totalInterest, style = MaterialTheme.typography.bodySmall, showFraction = false) }
                        Text("Order: ${r.order.joinToString(" → ")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (result.first.feasible && result.second.feasible) {
                val saved = result.second.totalInterest - result.first.totalInterest
                if (saved.minor > 0) Text("Avalanche saves ${MoneyFormatter.format(saved, showFraction = false)} in interest. Snowball gives quicker wins if motivation matters more.",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 16.dp))
            }
        }
    }
}
