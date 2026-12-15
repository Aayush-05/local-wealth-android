package app.localwealth.ui.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import app.localwealth.core.security.AuthAvailability
import app.localwealth.core.security.AuthResult
import app.localwealth.core.security.BiometricAuthenticator
import app.localwealth.core.ui.component.LwMark

@Composable
fun LockScreen(activity: FragmentActivity, onUnlocked: () -> Unit) {
    val availability = remember { BiometricAuthenticator.availability(activity) }
    var message by remember { mutableStateOf<String?>(null) }

    val prompt = {
        BiometricAuthenticator.authenticate(activity, "Unlock Local Wealth", null) { result ->
            when (result) {
                AuthResult.Success -> onUnlocked()
                AuthResult.Cancelled -> message = null
                is AuthResult.Error -> message = result.message
            }
        }
    }

    // Without a screen lock on the device there is nothing to verify against: open the app and
    // tell the user why it isn't protected.
    LaunchedEffect(availability) {
        if (availability == AuthAvailability.AVAILABLE) prompt() else onUnlocked()
    }

    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LwMark(size = 88.dp)
            Spacer(Modifier.height(28.dp))
            Text("Local Wealth is locked", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                message ?: "Your finances stay on this phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))
            Button(
                onClick = prompt,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = MaterialTheme.shapes.medium,
            ) { Text("Unlock", modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) }
        }
    }
}
