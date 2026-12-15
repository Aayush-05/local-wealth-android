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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.localwealth.core.data.Corrections
import app.localwealth.core.database.dao.AccountDao
import app.localwealth.core.database.dao.CategoryDao
import app.localwealth.core.database.toModel
import app.localwealth.core.model.Account
import app.localwealth.core.model.CategoryType
import app.localwealth.core.model.Channel
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import app.localwealth.core.model.Transaction
import app.localwealth.core.ui.Format
import app.localwealth.core.ui.component.SectionHeader
import app.localwealth.ui.common.CategoryPickerSheet
import app.localwealth.ui.common.LwTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import javax.inject.Inject

@HiltViewModel
class AddTransactionViewModel @Inject constructor(
    private val corrections: Corrections,
    accountDao: AccountDao,
    categoryDao: CategoryDao,
) : ViewModel() {
    val accounts = accountDao.observeActive().map { l -> l.map { it.toModel() } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val categories = categoryDao.observeAll().map { l -> l.map { it.toModel() } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun save(amount: Money, direction: Direction, accountId: Long?, categoryId: Long?, date: LocalDate, note: String, then: () -> Unit) = viewModelScope.launch {
        val account = accountId ?: corrections.cashAccountId()
        val at = if (date == LocalDate.now(Format.zone)) Instant.now() else date.atTime(LocalTime.NOON).atZone(Format.zone).toInstant()
        corrections.addManual(
            Transaction(accountId = account, amount = amount, direction = direction, occurredAt = at, channel = if (accountId == null) Channel.CASH else Channel.OTHER,
                categoryId = categoryId, note = note.ifBlank { null }),
        )
        then()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionScreen(onBack: () -> Unit, vm: AddTransactionViewModel = hiltViewModel()) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    var amountText by rememberSaveable { mutableStateOf("") }
    var direction by rememberSaveable { mutableStateOf(Direction.DEBIT) }
    var accountId by rememberSaveable { mutableStateOf<Long?>(null) }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(LocalDate.now(Format.zone)) }
    var picking by remember { mutableStateOf(false) }
    var pickingDate by remember { mutableStateOf(false) }
    val amount = Money.parse(amountText)

    Scaffold(topBar = { LwTopBar("Add transaction", onBack = onBack) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                listOf(Direction.DEBIT to "Expense", Direction.CREDIT to "Income").forEachIndexed { i, (d, label) ->
                    SegmentedButton(selected = direction == d, onClick = { direction = d; categoryId = null }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                }
            }
            OutlinedTextField(
                amountText, { amountText = it.filter { c -> c.isDigit() || c == '.' } },
                label = { Text("Amount (₹)") }, singleLine = true, shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            )
            SectionHeader("Category")
            Text(
                categories.firstOrNull { it.id == categoryId }?.name ?: "Choose…",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth().clickable { picking = true }.padding(vertical = 8.dp),
            )
            SectionHeader("Paid from")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = accountId == null, onClick = { accountId = null }, label = { Text("Cash") })
            }
            accounts.filter { it.type.name != "CASH" }.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { a: Account -> FilterChip(selected = accountId == a.id, onClick = { accountId = a.id }, label = { Text(a.displayName + (a.maskedNumber?.let { " ··$it" } ?: "")) }) }
                }
            }
            SectionHeader("Date")
            Text(Format.day(date), style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth().clickable { pickingDate = true }.padding(vertical = 8.dp))
            OutlinedTextField(note, { note = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), shape = MaterialTheme.shapes.medium)
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = { vm.save(amount!!, direction, accountId, categoryId, date, note, onBack) },
                enabled = amount != null && !amount.isZero,
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = MaterialTheme.shapes.medium,
            ) { Text("Save") }
            Spacer(Modifier.height(32.dp))
        }
    }
    if (picking) CategoryPickerSheet(categories, if (direction == Direction.CREDIT) CategoryType.INCOME else CategoryType.EXPENSE, null, { picking = false }) { id, _ -> categoryId = id; picking = false }
    if (pickingDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = { TextButton(onClick = {
                state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                pickingDate = false
            }) { Text("OK") } },
        ) { DatePicker(state) }
    }
}
