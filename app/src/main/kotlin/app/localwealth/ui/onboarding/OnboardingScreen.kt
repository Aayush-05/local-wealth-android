package app.localwealth.ui.onboarding

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.localwealth.AppPrefs
import app.localwealth.core.ui.component.LwMark
import app.localwealth.ingest.work.IngestScheduler
import app.localwealth.ingest.work.ScanProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val scheduler: IngestScheduler,
    private val prefs: AppPrefs,
) : ViewModel() {
    val progress: StateFlow<ScanProgress?> = scheduler.backfillProgress.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun startScan() = scheduler.startBackfill()
    fun finish(then: () -> Unit) = viewModelScope.launch { prefs.setOnboardingDone(); then() }
}

@Composable
fun OnboardingScreen(onDone: () -> Unit, vm: OnboardingViewModel = hiltViewModel()) {
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    val progress by vm.progress.collectAsStateWithLifecycle()

    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.READ_SMS] == true) vm.startScan()
        step = 2
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { step = 3 }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        AnimatedContent(step, label = "onboarding") { s ->
            when (s) {
                0 -> Page(
                    icon = null,
                    title = "Your money, on your phone",
                    body = "Local Wealth reads your bank and UPI messages to track spending, bills, cards and goals. " +
                        "Everything is worked out on this phone and stored encrypted here.",
                    bullets = listOf(
                        Icons.Outlined.WifiOff to "No internet permission. LW can't send your data anywhere.",
                        Icons.Outlined.Lock to "Encrypted database, locked with your fingerprint or screen lock.",
                    ),
                    primary = "Get started", onPrimary = { step = 1 },
                )
                1 -> Page(
                    icon = Icons.Outlined.Sms,
                    title = "Read bank messages",
                    // Prominent disclosure for the SMS permission (Play policy).
                    body = "LW needs SMS access to read transaction messages from banks, cards, wallets and UPI. " +
                        "It reads your inbox once to build your history, then each new message as it arrives.\n\n" +
                        "Only financial messages are kept. OTPs and personal chats are skipped. Nothing leaves your phone.",
                    primary = "Allow SMS access",
                    onPrimary = { smsPermission.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)) },
                    secondary = "Not now", onSecondary = { step = 2 },
                )
                2 -> Page(
                    icon = Icons.Outlined.NotificationsActive,
                    title = "Payment notifications (optional)",
                    body = "Allow LW to read notifications from UPI and bank apps like Google Pay, PhonePe and Paytm. " +
                        "It catches payments that don't send an SMS. Other apps' notifications are ignored.",
                    primary = "Open settings",
                    onPrimary = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else step = 3
                    },
                    secondary = "Skip", onSecondary = {
                        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else step = 3
                    },
                )
                else -> ScanPage(progress, onContinue = { vm.finish(onDone) })
            }
        }
    }
}

@Composable
private fun Page(
    icon: ImageVector?, title: String, body: String, primary: String, onPrimary: () -> Unit,
    secondary: String? = null, onSecondary: () -> Unit = {}, bullets: List<Pair<ImageVector, String>> = emptyList(),
) {
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(28.dp)) {
        Spacer(Modifier.weight(1f))
        if (icon == null) LwMark(size = 72.dp) else Icon(icon, null, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(28.dp))
        Text(title, style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(12.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        bullets.forEach { (i, t) ->
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(i, null, modifier = Modifier.size(22.dp))
                Text(t, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.weight(1.2f))
        Button(onClick = onPrimary, modifier = Modifier.fillMaxWidth().height(52.dp), shape = MaterialTheme.shapes.medium) { Text(primary) }
        if (secondary != null) TextButton(onClick = onSecondary, modifier = Modifier.fillMaxWidth()) { Text(secondary) }
    }
}

@Composable
private fun ScanPage(p: ScanProgress?, onContinue: () -> Unit) {
    val running = p?.running == true
    val title = when {
        p == null -> "You're set"
        running && p.phase == "reading" -> "Reading your messages…"
        running -> "Understanding transactions…"
        p.phase == "no-permission" -> "You're set"
        else -> "All done"
    }
    val body = when {
        p == null || p.phase == "no-permission" -> "You can allow SMS access any time in Settings, or add transactions yourself."
        running -> "${p.done} of ${p.total} messages. This runs on your phone and keeps going if you leave this screen."
        else -> "Found ${p.transactions} transactions in ${p.total} messages."
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(28.dp)) {
        Spacer(Modifier.weight(1f))
        LwMark(size = 72.dp)
        Spacer(Modifier.height(28.dp))
        Text(title, style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(12.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (running) {
            Spacer(Modifier.height(20.dp))
            val frac = if (p!!.total > 0) (p.done.toFloat() / p.total).coerceIn(0f, 1f) else 0f
            LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.weight(1.2f))
        Button(onClick = onContinue, modifier = Modifier.fillMaxWidth().height(52.dp), shape = MaterialTheme.shapes.medium) {
            Text(if (running) "Continue in background" else "Open Local Wealth")
        }
    }
}
