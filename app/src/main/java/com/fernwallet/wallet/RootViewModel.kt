package com.fernwallet.wallet

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.legacy.refreshWidget
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.security.LockPolicy
import android.os.SystemClock
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.datasource.AppearanceDataSource
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.design.system.appearance.decodeAppearance
import com.fernwallet.data.repository.LegalRepository
import com.fernwallet.frp.test.TestIdlingResource
import com.fernwallet.legacy.FernWalletCtx
import com.fernwallet.legacy.LogoutLogic
import com.fernwallet.legacy.WipeState
import com.fernwallet.wallet.domain.deprecated.logic.notification.CreditCardNotifications
import com.fernwallet.legacy.utils.ioThread
import com.fernwallet.legacy.utils.readOnly
import com.fernwallet.navigation.DisclaimerScreen
import com.fernwallet.navigation.EditTransactionScreen
import com.fernwallet.navigation.MainScreen
import com.fernwallet.navigation.Navigation
import com.fernwallet.navigation.RestoredNavigation
import com.fernwallet.navigation.OnboardingScreen
import com.fernwallet.wallet.domain.deprecated.logic.notification.CreditCardReminderScheduler
import com.fernwallet.wallet.domain.deprecated.logic.notification.PlannedPaymentActions
import com.fernwallet.wallet.domain.deprecated.logic.notification.PlannedPaymentReminders
import com.fernwallet.wallet.domain.deprecated.logic.notification.TransactionReminderLogic
import com.fernwallet.wallet.migrations.MigrationsManager
import com.fernwallet.widget.balance.WalletBalanceWidgetReceiver
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
@Suppress("LongParameterList", "TooManyFunctions")
class RootViewModel @Inject constructor(
    private val fernContext: FernWalletCtx,
    private val nav: Navigation,
    private val settingsDao: SettingsDao,
    private val sharedPrefs: SharedPrefs,
    private val transactionReminderLogic: TransactionReminderLogic,
    private val migrationsManager: MigrationsManager,
    private val legalRepo: LegalRepository,
    private val creditCardReminderScheduler: CreditCardReminderScheduler,
    private val appearanceDataSource: AppearanceDataSource,
    private val logoutLogic: LogoutLogic,
    private val cardNotifications: CreditCardNotifications,
    private val plannedPayments: PlannedPaymentActions,
) : ViewModel() {

    companion object {
        const val EXTRA_ADD_TRANSACTION_TYPE = "add_transaction_type_extra"
        private const val MILLIS_PER_SECOND = 1000L
        private const val RESULT_GRACE_MILLIS = 3_000L
        private const val TOP_UP_DELAY_MILLIS = 2_000L
        private const val MAX_HANDLED_INTENTS = 16
        private const val MAX_PENDING_INTENTS = 4
        private const val MAX_ACTION_LENGTH = 100

        /**
         * What identifies an intent for "already handled", from the fields the app acts on, each
         * validated: the action (cut at [MAX_ACTION_LENGTH] characters), the requested transaction type
         * (one of the enum's names) and a planned-payment button (the pay or skip action and a UUID).
         * Anything else in the intent, however large or malformed, doesn't count and can't make this
         * long, slow or throw: an exported activity must not trust another app's input.
         */
        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun intentFingerprint(intent: Intent): String {
            val action = try {
                intent.action?.take(MAX_ACTION_LENGTH)
            } catch (e: RuntimeException) {
                null
            }
            val type = requestedTransactionType(intent)?.name
            val button = PlannedPaymentReminders.requestIn(intent)?.let { (what, id) -> "$what:$id" }
            return "${action.orEmpty()}|${type.orEmpty()}|${button.orEmpty()}"
        }

        /**
         * The transaction type an exported entry point asked for, or null. Read as a string only, so a
         * crafted intent can't make the app deserialize objects, and any extras that fail to unparcel
         * count as none (an exported activity must not crash on another app's input).
         */
        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun requestedTransactionType(intent: Intent?): TransactionType? = try {
            intent?.getStringExtra(EXTRA_ADD_TRANSACTION_TYPE)
                ?.let { type -> TransactionType.entries.firstOrNull { it.name == type } }
        } catch (e: RuntimeException) {
            null
        }
    }

    private val lockPolicy = LockPolicy(SystemClock::elapsedRealtime)

    private val _appLocked = MutableStateFlow<Boolean?>(null)
    val appLocked = _appLocked.readOnly()

    // This ViewModel outlives Activity recreation, so start() can run more than once.
    private var initialNavigationDone = false

    /**
     * Called on first composition and again whenever the system dark mode changes (the Activity
     * is recreated for configuration changes and this ViewModel survives it).
     */
    fun start(systemDarkMode: Boolean, intent: Intent) {
        val firstStart = !initialNavigationDone
        initialNavigationDone = true

        viewModelScope.launch {
            TestIdlingResource.increment()

            // "Delete all data" was interrupted: finish it before reading any setting it erases.
            if (firstStart) finishInterruptedWipe()
            // Migrations write data, so they wait for the wipe and don't run while one is unfinished.
            if (firstStart && logoutLogic.state.value == null) {
                launch { migrationsManager.executeMigrations() }
                // FIN-04: recurring payments get their next occurrences, a moment after the first frame.
                launch {
                    delay(TOP_UP_DELAY_MILLIS)
                    plannedPayments.refresh()
                }
            }

            // The theme is loaded before the first screen is shown, so the app doesn't render in
            // the default (light) theme first and then flash into the user's theme.
            ioThread {
                val theme = settingsDao.findAll().firstOrNull()?.theme
                    ?: if (systemDarkMode) Theme.DARK else Theme.LIGHT
                fernContext.appearance = decodeAppearance(appearanceDataSource.get())
                fernContext.switchTheme(theme)

                fernContext.initStartDayOfMonthInMemory(sharedPrefs = sharedPrefs)
            }

            if (firstStart) {
                ioThread {
                    // A new process or Activity starts locked: nothing it showed before can be trusted.
                    _appLocked.value = sharedPrefs.appLockEnabled()

                    // A new Activity starts a fresh back stack. Navigation is an app singleton, so
                    // screens of a previous (finished) Activity could otherwise still be on it.
                    nav.resetBackStack()
                    val restored = restoredNavigation
                    restoredNavigation = null
                    // An intent the app has already acted on (the one it was launched with, handed
                    // back after the system killed the process, or one from the recents list) must not
                    // act again: a payment button, a widget or a shortcut is one tap, one effect.
                    val fresh = isFreshLaunchIntent(intent, restored)
                    restored?.handledIntents?.forEach(::rememberHandled)
                    rememberHandled(intentFingerprint(intent))
                    if (isOnboardingCompleted()) {
                        if (restored != null && canRestore(restored)) {
                            scheduleReminders()
                            // A new tap on a widget or shortcut that reached the restored app only
                            // navigates (an editor on top of the restored screens); a payment button
                            // still waits for the lock.
                            if (fresh) {
                                acceptPlannedRequest(intent)
                                handleSpecialStart(intent)
                            }
                        } else {
                            navigateOnboardedUser(intent, fresh)
                        }
                    } else {
                        restored?.entryStates?.discardRestored()
                        nav.navigateTo(OnboardingScreen)
                    }
                    if (!legalRepo.isDisclaimerAccepted()) {
                        nav.navigateTo(DisclaimerScreen)
                    }
                }
                startupNavigated = true
                // In the order they arrived; each is handled, and remembered as handled, by onNewIntent.
                while (pendingIntents.isNotEmpty()) onNewIntent(pendingIntents.removeFirst())
            }

            TestIdlingResource.decrement()
        }
    }

    /** While non-null the app shows only the wipe screen (no financial data, no writes). */
    val wipe: StateFlow<WipeState?> = logoutLogic.state

    fun retryWipe() {
        viewModelScope.launch { finishInterruptedWipe() }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun finishInterruptedWipe() {
        try {
            if (logoutLogic.finishInterruptedWipe()) refreshWidget(WalletBalanceWidgetReceiver::class.java)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The wipe screen stays up with Try again; the app opens nothing else meanwhile.
            Timber.e(e, "Couldn't finish an interrupted wipe")
        }
    }

    /**
     * What the system's saved state held when it killed the process (ARCH-03): the back stack, the
     * saved state of each entry's ViewModels and the intent the app had already handled. Set by the
     * Activity before [start]. It is used only for a wallet that is onboarded, has its disclaimer
     * accepted and isn't being wiped; the app still starts locked, so nothing shows before unlocking.
     */
    @Volatile
    private var restoredNavigation: RestoredNavigation? = null

    /** The Activity offers what it found in its saved state; a running app (rotation) ignores it. */
    fun offerRestoredState(state: RestoredNavigation?) {
        if (!initialNavigationDone) restoredNavigation = state
    }

    /** What the next saved state should carry for the first start: the unused offer, else the live one. */
    fun pendingRestore(): RestoredNavigation? = restoredNavigation

    // Fingerprints of the intents this task has acted on or dropped (the launch intent, and every one
    // that came through onNewIntent), most recent last; saved with the back stack so that an intent
    // the system hands back after the process died isn't carried out a second time.
    private val handled = ArrayDeque<String>()

    fun handledIntents(): List<String> = synchronized(handled) { handled.toList() }

    private fun rememberHandled(fingerprint: String): Unit = synchronized(handled) {
        handled.remove(fingerprint)
        handled.addLast(fingerprint)
        while (handled.size > MAX_HANDLED_INTENTS) handled.removeFirst()
    }

    /**
     * Whether [intent] is a new launch to act on. Not one when the system marks it as coming from the
     * recents list, nor when the saved state says the app already handled this very intent.
     */
    private fun isFreshLaunchIntent(intent: Intent, restored: RestoredNavigation?): Boolean =
        intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0 &&
            (restored == null || intentFingerprint(intent) !in restored.handledIntents)

    // Entry states are handed out before the first entry is shown (the stack is set last), and are
    // dropped when the stack is not restored: they would meet new entries with the same ids.
    private suspend fun canRestore(saved: RestoredNavigation): Boolean {
        val allowed = legalRepo.isDisclaimerAccepted() && logoutLogic.state.value == null
        if (allowed) saved.entryStates.restore(saved.entries)
        val restored = allowed && nav.restoreState(saved.stack)
        if (restored) saved.entryStates.retainOnly(nav.liveEntryIds()) else saved.entryStates.discardRestored()
        return restored
    }

    private fun scheduleReminders() {
        transactionReminderLogic.scheduleReminder()
        creditCardReminderScheduler.schedule()
    }

    private fun navigateOnboardedUser(intent: Intent, fresh: Boolean = true) {
        if (fresh) acceptPlannedRequest(intent)
        if (!(fresh && handleSpecialStart(intent))) {
            nav.navigateTo(MainScreen)
        }
        scheduleReminders() // also when a shortcut, widget or tile opened the editor
    }

    private fun handleSpecialStart(intent: Intent): Boolean {
        val addTrnType = requestedTransactionType(intent) ?: return false
        nav.navigateTo(EditTransactionScreen(initialTransactionId = null, type = addTrnType))
        return true
    }

    /**
     * A widget, shortcut or the tile reached the running Activity (singleTask). It only navigates:
     * the lock screen, if up, stays on top, and nothing opens before onboarding or a wipe finished.
     */
    fun onNewIntent(intent: Intent) {
        // Arrived while the first start is still navigating: handled once it's done, or reset away.
        if (!startupNavigated) {
            if (pendingIntents.size >= MAX_PENDING_INTENTS) pendingIntents.removeFirst()
            pendingIntents.addLast(intent)
            return
        }
        // From here the intent is spent, whatever the gates below say: after a restart it must not run.
        rememberHandled(intentFingerprint(intent))
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return // only brought to the front
        viewModelScope.launch {
            val gatesPassed = isOnboardingCompleted() && legalRepo.isDisclaimerAccepted() &&
                logoutLogic.state.value == null
            if (gatesPassed) {
                handleSpecialStart(intent)
                acceptPlannedRequest(intent)
            }
        }
    }

    // A planned-payment notification button (NEW-02). It acts exactly once, and only in a session that is
    // verified unlocked. While the lock screen is up it waits for authentication (a cancelled one drops
    // it). If the app was out of sight, the return check ([onReturned]) comes next and decides whether the
    // session expired, so it waits for that; otherwise it acts at once.
    private var pendingPlannedRequest: Pair<String, UUID>? = null

    /** On the main thread: the lock state and policy are read and changed there. */
    internal fun acceptPlannedRequest(intent: Intent) {
        val request = PlannedPaymentReminders.requestIn(intent) ?: return
        viewModelScope.launch {
            pendingPlannedRequest = request
            runPendingPlannedRequest()
        }
    }

    private fun runPendingPlannedRequest() {
        if (_appLocked.value != false || lockPolicy.isAway) return // locked, unknown, or the return check is due
        val (action, id) = pendingPlannedRequest ?: return
        pendingPlannedRequest = null
        viewModelScope.launch {
            val gatesPassed = isOnboardingCompleted() && legalRepo.isDisclaimerAccepted() &&
                logoutLogic.state.value == null
            if (gatesPassed) plannedPayments.run(action, id)
        }
    }

    private var startupNavigated = false
    private val pendingIntents = ArrayDeque<Intent>()

    private fun isOnboardingCompleted(): Boolean {
        return sharedPrefs.getBoolean(SharedPrefs.ONBOARDING_COMPLETED, false)
    }

    // App lock (SEC-01) ---------------------------------------------------------------------------
    /** Read live, so turning the lock on or off in Settings applies without a restart. */
    fun isAppLockEnabled(): Boolean = sharedPrefs.appLockEnabled()

    fun lockApp() {
        _appLocked.value = true
    }

    // Kept here, not in the Activity, so a result that arrives after recreation still applies it.
    private var afterAuthentication: (() -> Unit)? = null

    /** Closes the prompt that is on screen; set by the Activity, which owns it. */
    var cancelPrompt: (() -> Unit)? = null

    /**
     * A new request. Refused (false) while another is still waiting for its result: a prompt is
     * already on screen, and its result must only ever run the action it was opened for. That covers
     * the lock screen's automatic prompt appearing while a Settings request is pending.
     */
    fun onAuthenticationStarted(after: () -> Unit): Boolean {
        if (lockPolicy.resultAccepted() || lockPolicy.cancelInFlight) return false
        afterAuthentication = after
        graceTimer?.cancel()
        requestId = lockPolicy.onAuthenticationStarted()
        return true
    }

    private var requestId = 0

    /** The result never came: end the request and close its prompt, whose late result is stale now. */
    internal fun endLostRequest() {
        onAuthenticationFailed()
        lockPolicy.onPromptCancelled()
        cancelPrompt?.invoke()
    }

    /** The prompt we closed reported back (as an error). True if the Activity should ignore it. */
    fun onCancelAcknowledged(): Boolean = lockPolicy.onCancelAcknowledged()

    /** Only after a successful authentication. */
    fun onAuthenticated() {
        // A result for a request that already ended or went stale unlocks nothing.
        if (!lockPolicy.resultAccepted()) {
            afterAuthentication = null
            return
        }
        // From the open app (Settings), not the lock screen: its lock-setting write is expected.
        graceTimer?.cancel()
        lockPolicy.onAuthenticated(fromUnlockedApp = _appLocked.value == false && afterAuthentication != null)
        _appLocked.value = false
        afterAuthentication?.also { afterAuthentication = null }?.invoke()
        runPendingPlannedRequest()
    }

    /** Cancelled, locked out or failed for good: nothing changes, unless the app was away too long meanwhile. */
    fun onAuthenticationFailed() {
        graceTimer?.cancel()
        afterAuthentication = null
        pendingPlannedRequest = null // a cancelled prompt must not leave a payment action waiting for the next unlock
        if (!lockPolicy.resultAccepted()) return // nothing pending: a late error changes nothing
        if (lockPolicy.onAuthenticationEnded(isAppLockEnabled(), timeoutMillis())) lockApp()
    }

    /**
     * The lock setting changed. Turned on: card reminders already shown lose their details, and if
     * it wasn't the authenticated Settings change (a backup import), the app locks now instead of
     * staying open until it's left.
     */
    fun onPreferenceChanged(key: String?) {
        if (key == SharedPrefs.APP_LOCK_ENABLED) {
            // The lock decision first: nothing after it may skip it.
            if (lockPolicy.shouldLockOnLockSettingChange(isAppLockEnabled())) lockApp()
            if (isAppLockEnabled()) cardNotifications.redactPosted()
        }
        // Settings, Home and backup imports all change these; the widget follows (SEC-09).
        if (key == SharedPrefs.APP_LOCK_ENABLED || key == SharedPrefs.HIDE_CURRENT_BALANCE) {
            refreshWidget(WalletBalanceWidgetReceiver::class.java)
        }
    }

    /** The Activity stopped; a configuration change isn't leaving the app. */
    fun onLeft(changingConfigurations: Boolean) {
        if (changingConfigurations) return
        lockPolicy.onLeft()
    }

    /** The Activity is in front again: lock if it was away for the chosen time. */
    fun onReturned(deviceSecure: Boolean) {
        val timedOut = lockPolicy.shouldLockOnReturn(isAppLockEnabled(), timeoutMillis())
        // The screen lock was removed while Fern was open: fail closed (the lock screen explains why).
        if (timedOut || isAppLockEnabled() && !deviceSecure) lockApp()
        // After the lock decision above, so a button never acts for a session that has just expired.
        runPendingPlannedRequest()
        // The prompt's result normally arrives around onResume. If it never does, don't wait for ever:
        // end it as failed (dropping its pending action) and apply the timeout.
        if (lockPolicy.awaitingResult) {
            graceTimer?.cancel()
            val request = requestId
            graceTimer = viewModelScope.launch {
                delay(RESULT_GRACE_MILLIS)
                if (lockPolicy.isPending(request)) endLostRequest()
            }
        }
    }

    // Ends the waiting for a lost result. Cancelled with every new request and result, so a timer
    // can never end a later request.
    private var graceTimer: Job? = null

    private fun timeoutMillis(): Long =
        sharedPrefs.getInt(SharedPrefs.APP_LOCK_TIMEOUT_SECONDS, LockPolicy.DefaultTimeoutSeconds) * MILLIS_PER_SECOND
}
