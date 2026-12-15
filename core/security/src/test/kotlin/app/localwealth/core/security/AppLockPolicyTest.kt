package app.localwealth.core.security

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLockPolicyTest {
    private var clock = 0L
    private val policy = AppLockPolicy(now = { clock })

    @Test fun `starts locked and unlocks after auth`() {
        assertEquals(LockState.LOCKED, policy.state.value)
        policy.onAuthenticated()
        assertEquals(LockState.UNLOCKED, policy.state.value)
    }

    @Test fun `short trip to background stays unlocked`() {
        policy.configure(enabled = true, lockAfterSeconds = 30)
        policy.onAuthenticated()
        policy.onBackground(); clock += 10_000; policy.onForeground()
        assertEquals(LockState.UNLOCKED, policy.state.value)
    }

    @Test fun `long trip to background locks`() {
        policy.configure(enabled = true, lockAfterSeconds = 30)
        policy.onAuthenticated()
        policy.onBackground(); clock += 30_000; policy.onForeground()
        assertEquals(LockState.LOCKED, policy.state.value)
    }

    @Test fun `disabling the lock unlocks and never relocks`() {
        policy.configure(enabled = false, lockAfterSeconds = 0)
        assertEquals(LockState.UNLOCKED, policy.state.value)
        policy.onBackground(); clock += 999_999; policy.onForeground()
        policy.lockNow()
        assertEquals(LockState.UNLOCKED, policy.state.value)
    }
}
