package app.localwealth.ui.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.localwealth.AppPrefs
import app.localwealth.ai.AssistantService
import app.localwealth.core.ui.theme.LocalHideAmounts
import app.localwealth.ui.common.LwTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class Message(val fromUser: Boolean, val text: String, val transactionIds: List<Long> = emptyList())

@HiltViewModel
class AssistantViewModel @Inject constructor(private val assistant: AssistantService, private val prefs: AppPrefs) : ViewModel() {
    val messages = MutableStateFlow(listOf<Message>())
    val busy = MutableStateFlow(false)

    fun ask(q: String) {
        if (q.isBlank() || busy.value) return
        messages.update { it + Message(true, q.trim()) }
        busy.value = true
        viewModelScope.launch {
            val a = runCatching { assistant.ask(q, prefs.prefs.first().salaryDay) }.getOrElse { null }
            messages.update { it + Message(false, a?.text ?: "Something went wrong working that out.", a?.transactionIds.orEmpty()) }
            busy.value = false
        }
    }
}

private val starters = listOf(
    "How much did I spend on food last month?", "Top merchants this month", "Which subscriptions got costlier?",
    "Can I afford a ₹40,000 phone in March?", "Did I spend more this month than last month?",
)

@Composable
fun AssistantScreen(onBack: () -> Unit, onOpenTransaction: (Long) -> Unit, vm: AssistantViewModel = hiltViewModel()) {
    val messages by vm.messages.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()
    val hidden = LocalHideAmounts.current
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) list.animateScrollToItem(messages.lastIndex) }
    Scaffold(topBar = { LwTopBar("Ask LW", onBack = onBack) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (messages.isEmpty()) {
                    item {
                        Text("Ask about your money. Answers are worked out on this phone from your own transactions.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(starters) { s -> SuggestionChip(onClick = { vm.ask(s) }, label = { Text(s) }) }
                }
                items(messages) { m ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
                        Column(
                            Modifier.widthIn(max = 320.dp).background(
                                if (m.fromUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp),
                            ).padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(
                                if (!m.fromUser && hidden) m.text.replace(Regex("₹[0-9,]+(\\.[0-9]+)?"), "₹••••") else m.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (m.fromUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            )
                            if (m.transactionIds.isNotEmpty()) Text("Show transactions", style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(top = 8.dp).clickable { onOpenTransaction(m.transactionIds.first()) })
                        }
                    }
                }
                if (busy) item { Text("Working it out…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    input, { input = it }, placeholder = { Text("Ask a question") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(24.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { vm.ask(input); input = "" }), singleLine = true,
                )
                IconButton(onClick = { vm.ask(input); input = "" }, enabled = input.isNotBlank() && !busy) { Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Send") }
            }
        }
    }
}
