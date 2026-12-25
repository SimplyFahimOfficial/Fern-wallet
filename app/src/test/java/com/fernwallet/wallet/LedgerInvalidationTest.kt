package com.fernwallet.wallet

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.entity.ExchangeRateEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.widget.balance.WalletBalanceWidgetReceiver
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * PERF-05 (PR-06): the balance widget follows every committed write, through Room's invalidation
 * tracker, instead of each screen remembering to refresh it; and Room only reports a write once its
 * transaction has committed, so the widget never calculates from data that could still roll back.
 */
@RunWith(AndroidJUnit4::class)
class LedgerInvalidationTest {
    private val app = ApplicationProvider.getApplicationContext<FernAndroidApp>()

    @Before
    fun workManager() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app,
            Configuration.Builder().setExecutor(SynchronousExecutor()).setWorkerFactory(app.workerFactory).build(),
        )
    }

    private fun widgetWork() =
        WorkManager.getInstance(app).getWorkInfosForUniqueWork("wallet_balance_widget_update").get()

    /** Runs the main looper, where the app's collector runs, until [done] or [seconds]. */
    private fun awaitMain(seconds: Long = 5, done: () -> Boolean): Boolean {
        val end = System.nanoTime() + seconds * 1_000_000_000L
        while (System.nanoTime() < end) {
            // Advances the looper's clock too: the app's collector debounces, and a delay never ends otherwise.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(LOOPER_STEP_MILLIS))
            if (done()) return true
            Thread.sleep(10)
        }
        return done()
    }

    /** A balance widget on the home screen: without one the app asks for no update at all. */
    private fun placeWidget() {
        val info = AppWidgetProviderInfo().apply {
            provider = ComponentName(app.packageName, WalletBalanceWidgetReceiver::class.java.name)
        }
        shadowOf(AppWidgetManager.getInstance(app)).addBoundWidget(WIDGET_ID, info)
    }

    /**
     * Writes, then waits out the debounce for an update. Repeated, since Room starts tracking a table asynchronously
     * after the app subscribes and the first writes can go unreported; each write restarts the debounce, so they are
     * spaced further apart than it is long.
     */
    private fun writesUntilUpdated(before: Set<UUID>): Boolean {
        repeat(6) {
            runBlocking { app.db.writeExchangeRatesDao.save(ExchangeRateEntity("USD", "EUR", 0.9)) }
            if (awaitMain(seconds = 1) { widgetWork().any { it.id !in before } }) return true
        }
        return false
    }

    @Test
    fun `a committed write refreshes the balance widget, whichever code wrote it`() {
        placeWidget()
        awaitMain { true } // lets the app start collecting
        // Work left by an earlier test's app may exist: the write must enqueue a new request.
        val before = widgetWork().map { it.id }.toSet()

        writesUntilUpdated(before) shouldBe true
    }

    @Test
    fun `with no balance widget on the home screen a write starts no update`() {
        awaitMain { true }
        val before = widgetWork().map { it.id }.toSet()

        writesUntilUpdated(before) shouldBe false
    }

    private val row = TransactionEntity(
        accountId = UUID.randomUUID(),
        type = TransactionType.INCOME,
        amount = 1.0,
        dateTime = Instant.EPOCH,
    )

    /** A collector of "transactions" reports, started only once Room is really tracking the table. */
    private suspend fun CoroutineScope.tracked(): Pair<Job, Channel<Set<String>>> {
        val reported = Channel<Set<String>>(Channel.UNLIMITED)
        val collector = launch(Dispatchers.Default) {
            app.db.invalidationTracker.createFlow("transactions", emitInitialState = false)
                .collect { reported.send(it) }
        }
        // Room starts tracking asynchronously: write until a write is reported, then drain.
        withTimeout(5_000) {
            do app.db.writeTransactionDao.save(row) while (withTimeoutOrNull(100) { reported.receive() } == null)
        }
        delay(100) // reports of the writes above may still be coalescing
        while (reported.tryReceive().isSuccess) Unit
        return collector to reported
    }

    @Test
    fun `a failing enqueue is logged and the next write still gets its update`(): Unit = runBlocking {
        val writes = MutableSharedFlow<Unit>()
        val enqueued = Channel<Int>(Channel.UNLIMITED)
        val calls = AtomicInteger()
        val collector = launch(Dispatchers.Default) {
            writes.enqueueOnEach {
                enqueued.trySend(calls.incrementAndGet())
                if (calls.get() == 1) error("WorkManager unavailable")
            }
        }
        writes.subscriptionCount.first { it > 0 }
        writes.emit(Unit)
        withTimeout(5_000) { enqueued.receive() } shouldBe 1
        writes.emit(Unit)
        withTimeout(5_000) { enqueued.receive() } shouldBe 2
        collector.isActive shouldBe true
        collector.cancel()
    }

    @Test
    fun `a CancellationException from enqueue ends the collection instead of being swallowed`(): Unit = runBlocking {
        val writes = MutableSharedFlow<Unit>()
        val collector = launch(Dispatchers.Default) {
            writes.enqueueOnEach { throw CancellationException("stopped") }
        }
        writes.subscriptionCount.first { it > 0 }
        writes.emit(Unit)
        withTimeout(5_000) { collector.join() }
        collector.isCancelled shouldBe true
    }

    @Test
    fun `a rolled back write is never reported`(): Unit = runBlocking {
        val (collector, reported) = tracked()
        runCatching {
            RoomDbTransactionRunner(app.db).run {
                app.db.writeTransactionDao.save(row.copy(amount = 2.0))
                error("rolled back")
            }
        }
        delay(500) // a report would arrive within this window; there is nothing to wait for otherwise
        reported.tryReceive().isSuccess shouldBe false
        collector.cancel()
    }

    @Test
    fun `writes inside a transaction are reported only after it commits`(): Unit = runBlocking {
        val (collector, reported) = tracked()
        RoomDbTransactionRunner(app.db).run {
            app.db.writeTransactionDao.save(row.copy(amount = 2.0))
            delay(300)
            reported.tryReceive().isSuccess shouldBe false
        }
        withTimeout(5_000) { reported.receive() } shouldContain "transactions"
        collector.cancel()
    }

    private companion object {
        const val WIDGET_ID = 7
        const val LOOPER_STEP_MILLIS = 50L
    }
}
