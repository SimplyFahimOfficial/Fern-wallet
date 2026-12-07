package com.ivy.base.security

/**
 * When the app lock takes effect (SEC-01). Measured with a monotonic clock (`elapsedRealtime`), so
 * a frozen, cached or killed process can't outlast the timeout: what counts is the time since the
 * app was last left, not a counter that has to keep running.
 *
 * A new process, or a new ViewModel, starts locked (the caller seeds the state); this class only
 * decides when a running app locks again.
 */
class LockPolicy(private val now: () -> Long) {
    private var leftAt: Long? = null

    /** The app went out of sight. Not for configuration changes: the user never left. */
    fun onLeft() {
        leftAt = now()
    }

    /** A successful authentication starts a fresh session (the device-credential screen counts as leaving). */
    fun onAuthenticated() {
        leftAt = null
    }

    /** The app is back in front. True if it must show the lock screen now. */
    fun shouldLockOnReturn(lockEnabled: Boolean, timeoutMillis: Long): Boolean {
        val left = leftAt ?: return false
        leftAt = null
        // A clock that went backwards can't happen with elapsedRealtime; if it ever does, lock.
        val away = now() - left
        return lockEnabled && (away >= timeoutMillis || away < 0)
    }

    companion object {
        /** "Lock after" choices, in seconds: immediately, 1 minute (the old fixed value), 5 minutes. */
        val TimeoutOptions = listOf(0, 60, 300)
        const val DefaultTimeoutSeconds = 60
    }
}
