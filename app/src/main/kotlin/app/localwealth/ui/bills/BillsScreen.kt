package app.localwealth.ui.bills

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import app.localwealth.core.database.dao.AccountDao
import app.localwealth.core.database.dao.CardStatementDao
import app.localwealth.core.database.dao.RecurringDao
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import app.localwealth.core.ui.Format
import app.localwealth.core.ui.component.EmptyState
import app.localwealth.core.ui.component.LwCard
import app.localwealth.core.ui.component.MoneyText
import app.localwealth.core.ui.component.SectionHeader
import app.localwealth.core.ui.component.ThinProgress
import app.localwealth.ui.common.LwTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

data class CardDue(val name: String, val total: Money, val minimum: Money, val paid: Money, val due: LocalDate)
data class BillItem(val name: String, val amount: Money, val due: LocalDate, val kind: String)
data class BillsState(val cards: List<CardDue>, val bills: List<BillItem>)

@HiltViewModel
class BillsViewModel @Inject constructor(recurringDao: RecurringDao, statements: CardStatementDao, accounts: AccountDao) : ViewModel() {
    val state = combine(recurringDao.observeActive(), statements.observeLatestPerCard(), accounts.observeAll()) { rec, st, acc ->
        val names = acc.associate { it.id to it.displayName + (it.maskedNumber?.let { n -> " ··$n" } ?: "") }
        BillsState(
            cards = st.map { CardDue(names[it.accountId] ?: "Card", Money(it.totalDueMinor), Money(it.minimumDueMinor), Money(it.paidMinor), it.dueDate) }.sortedBy { it.due },
            bills = rec.filter { it.direction == Direction.DEBIT && it.nextDueOn != null }.map { BillItem(it.name, Money(it.expectedAmountMinor), it.nextDueOn!!, it.kind.name) }.sortedBy { it.due },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun BillsScreen(onBack: () -> Unit, vm: BillsViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    Scaffold(topBar = { LwTopBar("Bills & cards", onBack = onBack) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val st = s ?: return@Scaffold
        LazyColumn(Modifier.fillMaxSize().padding(pad).padding(horizontal = 20.dp)) {
            if (st.cards.isEmpty() && st.bills.isEmpty()) item {
                EmptyState(Icons.Outlined.EventAvailable, "No bills found yet", "LW spots subscriptions, EMIs, rent and card bills once it has seen a couple of months of messages.")
            }
            if (st.cards.isNotEmpty()) {
                item { SectionHeader("Credit cards") }
                items(st.cards) { c ->
                    LwCard(Modifier.padding(bottom = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.name, style = MaterialTheme.typography.titleMedium)
                                Text("Due ${Format.day(c.due)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            MoneyText(c.total, showFraction = false)
                        }
                        Spacer(Modifier.height(10.dp))
                        ThinProgress(if (c.total.minor > 0) c.paid.minor.toFloat() / c.total.minor else 1f)
                        Row(Modifier.padding(top = 6.dp)) {
                            Text("Paid ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            MoneyText(c.paid, style = MaterialTheme.typography.bodySmall, showFraction = false)
                            Spacer(Modifier.weight(1f))
                            Text("Minimum ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            MoneyText(c.minimum, style = MaterialTheme.typography.bodySmall, showFraction = false)
                        }
                    }
                }
            }
            if (st.bills.isNotEmpty()) {
                item { SectionHeader("Recurring bills") }
                item {
                    LwCard {
                        st.bills.forEachIndexed { i, b ->
                            if (i > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(b.name, style = MaterialTheme.typography.bodyLarge)
                                    Text("${Format.day(b.due)} · ${b.kind.lowercase().replaceFirstChar(Char::titlecase)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                MoneyText(b.amount, showFraction = false)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
