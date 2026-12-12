package com.ivy.wallet

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivy.base.legacy.SharedPrefs
import com.ivy.base.model.TransactionType
import com.ivy.navigation.DisclaimerScreen
import com.ivy.navigation.EditTransactionScreen
import com.ivy.navigation.MainScreen
import com.ivy.navigation.Navigation
import com.ivy.navigation.RestoredNavigation
import com.ivy.navigation.ScreenViewModelStores
import com.ivy.navigation.SettingsScreen
import com.ivy.wallet.domain.deprecated.logic.notification.PlannedPaymentActions
import com.ivy.wallet.domain.deprecated.logic.notification.PlannedPaymentReminders
import io.kotest.matchers.shouldBe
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

/**
 * ARCH-03 and NEW-02 against the real `RootViewModel.start`: a restored back stack comes back only
 * for a wallet that may have it, the app still starts locked, and an intent that was already handled
 * (or comes from the recents list) acts no second time, while a new widget, shortcut or notification
 * tap that reached the restored app is handled exactly once.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class RestoreAndIntentTest {
    private val paymentId = UUID.randomUUID()
    private var onboarded = true
    private var disclaimer = true
    private var wiping = false
    private val prefs = mockk<SharedPrefs>(relaxed = true) {
        every { appLockEnabled() } returns true
        every { getInt(SharedPrefs.APP_LOCK_TIMEOUT_SECONDS, any()) } returns 60
        every { getBoolean(SharedPrefs.ONBOARDING_COMPLETED, false) } answers { onboarded }
    }
    private val actions = mockk<PlannedPaymentActions>(relaxed = true)
    private val navigation = Navigation()
    private val stores = ScreenViewModelStores()
    private lateinit var viewModel: RootViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        io.mockk.mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } returns 1_000L
        viewModel = RootViewModel(
            ivyContext = mockk(relaxed = true),
            nav = navigation,
            settingsDao = mockk(relaxed = true),
            sharedPrefs = prefs,
            transactionReminderLogic = mockk(relaxed = true),
            migrationsManager = mockk(relaxed = true),
            legalRepo = mockk(relaxed = true) { coEvery { isDisclaimerAccepted() } answers { disclaimer } },
            creditCardReminderScheduler = mockk(relaxed = true),
            appearanceDataSource = mockk(relaxed = true),
            logoutLogic = mockk(relaxed = true) {
                every { state } answers { MutableStateFlow(if (wiping) mockk(relaxed = true) else null) }
            },
            cardNotifications = mockk(relaxed = true),
            plannedPayments = actions,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        io.mockk.unmockkAll()
    }

    private fun addTransaction(type: TransactionType) =
        Intent().putExtra(RootViewModel.EXTRA_ADD_TRANSACTION_TYPE, type.name)

    private fun payButton() = Intent()
        .putExtra(PlannedPaymentReminders.EXTRA_ACTION, "pay")
        .putExtra(PlannedPaymentReminders.EXTRA_ID, paymentId.toString())

    /** What the previous process saved: Home under Settings, and an entry state for the Settings entry. */
    private fun saved(launchIntent: Intent): RestoredNavigation {
        val before = Navigation()
        before.navigateTo(MainScreen)
        before.navigateTo(SettingsScreen)
        val entries = Bundle().apply { putBundle(before.currentEntry!!.id.toString(), Bundle()) }
        return RestoredNavigation(
            stack = before.saveState()!!,
            entries = entries,
            handledIntent = RootViewModel.intentFingerprint(launchIntent),
            entryStates = stores,
        )
    }

    private fun start(intent: Intent, restored: RestoredNavigation?) {
        viewModel.offerRestoredState(restored)
        viewModel.start(systemDarkMode = false, intent = intent)
        val end = System.nanoTime() + 5_000_000_000L
        while (navigation.currentScreen == null && System.nanoTime() < end) Thread.sleep(10)
        Thread.sleep(100) // the rest of the start-up work
    }

    private fun unlock() {
        viewModel.onAuthenticationStarted {}
        viewModel.onAuthenticated()
    }

    @Test
    fun `a restored back stack comes back, locked, and the launch intent it was started with is not run again`() {
        val launch = addTransaction(TransactionType.EXPENSE)

        start(launch, saved(launch))

        navigation.currentScreen shouldBe SettingsScreen
        navigation.back()
        navigation.currentScreen shouldBe MainScreen
        viewModel.appLocked.value shouldBe true // restoring never unlocks
    }

    @Test
    fun `a new widget tap that reached the restored app opens one editor on top of the restored screens`() {
        val old = addTransaction(TransactionType.EXPENSE)
        val tap = addTransaction(TransactionType.INCOME)

        start(tap, saved(old))

        navigation.currentScreen shouldBe EditTransactionScreen(null, TransactionType.INCOME)
        navigation.back()
        navigation.currentScreen shouldBe SettingsScreen
    }

    @Test
    fun `an intent from the recents list is never run again, restored or not`() {
        val fromHistory = addTransaction(TransactionType.EXPENSE).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

        start(fromHistory, null)

        navigation.currentScreen shouldBe MainScreen
    }

    @Test
    fun `a payment button acts once and only after unlocking, a consumed one never`() {
        val button = payButton()

        // Consumed before the process died: nothing, even after unlocking.
        start(button, saved(button))
        unlock()
        coVerify(exactly = 0) { actions.run(any(), any()) }
    }

    @Test
    fun `a new payment button on a restored app waits for the lock and acts exactly once`() {
        start(payButton(), saved(addTransaction(TransactionType.EXPENSE)))
        coVerify(exactly = 0) { actions.run(any(), any()) } // locked

        unlock()
        coVerify(exactly = 1) { actions.run("pay", paymentId) }
        unlock()
        viewModel.onReturned(deviceSecure = true)
        coVerify(exactly = 1) { actions.run(any(), any()) }
    }

    @Test
    fun `nothing is restored while a wipe is running, and its entry states are dropped`() {
        wiping = true
        val launch = addTransaction(TransactionType.EXPENSE)
        val restored = saved(launch)

        start(launch, restored)

        navigation.currentScreen shouldBe MainScreen
        stores.saveAll().keySet().size shouldBe 0
    }

    @Test
    fun `a wallet that is no longer onboarded or has no accepted disclaimer ignores the saved stack`() {
        val launch = addTransaction(TransactionType.EXPENSE)
        onboarded = false
        start(launch, saved(launch))
        navigation.currentScreen shouldBe com.ivy.navigation.OnboardingScreen
        stores.saveAll().keySet().size shouldBe 0
    }

    @Test
    fun `an unaccepted disclaimer still goes first`() {
        disclaimer = false
        val launch = addTransaction(TransactionType.EXPENSE)

        start(launch, saved(launch))

        navigation.currentScreen shouldBe DisclaimerScreen
    }
}
