package com.fernwallet.wallet

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.fernwallet.data.backup.auto.AutoBackupWorker
import com.fernwallet.wallet.domain.deprecated.logic.notification.CreditCardReminderWorker
import com.fernwallet.wallet.domain.deprecated.logic.notification.TransactionReminderWorker
import com.fernwallet.widget.balance.WalletBalanceWidgetWorker

/**
 * WorkManager stores each job's worker class name. Jobs enqueued by builds from before the package rename
 * still carry the `com.ivy` names and, with the unique-work names unchanged (KEEP), are never replaced:
 * without this mapping they would fail to start and be dropped, losing the scheduled backup, the reminders
 * and the balance widget refresh. Keep it as long as such builds can still be upgraded from.
 */
internal object LegacyWorkerNames {
    val current: Map<String, String> = mapOf(
        "com.ivy.data.backup.auto.AutoBackupWorker" to AutoBackupWorker::class.java.name,
        "com.ivy.wallet.domain.deprecated.logic.notification.CreditCardReminderWorker" to
            CreditCardReminderWorker::class.java.name,
        "com.ivy.wallet.domain.deprecated.logic.notification.TransactionReminderWorker" to
            TransactionReminderWorker::class.java.name,
        "com.ivy.widget.balance.WalletBalanceWidgetWorker" to WalletBalanceWidgetWorker::class.java.name,
    )
}

/** Builds a job stored under a legacy worker name with its current class; every other name is untouched. */
internal class LegacyWorkerNameFactory(private val delegate: WorkerFactory) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? = delegate.createWorker(
        appContext,
        LegacyWorkerNames.current[workerClassName] ?: workerClassName,
        workerParameters,
    )
}
