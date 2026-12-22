package com.fernwallet.ui.notice

import com.fernwallet.base.ToastRequest
import com.fernwallet.ui.R
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** What a screen can rely on when it posts a message: who replaces whom, what stays, and that Undo runs once. */
@OptIn(ExperimentalCoroutinesApi::class)
class NoticeControllerTest {
    private val controller = NoticeController()

    private val texts get() = controller.notices.map { it.text ?: "res${it.textRes}" }

    @Test
    fun `a quick message replaces the quick message on screen, in the same slot`() {
        controller.notify(NoticeType.Info, "one")
        val slot = controller.notices.single().slot

        controller.notify(NoticeType.Success, "two")

        texts shouldContainExactly listOf("two")
        controller.notices.single().slot shouldBe slot
    }

    @Test
    fun `a failure keeps its place when quick messages arrive, and a second failure does not replace it`() {
        controller.notify(NoticeType.Error, "save failed")
        controller.notify(NoticeType.Info, "a")
        controller.notify(NoticeType.Info, "b")
        controller.notify(NoticeType.Error, "export failed")

        texts shouldContainExactly listOf("save failed", "b", "export failed")
    }

    @Test
    fun `the same message again is counted, and restarts its timer`() {
        controller.notify(NoticeType.Error, "save failed")
        val first = controller.notices.single()

        controller.notify(NoticeType.Error, "save failed")
        controller.notify(NoticeType.Error, "save failed")

        val shown = controller.notices.single()
        shown.count shouldBe 3
        shown.slot shouldBe first.slot
        (shown.id > first.id) shouldBe true
    }

    @Test
    fun `failures stay until dismissed, other messages and an Undo leave on their own`() {
        controller.notify(NoticeType.Error, "e")
        controller.notify(NoticeType.Info, "i")
        controller.show(R.string.undo) {}

        controller.notices.map { it.timeoutMillis } shouldContainExactly listOf(0L, 4_000L, 5_000L)
    }

    @Test
    fun `a newer Undo replaces the older one but not a failure`() {
        controller.notify(NoticeType.Error, "e")
        controller.show(R.string.transaction_deleted) {}
        controller.show(R.string.planned_skipped) {}

        controller.notices.map { it.textRes } shouldContainExactly listOf(0, R.string.planned_skipped)
        controller.current?.textRes shouldBe R.string.planned_skipped
    }

    @Test
    fun `with too many messages failures are drawn first, the newest next, in the order they arrived`() {
        controller.notify(NoticeType.Error, "e1")
        controller.show(R.string.undo) {}
        controller.notify(NoticeType.Info, "quick")
        controller.notify(NoticeType.Error, "e2")

        controller.notices.visible().map { it.text } shouldContainExactly listOf("e1", "e2")
        controller.notices.visible(limit = 3).map { it.text ?: "undo" } shouldContainExactly listOf("e1", "quick", "e2")
    }

    @Test
    fun `a dismissed message is gone, and dismissing a replaced one does nothing`() {
        controller.notify(NoticeType.Info, "one")
        val old = controller.notices.single()
        controller.notify(NoticeType.Info, "two")

        controller.dismiss(old) // already replaced
        texts shouldContainExactly listOf("two")

        controller.dismiss(controller.notices.single())
        controller.notices.shouldBeEmpty()
    }

    @Test
    fun `Undo runs once however often it is tapped, shows progress meanwhile, then says it is done in place`() =
        runTest(UnconfinedTestDispatcher()) {
            val gate = CompletableDeferred<Unit>()
            var undone = 0
            controller.show(R.string.transaction_deleted) {
                undone++
                gate.await()
            }
            val message = requireNotNull(controller.current)

            val first = launch { controller.undo(message) }
            val second = launch { controller.undo(message) }
            controller.notices.single().type shouldBe NoticeType.Loading
            controller.notices.single().slot shouldBe message.slot

            gate.complete(Unit)
            first.join()
            second.join()

            undone shouldBe 1
            controller.notices.single().type shouldBe NoticeType.Success
            controller.notices.single().textRes shouldBe R.string.undone
            controller.notices.single().slot shouldBe message.slot
        }

    @Test
    fun `an Undo shown before all data was erased is refused`() = runTest {
        var restored = false
        controller.show(R.string.transaction_deleted) { restored = true }
        val message = requireNotNull(controller.current)

        controller.invalidateAll()
        controller.undo(message)

        restored shouldBe false
        controller.notices.shouldBeEmpty()
    }

    @Test
    fun `no Undo is offered for a change that began before the data was erased`() {
        val before = controller.epoch
        controller.invalidateAllBlocking()

        controller.showSince(before, R.string.transaction_deleted) {} shouldBe false
        controller.notices.shouldBeEmpty()
    }

    @Test
    fun `an Undo that fails leaves no spinner behind`() = runTest {
        controller.show(R.string.transaction_deleted) { error("boom") }

        runCatching { controller.undo(requireNotNull(controller.current)) }

        controller.notices.shouldBeEmpty()
    }

    @Test
    fun `what the Toaster is asked to say becomes a message, and a failure a failure`() = runTest {
        controller.collect(
            flowOf(ToastRequest("exported", isError = false), ToastRequest("save failed", isError = true))
        )

        controller.notices.map { it.type to it.text } shouldContainExactly listOf(
            NoticeType.Info to "exported",
            NoticeType.Error to "save failed",
        )
    }

    private fun NoticeController.invalidateAllBlocking() = kotlinx.coroutines.runBlocking { invalidateAll() }
}
