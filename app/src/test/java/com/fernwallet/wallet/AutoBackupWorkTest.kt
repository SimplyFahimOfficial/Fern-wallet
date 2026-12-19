package com.fernwallet.wallet

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.data.backup.auto.AutoBackupConfig
import com.fernwallet.data.backup.auto.AutoBackupInterval
import com.fernwallet.data.backup.auto.AutoBackupScheduler
import com.fernwallet.data.backup.auto.AutoBackupWorker
import com.fernwallet.data.backup.auto.SharedPrefsAutoBackupStore
import io.kotest.matchers.shouldBe
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * NEW-01 through the real WorkManager (Robolectric): what is scheduled, with which constraints, and that no
 * network is asked for.
 */
@RunWith(AndroidJUnit4::class)
class AutoBackupWorkTest {
    private val app = ApplicationProvider.getApplicationContext<FernAndroidApp>()
    private val store by lazy { SharedPrefsAutoBackupStore(SharedPrefs(app)) }
    private val scheduler get() = app.autoBackupScheduler

    @Before
    fun workManager() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app,
            Configuration.Builder().setExecutor(SynchronousExecutor()).setWorkerFactory(app.workerFactory).build(),
        )
        store.clear()
    }

    private fun infos(name: String): List<WorkInfo> = WorkManager.getInstance(app).getWorkInfosForUniqueWork(name).get()

    @Test
    fun `the worker is built by the Hilt factory, and with nothing set up it does nothing`() {
        val worker = TestListenableWorkerBuilder<AutoBackupWorker>(app).setWorkerFactory(app.workerFactory).build()

        worker.startWork().get() shouldBe ListenableWorker.Result.success()
    }

    @Test
    fun `turning it on schedules one periodic job that needs a battery that is not low and no network`() {
        store.saveConfig(
            AutoBackupConfig(enabled = true, folderUri = "content://tree/b", interval = AutoBackupInterval.WEEKLY)
        )

        scheduler.sync(replace = true)

        val info = infos(AutoBackupScheduler.PERIODIC).single()
        info.state shouldBe WorkInfo.State.ENQUEUED
        info.constraints.requiresBatteryNotLow() shouldBe true
        info.constraints.requiredNetworkType shouldBe NetworkType.NOT_REQUIRED
        info.periodicityInfo!!.repeatIntervalMillis shouldBe TimeUnit.DAYS.toMillis(7)
    }

    @Test
    fun `a changed interval replaces the schedule, and starting the app does not push it back`() {
        store.saveConfig(
            AutoBackupConfig(enabled = true, folderUri = "content://tree/b", interval = AutoBackupInterval.DAILY)
        )
        scheduler.sync(replace = true)
        val first = infos(AutoBackupScheduler.PERIODIC).single()

        scheduler.sync(replace = false)
        infos(AutoBackupScheduler.PERIODIC).single().id shouldBe first.id

        store.saveConfig(store.config().copy(interval = AutoBackupInterval.WEEKLY))
        scheduler.sync(replace = true)
        infos(AutoBackupScheduler.PERIODIC).single { it.state == WorkInfo.State.ENQUEUED }
            .periodicityInfo!!.repeatIntervalMillis shouldBe TimeUnit.DAYS.toMillis(7)
    }

    @Test
    fun `turning it off or having no folder cancels the schedule`() {
        store.saveConfig(AutoBackupConfig(enabled = true, folderUri = "content://tree/b"))
        scheduler.sync(replace = true)

        store.saveConfig(store.config().copy(enabled = false))
        scheduler.sync(replace = true)

        infos(AutoBackupScheduler.PERIODIC).all { it.state == WorkInfo.State.CANCELLED } shouldBe true
    }

    @Test
    fun `back up now is one job at a time`() {
        scheduler.runNow()
        scheduler.runNow()

        infos(AutoBackupScheduler.NOW).size shouldBe 1
    }
}
