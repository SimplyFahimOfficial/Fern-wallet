package com.fernwallet.widget.balance

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.annotation.Keep
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.currentState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.legacy.LogoutLogic
import com.fernwallet.legacy.domain.ledger.Ledger
import com.fernwallet.legacy.domain.ledger.missingRatesOf
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.domain.AppStarter
import com.fernwallet.legacy.data.model.TimePeriod
import com.fernwallet.legacy.data.model.toCloseTimeRange
import com.fernwallet.legacy.utils.shortenAmount
import com.fernwallet.ui.amount.AmountFormat
import com.fernwallet.ui.amount.HiddenAmount
import com.fernwallet.wallet.domain.action.settings.SettingsAct
import com.fernwallet.widgets.WidgetBase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.AndroidEntryPoint
import java.math.BigDecimal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.flow.flowOf

const val THOUSAND = 1000

object PrefsKey {
    const val APP_LOCKED = "appLocked"
    const val BALANCE = "balance_v2"
    const val CURRENCY = "currency"
    const val INCOME = "income_v2"
    const val EXPENSE = "expense_v2"
    const val MISSING_RATES = "missing_rates"
}

class WalletBalanceWidget(
    private val getAppStarter: () -> AppStarter,
    private val hidesAmounts: Flow<Boolean>,
    // "Hide income" masks the income figure only; the balance and the expenses stay (they don't give it away).
    private val hidesIncome: Flow<Boolean> = flowOf(false),
) : GlanceAppWidget() {
    @Composable
    fun formatBalance(balance: Double): String {
        val formattedBalance = remember(balance) {
            if (abs(balance) < THOUSAND) {
                AmountFormat.upTo(BigDecimal.valueOf(balance), maxDecimals = 2)
            } else {
                shortenAmount(balance)
            }
        }
        return formattedBalance
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Observed while the content is composed, not taken from the stored state: a render before the
        // worker publishes (or after the process died mid-update) and a setting changed while the
        // widget is composing must both hide the amounts at once.
        val initiallyHidden = hidesAmounts.first()
        val initiallyIncomeHidden = hidesIncome.first()
        provideContent {
            // Not collectAsStateWithLifecycle: a Glance session has no lifecycle owner and ends on its own.
            val hidden by hidesAmounts.collectAsState(initiallyHidden)
            val incomeHidden by hidesIncome.collectAsState(initiallyIncomeHidden)
            val prefs = currentState<Preferences>()
            val appLocked = hidden || (prefs[booleanPreferencesKey(PrefsKey.APP_LOCKED)] ?: false)
            val balance = prefs[doublePreferencesKey(PrefsKey.BALANCE)] ?: 0.00
            val currency = prefs[stringPreferencesKey(PrefsKey.CURRENCY)] ?: "USD"
            val income = prefs[doublePreferencesKey(PrefsKey.INCOME)] ?: 0.00
            val expense = prefs[doublePreferencesKey(PrefsKey.EXPENSE)] ?: 0.00
            val missingRates = prefs[stringPreferencesKey(PrefsKey.MISSING_RATES)]

            WalletBalanceWidgetContent(
                appLocked = appLocked,
                balance = formatBalance(balance),
                currency = currency,
                income = if (incomeHidden) HiddenAmount else shortenAmount(income),
                expense = shortenAmount(expense),
                missingRates = missingRates,
                onIncomeClick = {
                    getAppStarter().addTransactionStart(TransactionType.INCOME)
                },
                onExpenseClick = {
                    getAppStarter().addTransactionStart(TransactionType.EXPENSE)
                },
                onTransferClick = {
                    getAppStarter().addTransactionStart(TransactionType.TRANSFER)
                },
                onWidgetClick = {
                    getAppStarter().defaultStart()
                },
            )
        }
    }
}

@Keep
@AndroidEntryPoint
open class WalletBalanceWidgetReceiver : GlanceAppWidgetReceiver() {
    companion object {
        fun updateBroadcast(context: Context) {
            WidgetBase.updateBroadcast(context, WalletBalanceWidgetReceiver::class.java)
        }
    }

    override val glanceAppWidget: GlanceAppWidget = WalletBalanceWidget(
        getAppStarter = { appStarter },
        // Lazy: this property is built before Hilt injects sharedPrefs.
        hidesAmounts = flow { emitAll(sharedPrefs.hidesAmountsFlow()) },
        hidesIncome = flow { emitAll(sharedPrefs.hidesIncomeFlow()) },
    )

    @Inject
    lateinit var appStarter: AppStarter

