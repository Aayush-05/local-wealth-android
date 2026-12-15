package app.localwealth.ui.accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.localwealth.core.data.AccountBalance
import app.localwealth.core.data.AccountBalances
import app.localwealth.core.data.Corrections
import app.localwealth.core.data.NetWorth
import app.localwealth.core.database.dao.TransactionQueryDao
import app.localwealth.core.ui.Format
import app.localwealth.core.ui.component.LwCard
import app.localwealth.core.ui.component.MoneyText
import app.localwealth.core.ui.component.SectionHeader
import app.localwealth.core.ui.theme.MoneyType
import app.localwealth.ui.common.LwTopBar
import app.localwealth.ui.common.TransactionListItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountsViewModel @Inject constructor(balances: AccountBalances) : ViewModel() {
    val netWorth: StateFlow<NetWorth?> = balances.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun AccountsScreen(onBack: () -> Unit, onOpen: (Long) -> Unit, vm: AccountsViewModel = hiltViewModel()) {
    val nw by vm.netWorth.collectAsStateWithLifecycle()
    Scaffold(topBar = { LwTopBar("Accounts", onBack = onBack) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val n = nw ?: return@Scaffold
        LazyColumn(Modifier.fillMaxSize().padding(pad).padding(horizontal = 20.dp)) {
            item {
                LwCard {
                    Text("Net worth", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MoneyText(n.net, style = MoneyType.hero, showFraction = false)
                    Row(Modifier.padding(top = 8.dp)) {
                        Column(Modifier.weight(1f)) { Text("You have", style = MaterialTheme.typography.labelSmall); MoneyText(n.assets, showFraction = false) }
                        Column(Modifier.weight(1f)) { Text("You owe", style = MaterialTheme.typography.labelSmall); MoneyText(n.liabilities, showFraction = false) }
                    }
                    Text("Investments are tracked at what you put in. LW can't fetch live prices without the internet.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
                }
            }
            n.accounts.groupBy { it.account.type.isLiability }.toSortedMap().forEach { (liability, list) ->
                item { SectionHeader(if (liability) "Cards & loans" else "Money") }
                item {
                    LwCard {
                        list.forEachIndexed { i, b ->
                            if (i > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            AccountLine(b) { onOpen(b.account.id) }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun AccountLine(b: AccountBalance, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(b.account.displayName + (b.account.maskedNumber?.let { " ··$it" } ?: ""), style = MaterialTheme.typography.bodyLarge)
            Text(
                (if (b.reported) "Bank balance" else "Estimated") + (b.asOf?.let { " · ${Format.day(it)}" } ?: "") + if (!b.account.isOwn) " · not mine" else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        MoneyText(b.balance, showFraction = false)
    }
}

@HiltViewModel
class AccountDetailViewModel @Inject constructor(
    handle: SavedStateHandle,
    balances: AccountBalances,
    queries: TransactionQueryDao,
    private val corrections: Corrections,
) : ViewModel() {
    val id: Long = checkNotNull(handle.get<Long>("id"))
    val balance = balances.observe().map { n -> n.accounts.firstOrNull { it.account.id == id } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val rows = queries.observeForAccount(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun rename(name: String) = viewModelScope.launch { corrections.renameAccount(id, name) }
    fun setOwn(own: Boolean) = viewModelScope.launch { corrections.setAccountOwn(id, own) }
}

@Composable
fun AccountDetailScreen(onBack: () -> Unit, onOpenTransaction: (Long) -> Unit, vm: AccountDetailViewModel = hiltViewModel()) {
    val b by vm.balance.collectAsStateWithLifecycle()
    val rows by vm.rows.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf(false) }
    Scaffold(topBar = { LwTopBar(b?.account?.displayName ?: "Account", onBack = onBack) { TextButton(onClick = { renaming = true }) { Text("Rename") } } },
        containerColor = MaterialTheme.colorScheme.background) { pad ->
        val bal = b ?: return@Scaffold
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                LwCard(Modifier.padding(horizontal = 20.dp)) {
                    Text(if (bal.account.type.isLiability) "Outstanding" else "Balance", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MoneyText(bal.balance, style = MoneyType.hero, showFraction = false)
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("My account", style = MaterialTheme.typography.titleSmall)
                            Text("Turn off for accounts you only track (e.g. a parent's card)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = bal.account.isOwn, onCheckedChange = vm::setOwn)
                    }
                }
            }
            item { SectionHeader("Transactions", Modifier.padding(horizontal = 20.dp)) }
            items(rows, key = { it.txn.id }) { r -> TransactionListItem(r, onClick = { onOpenTransaction(r.txn.id) }) }
        }
        if (renaming) {
            var name by remember { mutableStateOf(bal.account.displayName) }
            AlertDialog(
                onDismissRequest = { renaming = false }, title = { Text("Rename account") },
                text = { OutlinedTextField(name, { name = it }, singleLine = true) },
                confirmButton = { TextButton(onClick = { vm.rename(name.trim()); renaming = false }, enabled = name.isNotBlank()) { Text("Save") } },
                dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
            )
        }
    }
}
