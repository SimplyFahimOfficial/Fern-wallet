package com.fernwallet.wallet

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.fernwallet.wallet.domain.deprecated.logic.notification.TransactionReminderWorker
import com.fernwallet.wallet.domain.deprecated.logic.notification.CreditCardReminderWorker
import com.fernwallet.widget.balance.WalletBalanceWidgetWorker
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The real app (Robolectric) builds every @HiltWorker through its HiltWorkerFactory, as WorkManager
 * does. Without the androidx.hilt compiler the factory has no entries and WorkManager falls back to a
 * (Context, WorkerParameters) constructor these workers don't have: reminders and the widget never ran.
 */
@RunWith(AndroidJUnit4::class)
class HiltWorkersTest {
    private val app = ApplicationProvider.getApplicationContext<FernAndroidApp>()

    private inline fun <reified W : ListenableWorker> run(): ListenableWorker.Result {
        val worker = TestListenableWorkerBuilder<W>(app).setWorkerFactory(app.workerFactory).build()
        worker.shouldBeInstanceOf<W>()
        return worker.startWork().get()
    }

    @Test
    fun `balance widget worker is built and finishes without a widget`() {
        run<WalletBalanceWidgetWorker>() shouldBe ListenableWorker.Result.success()
    }

    @Test
    fun `transaction reminder worker is built and runs`() {
        run<TransactionReminderWorker>() shouldBe ListenableWorker.Result.success()
    }

    @Test
    fun `credit card reminder worker is built and runs`() {
        run<CreditCardReminderWorker>() shouldBe ListenableWorker.Result.success()
    }
}
