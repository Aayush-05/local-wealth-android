package app.localwealth.ui.transaction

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
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.localwealth.core.data.Corrections
import app.localwealth.core.database.dao.CategoryDao
import app.localwealth.core.database.dao.RawMessageDao
import app.localwealth.core.database.dao.TransactionQueryDao
import app.localwealth.core.database.dao.TransactionRow
import app.localwealth.core.database.toModel
import app.localwealth.core.model.CategoryType
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import app.localwealth.core.model.TransactionStatus
import app.localwealth.core.ui.Format
import app.localwealth.core.ui.component.CategoryBadge
import app.localwealth.core.ui.component.LwCard
import app.localwealth.core.ui.component.MoneyText
import app.localwealth.core.ui.component.SectionHeader
import app.localwealth.core.ui.theme.MoneyType
import app.localwealth.ui.common.CategoryPickerSheet
import app.localwealth.ui.common.LwTopBar
import app.localwealth.ui.common.title
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TransactionDetailViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val queries: TransactionQueryDao,
    private val rawDao: RawMessageDao,
    private val corrections: Corrections,
    categoryDao: CategoryDao,
) : ViewModel() {
    val id: Long = checkNotNull(handle.get<Long>("id"))
    val row = queries.observeRow(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val categories = categoryDao.observeAll().map { l -> l.map { it.toModel() } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val sources = MutableStateFlow<List<String>>(emptyList())

    init {
        viewModelScope.launch { sources.value = rawDao.byIds(queries.sourceIds(id)).map { "${it.sender ?: "?"}: ${it.body}" } }
    }

    fun setCategory(categoryId: Long, all: Boolean) = viewModelScope.launch { corrections.setCategory(id, categoryId, all) }
    fun setTransfer(on: Boolean) = viewModelScope.launch { corrections.markAsTransfer(id, on) }
    fun setNote(note: String) = viewModelScope.launch { corrections.setNote(id, note) }
    fun delete(then: () -> Unit) = viewModelScope.launch { corrections.delete(id); then() }
}

@Composable
fun TransactionDetailScreen(onBack: () -> Unit, onSplit: (Long) -> Unit, vm: TransactionDetailViewModel = hiltViewModel()) {
    val row by vm.row.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val sources by vm.sources.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            LwTopBar("Transaction", onBack = onBack) {
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete") }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        val r = row ?: return@Scaffold
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Header(r)
            SectionHeader("Category")
            LwCard {
                Row(Modifier.fillMaxWidth().clickable { picking = true }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    CategoryBadge(r.categoryIcon)
                    Text(r.categoryName ?: "Choose a category", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Icon(Icons.Outlined.ChevronRight, null)
                }
                HorizontalDivider(Modifier.padding(vertical = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Transfer between my accounts", style = MaterialTheme.typography.titleSmall)
                        Text("Not counted as spending or income", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = r.txn.transferGroupId != null, onCheckedChange = vm::setTransfer)
                }
                if (r.txn.direction == Direction.DEBIT) {
                    HorizontalDivider(Modifier.padding(vertical = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Split with friends", style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth().clickable { onSplit(r.txn.id) })
                }
            }
            SectionHeader("Note")
            var note by rememberSaveable(r.txn.id) { mutableStateOf(r.txn.note.orEmpty()) }
            LaunchedEffect(note) { kotlinx.coroutines.delay(600); if (note != r.txn.note.orEmpty()) vm.setNote(note) }
            OutlinedTextField(note, { note = it }, placeholder = { Text("Add a note") }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium)
            SectionHeader("Details")
            LwCard {
                Detail("When", Format.dateTime(r.txn.occurredAt))
                Detail("Account", r.accountName ?: "Unknown")
                Detail("Method", r.txn.channel.name.lowercase().replaceFirstChar(Char::titlecase).replace("_", " "))
                r.txn.counterpartyRaw?.let { Detail("As written", it) }
                r.txn.refNumber?.let { Detail("Reference", it) }
                if (r.txn.status != TransactionStatus.POSTED) Detail("Status", r.txn.status.name.lowercase())
            }
            if (sources.isNotEmpty()) {
                SectionHeader("Original messages")
                LwCard { sources.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp)) } }
            }
            Spacer(Modifier.height(32.dp))
        }
        if (picking) CategoryPickerSheet(
            categories, if (r.txn.direction == Direction.CREDIT) CategoryType.INCOME else CategoryType.EXPENSE, r.merchantName,
            onDismiss = { picking = false }, onPick = { id, all -> vm.setCategory(id, all); picking = false },
        )
        if (confirmDelete) AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this transaction?") },
            text = { Text("It will be removed from your history and totals. This can't be undone.") },
            confirmButton = { TextButton(onClick = { vm.delete(onBack) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Header(r: TransactionRow) {
    val m = Money(r.txn.amountMinor, r.txn.currency)
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CategoryBadge(r.categoryIcon, size = 56.dp)
        Spacer(Modifier.height(12.dp))
        Text(r.title(), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        MoneyText(if (r.txn.direction == Direction.CREDIT) m else -m, style = MoneyType.hero, signed = r.txn.direction == Direction.CREDIT, colorBySign = true)
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.35f))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.65f))
    }
}
