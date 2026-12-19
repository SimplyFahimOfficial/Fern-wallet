package com.fernwallet.wallet

import android.os.SystemClock
import com.fernwallet.base.legacy.SharedPrefs
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Before
import org.junit.Test

/** SEC-01: one authentication request at a time, and only a pending one can be answered. */
class AuthenticationRequestsTest {
    private val prefs = mockk<SharedPrefs>(relaxed = true) {
        every { appLockEnabled() } returns true
        every { getInt(any(), any()) } returns 60
    }

    @Before
    fun clock() {
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } returns 1_000L
    }

    @After
    fun release() = unmockkStatic(SystemClock::class)

    private val viewModel = RootViewModel(
        fernContext = mockk(relaxed = true),
        nav = mockk(relaxed = true),
        settingsDao = mockk(relaxed = true),
        sharedPrefs = prefs,
        transactionReminderLogic = mockk(relaxed = true),
        migrationsManager = mockk(relaxed = true),
        legalRepo = mockk(relaxed = true),
        creditCardReminderScheduler = mockk(relaxed = true),
        appearanceDataSource = mockk(relaxed = true),
        logoutLogic = mockk(relaxed = true),
        cardNotifications = mockk(relaxed = true),
        plannedPayments = mockk(relaxed = true),
    )

    @Test
    fun `the lock screen's prompt can't overlap a pending Settings request, and the result runs only that action`() {
        val ran = mutableListOf<String>()
        viewModel.onAuthenticationStarted { ran += "settings" } shouldBe true

        viewModel.onAuthenticationStarted { ran += "lock screen" } shouldBe false
        viewModel.onAuthenticated()

        ran shouldBe listOf("settings")
        viewModel.onAuthenticated() // a duplicate or stale callback
        ran shouldBe listOf("settings")
    }

    @Test
    fun `a late result after its request ended authorizes nothing`() {
        val ran = mutableListOf<String>()
        viewModel.onAuthenticationStarted { ran += "old" } shouldBe true
        viewModel.onAuthenticationFailed() // cancelled, or the grace timer gave up

        viewModel.onAuthenticated() // the old prompt's late success
        ran shouldBe emptyList()
        viewModel.onAuthenticationStarted { ran += "new" } shouldBe true // its own result runs it, once
        viewModel.onAuthenticated()

        ran shouldBe listOf("new")
    }

    @Test
    fun `a lost request's closed prompt can't authorize the next request`() {
        val ran = mutableListOf<String>()
        viewModel.onAuthenticationStarted { ran += "lost" } shouldBe true
        viewModel.endLostRequest() // grace timer: result never came, prompt closed

        viewModel.onAuthenticationStarted { ran += "next" } shouldBe false // waits for the old prompt to report back
        viewModel.onAuthenticated() // the old prompt's late success
        ran shouldBe emptyList()

        viewModel.onCancelAcknowledged() shouldBe true // its cancel error arrives: ignored by the Activity
        viewModel.onAuthenticationStarted { ran += "next" } shouldBe true
        viewModel.onAuthenticated()
        ran shouldBe listOf("next")
    }

    @Test
    fun `a finished request makes room for the next`() {
        viewModel.onAuthenticationStarted {} shouldBe true
        viewModel.onAuthenticated()
        viewModel.onAuthenticationStarted {} shouldBe true
    }
}
