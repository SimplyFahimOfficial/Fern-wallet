package com.fernwallet.wallet

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.WorkManager
import com.fernwallet.app.BuildConfig
import com.fernwallet.base.di.AppCoroutineScope
import com.fernwallet.base.legacy.appContext
import com.fernwallet.base.storage.StorageIdentity
import com.fernwallet.data.backup.auto.AutoBackupScheduler
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.ui.logo.OfflineImages
import com.fernwallet.wallet.domain.deprecated.logic.notification.PlannedPaymentReminders
import com.fernwallet.widget.balance.WalletBalanceWidgetWorker
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import timber.log.Timber
import timber.log.Timber.DebugTree
import javax.inject.Inject

/**
 * Created by iliyan on 24.02.18.
 */
@HiltAndroidApp
class FernAndroidApp : Application(), Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var db: FernRoomDatabase

    @Inject
    @AppCoroutineScope
    lateinit var appScope: CoroutineScope

    @Inject
    lateinit var plannedReminders: PlannedPaymentReminders

    @Inject
    lateinit var autoBackupScheduler: AutoBackupScheduler

    private companion object {
        const val REMINDER_SYNC_DELAY_MILLIS = 1_500L
        const val WIDGET_SYNC_DELAY_MILLIS = 300L
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        if (BuildConfig.DEBUG) {
            Timber.plant(DebugTree()) // first, so the storage move below is logged
        }
        // Before Hilt builds anything that opens storage: moves an older install's files to the Fern names.
        StorageIdentity.names(this)
        super.onCreate()
        appContext = this
        OfflineImages.install(this) // INTERNET exists for the logo import only: images never load from an address
        // Here, not in a coroutine: WorkManager runs requests in order, so this is ahead of every scheduler.
        // shortcut: for test builds from before the package rename only; delete once none is left.
        cancelRetiredWork(WorkManager.getInstance(this))

        // PERF-05: Room reports a write once it's committed, whichever code path made it (loans, card
        // payments, imports, planned payments...), so the balance widget no longer depends on each
        // screen remembering to refresh it. The worker is unique work: a burst of writes is one update.
        appScope.launch {
            @OptIn(FlowPreview::class)
            db.invalidationTracker
                // What the widget shows: balances, card openings, rates and the base currency.
                .createFlow(
                    "transactions",
                    "accounts",
                    "credit_cards",
                    "exchange_rates",
                    "settings",
                    emitInitialState = false,
                )
                // A burst of writes (an import, a bulk edit) is one update, a moment after the last one.
                .debounce(WIDGET_SYNC_DELAY_MILLIS)
                .enqueueOnEach { WalletBalanceWidgetWorker.enqueueIfPlaced(this@FernAndroidApp) }
        }

        // NEW-02: paying, skipping, editing or deleting a planned payment (or restoring a backup) ends or
        // moves its reminder, whichever screen did it. Run a moment after the last write.
        appScope.launch {
            @OptIn(FlowPreview::class)
            db.invalidationTracker
                .createFlow("transactions", "planned_payment_rules", emitInitialState = false)
                .debounce(REMINDER_SYNC_DELAY_MILLIS)
                .enqueueOnEach { appScope.launch { plannedReminders.syncSafely() } }
        }

        // NEW-01: the schedule in WorkManager follows the settings. A running schedule is left as it is.
        appScope.launch(Dispatchers.IO) {
            try {
                autoBackupScheduler.sync(replace = false)
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                Timber.e(e, "Couldn't schedule automatic backups")
            }
        }
    }
}

/**
 * Runs [enqueue] for every emission. This collector is the only trigger of widget updates, so a
 * failing enqueue (WorkManager unavailable) is logged and the next write still gets its update.
 * Cancellation is not a failure: it ends the collection.
 */
@Suppress("TooGenericExceptionCaught")
internal suspend fun Flow<*>.enqueueOnEach(enqueue: () -> Unit): Unit = collect {
    try {
        enqueue()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.e(e, "Couldn't schedule the balance widget update")
    }
}
