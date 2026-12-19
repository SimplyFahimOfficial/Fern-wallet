package com.fernwallet.base.security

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
    private var requestId = 0
    private var cancelUntil = 0L

    /** The app came back while a prompt was open and its result hasn't arrived yet. */
    val awaitingResult: Boolean get() = returnedWhileAuthenticating

    // A successful prompt opened from the unlocked app (the Settings toggle): its write of the lock
    // setting is expected. Used up by the next lock-setting change, cleared when the app is left.
    private var authorizedLockChange = false

    /** Out of sight since [onLeft] and not yet checked by the return ([shouldLockOnReturn]) or a new session. */
    val isAway: Boolean get() = leftAt != null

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
    fun onAuthenticationStarted(): Int {
        authStartedAt = now()
        returnedWhileAuthenticating = false
        return ++requestId
    }

    /** Whether request [id] is still the one waiting for a result (a newer one, or its end, replaces it). */
    fun isPending(id: Int): Boolean = id == requestId && authStartedAt != null

    /**
     * Whether a result that just arrived belongs to a request still waiting for it. One that arrives
     * after the request ended or went stale (lost, timed out, replaced) must not unlock anything.
     */
    fun resultAccepted(): Boolean {
        val started = authStartedAt
        // While the prompt we closed may still deliver a result, nothing counts.
        return !cancelInFlight && started != null && now() - started in 0 until MAX_PENDING_MILLIS
    }

    /**
     * We closed the prompt of a lost request. Until it acknowledges (with an error), or a short time
     * passes, nothing it delivers counts and no new request starts, so an earlier prompt's late
     * result can never authorize a newer request.
     */
    fun onPromptCancelled() {
        cancelUntil = now() + CANCEL_ACK_MILLIS
    }

    val cancelInFlight: Boolean get() = now() < cancelUntil

    /** The closed prompt reported back. True if that was the acknowledgement we were waiting for. */
    fun onCancelAcknowledged(): Boolean = cancelInFlight.also { cancelUntil = 0L }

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
        returnedWhileAuthenticating = authenticating && left != null
        // Back from the credential screen with the result not here yet: the time away still counts,
        // so an expired session locks at once instead of showing content until the result comes. The
        // departure is kept then; a genuine success still clears it and unlocks.
        if (left != null && !authenticating) leftAt = null
        // A clock that went backwards can't happen with elapsedRealtime; if it ever does, lock.
        val away = left?.let { now() - it }
        return lockEnabled && away != null && (away >= timeoutMillis || away < 0)
    }

    companion object {
        /** "Lock after" choices, in seconds: immediately, 1 minute (the old fixed value), 5 minutes. */
        val TimeoutOptions = listOf(0, 60, 300)
        const val DefaultTimeoutSeconds = 60

        /** Longest a prompt (including typing a PIN on the device-credential screen) is waited for. */
        const val MAX_PENDING_MILLIS = 5 * 60_000L

        /** How long a closed prompt may take to report back before it is considered gone. */
        const val CANCEL_ACK_MILLIS = 2_000L
    }
}
