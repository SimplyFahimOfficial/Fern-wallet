package com.fernwallet.wallet

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.fernwallet.data.backup.auto.AutoBackupWorker
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class RetiredWorkTest {
    @Test
    fun `a job stored under a removed class is cancelled, so KEEP can schedule it again`() {
        val app = ApplicationProvider.getApplicationContext<FernAndroidApp>()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app,
            Configuration.Builder().setExecutor(SynchronousExecutor()).setWorkerFactory(app.workerFactory).build(),
        )
        val work = WorkManager.getInstance(app)
        fun request() = PeriodicWorkRequestBuilder<AutoBackupWorker>(12, TimeUnit.HOURS)
            .setInitialDelay(12, TimeUnit.HOURS)
        // An old build's job carries its class name as a tag.
        val stored = request().addTag("com.ivy.data.backup.auto.AutoBackupWorker").build()
        work.enqueueUniquePeriodicWork("job", ExistingPeriodicWorkPolicy.KEEP, stored).result.get()

        cancelRetiredWork(work)
        val fresh = request().build()
        work.enqueueUniquePeriodicWork("job", ExistingPeriodicWorkPolicy.KEEP, fresh).result.get()

        val info = work.getWorkInfosForUniqueWork("job").get().single()
        info.id shouldBe fresh.id
        info.state shouldBe WorkInfo.State.ENQUEUED
    }
}
