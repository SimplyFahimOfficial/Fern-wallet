package com.fernwallet.wallet

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.model.TransactionType
import com.fernwallet.navigation.DisclaimerScreen
import com.fernwallet.navigation.EditTransactionScreen
import com.fernwallet.navigation.MainScreen
import com.fernwallet.navigation.Navigation
import com.fernwallet.navigation.RestoredNavigation
import com.fernwallet.navigation.ScreenViewModelStores
import com.fernwallet.navigation.SettingsScreen
import com.fernwallet.wallet.domain.deprecated.logic.notification.PlannedPaymentActions
import com.fernwallet.wallet.domain.deprecated.logic.notification.PlannedPaymentReminders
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
        viewModel = newViewModel()
    }

    private fun newViewModel() =
        RootViewModel(
            fernContext = mockk(relaxed = true),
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
            handledIntents = listOf(RootViewModel.intentFingerprint(launchIntent)),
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
        navigation.currentScreen shouldBe com.fernwallet.navigation.OnboardingScreen
        stores.saveAll().keySet().size shouldBe 0
    }

    @Test
    fun `an unaccepted disclaimer still goes first`() {
        disclaimer = false
        val launch = addTransaction(TransactionType.EXPENSE)

        start(launch, saved(launch))

        navigation.currentScreen shouldBe DisclaimerScreen
    }

    // --- handled intents: onNewIntent, queued startup intents, bounded fingerprints ---

    private fun waitForIdle() = Thread.sleep(300)

    // start() works on the IO dispatcher: let it finish.
    private fun awaitScreen() = Thread.sleep(800)

    @Test
    fun `an intent that came through onNewIntent is remembered, so a restart does not run it again`() {
        val launch = addTransaction(TransactionType.EXPENSE)
        val tap = addTransaction(TransactionType.INCOME)
        start(launch, null)
        unlock()

        viewModel.onNewIntent(tap)
        waitForIdle()
        navigation.currentScreen shouldBe EditTransactionScreen(null, TransactionType.INCOME)
        val seen = viewModel.handledIntents()
        seen.contains(RootViewModel.intentFingerprint(launch)) shouldBe true
        seen.contains(RootViewModel.intentFingerprint(tap)) shouldBe true

        // The process dies; the system hands the same tap back as the Activity's intent.
        val second = newViewModel()
        val saved = RestoredNavigation(navigation.saveState()!!, null, seen, stores)
        second.offerRestoredState(saved)
        second.start(false, tap)
        awaitScreen()
        navigation.currentScreen shouldBe EditTransactionScreen(null, TransactionType.INCOME)
        navigation.back()
        // The restored stack is [launch editor, tap editor]: nothing was opened a second time on top.
        navigation.currentScreen shouldBe EditTransactionScreen(null, TransactionType.EXPENSE)
    }

    @Test
    fun `a genuinely new intent after a restart is still handled`() {
        val old = addTransaction(TransactionType.INCOME)
        val new = addTransaction(TransactionType.TRANSFER)
        val saved = saved(old)

        start(new, saved)

        navigation.currentScreen shouldBe EditTransactionScreen(null, TransactionType.TRANSFER)
    }

    @Test
    fun `intents that arrive during start-up are handled in order, once, and remembered`() {
        val launch = addTransaction(TransactionType.EXPENSE)
        val first = addTransaction(TransactionType.INCOME)
        val second = addTransaction(TransactionType.TRANSFER)

        viewModel.onNewIntent(first) // queued: the first start has not finished
        viewModel.onNewIntent(second)
        start(launch, null)
        waitForIdle()

        // Both were handled, the later one on top.
        navigation.currentScreen shouldBe EditTransactionScreen(null, TransactionType.TRANSFER)
        navigation.back()
        navigation.currentScreen shouldBe EditTransactionScreen(null, TransactionType.INCOME)
        viewModel.handledIntents().containsAll(
            listOf(launch, first, second).map(RootViewModel.Companion::intentFingerprint)
        ) shouldBe true
    }

    @Test
    fun `an intent only brought to the front from recents does not act`() {
        start(addTransaction(TransactionType.EXPENSE), null)
        val before = navigation.currentEntry

        viewModel.onNewIntent(
            addTransaction(TransactionType.INCOME).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        )
        waitForIdle()

        navigation.currentEntry shouldBe before
    }

    @Test
    fun `the fingerprint is short, ignores everything it does not validate, and survives hostile extras`() {
        val plain = addTransaction(TransactionType.EXPENSE)
        val withJunk = addTransaction(TransactionType.EXPENSE)
            .putExtra("junk", "x".repeat(5_000_000))
            .putExtra("more", ByteArray(2_000_000))
            .putExtra(PlannedPaymentReminders.EXTRA_ACTION, "not-an-action")
            .putExtra(PlannedPaymentReminders.EXTRA_ID, "not-a-uuid")

        RootViewModel.intentFingerprint(withJunk) shouldBe RootViewModel.intentFingerprint(plain)

        val hugeAction = Intent("a".repeat(1_000_000))
        (RootViewModel.intentFingerprint(hugeAction).length < 250) shouldBe true

        val hugeType = Intent().putExtra(RootViewModel.EXTRA_ADD_TRANSACTION_TYPE, "T".repeat(5_000_000))
        RootViewModel.intentFingerprint(hugeType) shouldBe RootViewModel.intentFingerprint(Intent())

        val button = payButton()
        RootViewModel.intentFingerprint(button).contains(paymentId.toString()) shouldBe true
        (RootViewModel.intentFingerprint(button).length < 250) shouldBe true
    }

    @Test
    fun `extras that fail to unparcel give a fingerprint instead of a crash`() {
        val malformed = mockk<Intent> {
            every { action } throws RuntimeException("bad parcel")
            every { getStringExtra(any()) } throws RuntimeException("bad parcel")
        }

        RootViewModel.intentFingerprint(malformed) shouldBe "||"
    }
}
