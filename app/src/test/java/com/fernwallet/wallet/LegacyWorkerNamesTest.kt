package com.fernwallet.wallet

import android.annotation.SuppressLint
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.data.backup.auto.AutoBackupConfig
import com.fernwallet.data.backup.auto.AutoBackupInterval
import com.fernwallet.data.backup.auto.AutoBackupScheduler
import com.fernwallet.data.backup.auto.AutoBackupWorker
import com.fernwallet.data.backup.auto.SharedPrefsAutoBackupStore
import com.fernwallet.wallet.domain.deprecated.logic.notification.CreditCardReminderScheduler
import com.fernwallet.wallet.domain.deprecated.logic.notification.CreditCardReminderWorker
import com.fernwallet.wallet.domain.deprecated.logic.notification.TransactionReminderLogic
import com.fernwallet.wallet.domain.deprecated.logic.notification.TransactionReminderWorker
import com.fernwallet.widget.balance.WalletBalanceWidgetWorker
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeIn
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.mockk
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * Builds from before the package rename stored the `com.ivy` worker class names in WorkManager's database,
 * and every scheduler uses KEEP, so those jobs are never replaced. These tests persist such jobs and check
 * that the app still runs them, keeps them (same id, constraints, period) and never adds a second one.
 */
@RunWith(AndroidJUnit4::class)
class LegacyWorkerNamesTest {
    private val app = ApplicationProvider.getApplicationContext<FernAndroidApp>()
    private val work get() = WorkManager.getInstance(app)
    private val store by lazy { SharedPrefsAutoBackupStore(SharedPrefs(app)) }

    @Before
    @After
    fun noAutomaticBackupConfigured() = store.clear()

    // The names builds before the rename stored: a permanent contract, do not derive them from the classes.
    private val legacy = mapOf<String, Class<out ListenableWorker>>(
        "com.ivy.data.backup.auto.AutoBackupWorker" to AutoBackupWorker::class.java,
        "com.ivy.wallet.domain.deprecated.logic.notification.CreditCardReminderWorker" to
            CreditCardReminderWorker::class.java,
        "com.ivy.wallet.domain.deprecated.logic.notification.TransactionReminderWorker" to
            TransactionReminderWorker::class.java,
        "com.ivy.widget.balance.WalletBalanceWidgetWorker" to WalletBalanceWidgetWorker::class.java,
    )

    private fun initWorkManager(upgraded: Boolean) {
        val config = if (upgraded) {
            Configuration.Builder(app.workManagerConfiguration)
        } else {
            // What the app would use without the compatibility mapping.
            Configuration.Builder().setWorkerFactory(app.workerFactory)
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(app, config.setExecutor(SynchronousExecutor()).build())
    }

    /** A request exactly as an old build persisted it: current constraints and timing, old class name. */
    @SuppressLint("RestrictedApi")
    private fun <R : WorkRequest> R.storedAs(oldName: String): R = apply { workSpec.workerClassName = oldName }

    private fun oneTime(oldName: String, worker: Class<out ListenableWorker>) =
        OneTimeWorkRequest.Builder(worker).build().storedAs(oldName)

    private fun periodic(oldName: String, worker: Class<out ListenableWorker>, constraints: Constraints) =
        PeriodicWorkRequest.Builder(worker, 12, TimeUnit.HOURS).setConstraints(constraints).build().storedAs(oldName)

    private fun infos(name: String): List<WorkInfo> = work.getWorkInfosForUniqueWork(name).get()

    @Test
    fun `the four legacy names are the ones builds before the rename stored, and map to existing workers`() {
        LegacyWorkerNames.current.keys.toList() shouldContainExactly legacy.keys.toList()
        legacy.forEach { (old, worker) ->
            val current = LegacyWorkerNames.current.getValue(old)
            current shouldBe worker.name
            ListenableWorker::class.java.isAssignableFrom(Class.forName(current)) shouldBe true
        }
    }

    @Test
    fun `the factory maps a legacy name and passes every other name through untouched`() {
        val asked = mutableListOf<String>()
        val recorder = object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, p: WorkerParameters) =
                null.also { asked += workerClassName }
        }
        val factory = LegacyWorkerNameFactory(recorder)
        val params = mockk<WorkerParameters>()

