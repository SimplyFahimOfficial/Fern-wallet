@file:Suppress("MaximumLineLength", "MaxLineLength", "MagicNumber", "FunctionNaming")

package com.fernwallet.uitests

import android.content.Context
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.ToastRequest
import com.fernwallet.base.Toaster
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.resource.ResourceProvider
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.design.system.motion.MotionPreferences
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.ui.R
import com.fernwallet.ui.notice.NoticeController
import com.fernwallet.ui.notice.NoticeHost
import com.fernwallet.ui.notice.NoticeType
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowToast

/** The notice host: what stays, what goes, what a screen reader is told, and that Undo and failures keep working. */
@RunWith(AndroidJUnit4::class)
class NoticeHostTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val controller = NoticeController()
    private val requests = MutableSharedFlow<ToastRequest>(extraBufferCapacity = 8)

    @After
    fun resetMotion() {
        MotionPreferences.reduceMotion = false
    }

    private fun show() = rule.setContent {
        FernWalletPreview(Theme.LIGHT) { NoticeHost(controller = controller, requests = requests) }
    }

    private fun post(block: () -> Unit) {
        rule.runOnIdle { block() }
        rule.waitForIdle()
    }

    private fun onText(text: String) = rule.onNode(hasText(text), useUnmergedTree = true)

    @Test
    fun `a failure stays on screen, however long it has been there, until it is dismissed`() {
        show()
        post { controller.notify(NoticeType.Error, "Save failed") }
        onText("Save failed").assertExists()

        rule.mainClock.advanceTimeBy(120_000)
        rule.waitForIdle()
        onText("Save failed").assertExists()

        rule.onAllNodesWithLabel("Dismiss").onFirst().performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()

        controller.notices.shouldBeEmpty()
        rule.onAllNodes(hasText("Save failed"), useUnmergedTree = true).fetchSemanticsNodes().size shouldBe 0
    }

    @Test
    fun `a quick message leaves on its own, also with animations removed`() {
        MotionPreferences.reduceMotion = true
        show()
        post { controller.notify(NoticeType.Info, "Exported") }
        onText("Exported").assertExists() // no wait for the circle to open: reduced motion opens it at once

        rule.mainClock.advanceTimeBy(4_500)
        rule.waitForIdle()

        controller.notices.shouldBeEmpty()
    }

    @Test
    fun `Undo runs once, then the same pill says Undone`() {
        var undone = 0
        show()
        post { controller.show(R.string.transaction_deleted) { undone++ } }
        onText("Undo").assertExists()
        val slot = controller.notices.single().slot

        onText("Undo").performClick()
        rule.waitForIdle()

        undone shouldBe 1
        controller.notices.single().slot shouldBe slot
        onText("Undone").assertExists()
        rule.mainClock.advanceTimeBy(2_500)
        rule.waitForIdle()
        controller.notices.shouldBeEmpty()
    }

    @Test
    fun `a screen reader hears a failure at once and the others politely, and can dismiss either`() {
        show()
        post {
            controller.notify(NoticeType.Error, "Save failed")
            controller.notify(NoticeType.Info, "Exported")
        }

        fun liveRegion(text: String) = rule.onAllNodes(
            hasText(text),
            useUnmergedTree = true
        ).fetchSemanticsNodes().first()
            .let { node ->
                generateSequence(
                    node
                ) { it.parent }.firstNotNullOf { it.config.getOrNull(SemanticsProperties.LiveRegion) }
            }
        liveRegion("Save failed") shouldBe LiveRegionMode.Assertive
        liveRegion("Exported") shouldBe LiveRegionMode.Polite

        val dismissable = rule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions),
            useUnmergedTree = true
        )
            .fetchSemanticsNodes()
        dismissable.size shouldBe 2
        dismissable.forEach { node ->
            node.config[SemanticsActions.CustomActions].map { it.label } shouldBe listOf("Dismiss")
        }
    }

    @Test
    fun `flicking a message sideways dismisses it`() {
        show()
        post { controller.notify(NoticeType.Info, "Exported") }

        onText("Exported").performTouchInput { swipeRight() }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()

        controller.notices.shouldBeEmpty()
    }

    @Test
    fun `what the Toaster is asked to say appears in the host`() {
        show()
        rule.runOnIdle { requests.tryEmit(ToastRequest("Backup saved", isError = false)) }
        rule.waitForIdle()

        onText("Backup saved").assertExists()
    }

    // ---- Toaster: in the host while one is listening, a system toast when none is (locked, in the background).

    private fun toaster(): Toaster {
        val resources = mockk<ResourceProvider> { every { getString(R.string.save_failed) } returns "Save failed" }
        val dispatchers = mockk<DispatchersProvider> { every { main } returns Dispatchers.Unconfined }
        return Toaster(context, resources, dispatchers)
    }

    @Test
    fun `with no host listening a message is a system toast, so none is lost while locked`() = runBlocking<Unit> {
        toaster().error(R.string.save_failed)

        ShadowToast.getTextOfLatestToast() shouldBe "Save failed"
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `with a host listening a message goes to it and is not also a toast`() = runTest(UnconfinedTestDispatcher()) {
        ShadowToast.reset()
        val toaster = toaster()
        val received = mutableListOf<ToastRequest>()
        val job = launch { toaster.requests.collect { received += it } }

        toaster.error(R.string.save_failed)
        toaster.show("Exported")

        received shouldBe listOf(ToastRequest("Save failed", isError = true), ToastRequest("Exported", isError = false))
        ShadowToast.shownToastCount() shouldBe 0
        job.cancel()
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithLabel(label: String) =
        onAllNodes(
            SemanticsMatcher("click label $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label },
            useUnmergedTree = true,
        )
}
