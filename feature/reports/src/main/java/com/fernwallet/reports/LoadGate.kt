package com.fernwallet.reports

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * One token per request and one overlay flag, both guarded by [lock]. Only the newest request owns the overlay:
 * an older request that ends (done, cancelled or failed) never clears it, and the newest always does.
 */
internal class LoadGate {
    private val lock = Any()
    private var latest = 0
    var loading by mutableStateOf(false)
        private set

    /** Starts a request: [onStart] runs under the lock, atomically with taking the token and showing the overlay. */
    fun begin(onStart: () -> Unit = {}): Int = synchronized(lock) {
        onStart()
        loading = true
        ++latest
    }

    fun isCurrent(token: Int): Boolean = synchronized(lock) { token == latest }

    /** Runs [block] under the lock only if [token] is still the newest; true when it ran. */
    fun ifCurrent(token: Int, block: () -> Unit): Boolean = synchronized(lock) {
        (token == latest).also { if (it) block() }
    }

    /** Ends a request. A superseded one leaves the overlay to the newer request. */
    fun end(token: Int): Unit = synchronized(lock) { if (token == latest) loading = false }

    /** Ends the overlay for the newest request without a replacement, e.g. when there is nothing to load. */
    suspend inline fun <T> track(token: Int, block: () -> T): T = try {
        block()
    } finally {
        end(token)
    }
}
