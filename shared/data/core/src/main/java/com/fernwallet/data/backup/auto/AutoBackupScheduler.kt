package com.fernwallet.data.backup.auto

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs [AutoBackupRunner] for WorkManager. Everything is local: no network constraint, nothing is sent anywhere.
 * Whether a run is skipped, failed or done is the runner's decision; this only maps it to WorkManager's results.
 */
@HiltWorker
class AutoBackupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val runner: AutoBackupRunner,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = when (val outcome = runner.run()) {
        // A failed run is already in the status the user sees; the next scheduled run tries again.
        is AutoBackupOutcome.Failed ->
            if (outcome.retry && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        else -> Result.success()
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}

/** The schedule in WorkManager, kept equal to what the user chose ([AutoBackupStore]). */
@Singleton
class AutoBackupScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: AutoBackupStore,
) {
    private val work: WorkManager get() = WorkManager.getInstance(context)

    /**
     * Makes WorkManager match the settings: scheduled if on and a folder is set, cancelled otherwise. With
     * [replace] a changed interval takes effect now; without it an existing schedule is left alone, which is
     * what the app does at every start so a running schedule isn't pushed back each time.
     */
    fun sync(replace: Boolean) {
        val config = store.config()
        if (!config.enabled || config.folderUri == null) {
            // Also a "Back up now" that is waiting or running: turning backups off stops it, and a run that has
            // gone too far to stop finds the settings changed and doesn't publish (AutoBackupRunner).
            work.cancelUniqueWork(PERIODIC)
            work.cancelUniqueWork(NOW)
            return
        }
        val interval = config.interval.hours
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(
            interval,
            TimeUnit.HOURS,
            interval / FLEX_DIVISOR,
            TimeUnit.HOURS
        )
            // The first run is "Back up now" when the user turns this on; scheduled runs follow a period later.
            .setInitialDelay(interval, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
            .build()
        work.enqueueUniquePeriodicWork(
            PERIODIC,
            if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    /** A backup now, the user asked for it: no battery constraint. One at a time. */
    fun runNow() {
        work.enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<AutoBackupWorker>().build())
    }

    fun cancelAll() {
        work.cancelUniqueWork(PERIODIC)
        work.cancelUniqueWork(NOW)
    }

    /** True while a backup is running (scheduled or asked for). */
    fun isRunning(): Flow<Boolean> = combine(
        work.getWorkInfosForUniqueWorkFlow(PERIODIC),
        work.getWorkInfosForUniqueWorkFlow(NOW),
    ) { scheduled, now -> (scheduled + now).any { it.state == WorkInfo.State.RUNNING } }.distinctUntilChanged()

    companion object {
        const val PERIODIC = "fern_auto_backup"
        const val NOW = "fern_auto_backup_now"
        private const val FLEX_DIVISOR = 4L
        private const val BACKOFF_MINUTES = 30L
    }
}
