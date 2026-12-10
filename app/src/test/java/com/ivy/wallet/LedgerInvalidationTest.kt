package com.ivy.wallet

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.ivy.base.model.TransactionType
import com.ivy.data.db.RoomDbTransactionRunner
import com.ivy.data.db.entity.ExchangeRateEntity
import com.ivy.data.db.entity.TransactionEntity
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.time.Instant
import java.util.UUID

/**
 * PERF-05 (PR-06): the balance widget follows every committed write, through Room's invalidation
 * tracker, instead of each screen remembering to refresh it; and Room only reports a write once its
 * transaction has committed, so the widget never calculates from data that could still roll back.
 */
@RunWith(AndroidJUnit4::class)
class LedgerInvalidationTest {
    private val app = ApplicationProvider.getApplicationContext<IvyAndroidApp>()

    @Before
    fun workManager() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app,
            Configuration.Builder().setExecutor(SynchronousExecutor()).setWorkerFactory(app.workerFactory).build(),
        )
    }

    private fun widgetWork() =
        WorkManager.getInstance(app).getWorkInfosForUniqueWork("wallet_balance_widget_update").get()

    /** Runs the main looper, where the app's collector runs, until [done] or 5 seconds. */
    private fun awaitMain(done: () -> Boolean): Boolean {
        val end = System.nanoTime() + 5_000_000_000L
        while (System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (done()) return true
            Thread.sleep(10)
        }
        return done()
    }

    @Test
    fun `a committed write refreshes the balance widget, whichever code wrote it`() {
        awaitMain { true } // lets the app start collecting
        // Work left by an earlier test's app may exist: the write must enqueue a new request.
        val before = widgetWork().map { it.id }.toSet()

        // Repeated: Room starts tracking a table asynchronously after the app subscribes.
        awaitMain {
            runBlocking { app.db.writeExchangeRatesDao.save(ExchangeRateEntity("USD", "EUR", 0.9)) }
            widgetWork().any { it.id !in before }
        } shouldBe true
    }

    @Test
    fun `a failing enqueue is logged and the next write still gets its update`(): Unit = runBlocking {
        val writes = MutableSharedFlow<Unit>()
        val seen = mutableListOf<Int>()
        val collector = launch(Dispatchers.Default) {
            writes.enqueueOnEach {
                seen += seen.size
                if (seen.size == 1) error("WorkManager unavailable")
            }
        }
        writes.subscriptionCount.first { it > 0 }
        writes.emit(Unit)
        writes.emit(Unit)
        seen shouldBe listOf(0, 1)
        collector.isActive shouldBe true

        // Cancellation is not swallowed: it ends the collection.
        collector.cancel()
        collector.join()
        collector.isCancelled shouldBe true
    }

    @Test
    fun `a rolled back write is never reported`(): Unit = runBlocking {
        val reported = Channel<Set<String>>(Channel.UNLIMITED)
        val collector = launch(Dispatchers.Default) {
            app.db.invalidationTracker.createFlow("transactions", emitInitialState = false)
                .collect { reported.send(it) }
        }
        delay(300)
        val row = TransactionEntity(
            accountId = UUID.randomUUID(),
            type = TransactionType.INCOME,
            amount = 1.0,
            dateTime = Instant.EPOCH,
        )
        runCatching {
            RoomDbTransactionRunner(app.db).run {
                app.db.writeTransactionDao.save(row)
                error("rolled back")
            }
        }
        delay(500)
        reported.tryReceive().isSuccess shouldBe false
        collector.cancel()
    }

    @Test
    fun `writes inside a transaction are reported only after it commits`(): Unit = runBlocking {
        val reported = Channel<Set<String>>(Channel.UNLIMITED)
        val collector = launch(Dispatchers.Default) {
            app.db.invalidationTracker.createFlow("transactions", emitInitialState = false)
                .collect { reported.send(it) }
        }
        val row = TransactionEntity(
            accountId = UUID.randomUUID(),
            type = TransactionType.INCOME,
            amount = 1.0,
            dateTime = Instant.EPOCH,
        )
        // Room starts tracking asynchronously: wait until a plain write is reported, then drain.
        withTimeout(5_000) {
            do app.db.writeTransactionDao.save(row) while (withTimeoutOrNull(100) { reported.receive() } == null)
        }
        while (reported.tryReceive().isSuccess) Unit

        RoomDbTransactionRunner(app.db).run {
            app.db.writeTransactionDao.save(row.copy(amount = 2.0))
            delay(300)
            reported.tryReceive().isSuccess shouldBe false
        }

        withTimeout(5_000) { reported.receive() } shouldContain "transactions"
        collector.cancel()
    }
}
