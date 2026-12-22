@file:Suppress("MaximumLineLength", "MaxLineLength", "MagicNumber")

package com.fernwallet.uitests

import com.fernwallet.base.Toaster
import com.fernwallet.base.resource.ResourceProvider
import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.db.dao.read.ExchangeRatesDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.domain.bulk.BulkChange
import com.fernwallet.domain.bulk.BulkOutcome
import com.fernwallet.domain.bulk.BulkTransactionEditor
import com.fernwallet.domain.bulk.BulkUndo
import com.fernwallet.domain.bulk.UndoResult
import com.fernwallet.ui.notice.NoticeController
import com.fernwallet.ui.selection.BulkActions
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.slot
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.util.UUID

/**
 * INT-08 / NEW-06, the review findings on Undo: it is registered the moment the change is committed (not after a
 * reload that can be cancelled), survives the screen going away, and is never offered or run once all data was
 * erased or replaced.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BulkActionsTest {
    private val editor = mockk<BulkTransactionEditor>()
    private val controller = NoticeController()
    private val observer = DataObserver()
    private val toaster = mockk<Toaster>(relaxed = true)
    private val resources = mockk<ResourceProvider> {
        every { getString(any()) } returns "text"
        every { getString(any(), *anyVararg()) } returns "text"
    }
    private val actions = BulkActions(
        editor = editor,
        undoController = controller,
        dataObserver = observer,
        resources = resources,
        toaster = toaster,
        exchangeRatesDao = mockk<ExchangeRatesDao>(relaxed = true),
        settingsDao = mockk<SettingsDao>(relaxed = true),
    )
    private val ids = setOf(UUID.randomUUID())
    private var undone = 0
    private val undo = BulkUndo {
        undone++
        UndoResult(1, 0)
    }
    private val outcome = BulkOutcome(changed = 1, unchanged = 0, skipped = emptyMap(), undo = undo)

    @Test
    fun `Undo is offered when the change commits, even if the screen's job is cancelled meanwhile`() = runTest {
        val gate = CompletableDeferred<Unit>()
        coEvery { editor.apply(any(), any(), any()) } coAnswers { gate.await().let { outcome } }
        val job = launch { actions.run(ids, BulkChange.Delete) }
        runCurrent()

        job.cancel() // leaving the screen, or a newer reload, while the database transaction runs
        gate.complete(Unit)
        job.join()

        (controller.current != null) shouldBe true
        controller.undo(requireNotNull(controller.current))
        undone shouldBe 1
    }

    @Test
    fun `lists are told after the change and after Undo`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { editor.apply(any(), any(), any()) } returns outcome
        val events = mutableListOf<DataWriteEvent>()
        observer.writeEvents.onEach { events += it }.launchIn(backgroundScope)

        actions.run(ids, BulkChange.Delete)
        events shouldBe listOf(DataWriteEvent.TransactionsChanged)
        controller.undo(requireNotNull(controller.current))

        events shouldBe listOf(DataWriteEvent.TransactionsChanged, DataWriteEvent.TransactionsChanged)
    }

    @Test
    fun `no Undo is offered if the wallet was replaced while the change ran`() = runTest {
        coEvery { editor.apply(any(), any(), any()) } coAnswers { observer.markWalletReplaced().let { outcome } }

        actions.run(ids, BulkChange.Delete)

        controller.current shouldBe null
    }

    @Test
    fun `no Undo is offered if a wipe began while the change ran`() = runTest {
        coEvery { editor.apply(any(), any(), any()) } coAnswers { controller.invalidateAll().let { outcome } }

        actions.run(ids, BulkChange.Delete)

        controller.current shouldBe null
    }

    @Test
    fun `the Undo asks the wallet check, which fails once the wallet was replaced`() = runTest {
        val guard = slot<() -> Boolean>()
        coEvery { editor.apply(any(), any(), capture(guard)) } returns outcome
        actions.run(ids, BulkChange.Delete)

        guard.captured() shouldBe true
        observer.markWalletReplaced() // a backup restore, its Undo, or "Delete all data"
        guard.captured() shouldBe false
    }

    @Test
    fun `rows only added or a rolled-back delete do not take the Undo away`() = runTest {
        coEvery { editor.apply(any(), any(), any()) } returns outcome
        actions.run(ids, BulkChange.Delete)

        observer.post(DataWriteEvent.AllDataChange) // a CSV import adding rows, a failed account delete
        controller.undo(requireNotNull(controller.current))

        undone shouldBe 1
    }

    @Test
    fun `an Undo shown before a wipe is refused by the controller`() = runTest {
        coEvery { editor.apply(any(), any(), any()) } returns outcome
        actions.run(ids, BulkChange.Delete)
        val message = requireNotNull(controller.current)

        controller.invalidateAll()
        controller.undo(message)

        undone shouldBe 0
    }

    @Test
    fun `an empty selection costs no scan of the list`() = runTest {
        val host = com.fernwallet.ui.selection.SelectionHost(actions, backgroundScope)

        host.total { error("the list was scanned") } shouldBe null
    }
}
