package app.localwealth.ui.imports

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.localwealth.core.data.Corrections
import app.localwealth.core.database.dao.AccountDao
import app.localwealth.core.database.toModel
import app.localwealth.core.model.Account
import app.localwealth.core.model.Channel
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Transaction
import app.localwealth.core.ui.Format
import app.localwealth.core.ui.component.LwCard
import app.localwealth.core.ui.component.MoneyText
import app.localwealth.core.ui.component.SectionHeader
import app.localwealth.importer.ImportPreview
import app.localwealth.importer.ImportService
import app.localwealth.ui.common.LwTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

sealed interface ImportUi {
    data object Idle : ImportUi
    data object Working : ImportUi
    data class Password(val uri: Uri, val wrong: Boolean) : ImportUi
    data class Preview(val preview: ImportPreview.Rows) : ImportUi
    data class Done(val text: String) : ImportUi
    data class Error(val text: String) : ImportUi
}

@HiltViewModel
class ImportViewModel @Inject constructor(private val service: ImportService, private val corrections: Corrections, accountDao: AccountDao) : ViewModel() {
    val ui = MutableStateFlow<ImportUi>(ImportUi.Idle)
    val accounts = accountDao.observeActive().map { l -> l.map { it.toModel() }.filter { !it.type.isLiability || it.type.name == "CREDIT_CARD" } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun open(uri: Uri, password: String? = null) = viewModelScope.launch {
        ui.value = ImportUi.Working
        ui.value = when (val p = service.read(uri, password)) {
            is ImportPreview.Rows -> ImportUi.Preview(p)
            ImportPreview.NeedsPassword -> ImportUi.Password(uri, wrong = password != null)
            is ImportPreview.Failed -> ImportUi.Error(p.reason)
        }
    }

    fun commit(preview: ImportPreview.Rows, account: Account?) = viewModelScope.launch {
        ui.value = ImportUi.Working
        val r = service.commit(preview.rows, preview.source, account)
        ui.value = ImportUi.Done("Added ${r.created} transactions. ${r.merged} were already here from your messages${if (r.skipped > 0) ", ${r.skipped} skipped" else ""}.")
    }

    fun scan(uri: Uri) = viewModelScope.launch {
        ui.value = ImportUi.Working
        val r = runCatching { service.scanReceipt(uri) }.getOrNull()
        if (r?.total == null) { ui.value = ImportUi.Error("Couldn't find a total on that bill. Try a sharper photo, or add it by hand."); return@launch }
        corrections.addManual(
            Transaction(
                accountId = corrections.cashAccountId(), amount = r.total!!, direction = Direction.DEBIT, channel = Channel.CASH,
                occurredAt = (r.date ?: LocalDate.now(Format.zone)).atTime(12, 0).atZone(Format.zone).toInstant(),
                counterpartyRaw = r.merchant, note = "Scanned bill",
            ),
        )
        ui.value = ImportUi.Done("Added ${r.merchant ?: "the bill"} as a cash payment. Change the category or account from Activity.")
    }

    fun reset() { ui.value = ImportUi.Idle }
}

@Composable
fun ImportScreen(onBack: () -> Unit, vm: ImportViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> vm.open(u) } }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(vm::scan) }
    Scaffold(topBar = { LwTopBar("Import", onBack = onBack) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 20.dp)) {
            when (val u = ui) {
                ImportUi.Idle -> {
                    LwCard {
                        Text("Bank statement", style = MaterialTheme.typography.titleMedium)
                        Text("PDF or CSV. Fills gaps from before LW was installed. Anything already read from your messages is merged, not doubled.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = { pickFile.launch(arrayOf("application/pdf", "text/*", "application/vnd.ms-excel", "text/comma-separated-values")) }, modifier = Modifier.padding(top = 12.dp)) { Text("Choose file") }
                    }
                    LwCard(Modifier.padding(top = 12.dp)) {
                        Text("Paper bill", style = MaterialTheme.typography.titleMedium)
                        Text("Pick a photo of a bill. LW reads the total on the phone and adds it as a cash payment.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.padding(top = 12.dp)) { Text("Choose photo") }
                    }
                }
                ImportUi.Working -> Text("Reading…", modifier = Modifier.padding(top = 24.dp))
                is ImportUi.Password -> {
                    var pw by remember { mutableStateOf("") }
                    Text(if (u.wrong) "That password didn't work." else "This statement is password-protected. Banks usually use part of your name and date of birth.",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 16.dp))
                    OutlinedTextField(pw, { pw = it }, label = { Text("PDF password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                    Button(onClick = { vm.open(u.uri, pw) }, enabled = pw.isNotEmpty(), modifier = Modifier.padding(top = 12.dp)) { Text("Open") }
                }
                is ImportUi.Preview -> {
                    var account by remember { mutableStateOf<Account?>(accounts.firstOrNull()) }
                    val rows = u.preview.rows
                    Text("${rows.size} transactions, ${Format.date(rows.minOf { it.date })} to ${Format.date(rows.maxOf { it.date })}",
                        style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                    SectionHeader("Which account is this?")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        accounts.take(3).forEach { a -> FilterChip(account?.id == a.id, { account = a }, { Text(a.displayName) }) }
                        FilterChip(account == null, { account = null }, { Text("New") })
                    }
                    LazyColumn(Modifier.weight(1f).padding(top = 8.dp)) {
                        items(rows.take(200)) { r ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(r.description, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                    Text(Format.date(r.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                MoneyText(if (r.direction == Direction.CREDIT) r.amount else -r.amount, colorBySign = true)
                            }
                        }
                    }
                    Button(onClick = { vm.commit(u.preview, account) }, modifier = Modifier.fillMaxWidth().height(52.dp).padding(bottom = 8.dp)) { Text("Add ${rows.size} transactions") }
                }
                is ImportUi.Done -> {
                    Text(u.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 24.dp))
                    Button(onClick = onBack, modifier = Modifier.padding(top = 16.dp)) { Text("Done") }
                }
                is ImportUi.Error -> {
                    Text(u.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 24.dp))
                    OutlinedButton(onClick = vm::reset, modifier = Modifier.padding(top = 16.dp)) { Text("Try another") }
                }
            }
        }
    }
}
