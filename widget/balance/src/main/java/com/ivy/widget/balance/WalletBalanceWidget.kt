package com.ivy.widget.balance

import android.appwidget.AppWidgetManager
import android.content.Context
import android.icu.text.DecimalFormat
import androidx.annotation.Keep
import androidx.compose.runtime.Composable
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
import com.ivy.base.legacy.SharedPrefs
import com.ivy.data.db.dao.read.SettingsDao
import com.ivy.legacy.LogoutLogic
import com.ivy.base.model.TransactionType
import com.ivy.base.time.TimeConverter
import com.ivy.base.time.TimeProvider
import com.ivy.domain.AppStarter
import com.ivy.legacy.data.model.TimePeriod
import com.ivy.legacy.data.model.toCloseTimeRange
import com.ivy.legacy.utils.shortenAmount
import com.ivy.wallet.domain.action.account.AccountsAct
import com.ivy.wallet.domain.action.settings.SettingsAct
import com.ivy.wallet.domain.action.wallet.CalcIncomeExpenseAct
import com.ivy.wallet.domain.action.wallet.CalcWalletBalanceAct
import com.ivy.widgets.WidgetBase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import javax.inject.Inject
import kotlin.math.abs

const val THOUSAND = 1000

object PrefsKey {
    const val APP_LOCKED = "appLocked"
    const val BALANCE = "balance_v2"
    const val CURRENCY = "currency"
    const val INCOME = "income_v2"
    const val EXPENSE = "expense_v2"
}

class WalletBalanceWidget(
    private val getAppStarter: () -> AppStarter,
) : GlanceAppWidget() {
    @Composable
    fun formatBalance(balance: Double): String {
        val formattedBalance = remember(balance) {
            if (abs(balance) < THOUSAND) {
                DecimalFormat("###,###.##").format(balance)
            } else {
                shortenAmount(balance)
            }
        }
        return formattedBalance
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val appLocked = prefs[booleanPreferencesKey(PrefsKey.APP_LOCKED)] ?: false
            val balance = prefs[doublePreferencesKey(PrefsKey.BALANCE)] ?: 0.00
            val currency = prefs[stringPreferencesKey(PrefsKey.CURRENCY)] ?: "USD"
            val income = prefs[doublePreferencesKey(PrefsKey.INCOME)] ?: 0.00
            val expense = prefs[doublePreferencesKey(PrefsKey.EXPENSE)] ?: 0.00

            WalletBalanceWidgetContent(
                appLocked = appLocked,
                balance = formatBalance(balance),
                currency = currency,
                income = shortenAmount(income),
                expense = shortenAmount(expense),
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
class WalletBalanceWidgetReceiver : GlanceAppWidgetReceiver() {
    companion object {
        fun updateBroadcast(context: Context) {
            WidgetBase.updateBroadcast(context, WalletBalanceWidgetReceiver::class.java)
        }
    }

    override val glanceAppWidget: GlanceAppWidget = WalletBalanceWidget(
        getAppStarter = { appStarter }
    )

    @Inject
    lateinit var appStarter: AppStarter

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        // Not in a coroutine of this receiver: Android may kill the process once onUpdate returns.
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
    private val walletBalanceAct: CalcWalletBalanceAct,
    private val settingsAct: SettingsAct,
    private val accountsAct: AccountsAct,
    private val calcIncomeExpenseAct: CalcIncomeExpenseAct,
    private val sharedPrefs: SharedPrefs,
    private val settingsDao: SettingsDao,
    private val logoutLogic: LogoutLogic,
    private val timeProvider: TimeProvider,
    private val timeConverter: TimeConverter,
) : CoroutineWorker(appContext, params) {
    companion object {
        private const val WORK_NAME = "wallet_balance_widget_update"

        fun enqueue(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<WalletBalanceWidgetWorker>().build(),
            )
        }
    }

    private val widget = WalletBalanceWidget(getAppStarter = { appStarter })

    override suspend fun doWork(): Result {
        // Taken before reading anything: numbers calculated from a wallet that was erased meanwhile
        // are dropped (publishing runs under the wipe lock, see [publish]); the wipe refreshes again.
        publish(LogoutLogic.wipeCount.get())
        return Result.success()
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun publish(since: Int) {
        try {
            calculateAndPublish(since)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Most likely the wallet was erased mid-calculation: keep what the widget shows, don't crash.
            Timber.w(e, "Couldn't update the balance widget")
        }
    }

    private suspend fun calculateAndPublish(since: Int) {
        val context = applicationContext
        val glanceIds = GlanceAppWidgetManager(context).getGlanceIds(WalletBalanceWidget::class.java)
        // No wallet (all data was deleted, or none set up yet): show zeros, never the last numbers.
        if (com.ivy.legacy.utils.ioThread { settingsDao.findFirstOrNull() } == null) {
            // Checked again under the wipe lock: a wallet created since (onboarding) must not be wiped
            // from the widget by this older update, and a wipe in between makes this one stale.
            logoutLogic.unlessWiping(since) {
                if (com.ivy.legacy.utils.ioThread { settingsDao.findFirstOrNull() } == null) {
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
        val hidden = com.ivy.legacy.utils.ioThread { widgetHidesAmounts(sharedPrefs) }
        val amounts = if (hidden) null else calculateAmounts()

        // Under the wipe lock: a wipe that started or finished since [since] means these numbers are old.
        logoutLogic.unlessWiping(since) {
            // Read again: hiding may have been turned on while the amounts were calculated.
            val hiddenNow = com.ivy.legacy.utils.ioThread { widgetHidesAmounts(sharedPrefs) }
            glanceIds.forEach {
                updateAppWidgetState(context, PreferencesGlanceStateDefinition, it) { pref ->
                    pref.toMutablePreferences().apply {
                        clear()
                        this[booleanPreferencesKey(PrefsKey.APP_LOCKED)] = hidden || hiddenNow
                        amounts?.takeUnless { hiddenNow }?.let {
                            this[stringPreferencesKey(PrefsKey.CURRENCY)] = it.currency
                            this[doublePreferencesKey(PrefsKey.BALANCE)] = it.balance
                            this[doublePreferencesKey(PrefsKey.INCOME)] = it.income
                            this[doublePreferencesKey(PrefsKey.EXPENSE)] = it.expense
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
        val currency = settings.baseCurrency
        val balance = walletBalanceAct(CalcWalletBalanceAct.Input(baseCurrency = currency))
        val incomeExpense = calcIncomeExpenseAct(
            CalcIncomeExpenseAct.Input(
                baseCurrency = currency,
                accounts = accountsAct(Unit),
                // From storage, not the in-memory period Home keeps: this also runs in a process
                // the app UI never started, and the widget always shows this month.
                range = TimePeriod.currentMonth(startDayOfMonth = startDay).toRange(
                    startDateOfMonth = startDay,
                    timeConverter = timeConverter,
                    timeProvider = timeProvider,
                ).toCloseTimeRange()
            )
        )
        return WidgetAmounts(
            currency,
            balance.toDouble(),
            incomeExpense.income.toDouble(),
            incomeExpense.expense.toDouble(),
        )
    }
}

private data class WidgetAmounts(val currency: String, val balance: Double, val income: Double, val expense: Double)

/** The balance widget shows no amounts while the app lock or "Hide balance" is on (SEC-09). */
fun widgetHidesAmounts(prefs: SharedPrefs): Boolean =
    prefs.appLockEnabled() || prefs.getBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, false)