    @Inject
    lateinit var sharedPrefs: SharedPrefs

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        // Hiding must not wait for WorkManager, which may defer work: it only removes amounts, so it
        // needs no calculation and no wipe guard. Not goAsync: super.onUpdate already took the
        // broadcast's one pending result. The app is running when a setting hides the widget; if the
        // process dies first, the worker below publishes the hidden state anyway.
        if (widgetHidesAmounts(sharedPrefs)) {
            CoroutineScope(Dispatchers.Default).launch {
                // Never crash the app from here; the worker publishes the hidden state too.
                runCatching { publishHidden(context, glanceAppWidget) }
                    .onFailure { Timber.w(it, "Couldn't hide the balance widget's amounts") }
            }
        }
        // The calculation doesn't run in this receiver: Android may kill the process once onUpdate returns.
        WalletBalanceWidgetWorker.enqueue(context)
    }
}

/**
 * Calculates and publishes the balance widget's numbers (PERF-09). Unique work that replaces any
 * pending or running update, so a burst of updates (a save, a setting, opening the app) is one run
 * with the newest data, and it finishes even after the receiver or the app's process has gone.
 */
@HiltWorker
class WalletBalanceWidgetWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val appStarter: AppStarter,
    private val ledger: Ledger,
    private val settingsAct: SettingsAct,
    private val sharedPrefs: SharedPrefs,
    private val settingsDao: SettingsDao,
    private val logoutLogic: LogoutLogic,
    private val timeProvider: TimeProvider,
    private val timeConverter: TimeConverter,
) : CoroutineWorker(appContext, params) {
    companion object {
        private const val WORK_NAME = "wallet_balance_widget_update"
        private const val MAX_RETRIES = 3

        fun enqueue(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<WalletBalanceWidgetWorker>().build(),
            )
        }

        /**
         * [enqueue] only when a balance widget is on a home screen. The app asks for an update after every write; with
         * no widget each one would start a job that finds nothing to update. Placing a widget enqueues through
         * `onUpdate`, so the first widget still gets its numbers.
         */
        fun enqueueIfPlaced(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val placed = listOf(
                WalletBalanceWidgetReceiver::class.java,
                com.ivy.widget.balance.WalletBalanceWidgetReceiver::class.java,
            ).any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
            if (placed) enqueue(context)
        }
    }

    private val widget = WalletBalanceWidget(
        getAppStarter = { appStarter },
        hidesAmounts = sharedPrefs.hidesAmountsFlow(),
        hidesIncome = sharedPrefs.hidesIncomeFlow(),
    )

    @Suppress("TooGenericExceptionCaught")
    override suspend fun doWork(): Result = try {
        // Taken before reading anything: numbers calculated from a wallet that was erased meanwhile
        // are dropped (publishing runs under the wipe lock); the wipe refreshes again.
        calculateAndPublish(LogoutLogic.wipeCount.get())
        Result.success()
    } catch (e: CancellationException) {
        throw e // stopped or replaced by a newer update
    } catch (e: Exception) {
        // Keep what the widget shows (hidden stays hidden) and try again a few times.
        Timber.w(e, "Couldn't update the balance widget")
        if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
    }

    private suspend fun calculateAndPublish(since: Int) {
        val context = applicationContext
        val glanceIds = balanceWidgetIds(context)
        if (glanceIds.isEmpty()) return // no balance widget on the home screen: nothing to calculate
        // No wallet (all data was deleted, or none set up yet): show zeros, never the last numbers.
        if (com.fernwallet.legacy.utils.ioThread { settingsDao.findFirstOrNull() } == null) {
            // Checked again under the wipe lock: a wallet created since (onboarding) must not be wiped
            // from the widget by this older update, and a wipe in between makes this one stale.
            logoutLogic.unlessWiping(since) {
                if (com.fernwallet.legacy.utils.ioThread { settingsDao.findFirstOrNull() } == null) {
                    glanceIds.forEach {
                        updateAppWidgetState(context, PreferencesGlanceStateDefinition, it) { pref ->
                            pref.toMutablePreferences().apply { clear() }
                        }
                        widget.update(context, it)
                    }
                }
            }
            return
        }
        // SEC-09: hidden while the app lock or "Hide balance" is on. Then no amount is calculated or
        // stored, so nothing old can show if the setting changes later.
        val hidden = com.fernwallet.legacy.utils.ioThread { widgetHidesAmounts(sharedPrefs) }
        val amounts = if (hidden) null else calculateAmounts()
        // Like the balance, a hidden income is not stored: nothing old shows if the setting changes later.
        val incomeHidden = com.fernwallet.legacy.utils.ioThread { widgetHidesIncome(sharedPrefs) }

        // Under the wipe lock: a wipe that started or finished since [since] means these numbers are old.
        logoutLogic.unlessWiping(since) {
            // Read again: hiding may have been turned on while the amounts were calculated.
            val hiddenNow = com.fernwallet.legacy.utils.ioThread { widgetHidesAmounts(sharedPrefs) }
            glanceIds.forEach {
                updateAppWidgetState(context, PreferencesGlanceStateDefinition, it) { pref ->
                    pref.toMutablePreferences().apply {
                        clear()
                        this[booleanPreferencesKey(PrefsKey.APP_LOCKED)] = hidden || hiddenNow
                        amounts?.takeUnless { hiddenNow }?.let {
                            this[stringPreferencesKey(PrefsKey.CURRENCY)] = it.currency
                            this[doublePreferencesKey(PrefsKey.BALANCE)] = it.balance
                            if (!incomeHidden) this[doublePreferencesKey(PrefsKey.INCOME)] = it.income
                            this[doublePreferencesKey(PrefsKey.EXPENSE)] = it.expense
                            it.missingRates?.let { codes -> this[stringPreferencesKey(PrefsKey.MISSING_RATES)] = codes }
                        }
                    }
                }
                widget.update(context, it)
            }
        }
    }

    private suspend fun calculateAmounts(): WidgetAmounts {
        val startDay = sharedPrefs.getInt(SharedPrefs.START_DATE_OF_MONTH, 1)
        val settings = settingsAct(Unit)
        // The same ledger calculation as Home. The period comes from storage, not the in-memory period
        // Home keeps: this also runs in a process the app UI never started, and the widget always shows
        // this month.
        val snapshot = ledger.load(
            fallbackBaseCurrency = settings.baseCurrency,
            period = TimePeriod.currentMonth(startDayOfMonth = startDay).toRange(
                startDateOfMonth = startDay,
                timeConverter = timeConverter,
                timeProvider = timeProvider,
            ).toCloseTimeRange(),
        )
        val balance = snapshot.balance()
        val income = snapshot.income()
        val expense = snapshot.expense()
        val missingRates = missingRatesOf(balance, income, expense)
        return WidgetAmounts(
            snapshot.baseCurrency, // what the ledger calculated in, and so what labels the amounts
            balance.amount.toDouble(),
            income.amount.toDouble(),
            expense.amount.toDouble(),
            missingRates.takeIf { it.isNotEmpty() }?.let(::boundedCodes),
        )
    }
}

