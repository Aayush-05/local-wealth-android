package app.localwealth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.localwealth.core.security.AppLockManager
import app.localwealth.core.security.LockState
import app.localwealth.core.security.SecuritySettings
import app.localwealth.core.security.SecuritySettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val appLock: AppLockManager,
    private val settingsRepository: SecuritySettingsRepository,
    appPrefs: AppPrefs,
    scheduler: app.localwealth.ingest.work.IngestScheduler,
) : ViewModel() {
    val lockState: StateFlow<LockState> = appLock.state

    /** Null until the first read from disk, so the splash screen can wait for it. */
    val settings: StateFlow<SecuritySettings?> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val appPrefs: StateFlow<AppPreferences?> = appPrefs.prefs.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        scheduler.schedulePeriodic()
        // Catch up on anything that arrived while the app wasn't running (OEM battery savers can drop SMS broadcasts).
        scheduler.processNow()
        scheduler.categorizeSoon()
        // Keep the weekly digest in step with its setting and with privacy mode.
        viewModelScope.launch {
            combine(appPrefs.prefs, settingsRepository.settings) { p, s -> p.weeklyDigest to s.hideAmounts }
                .distinctUntilChanged().collect { (on, hide) -> scheduler.setWeeklyDigest(on, hide) }
        }
    }

    fun onAuthenticated() = appLock.onAuthenticated()

    fun toggleHideAmounts() = viewModelScope.launch { settingsRepository.setHideAmounts(settings.value?.hideAmounts != true) }
}
