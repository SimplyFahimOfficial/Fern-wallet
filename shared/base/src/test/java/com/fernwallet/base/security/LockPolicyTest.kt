package com.fernwallet.base.security

import io.kotest.matchers.shouldBe
import org.junit.Test

class LockPolicyTest {
    private var clock = 1_000L
    private val policy = LockPolicy { clock }

    private fun leaveFor(millis: Long, timeout: Long = 60_000, enabled: Boolean = true): Boolean {
        policy.onLeft()
        clock += millis
        return policy.shouldLockOnReturn(enabled, timeout)
    }

    @Test
    fun `locks exactly at the timeout, not a millisecond before`() {
        leaveFor(59_999) shouldBe false
        leaveFor(60_000) shouldBe true
    }

    @Test
    fun `immediately means any time away, even none`() {
        leaveFor(0, timeout = 0) shouldBe true
    }

    @Test
    fun `a disabled lock never locks`() {
        leaveFor(10 * 60_000, enabled = false) shouldBe false
    }

    @Test
    fun `returning without having left does not lock`() {
        policy.shouldLockOnReturn(true, 0) shouldBe false
    }

    @Test
    fun `each return uses its own departure`() {
        leaveFor(61_000) shouldBe true
        policy.shouldLockOnReturn(true, 60_000) shouldBe false
    }

    @Test
    fun `authenticating while away (device credential screen) starts a fresh session`() {
        policy.onAuthenticationStarted()
        policy.onLeft()
        clock += 120_000
        policy.onAuthenticated()
        policy.shouldLockOnReturn(true, 0) shouldBe false
    }

    @Test
    fun `a result that arrives after the return still counts, without locking first`() {
        policy.onAuthenticationStarted()
        policy.onLeft()
        clock += 120_000
        policy.shouldLockOnReturn(true, 0) shouldBe true // expired: locked now, not after a grace period
        policy.resultAccepted() shouldBe true
        policy.onAuthenticated() // a genuine late success still unlocks
        policy.shouldLockOnReturn(true, 0) shouldBe false
    }

    @Test
    fun `cancelling the device credential screen after the timeout locks`() {
        policy.onAuthenticationStarted()
        policy.onLeft()
        clock += 61_000
        policy.shouldLockOnReturn(true, 60_000) shouldBe true
        policy.onAuthenticationEnded(true, 60_000) shouldBe true
    }

    @Test
    fun `a prompt whose result never arrives can't keep the lock off`() {
        policy.onAuthenticationStarted() // shown, then lost: no success, no error
        policy.onLeft()
        clock += LockPolicy.MAX_PENDING_MILLIS
        policy.shouldLockOnReturn(true, 60_000) shouldBe true
    }

    @Test
    fun `after a lost result, later trips away lock as usual`() {
        policy.onAuthenticationStarted()
        clock += LockPolicy.MAX_PENDING_MILLIS
        leaveFor(61_000) shouldBe true
    }

    @Test
    fun `a return while the result is missing is reported, and ending it applies the timeout`() {
        policy.onAuthenticationStarted()
        policy.onLeft()
        clock += 61_000
        policy.shouldLockOnReturn(true, 60_000) shouldBe true
        policy.awaitingResult shouldBe true
        policy.onAuthenticationEnded(true, 60_000) shouldBe true // what the grace timer does
        policy.awaitingResult shouldBe false
    }

    @Test
    fun `a pending prompt within the timeout does not lock on return`() {
        policy.onAuthenticationStarted()
        policy.onLeft()
        clock += 5_000
        policy.shouldLockOnReturn(true, 60_000) shouldBe false
    }

    @Test
    fun `a result after its request ended is rejected`() {
        policy.onAuthenticationStarted()
        policy.resultAccepted() shouldBe true
        policy.onAuthenticationEnded(true, 60_000) // the grace timer gave up
        policy.resultAccepted() shouldBe false
        policy.onAuthenticationStarted()
        clock += LockPolicy.MAX_PENDING_MILLIS
        policy.resultAccepted() shouldBe false // stale
    }

    @Test
    fun `a closed prompt's late result counts for nothing until it has acknowledged`() {
        policy.onAuthenticationStarted()
        policy.onAuthenticationEnded(true, 60_000) // the lost request ends...
        policy.onPromptCancelled() // ...and its prompt is closed
        policy.onAuthenticationStarted()

        policy.resultAccepted() shouldBe false // the old prompt's late success can't authorize the new request
        policy.onCancelAcknowledged() shouldBe true
        policy.resultAccepted() shouldBe true
        policy.onCancelAcknowledged() shouldBe false // a later, genuine error is not swallowed
    }

    @Test
    fun `a prompt that never acknowledges its cancel stops blocking after a moment`() {
        policy.onPromptCancelled()
        policy.cancelInFlight shouldBe true
        clock += LockPolicy.CANCEL_ACK_MILLIS
        policy.cancelInFlight shouldBe false
    }

    @Test
    fun `a timer for an earlier request can't end a newer one`() {
        val first = policy.onAuthenticationStarted()
        policy.onAuthenticationEnded(true, 0)
        val second = policy.onAuthenticationStarted()
        policy.isPending(first) shouldBe false
        policy.isPending(second) shouldBe true
    }

    @Test
    fun `cancelling the prompt without leaving does not lock`() {
        policy.onAuthenticationStarted()
        policy.onAuthenticationEnded(true, 0) shouldBe false
    }

    @Test
    fun `turning the lock on after authenticating in the open app does not lock again`() {
        policy.onAuthenticated(fromUnlockedApp = true)
        policy.shouldLockOnLockSettingChange(lockEnabled = true) shouldBe false
    }

    @Test
    fun `the authorization covers one change only`() {
        policy.onAuthenticated(fromUnlockedApp = true)
        policy.shouldLockOnLockSettingChange(lockEnabled = false) // turned off
        policy.shouldLockOnLockSettingChange(lockEnabled = true) shouldBe true // then a backup turns it on
    }

    @Test
    fun `leaving the app drops an unused authorization`() {
        policy.onAuthenticated(fromUnlockedApp = true)
        policy.onLeft()
        policy.shouldLockOnLockSettingChange(lockEnabled = true) shouldBe true
    }

    @Test
    fun `the lock turned on without authenticating locks, and unlocking at the lock screen doesn't authorize`() {
        policy.shouldLockOnLockSettingChange(lockEnabled = true) shouldBe true
        policy.onAuthenticated()
        policy.shouldLockOnLockSettingChange(lockEnabled = true) shouldBe true
        policy.shouldLockOnLockSettingChange(lockEnabled = false) shouldBe false
    }

    @Test
    fun `a clock that went backwards locks`() {
        policy.onLeft()
        clock -= 1
        policy.shouldLockOnReturn(true, 60_000) shouldBe true
    }
}
