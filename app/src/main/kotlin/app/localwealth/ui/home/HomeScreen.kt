package app.localwealth.ui.home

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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.localwealth.core.data.Overview
import app.localwealth.core.database.entity.AlertEntity
import app.localwealth.core.ui.Format
import app.localwealth.core.ui.component.EmptyState
import app.localwealth.core.ui.component.LwCard
import app.localwealth.core.ui.component.LwMark
import app.localwealth.core.ui.component.MoneyText
import app.localwealth.core.ui.component.ProgressRing
import app.localwealth.core.ui.component.SectionHeader
import app.localwealth.core.ui.component.ThinProgress
import app.localwealth.core.ui.theme.LwColors
import app.localwealth.core.ui.theme.MoneyType
import app.localwealth.ui.common.TransactionListItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Composable
fun HomeScreen(
    onOpenTransaction: (Long) -> Unit,
    onSeeAll: () -> Unit,
    onAccounts: () -> Unit,
    onBills: () -> Unit,
    onGoal: (Long) -> Unit,
    onAssistant: () -> Unit,
    hideAmounts: Boolean,
    onToggleHide: () -> Unit,
    modifier: Modifier = Modifier,
    vm: HomeViewModel = hiltViewModel(),
) {
    val o by vm.overview.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val alerts by vm.alerts.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Row(Modifier.padding(top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            LwMark(size = 34.dp)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onToggleHide) { Icon(if (hideAmounts) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, contentDescription = if (hideAmounts) "Show amounts" else "Hide amounts") }
            IconButton(onClick = onAssistant) { Icon(Icons.Outlined.AutoAwesome, contentDescription = "Ask LW") }
        }
        val ov = o
        if (ov == null) { Spacer(Modifier.height(200.dp)); return@Column }

        SafeToSpendCard(ov)
        alerts.take(3).forEach { AlertCard(it, onDismiss = { vm.dismiss(it.id) }) }

        if (ov.upcomingBills.isNotEmpty()) {
            SectionHeader("Coming up")
            LwCard {
                ov.upcomingBills.take(4).forEachIndexed { i, b ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(b.name, style = MaterialTheme.typography.bodyLarge)
                            Text(Format.day(b.due), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        MoneyText(b.amount, showFraction = false)
                    }
                }
                Text("All bills", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp).clickable(onClick = onBills))
            }
        }

        SectionHeader("Net worth")
        LwCard {
            Row(Modifier.fillMaxWidth().clickable(onClick = onAccounts), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MoneyText(ov.netWorth.net, style = MoneyType.large, showFraction = false)
                    Text("Across ${ov.netWorth.accounts.size} accounts", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Owe", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MoneyText(ov.netWorth.liabilities, style = MaterialTheme.typography.bodyMedium, showFraction = false)
                }
            }
        }

        if (ov.plans.isNotEmpty()) {
            SectionHeader("Goals")
            LwCard {
                ov.plans.take(3).forEachIndexed { i, p ->
                    if (i > 0) Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth().clickable { onGoal(p.goal.id) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        val frac = if (p.adjustedTarget.minor > 0) p.saved.minor.toFloat() / p.adjustedTarget.minor else 0f
                        ProgressRing(frac, size = 40.dp, stroke = 5.dp)
                        Column(Modifier.weight(1f)) {
                            Text(p.goal.name, style = MaterialTheme.typography.titleSmall)
                            Text(p.feasibility.name.lowercase().replace('_', ' ').replaceFirstChar(Char::titlecase), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        MoneyText(p.remaining, style = MaterialTheme.typography.bodyMedium, showFraction = false)
                    }
                }
            }
        }

        SectionHeader("Recent")
        if (recent.isEmpty()) {
            LwCard { EmptyState(Icons.Outlined.Sms, "No transactions yet", "Allow SMS access in Settings, or add one from Activity. Nothing ever leaves this phone.") }
        } else {
            LwCard {
                recent.forEach { r -> TransactionListItem(r, onClick = { onOpenTransaction(r.txn.id) }, horizontalPadding = 0.dp) }
                Text("See all", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp).clickable(onClick = onSeeAll))
            }
        }
        Spacer(Modifier.height(24.dp + app.localwealth.ui.common.LocalBottomInset.current))
    }
}

@Composable
private fun SafeToSpendCard(o: Overview) {
    val s = o.safeToSpend
    LwCard(Modifier.padding(top = 8.dp)) {
        Text("Safe to spend today", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MoneyText(s.perDay, style = MoneyType.hero, showFraction = false)
        Text(
            if (s.overspent) "You've spent past this month's plan. Bills and goals are still set aside."
            else "${s.daysLeft} days until ${Format.day(o.cycle.endInclusive.plusDays(1))} · " +
                app.localwealth.core.model.MoneyFormatter.format(s.remainingThisCycle, showFraction = false) + " left to spend",
            style = MaterialTheme.typography.bodySmall, color = if (s.overspent) LwColors.Red else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        val spentFrac = if (s.income.minor > 0) s.spent.minor.toFloat() / (s.income.minor - s.bills.minor - s.goals.minor - s.buffer.minor).coerceAtLeast(1) else 0f
        ThinProgress(spentFrac, warn = true)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth()) {
            Stat("Income", s.income, Modifier.weight(1f))
            Stat("Spent", s.spent, Modifier.weight(1f))
            Stat("Bills due", s.bills, Modifier.weight(1f))
            Stat("To goals", s.goals, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Stat(label: String, m: app.localwealth.core.model.Money, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MoneyText(m, style = MaterialTheme.typography.bodySmall, showFraction = false)
    }
}

@Composable
private fun AlertCard(a: AlertEntity, onDismiss: () -> Unit) {
    val text = runCatching { Json.parseToJsonElement(a.payloadJson).jsonObject["text"]?.jsonPrimitive?.content }.getOrNull() ?: return
    LwCard(Modifier.padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.WarningAmber, null, tint = LwColors.Amber)
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "Dismiss") }
        }
    }
}