private data class WidgetAmounts(
    val currency: String,
    val balance: Double,
    val income: Double,
    val expense: Double,
    /** Currencies the totals couldn't convert (FIN-03), or null. */
    val missingRates: String?,
)

/**
 * Every balance widget on the home screen. Glance only knows a receiver once it has handled a broadcast, so a widget
 * placed by a build from before the package rename (bound to the legacy receiver) is added by its ids.
 */
suspend fun balanceWidgetIds(context: Context): List<GlanceId> {
    val manager = GlanceAppWidgetManager(context)
    val legacy = AppWidgetManager.getInstance(context)
        .getAppWidgetIds(ComponentName(context, com.ivy.widget.balance.WalletBalanceWidgetReceiver::class.java))
        .map { manager.getGlanceIdBy(it) }
    return (manager.getGlanceIds(WalletBalanceWidget::class.java) + legacy).distinct()
}

/** Shows "Balance hidden" on every balance widget, with no amounts stored. */
suspend fun publishHidden(context: Context, widget: GlanceAppWidget) {
    balanceWidgetIds(context).forEach {
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, it) { pref ->
            pref.toMutablePreferences().apply {
                clear()
                this[booleanPreferencesKey(PrefsKey.APP_LOCKED)] = true
            }
        }
        widget.update(context, it)
    }
}

/** [widgetHidesAmounts], now and after every preference change. */
fun SharedPrefs.hidesAmountsFlow(): Flow<Boolean> {
    val prefs = this
    return changes()
        .map { widgetHidesAmounts(prefs) }
        .onStart { emit(widgetHidesAmounts(prefs)) }
        .distinctUntilChanged()
}

/** The balance widget shows no amounts while the app lock or "Hide balance" is on (SEC-09). */
fun widgetHidesAmounts(prefs: SharedPrefs): Boolean =
    prefs.appLockEnabled() || prefs.getBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, false)

/** [widgetHidesIncome], now and after every preference change. */
fun SharedPrefs.hidesIncomeFlow(): Flow<Boolean> {
    val prefs = this
    return changes()
        .map { widgetHidesIncome(prefs) }
        .onStart { emit(widgetHidesIncome(prefs)) }
        .distinctUntilChanged()
}

/** The balance widget masks the income while "Hide income" is on. */
fun widgetHidesIncome(prefs: SharedPrefs): Boolean = prefs.getBoolean(SharedPrefs.HIDE_INCOME, false)

/** At most [MaxCodes] currency codes, then "+N": the widget line stays short at its smallest size. */
internal fun boundedCodes(codes: List<String>): String =
    codes.take(MaxCodes).joinToString() + if (codes.size > MaxCodes) " +${codes.size - MaxCodes}" else ""

private const val MaxCodes = 3
