package app.localwealth.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.localwealth.AppPreferences
import app.localwealth.AppPrefs
import app.localwealth.ai.ModelManager
import app.localwealth.ai.AiStatus
import app.localwealth.core.data.BackupManager
import app.localwealth.core.database.dao.RawMessageDao
import app.localwealth.core.security.BackupCrypto
import app.localwealth.core.security.SecuritySettings
import app.localwealth.core.security.SecuritySettingsRepository
import app.localwealth.ingest.IngestState
import app.localwealth.ingest.work.IngestScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repo: SecuritySettingsRepository,
    private val prefs: AppPrefs,
    private val scheduler: IngestScheduler,
    private val ingestState: IngestState,
    private val rawDao: RawMessageDao,
    private val models: ModelManager,
    private val backups: BackupManager,
) : ViewModel() {
    val settings: StateFlow<SecuritySettings> = repo.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SecuritySettings())
    val app: StateFlow<AppPreferences> = prefs.prefs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppPreferences())
    val ai: StateFlow<AiStatus> = models.status
    /** One-line results shown as a snackbar. */
    val message = MutableStateFlow<String?>(null)
    /** Set after a restore: the app has to restart to open the restored data. */
    val restartNeeded = MutableStateFlow(false)

    init { viewModelScope.launch { models.refresh() } }

    fun setAppLock(v: Boolean) = viewModelScope.launch { repo.setAppLock(v) }
    fun setLockAfter(s: Int) = viewModelScope.launch { repo.setLockAfter(s) }
    fun setSecureScreen(v: Boolean) = viewModelScope.launch { repo.setSecureScreen(v) }
    fun setHideAmounts(v: Boolean) = viewModelScope.launch { repo.setHideAmounts(v) }
    fun setSalaryDay(d: Int) = viewModelScope.launch { prefs.setSalaryDay(d) }
    fun setDigest(v: Boolean) = viewModelScope.launch { prefs.setWeeklyDigest(v) }
    fun setTheme(mode: Int) = viewModelScope.launch { prefs.setTheme(mode) }

    fun rescan() = viewModelScope.launch {
        ingestState.resetCheckpoint(); scheduler.startBackfill()
        message.value = "Re-reading your messages in the background"
    }

    fun purge() = viewModelScope.launch {
        val n = rawDao.purgeParsedBodies()
        message.value = "Removed the original text of $n messages"
    }

    fun refreshAi() = viewModelScope.launch { models.refresh() }
    fun confirmMobileDownload(launcher: androidx.activity.result.ActivityResultLauncher<androidx.activity.result.IntentSenderRequest>) = models.confirmMobileDownload(launcher)
    fun downloadSystemModel() = models.downloadSystemModel()
    fun importModel(uri: Uri) = viewModelScope.launch {
        message.value = "Copying model…"
        message.value = if (models.importModel(uri)) "Model ready" else "That file isn't a supported model"
    }
    fun deleteModel() = viewModelScope.launch { models.deleteImportedModel(); message.value = "Model file removed" }

    fun backup(uri: Uri, password: String) = viewModelScope.launch {
        message.value = runCatching { backups.export(uri, password.toCharArray()) }.fold({ "Backup saved" }, { "Backup failed: ${it.message}" })
    }

    fun restore(uri: Uri, password: String) = viewModelScope.launch {
        runCatching { backups.restore(uri, password.toCharArray()) }.fold(
            { restartNeeded.value = true },
            { message.value = when (it) { is BackupCrypto.WrongPassword -> "Wrong password"; is BackupCrypto.NotABackup -> "That isn't an LW backup"; else -> "Restore failed" } },
        )
    }
}
