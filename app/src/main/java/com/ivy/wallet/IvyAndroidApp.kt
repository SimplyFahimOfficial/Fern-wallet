package com.ivy.wallet

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.fernwallet.app.BuildConfig
import com.ivy.base.di.AppCoroutineScope
import com.ivy.base.legacy.appContext
import com.ivy.data.db.IvyRoomDatabase
import com.ivy.widget.balance.WalletBalanceWidgetWorker
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber
import timber.log.Timber.DebugTree
import javax.inject.Inject

/**
 * Created by iliyan on 24.02.18.
 */
@HiltAndroidApp
class IvyAndroidApp : Application(), Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var db: IvyRoomDatabase

    @Inject
    @AppCoroutineScope
    lateinit var appScope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        appContext = this

        if (BuildConfig.DEBUG) {
            Timber.plant(DebugTree())
        }

        // PERF-05: Room reports a write once it's committed, whichever code path made it (loans, card
        // payments, imports, planned payments...), so the balance widget no longer depends on each
        // screen remembering to refresh it. The worker is unique work: a burst of writes is one update.
        appScope.launch {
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
                .collect { WalletBalanceWidgetWorker.enqueue(this@IvyAndroidApp) }
        }
    }
}
