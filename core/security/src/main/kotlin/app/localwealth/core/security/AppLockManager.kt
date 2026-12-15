package app.localwealth.core.security

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Wires [AppLockPolicy] to the process lifecycle and the user's security settings. */
@Singleton
class AppLockManager @Inject constructor(
    private val settings: SecuritySettingsRepository,
) : DefaultLifecycleObserver {
    private val policy = AppLockPolicy()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val state: StateFlow<LockState> = policy.state

    /** Call once from Application.onCreate. */
    fun install() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        scope.launch {
            settings.settings.collect { policy.configure(it.appLockEnabled, it.lockAfterSeconds) }
        }
    }

    override fun onStop(owner: LifecycleOwner) = policy.onBackground()
    override fun onStart(owner: LifecycleOwner) = policy.onForeground()

    fun onAuthenticated() = policy.onAuthenticated()
    fun lockNow() = policy.lockNow()
}
