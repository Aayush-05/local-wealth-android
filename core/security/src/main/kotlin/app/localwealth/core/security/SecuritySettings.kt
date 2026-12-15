package app.localwealth.core.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class SecuritySettings(
    val appLockEnabled: Boolean = true,
    /** Re-lock after the app has been in the background this long. 0 = immediately. */
    val lockAfterSeconds: Int = 30,
    /** FLAG_SECURE: no screenshots, blank preview in recents. */
    val secureScreen: Boolean = true,
    /** Privacy mode: amounts show as ₹•••• until revealed. */
    val hideAmounts: Boolean = false,
)

private val Context.securityStore: DataStore<Preferences> by preferencesDataStore(name = "security")

@Singleton
class SecuritySettingsRepository @Inject constructor(@param:ApplicationContext private val context: Context) {
    private object Keys {
        val appLock = booleanPreferencesKey("app_lock")
        val lockAfter = intPreferencesKey("lock_after_s")
        val secureScreen = booleanPreferencesKey("secure_screen")
        val hideAmounts = booleanPreferencesKey("hide_amounts")
    }

    val settings: Flow<SecuritySettings> = context.securityStore.data.map { p ->
        val d = SecuritySettings()
        SecuritySettings(
            appLockEnabled = p[Keys.appLock] ?: d.appLockEnabled,
            lockAfterSeconds = p[Keys.lockAfter] ?: d.lockAfterSeconds,
            secureScreen = p[Keys.secureScreen] ?: d.secureScreen,
            hideAmounts = p[Keys.hideAmounts] ?: d.hideAmounts,
        )
    }

    suspend fun setAppLock(enabled: Boolean) { context.securityStore.edit { it[Keys.appLock] = enabled } }
    suspend fun setLockAfter(seconds: Int) { context.securityStore.edit { it[Keys.lockAfter] = seconds.coerceAtLeast(0) } }
    suspend fun setSecureScreen(enabled: Boolean) { context.securityStore.edit { it[Keys.secureScreen] = enabled } }
    suspend fun setHideAmounts(enabled: Boolean) { context.securityStore.edit { it[Keys.hideAmounts] = enabled } }
}
