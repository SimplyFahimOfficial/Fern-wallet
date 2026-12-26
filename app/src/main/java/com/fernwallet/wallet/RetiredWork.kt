package com.fernwallet.wallet

import androidx.work.WorkManager

/**
 * Periodic jobs stored by test builds from before the package rename name classes that no longer exist. They would
 * fail on every run, and since every scheduler uses KEEP, they would never be replaced: backups and reminders would
 * stop without a sign. WorkManager tags each job with its class name, so cancel by the old names; the usual
 * scheduling then starts them again.
 */
internal fun cancelRetiredWork(work: WorkManager) {
    listOf(
        "com.ivy.data.backup.auto.AutoBackupWorker",
        "com.ivy.wallet.domain.deprecated.logic.notification.CreditCardReminderWorker",
        "com.ivy.wallet.domain.deprecated.logic.notification.TransactionReminderWorker",
    ).forEach(work::cancelAllWorkByTag)
}
