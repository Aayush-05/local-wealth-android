package app.localwealth.core.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class LockState { LOCKED, UNLOCKED }

/**
 * Pure lock policy: decides when the UI must be locked. Driven by process lifecycle events and a
 * clock so it can be unit tested without Android.
 */
class AppLockPolicy(
    private val now: () -> Long = System::currentTimeMillis,
    initiallyEnabled: Boolean = true,
) {
    private var enabled = initiallyEnabled
    private var lockAfterMs = 30_000L
    private var backgroundedAt: Long? = null
    private val _state = MutableStateFlow(if (initiallyEnabled) LockState.LOCKED else LockState.UNLOCKED)
    val state: StateFlow<LockState> = _state.asStateFlow()

    fun configure(enabled: Boolean, lockAfterSeconds: Int) {
        this.enabled = enabled
        lockAfterMs = lockAfterSeconds * 1000L
        if (!enabled) _state.value = LockState.UNLOCKED
    }

    fun onBackground() { backgroundedAt = now() }

    fun onForeground() {
        val since = backgroundedAt ?: return
        backgroundedAt = null
        if (enabled && now() - since >= lockAfterMs) _state.value = LockState.LOCKED
    }

    fun onAuthenticated() { _state.value = LockState.UNLOCKED }

    fun lockNow() { if (enabled) _state.value = LockState.LOCKED }
}
