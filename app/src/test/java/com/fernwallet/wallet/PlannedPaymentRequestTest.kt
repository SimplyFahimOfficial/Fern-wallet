package com.fernwallet.wallet

import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.wallet.domain.deprecated.logic.notification.PlannedPaymentActions
import com.fernwallet.wallet.domain.deprecated.logic.notification.PlannedPaymentReminders
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** NEW-02: a notification button acts only after the app lock, once, and never for an expired session. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class PlannedPaymentRequestTest {
    private var elapsed = 1_000L
    private val id = UUID.randomUUID()
    private val prefs = mockk<SharedPrefs>(relaxed = true) {
        every { appLockEnabled() } returns true
        every { getInt(SharedPrefs.APP_LOCK_TIMEOUT_SECONDS, any()) } returns 60
        every { getBoolean(SharedPrefs.ONBOARDING_COMPLETED, false) } returns true
    }
    private val actions = mockk<PlannedPaymentActions>(relaxed = true)
    private lateinit var viewModel: RootViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        io.mockk.mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } answers { elapsed }
        viewModel = RootViewModel(
            fernContext = mockk(relaxed = true),
            nav = mockk(relaxed = true),
            settingsDao = mockk(relaxed = true),
            sharedPrefs = prefs,
            transactionReminderLogic = mockk(relaxed = true),
            migrationsManager = mockk(relaxed = true),
            legalRepo = mockk(relaxed = true) { coEvery { isDisclaimerAccepted() } returns true },
            creditCardReminderScheduler = mockk(relaxed = true),
            appearanceDataSource = mockk(relaxed = true),
            logoutLogic = mockk(relaxed = true) { every { state } returns MutableStateFlow(null) },
            cardNotifications = mockk(relaxed = true),
            plannedPayments = actions,
        )
    }

    @After
    fun tearDown() {
        io.mockk.unmockkStatic(SystemClock::class)
        Dispatchers.resetMain()
    }

    private fun button(action: String = "pay") = Intent()
        .putExtra(PlannedPaymentReminders.EXTRA_ACTION, action)
        .putExtra(PlannedPaymentReminders.EXTRA_ID, id.toString())

    private fun authenticate() {
        viewModel.onAuthenticationStarted {}
        viewModel.onAuthenticated()
    }

    @Test
    fun `while the lock screen is up the button waits, and acts once after authentication`() {
        viewModel.lockApp()

        viewModel.acceptPlannedRequest(button())
        coVerify(exactly = 0) { actions.run(any(), any()) }

        authenticate()
        coVerify(exactly = 1) { actions.run("pay", id) }
        authenticate()
        viewModel.onReturned(deviceSecure = true)
        coVerify(exactly = 1) { actions.run("pay", id) }
    }

    @Test
    fun `a cancelled or failed authentication drops the button for good`() {
        viewModel.lockApp()
        viewModel.acceptPlannedRequest(button("skip"))
        viewModel.onAuthenticationStarted {}
        viewModel.onAuthenticationFailed()

        authenticate() // a later, unrelated unlock
        viewModel.onReturned(deviceSecure = true)

        coVerify(exactly = 0) { actions.run(any(), any()) }
    }

    @Test
    fun `a button for the open app acts at once, once, without waiting for any resume`() {
        authenticate() // unlocked, and never left

        viewModel.acceptPlannedRequest(button())
        coVerify(exactly = 1) { actions.run("pay", id) }

        viewModel.onReturned(deviceSecure = true) // an unrelated resume later
        coVerify(exactly = 1) { actions.run(any(), any()) }
    }

    @Test
    fun `a button for an app that was out of sight waits for the return check, then acts once`() {
        authenticate()
        viewModel.onLeft(changingConfigurations = false)
        elapsed += 10_000 // inside the lock timeout

        viewModel.acceptPlannedRequest(button())
        coVerify(exactly = 0) { actions.run(any(), any()) }

        viewModel.onReturned(deviceSecure = true)
        viewModel.onReturned(deviceSecure = true)
        coVerify(exactly = 1) { actions.run("pay", id) }
    }

    @Test
    fun `a session that expired while the app was away locks first, and the button waits for authentication`() {
        authenticate()
        viewModel.onLeft(changingConfigurations = false)
        elapsed += 61_000 // longer than the lock timeout

        viewModel.acceptPlannedRequest(button()) // onNewIntent, before onResume
        viewModel.onReturned(deviceSecure = true)
        coVerify(exactly = 0) { actions.run(any(), any()) }

        authenticate()
        coVerify(exactly = 1) { actions.run("pay", id) }
    }

    @Test
    fun `a button registered after the return check ran is decided by that check's outcome`() {
        authenticate()
        viewModel.onLeft(changingConfigurations = false)
        elapsed += 61_000
        viewModel.onReturned(deviceSecure = true) // onResume came first (the intent was still being checked)
        viewModel.acceptPlannedRequest(button())
        coVerify(exactly = 0) { actions.run(any(), any()) } // expired: locked, so it waits

        authenticate()
        coVerify(exactly = 1) { actions.run("pay", id) }

        viewModel.onLeft(changingConfigurations = false)
        elapsed += 1_000
        viewModel.onReturned(deviceSecure = true) // a valid session this time
        viewModel.acceptPlannedRequest(button("skip"))
        coVerify(exactly = 1) { actions.run("skip", id) }
    }

    @Test
    fun `an intent that isn't a planned-payment button changes nothing`() {
        authenticate()

        viewModel.acceptPlannedRequest(Intent().putExtra(PlannedPaymentReminders.EXTRA_ACTION, "delete"))
        viewModel.acceptPlannedRequest(Intent())
        viewModel.onReturned(deviceSecure = true)

        coVerify(exactly = 0) { actions.run(any(), any()) }
    }
}
