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

    // When the prompt opened; null when none is pending. Never trusted for longer than MAX_PENDING_MILLIS,
    // so a prompt that never showed or never answered can't keep the lock off.
    private var authStartedAt: Long? = null
    private var returnedWhileAuthenticating = false

    /** The app came back while a prompt was open and its result hasn't arrived yet. */
    val awaitingResult: Boolean get() = returnedWhileAuthenticating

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
        authStartedAt = now()
        returnedWhileAuthenticating = false
    }

    /** A successful authentication starts a fresh session. */
    fun onAuthenticated(fromUnlockedApp: Boolean = false) {
        authorizedLockChange = fromUnlockedApp
        leftAt = null
        authStartedAt = null
        returnedWhileAuthenticating = false
    }

    /** Cancelled or failed. True if the app must lock now: it came back meanwhile after the timeout. */
    fun onAuthenticationEnded(lockEnabled: Boolean, timeoutMillis: Long): Boolean {
        authStartedAt = null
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
        val started = authStartedAt
        val authenticating = started != null && now() - started in 0 until MAX_PENDING_MILLIS
        if (!authenticating) authStartedAt = null // stale: treated as never answered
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

        /** Longest a prompt (including typing a PIN on the device-credential screen) is waited for. */
        const val MAX_PENDING_MILLIS = 5 * 60_000L
    }
}
