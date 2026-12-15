package app.localwealth.ui.splits

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.localwealth.core.database.dao.BillSplitDao
import app.localwealth.core.database.dao.TransactionQueryDao
import app.localwealth.core.database.entity.BillSplitEntity
import app.localwealth.core.model.Money
import app.localwealth.core.ui.Format
import app.localwealth.core.ui.component.EmptyState
import app.localwealth.core.ui.component.LwCard
import app.localwealth.core.ui.component.MoneyText
import app.localwealth.core.ui.component.SectionHeader
import app.localwealth.core.ui.theme.MoneyType
import app.localwealth.ui.common.LwTopBar
import app.localwealth.ui.common.title
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject

@Serializable data class ShareJson(val person: String, val amountMinor: Long, val settled: Boolean = false)

private val json = Json { ignoreUnknownKeys = true }
internal fun decode(s: String): List<ShareJson> = runCatching { json.decodeFromString<List<ShareJson>>(s) }.getOrDefault(emptyList())

/** Splits [total] into [n] near-equal parts; the first parts absorb the leftover paise. */
internal fun equalShares(total: Long, n: Int): List<Long> = List(n) { i -> total / n + if (i < total % n) 1 else 0 }

@HiltViewModel
class SplitViewModel @Inject constructor(handle: SavedStateHandle, queries: TransactionQueryDao, private val dao: BillSplitDao) : ViewModel() {
    val id: Long = checkNotNull(handle.get<Long>("id"))
    val row = queries.observeRow(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    suspend fun existing(): List<ShareJson> = dao.forTransaction(id)?.let { decode(it.sharesJson) }.orEmpty()

    fun save(shares: List<ShareJson>, then: () -> Unit) = viewModelScope.launch {
        val old = dao.forTransaction(id)
        if (shares.isEmpty()) dao.delete(id) else dao.upsert(BillSplitEntity(old?.id ?: 0, id, json.encodeToString(shares)))
        then()
    }
}

@Composable
fun SplitScreen(onBack: () -> Unit, vm: SplitViewModel = hiltViewModel()) {
    val row by vm.row.collectAsStateWithLifecycle()
    val people = remember { mutableStateListOf<ShareJson>() }
    var includeMe by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { people.addAll(vm.existing()) }
    Scaffold(topBar = { LwTopBar("Split bill", onBack = onBack) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val r = row ?: return@Scaffold
        val total = r.txn.amountMinor
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            LwCard {
                Text(r.title(), style = MaterialTheme.typography.titleMedium)
                MoneyText(Money(total), style = MoneyType.large)
                Text(Format.dateTime(r.txn.occurredAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SectionHeader("Split equally with")
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.weight(1f))
                TextButton(onClick = { people += ShareJson(name.trim(), 0); name = "" }, enabled = name.isNotBlank()) { Text("Add") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(includeMe, { includeMe = it }); Text("Include me") }
            if (people.isNotEmpty()) {
                val parts = equalShares(total, people.size + if (includeMe) 1 else 0)
                LwCard {
                    people.forEachIndexed { i, p ->
                        if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(p.settled, { people[i] = p.copy(settled = it) })
                            Text(p.person, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            MoneyText(Money(parts[i]))
                            IconButton(onClick = { people.removeAt(i) }) { Icon(Icons.Outlined.Close, "Remove ${p.person}") }
                        }
                    }
                    Text("Tick when someone has paid you back.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = { vm.save(people.mapIndexed { i, p -> p.copy(amountMinor = parts[i]) }, onBack) }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp).height(52.dp)) { Text("Save split") }
            }
            if (people.isEmpty()) OutlinedButton(onClick = { vm.save(emptyList(), onBack) }, modifier = Modifier.padding(top = 16.dp)) { Text("Remove split") }
            Spacer(Modifier.height(24.dp))
        }
    }
}

data class Owed(val person: String, val total: Money, val items: List<Pair<Long, Money>>)

@HiltViewModel
class SplitsOverviewViewModel @Inject constructor(dao: BillSplitDao) : ViewModel() {
    val owed = dao.observeAll().combine(kotlinx.coroutines.flow.flowOf(Unit)) { all, _ ->
        all.flatMap { s -> decode(s.sharesJson).filter { !it.settled }.map { Triple(it.person, s.transactionId, it.amountMinor) } }
            .groupBy { it.first.lowercase() }
            .map { (_, l) -> Owed(l.first().first, Money(l.sumOf { it.third }), l.map { it.second to Money(it.third) }) }
            .sortedByDescending { it.total.minor }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun SplitsOverviewScreen(onBack: () -> Unit, onOpen: (Long) -> Unit, vm: SplitsOverviewViewModel = hiltViewModel()) {
    val owed by vm.owed.collectAsStateWithLifecycle()
    Scaffold(topBar = { LwTopBar("Split bills", onBack = onBack) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val o = owed ?: return@Scaffold
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            if (o.isEmpty()) { EmptyState(Icons.Outlined.Group, "Nobody owes you", "Open any payment and choose \"Split with friends\"."); return@Column }
            LwCard {
                Text("Owed to you", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MoneyText(Money(o.sumOf { it.total.minor }), style = MoneyType.hero, showFraction = false)
            }
            SectionHeader("People")
            LwCard {
                o.forEachIndexed { i, p ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().clickable { onOpen(p.items.first().first) }, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.person, style = MaterialTheme.typography.bodyLarge)
                            Text("${p.items.size} ${if (p.items.size == 1) "bill" else "bills"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        MoneyText(p.total, showFraction = false)
                    }
                }
            }
        }
    }
}
