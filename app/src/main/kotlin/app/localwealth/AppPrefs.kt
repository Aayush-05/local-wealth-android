package app.localwealth

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.appStore by preferencesDataStore(name = "app")

data class AppPreferences(
    val onboardingDone: Boolean = false,
    /** Day of month salary usually arrives; 0 = auto-detect. Defines the "money month". */
    val salaryDay: Int = 0,
    val weeklyDigest: Boolean = true,
    /** 0 = light (default), 1 = dark, 2 = follow the phone. */
    val theme: Int = THEME_LIGHT,
) {
    companion object { const val THEME_LIGHT = 0; const val THEME_DARK = 1; const val THEME_SYSTEM = 2 }
}

@Singleton
class AppPrefs @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val onboarding = booleanPreferencesKey("onboarding_done")
    private val salaryDay = intPreferencesKey("salary_day")
    private val digest = booleanPreferencesKey("weekly_digest")
    private val theme = intPreferencesKey("theme")

    val prefs: Flow<AppPreferences> = context.appStore.data.map {
        AppPreferences(it[onboarding] ?: false, it[salaryDay] ?: 0, it[digest] ?: true, it[theme] ?: AppPreferences.THEME_LIGHT)
    }

    suspend fun setOnboardingDone() { context.appStore.edit { it[onboarding] = true } }
    suspend fun setSalaryDay(day: Int) { context.appStore.edit { it[salaryDay] = day.coerceIn(0, 28) } }
    suspend fun setWeeklyDigest(on: Boolean) { context.appStore.edit { it[digest] = on } }
    suspend fun setTheme(mode: Int) { context.appStore.edit { it[theme] = mode.coerceIn(0, 2) } }
}
