package app.localwealth.ui.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.localwealth.AppPreferences
import app.localwealth.BuildConfig
import app.localwealth.ai.AiRole
import app.localwealth.ai.NanoState
import app.localwealth.ai.PackState
import app.localwealth.ai.describe
import app.localwealth.core.ui.component.LwCard
import app.localwealth.core.ui.component.SectionHeader
import app.localwealth.core.ui.theme.LwColors
import app.localwealth.ui.common.LocalBottomInset
import app.localwealth.ui.common.ScreenTitle
import java.time.LocalDate
import kotlin.system.exitProcess

private val lockOptions = listOf(0 to "Instantly", 30 to "30 sec", 60 to "1 min", 300 to "5 min")

@Composable
fun SettingsScreen(onImport: () -> Unit, onSplits: () -> Unit, onAccounts: () -> Unit, modifier: Modifier = Modifier, vm: SettingsViewModel = hiltViewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val app by vm.app.collectAsStateWithLifecycle()
    val ai by vm.ai.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val restart by vm.restartNeeded.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(msg) { msg?.let { snack.showSnackbar(it); vm.message.value = null } }

    var passwordFor by remember { mutableStateOf<Pair<String, android.net.Uri>?>(null) }
    var confirmPurge by remember { mutableStateOf(false) }
    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> uri?.let { passwordFor = "backup" to it } }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { passwordFor = "restore" to it } }
    val pickModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importModel) }
    val confirmDownload = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { vm.refreshAi() }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            ScreenTitle("Settings")

            SectionHeader("Your money")
            LwCard {
                Link("Accounts", "Rename, hide or mark accounts you only track", onAccounts)
                Divider()
                Link("Import a statement", "PDF or CSV from your bank, or scan a paper bill", onImport)
                Divider()
                Link("Split bills", "Who owes you, and how much", onSplits)
                Divider()
                Text("Salary day: ${if (app.salaryDay == 0) "automatic" else "${app.salaryDay}"}", style = MaterialTheme.typography.titleMedium)
                Text("Your money month runs from one salary to the next", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(app.salaryDay.toFloat(), { vm.setSalaryDay(it.toInt()) }, valueRange = 0f..28f, steps = 27)
                Divider()
                ToggleRow("Weekly summary", "A short note every Sunday evening", app.weeklyDigest, vm::setDigest)
            }

            SectionHeader("Security")
            LwCard {
                ToggleRow("App lock", "Fingerprint, face or screen lock to open LW", s.appLockEnabled, vm::setAppLock)
                if (s.appLockEnabled) {
                    Spacer(Modifier.height(12.dp))
                    Text("Lock after leaving the app", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        lockOptions.forEachIndexed { i, (seconds, label) ->
                            SegmentedButton(selected = s.lockAfterSeconds == seconds, onClick = { vm.setLockAfter(seconds) }, shape = SegmentedButtonDefaults.itemShape(i, lockOptions.size)) {
                                Text(label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                Divider()
                ToggleRow("Block screenshots", "Also hides LW in the recent apps view", s.secureScreen, vm::setSecureScreen)
            }

            SectionHeader("Appearance")
            LwCard {
                val modes = listOf(AppPreferences.THEME_LIGHT to "Light", AppPreferences.THEME_DARK to "Dark", AppPreferences.THEME_SYSTEM to "System")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { i, (mode, label) ->
                        SegmentedButton(selected = app.theme == mode, onClick = { vm.setTheme(mode) }, shape = SegmentedButtonDefaults.itemShape(i, modes.size)) {
                            Text(label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            SectionHeader("Privacy")
            LwCard {
                ToggleRow("Hide amounts", "Show ₹•••• everywhere until you turn this off", s.hideAmounts, vm::setHideAmounts)
                Divider()
                Link("Read all messages again", "Useful after an update that understands more banks", vm::rescan)
                Divider()
                Link("Delete original message text", "Keeps the transactions, removes the SMS text LW stored", { confirmPurge = true })
            }

            SectionHeader("On-device AI")
            LwCard {
                describe(ai).forEachIndexed { i, row ->
                    if (i > 0) Divider()
                    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(row.job, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text(row.model, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (row.detail.isNotEmpty()) Text(row.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                when (val n = ai.nano) {
                    NanoState.Downloadable -> { Divider(); Link("Download Gemini Nano", "Android downloads it once, about 1–3 GB. Wi-Fi recommended.", vm::downloadSystemModel) }
                    is NanoState.Downloading -> { Divider(); Link("Downloading Gemini Nano… ${n.percent}%", "Android's AICore is downloading it", {}) }
                    else -> Unit
                }
                if (ai.packs.values.any { it == PackState.NeedsConfirmation }) {
                    Divider(); Link("Download on mobile data", "Google Play asks you first", { vm.confirmMobileDownload(confirmDownload) })
                }
                // Builds installed outside Google Play get no model packs; a model file can stand in for testing.
                if (ai.packs[AiRole.ASSISTANT] == PackState.Unavailable && ai.nano != NanoState.Ready) {
                    if (ai.imported == null) { Divider(); Link("Use a model file", "Pick a Gemma .task file you already have", { pickModel.launch(arrayOf("*/*")) }) }
                    else { Divider(); Link("Remove model file", "Frees up storage", vm::deleteModel) }
                }
            }
            Text(
                "Every model runs on this phone. Google Play or Android downloads them; LW itself has no internet access.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )

            SectionHeader("Backup")
            LwCard {
                Link("Back up", "An encrypted file, saved wherever you choose", { createBackup.launch("lw-backup-${LocalDate.now()}.lwbk") })
                Divider()
                Link("Restore", "Replaces everything on this phone with a backup", { openBackup.launch(arrayOf("*/*")) })
            }

            SectionHeader("About")
            LwCard {
                Text("No internet permission", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "LW can't connect to the internet. Your messages, transactions and goals are stored encrypted on this phone and never leave it.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Divider()
                Text("LW is for tracking and planning. It isn't investment, tax or legal advice.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(24.dp + LocalBottomInset.current))
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBottomInset.current))
    }

    passwordFor?.let { (kind, uri) ->
        var pw by remember { mutableStateOf("") }
        var pw2 by remember { mutableStateOf("") }
        val creating = kind == "backup"
        AlertDialog(
            onDismissRequest = { passwordFor = null },
            title = { Text(if (creating) "Set a backup password" else "Backup password") },
            text = {
                Column {
                    if (creating) Text("You'll need it to restore. LW can't recover it if you forget.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(pw, { pw = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.padding(top = 8.dp))
                    if (creating) OutlinedTextField(pw2, { pw2 = it }, label = { Text("Repeat password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { if (creating) vm.backup(uri, pw) else vm.restore(uri, pw); passwordFor = null },
                    enabled = if (creating) pw.length >= 8 && pw == pw2 else pw.isNotEmpty(),
                ) { Text(if (creating) "Save backup" else "Restore") }
            },
            dismissButton = { TextButton(onClick = { passwordFor = null }) { Text("Cancel") } },
        )
    }
    if (confirmPurge) AlertDialog(
        onDismissRequest = { confirmPurge = false }, title = { Text("Delete message text?") },
        text = { Text("Your transactions stay. LW won't be able to re-read these messages later, and this can't be undone.") },
        confirmButton = { TextButton(onClick = { vm.purge(); confirmPurge = false }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmPurge = false }) { Text("Cancel") } },
    )
    if (restart) AlertDialog(
        onDismissRequest = {}, title = { Text("Backup restored") }, text = { Text("LW will close. Open it again to see your restored data.") },
        confirmButton = {
            TextButton(onClick = {
                context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { context.startActivity(Intent.makeRestartActivityTask(it.component)) }
                exitProcess(0)
            }) { Text("OK") }
        },
    )
}

@Composable
private fun Link(title: String, subtitle: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = LwColors.Green, checkedThumbColor = LwColors.White))
    }
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