        factory.createWorker(app, "com.ivy.data.backup.auto.AutoBackupWorker", params)
        factory.createWorker(app, AutoBackupWorker::class.java.name, params)
        factory.createWorker(app, "com.example.Other", params)

        val backup = AutoBackupWorker::class.java.name
        asked shouldContainExactly listOf(backup, backup, "com.example.Other")
    }

    @Test
    fun `a job stored under each legacy name still runs after the upgrade`() {
        initWorkManager(upgraded = true)
        legacy.entries.forEachIndexed { i, (old, worker) ->
            val request = oneTime(old, worker)
            work.enqueueUniqueWork("legacy-$i", ExistingWorkPolicy.KEEP, request).result.get()

            // Built and run: some workers ask for a retry under Robolectric (no Glance host, no data), none fail.
            val ran = listOf(WorkInfo.State.SUCCEEDED, WorkInfo.State.ENQUEUED)
            withClue(old) { infos("legacy-$i").single().state shouldBeIn ran }
        }
    }

    @Test
    fun `without the mapping the same stored jobs fail, which is what this guards against`() {
        initWorkManager(upgraded = false)
        legacy.entries.forEachIndexed { i, (old, worker) ->
            work.enqueueUniqueWork("legacy-$i", ExistingWorkPolicy.KEEP, oneTime(old, worker)).result.get()

            infos("legacy-$i").single().state shouldBe WorkInfo.State.FAILED
        }
    }

    @Test
    fun `starting the upgraded app keeps the stored automatic backup schedule and adds no second job`() {
        initWorkManager(upgraded = true)
        store.saveConfig(
            AutoBackupConfig(enabled = true, folderUri = "content://tree/b", interval = AutoBackupInterval.WEEKLY)
        )
        val stored = periodic(
            "com.ivy.data.backup.auto.AutoBackupWorker",
            AutoBackupWorker::class.java,
            Constraints.Builder().setRequiresBatteryNotLow(true).build(),
        )
        work.enqueueUniquePeriodicWork(AutoBackupScheduler.PERIODIC, ExistingPeriodicWorkPolicy.KEEP, stored)
            .result.get()

        app.autoBackupScheduler.sync(replace = false) // what every app start does

        val info = infos(AutoBackupScheduler.PERIODIC).single()
        info.id shouldBe stored.id
        info.state shouldBe WorkInfo.State.ENQUEUED
        info.constraints.requiresBatteryNotLow() shouldBe true
        info.periodicityInfo!!.repeatIntervalMillis shouldBe TimeUnit.HOURS.toMillis(12)
    }

    @Test
    fun `starting the upgraded app keeps the stored reminder schedules and adds no second job`() {
        initWorkManager(upgraded = true)
        val cardJob = periodic(
            "com.ivy.wallet.domain.deprecated.logic.notification.CreditCardReminderWorker",
            CreditCardReminderWorker::class.java,
            Constraints.NONE,
        )
        val trnJob = periodic(
            "com.ivy.wallet.domain.deprecated.logic.notification.TransactionReminderWorker",
            TransactionReminderWorker::class.java,
            Constraints.NONE,
        )
        work.enqueueUniquePeriodicWork("credit_card_reminder_work_v1", ExistingPeriodicWorkPolicy.KEEP, cardJob)
            .result.get()
        work.enqueueUniquePeriodicWork("transaction_reminder_work_v2", ExistingPeriodicWorkPolicy.KEEP, trnJob)
            .result.get()

        CreditCardReminderScheduler(app).schedule()
        TransactionReminderLogic(app, SharedPrefs(app)).scheduleReminder()

        infos("credit_card_reminder_work_v1").single().id shouldBe cardJob.id
        infos("transaction_reminder_work_v2").single().id shouldBe trnJob.id
    }

    @Test
    fun `a stored balance widget refresh is replaced by one job, not duplicated`() {
        initWorkManager(upgraded = true)
        val stored = oneTime("com.ivy.widget.balance.WalletBalanceWidgetWorker", WalletBalanceWidgetWorker::class.java)
        work.enqueueUniqueWork("wallet_balance_widget_update", ExistingWorkPolicy.KEEP, stored).result.get()

        WalletBalanceWidgetWorker.enqueue(app)

        val after = infos("wallet_balance_widget_update").single()
        after.id shouldNotBe stored.id
        after.state shouldNotBe WorkInfo.State.FAILED
    }
}
