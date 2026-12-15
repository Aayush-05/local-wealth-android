package app.localwealth.ui.goals

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.localwealth.core.ui.Format
import app.localwealth.core.ui.component.EmptyState
import app.localwealth.core.ui.component.LwCard
import app.localwealth.core.ui.component.MoneyText
import app.localwealth.core.ui.component.ProgressRing
import app.localwealth.core.ui.component.SectionHeader
import app.localwealth.core.ui.component.ThinProgress
import app.localwealth.core.ui.theme.LwColors
import app.localwealth.core.ui.theme.MoneyType
import app.localwealth.engine.goals.Feasibility
import app.localwealth.ui.common.ScreenTitle

@Composable
fun GoalsScreen(onOpen: (Long) -> Unit, onNew: () -> Unit, onWhatIf: () -> Unit, onDebt: () -> Unit, modifier: Modifier = Modifier, vm: GoalsViewModel = hiltViewModel()) {
    val o by vm.overview.collectAsStateWithLifecycle()
    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            ScreenTitle("Goals")
            val ov = o ?: return@Column
            ov.health?.let { h ->
                LwCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            ProgressRing(h.total / 100f, size = 64.dp, stroke = 7.dp, color = if (h.total >= 60) LwColors.Green else LwColors.Amber)
                            Text("${h.total}", style = MaterialTheme.typography.titleMedium)
                        }
                        Column {
                            Text("Financial health", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(h.label, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    h.parts.forEach { p ->
                        Row(Modifier.padding(top = 10.dp)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text("${p.score}/${p.max}", style = MaterialTheme.typography.labelLarge)
                        }
                        ThinProgress(p.score.toFloat() / p.max, Modifier.padding(vertical = 4.dp), height = 4.dp)
                        Text(p.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            ov.profile?.let { p ->
                SectionHeader("Your typical month")
                LwCard {
                    Row {
                        Col("Income", p.avgIncome, Modifier.weight(1f)); Col("Spending", p.avgExpense, Modifier.weight(1f)); Col("Left over", p.medianSurplus, Modifier.weight(1f))
                    }
                    Text("Based on your last ${p.months} months", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
            }
            SectionHeader("Your goals")
            if (ov.plans.isEmpty()) LwCard {
                EmptyState(Icons.Outlined.Flag, "Set your first goal", "An emergency fund, a trip, a phone, a down payment. LW checks it against your real spending and tells you what it takes.")
            }
            ov.plans.forEach { p ->
                LwCard(Modifier.padding(bottom = 10.dp).clickable { onOpen(p.goal.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.goal.name, style = MaterialTheme.typography.titleMedium)
                            Text(p.goal.targetDate?.let { "By ${Format.date(it)}" } ?: "No deadline", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FeasibilityChip(p.feasibility)
                    }
                    Spacer(Modifier.height(12.dp))
                    ThinProgress(if (p.adjustedTarget.minor > 0) p.saved.minor.toFloat() / p.adjustedTarget.minor else 0f)
                    Row(Modifier.padding(top = 6.dp)) {
                        MoneyText(p.saved, style = MaterialTheme.typography.bodySmall, showFraction = false)
                        Text(" of ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        MoneyText(p.adjustedTarget, style = MaterialTheme.typography.bodySmall, showFraction = false)
                    }
                    Text(p.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
            }
            SectionHeader("Tools")
            LwCard {
                Text("What if…", style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth().clickable(onClick = onWhatIf))
                Text("Try a raise, a spending cut or a new deadline", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Text("Pay off debt", style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth().clickable(onClick = onDebt))
                Text("Avalanche vs snowball for your cards and loans", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                "LW helps you plan and budget. It doesn't recommend specific investments.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 20.dp),
            )
            Spacer(Modifier.height(64.dp + app.localwealth.ui.common.LocalBottomInset.current))
        }
        FloatingActionButton(onClick = onNew, modifier = Modifier.align(Alignment.BottomEnd).padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 20.dp + app.localwealth.ui.common.LocalBottomInset.current), containerColor = MaterialTheme.colorScheme.primary) {
            Icon(Icons.Outlined.Add, contentDescription = "New goal")
        }
    }
}

@Composable
private fun Col(label: String, m: app.localwealth.core.model.Money, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MoneyText(m, style = MoneyType.body, showFraction = false)
    }
}

@Composable
fun FeasibilityChip(f: Feasibility) {
    val (text, color) = when (f) {
        Feasibility.ACHIEVED -> "Done" to LwColors.GreenDeep
        Feasibility.ON_TRACK -> "On track" to LwColors.GreenDeep
        Feasibility.STRETCH -> "Stretch" to LwColors.Amber
        Feasibility.NOT_FEASIBLE -> "Off track" to LwColors.Red
        Feasibility.NO_DEADLINE -> "Open" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(text, style = MaterialTheme.typography.labelLarge, color = color)
}
