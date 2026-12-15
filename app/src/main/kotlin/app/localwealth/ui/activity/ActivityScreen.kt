package app.localwealth.ui.activity

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.localwealth.core.database.dao.TransactionQueryDao
import app.localwealth.core.database.dao.TransactionRow
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import app.localwealth.core.model.TransactionStatus
import app.localwealth.core.ui.Format
import app.localwealth.core.ui.component.EmptyState
import app.localwealth.core.ui.component.MoneyText
import app.localwealth.ui.common.ScreenTitle
import app.localwealth.ui.common.TransactionListItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

enum class TxnFilter(val label: String) { ALL("All"), SPENDING("Spending"), INCOME("Income"), REVIEW("Needs review"), UNCATEGORIZED("Uncategorized") }

data class DayGroup(val date: LocalDate, val rows: List<TransactionRow>, val spent: Money)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ActivityViewModel @Inject constructor(private val dao: TransactionQueryDao) : ViewModel() {
    val query = MutableStateFlow("")
    val filter = MutableStateFlow(TxnFilter.ALL)

    val groups: StateFlow<List<DayGroup>?> = combine(query, filter) { q, f -> q.trim() to f }
        .flatMapLatest { (q, f) -> source(q, f) }
        .map { rows ->
            rows.groupBy { Format.localDate(it.txn.occurredAt) }.map { (d, rs) ->
                DayGroup(d, rs, Money(rs.filter { it.txn.direction == Direction.DEBIT && it.txn.transferGroupId == null && it.txn.status == TransactionStatus.POSTED }.sumOf { it.txn.amountMinor }))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun source(q: String, f: TxnFilter): Flow<List<TransactionRow>> {
        val base = when (f) {
            TxnFilter.REVIEW -> dao.observeNeedsReview()
            TxnFilter.UNCATEGORIZED -> dao.observeUncategorized()
            else -> if (q.isNotEmpty()) dao.search(q) else dao.observeRecent(1500)
        }
        return base.map { rows ->
            rows.filter {
                when (f) {
                    TxnFilter.SPENDING -> it.txn.direction == Direction.DEBIT && it.txn.transferGroupId == null
                    TxnFilter.INCOME -> it.txn.direction == Direction.CREDIT && it.txn.transferGroupId == null
                    else -> true
                }
            }.filter { r ->
                // Review/uncategorized lists come unfiltered from the database: apply the search here.
                q.isEmpty() || f !in setOf(TxnFilter.REVIEW, TxnFilter.UNCATEGORIZED) ||
                    listOfNotNull(r.merchantName, r.txn.counterpartyRaw, r.categoryName, r.txn.note).any { it.contains(q, ignoreCase = true) }
            }
        }
    }
}

@Composable
fun ActivityScreen(onOpen: (Long) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier, vm: ActivityViewModel = hiltViewModel()) {
    val groups by vm.groups.collectAsStateWithLifecycle()
    val q by vm.query.collectAsStateWithLifecycle()
    val f by vm.filter.collectAsStateWithLifecycle()
    Box(modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize()) {
            item { ScreenTitle("Activity", Modifier.padding(horizontal = 20.dp)) }
            item {
                OutlinedTextField(
                    value = q, onValueChange = { vm.query.value = it },
                    placeholder = { Text("Search merchants, notes, categories") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    singleLine = true, shape = MaterialTheme.shapes.medium,
                    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                )
            }
            item {
                LazyRow(Modifier.padding(vertical = 10.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    items(TxnFilter.entries) { item -> FilterChip(selected = f == item, onClick = { vm.filter.value = item }, label = { Text(item.label) }) }
                }
            }
            val g = groups
            if (g != null && g.isEmpty()) item {
                EmptyState(Icons.AutoMirrored.Outlined.ReceiptLong, "Nothing here yet", "Transactions from your bank and UPI messages will appear here. You can also add them yourself with +.")
            }
            g?.forEach { day ->
                item(key = "h${day.date}") {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(Format.day(day.date), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        if (!day.spent.isZero) MoneyText(day.spent, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, showFraction = false)
                    }
                }
                items(day.rows, key = { it.txn.id }) { row -> TransactionListItem(row, onClick = { onOpen(row.txn.id) }) }
            }
            item { Spacer(Modifier.height(96.dp + app.localwealth.ui.common.LocalBottomInset.current)) }
        }
        FloatingActionButton(onClick = onAdd, modifier = Modifier.align(Alignment.BottomEnd).padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 20.dp + app.localwealth.ui.common.LocalBottomInset.current), containerColor = MaterialTheme.colorScheme.primary) {
            Icon(Icons.Outlined.Add, contentDescription = "Add transaction")
        }
    }
}
