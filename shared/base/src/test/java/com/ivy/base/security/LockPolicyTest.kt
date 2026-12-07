package com.ivy.base.security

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
        policy.shouldLockOnReturn(true, 0) shouldBe false // waits for the result
        policy.onAuthenticated()
        policy.shouldLockOnReturn(true, 0) shouldBe false
    }

    @Test
    fun `cancelling the device credential screen after the timeout locks`() {
        policy.onAuthenticationStarted()
        policy.onLeft()
        clock += 61_000
        policy.shouldLockOnReturn(true, 60_000) shouldBe false
        policy.onAuthenticationEnded(true, 60_000) shouldBe true
    }

    @Test
    fun `cancelling the prompt without leaving does not lock`() {
        policy.onAuthenticationStarted()
        policy.onAuthenticationEnded(true, 0) shouldBe false
    }

    @Test
    fun `a clock that went backwards locks`() {
        policy.onLeft()
        clock -= 1
        policy.shouldLockOnReturn(true, 60_000) shouldBe true
    }
}
