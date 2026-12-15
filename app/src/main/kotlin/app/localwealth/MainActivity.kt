package app.localwealth

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.localwealth.core.security.LockState
import app.localwealth.core.ui.theme.LwTheme
import app.localwealth.ui.LwApp
import app.localwealth.ui.lock.LockScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** FragmentActivity (not ComponentActivity) because BiometricPrompt needs one. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    companion object {
        /** Widgets and shortcuts open a specific screen with this extra. */
        const val EXTRA_ROUTE = "route"
    }

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Secure by default until settings are read, so the first frame never leaks into recents.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        installSplashScreen().setKeepOnScreenCondition { viewModel.settings.value == null || viewModel.appPrefs.value == null }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.settings.filterNotNull().collect { s ->
                    if (s.secureScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val lock by viewModel.lockState.collectAsStateWithLifecycle()
            val prefs by viewModel.appPrefs.collectAsStateWithLifecycle()
            val dark = when (prefs?.theme) {
                AppPreferences.THEME_DARK -> true
                AppPreferences.THEME_SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
                else -> false
            }
            // Status and navigation bar icons follow LW's theme, not the phone's.
            androidx.compose.runtime.LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                val style = if (dark) androidx.activity.SystemBarStyle.dark(t) else androidx.activity.SystemBarStyle.light(t, t)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            LwTheme(darkTheme = dark, hideAmounts = settings?.hideAmounts == true) {
                if (lock == LockState.LOCKED) {
                    LockScreen(activity = this, onUnlocked = viewModel::onAuthenticated)
                } else if (prefs != null) {
                    LwApp(
                        onboardingDone = prefs!!.onboardingDone,
                        hideAmounts = settings?.hideAmounts == true,
                        onToggleHide = viewModel::toggleHideAmounts,
                        startRoute = intent?.getStringExtra(EXTRA_ROUTE),
                    )
                }
            }
        }
    }
}
