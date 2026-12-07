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
    private var authenticating = false
    private var returnedWhileAuthenticating = false

    // A successful prompt opened from the unlocked app (the Settings toggle): its write of the lock
    // setting is expected. Used up by the next lock-setting change, cleared when the app is left.
    private var authorizedLockChange = false

    /** The app went out of sight. Not for configuration changes: the user never left. */
    fun onLeft() {
        leftAt = now()
        authorizedLockChange = false
    }

    /**
     * The authentication prompt opened. Its device-credential screen is another Activity, so the app
     * "leaves" and "returns" around it, and the result may arrive before or after the return: the
     * return check waits for the result instead of guessing ([onAuthenticated], [onAuthenticationEnded]).
     */
    fun onAuthenticationStarted() {
        authenticating = true
    }

    /** A successful authentication starts a fresh session. */
    fun onAuthenticated(fromUnlockedApp: Boolean = false) {
        authorizedLockChange = fromUnlockedApp
        leftAt = null
        authenticating = false
        returnedWhileAuthenticating = false
    }

    /** Cancelled or failed. True if the app must lock now: it came back meanwhile after the timeout. */
    fun onAuthenticationEnded(lockEnabled: Boolean, timeoutMillis: Long): Boolean {
        authenticating = false
        val returned = returnedWhileAuthenticating
        returnedWhileAuthenticating = false
        return returned && shouldLockOnReturn(lockEnabled, timeoutMillis)
    }

    /**
     * The lock setting changed. True if the app must lock now: the lock was turned on by something
     * other than the authenticated change from the open app (a backup import).
     */
    fun shouldLockOnLockSettingChange(lockEnabled: Boolean): Boolean {
        val authorized = authorizedLockChange
        authorizedLockChange = false
        return lockEnabled && !authorized
    }

    /** The app is back in front. True if it must show the lock screen now. */
    fun shouldLockOnReturn(lockEnabled: Boolean, timeoutMillis: Long): Boolean {
        val left = leftAt
        if (authenticating || left == null) {
            returnedWhileAuthenticating = authenticating && left != null
            return false
        }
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
