package com.fernwallet.uitests

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.design.system.motion.MotionPreferences
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.ui.glass.LensDayPicker
import com.fernwallet.ui.glass.LensSegmentedControl
import com.fernwallet.ui.glass.LensSwitch
import com.fernwallet.ui.glass.SlideToConfirm
import io.kotest.matchers.shouldBe
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Behaviour of the lens controls on the JVM: what a tap, a drag and a screen reader's click select, in left-to-right
 * and right-to-left layouts and at a large font. The drawn lens itself is checked by the screenshots, not here.
 */
@RunWith(AndroidJUnit4::class)
class LensControlsTest {
    @get:Rule
    val rule = createComposeRule()

    @After
    fun reset() {
        MotionPreferences.reduceMotion = false
    }

    private val options = listOf("Week", "Month", "Year")

    private fun segmented(
        direction: LayoutDirection = LayoutDirection.Ltr,
        fontScale: Float = 1f,
        onSelect: (String) -> Unit,
        initial: String = options.first(),
    ) {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalLayoutDirection provides direction,
                    LocalDensity provides Density(density.density, fontScale),
                ) {
                    var selected by remember { mutableStateOf(initial) }
                    LensSegmentedControl(
                        modifier = Modifier.testTag("seg"),
                        options = options,
                        selected = selected,
                        onSelect = {
                            selected = it
                            onSelect(it)
                        },
                        label = { it },
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `a tap on a segment selects it`() {
        val picked = mutableListOf<String>()
        segmented(onSelect = { picked += it })
        rule.onNodeWithText("Month").performClick()
        rule.waitForIdle()
        picked shouldBe listOf("Month")
        rule.onNodeWithText("Month").assertIsDisplayed()
    }

    @Test
    fun `a drag across the track lands on the far segment, and back lands on the first`() {
        val picked = mutableListOf<String>()
        segmented(onSelect = { picked += it })
        rule.onNodeWithTag("seg").performTouchInput { swipeRight() }
        rule.waitForIdle()
        picked.last() shouldBe "Year"
        rule.onNodeWithTag("seg").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        picked.last() shouldBe "Week"
    }

    @Test
    fun `a screen reader click selects without any gesture`() {
        val picked = mutableListOf<String>()
        segmented(onSelect = { picked += it })
        rule.onNodeWithText("Year").performSemanticsAction(SemanticsActions.OnClick)
        picked shouldBe listOf("Year")
    }

    @Test
    fun `in right-to-left the first option is on the right and a tap still picks the option under the finger`() {
        val picked = mutableListOf<String>()
        segmented(direction = LayoutDirection.Rtl, onSelect = { picked += it }, initial = "Year")
        rule.onNodeWithText("Week").performClick()
        rule.onNodeWithText("Month").performClick()
        rule.waitForIdle()
        picked shouldBe listOf("Week", "Month")
        // A swipe towards the start edge (the right) goes to the first option in right-to-left.
        rule.onNodeWithTag("seg").performTouchInput { swipeRight() }
        rule.waitForIdle()
        picked.last() shouldBe "Week"
    }

    @Test
    fun `at twice the font size every label is still shown and the control is at least 48 dp`() {
        segmented(fontScale = 2f, onSelect = {})
        options.forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.onNodeWithTag("seg").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `with animations removed a selection still lands`() {
        MotionPreferences.reduceMotion = true
        val picked = mutableListOf<String>()
        segmented(onSelect = { picked += it })
        rule.onNodeWithText("Month").performClick()
        rule.waitForIdle()
        picked shouldBe listOf("Month")
    }

    @Test
    fun `rapid taps on different segments each register once, in order`() {
        val picked = mutableListOf<String>()
        segmented(onSelect = { picked += it })
        repeat(3) {
            rule.onNodeWithText("Year").performClick()
            rule.onNodeWithText("Week").performClick()
        }
        rule.waitForIdle()
        picked shouldBe listOf("Year", "Week", "Year", "Week", "Year", "Week")
    }

    // ---- switch

    private fun switchRow(initial: Boolean = false, interactive: Boolean = true, onChange: (Boolean) -> Unit = {}) {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                var on by remember { mutableStateOf(initial) }
                val onChangeOrNull: ((Boolean) -> Unit)? = if (interactive) {
                    { value ->
                        on = value
                        onChange(value)
                    }
                } else {
                    null
                }
                LensSwitch(
                    modifier = Modifier.testTag("switch"),
                    checked = on,
                    onCheckedChange = onChangeOrNull,
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `a tap flips the switch and a switch has the switch role with its state`() {
        val seen = mutableListOf<Boolean>()
        switchRow(onChange = { seen += it })
        rule.onNodeWithTag("switch").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        rule.onNodeWithTag("switch").performClick()
        rule.onNodeWithTag("switch").performClick()
        rule.waitForIdle()
        seen shouldBe listOf(true, false)
    }

    @Test
    fun `dragging the knob across the track turns it on and back turns it off`() {
        val seen = mutableListOf<Boolean>()
        switchRow(onChange = { seen += it })
        rule.onNodeWithTag("switch").performTouchInput { swipeRight() }
        rule.waitForIdle()
        seen shouldBe listOf(true)
        rule.onNodeWithTag("switch").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        seen shouldBe listOf(true, false)
    }

    @Test
    fun `a display-only switch takes no touches and has no click action`() {
        val seen = mutableListOf<Boolean>()
        switchRow(interactive = false, onChange = { seen += it })
        rule.onNodeWithTag("switch").assert(hasClickAction().not())
        rule.onNodeWithTag("switch").performTouchInput { swipeRight() }
        seen shouldBe emptyList()
    }

    // ---- day picker

    private fun dayPicker(direction: LayoutDirection = LayoutDirection.Ltr, onSelect: (Int) -> Unit) {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    var selected by remember { mutableStateOf<Int?>(null) }
                    LensDayPicker(
                        modifier = Modifier.testTag("days"),
                        selected = selected,
                        days = 31,
                        onSelect = {
                            selected = it
                        onSelect(it)
                        },
                        describe = { "Day $it" },
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `a tap on a day picks that day, first, middle and last, with its spoken name`() {
        val picked = mutableListOf<Int>()
        dayPicker(onSelect = { picked += it })
        listOf(1, 15, 31).forEach { rule.onNodeWithText(it.toString()).performClick() }
        rule.waitForIdle()
        picked shouldBe listOf(1, 15, 31)
        rule.onNodeWithContentDescription("Day 15").assertIsDisplayed()
    }

    @Test
    fun `in right-to-left the grid is mirrored and a tap still picks the day under the finger`() {
        val picked = mutableListOf<Int>()
        dayPicker(direction = LayoutDirection.Rtl, onSelect = { picked += it })
        listOf(1, 7, 8, 31).forEach { rule.onNodeWithText(it.toString()).performClick() }
        rule.waitForIdle()
        picked shouldBe listOf(1, 7, 8, 31)
    }

    @Test
    fun `a screen reader can pick any day`() {
        val picked = mutableListOf<Int>()
        dayPicker(onSelect = { picked += it })
        rule.onNodeWithContentDescription("Day 20").performSemanticsAction(SemanticsActions.OnClick)
        picked shouldBe listOf(20)
    }

    // ---- slide to confirm

    private fun slide(enabled: Boolean = true, onConfirm: () -> Unit) {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                Column {
                    SlideToConfirm(
                        modifier = Modifier.width(300.dp).testTag("slide"),
                        label = "Delete",
                        enabled = enabled,
                        onConfirm = onConfirm,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `sliding all the way confirms once`() {
        var confirmed = 0
        slide { confirmed++ }
        rule.onNodeWithTag("slide").performTouchInput { swipeRight() }
        rule.waitForIdle()
        confirmed shouldBe 1
    }

    @Test
    fun `letting go early confirms nothing`() {
        var confirmed = 0
        slide { confirmed++ }
        rule.onNodeWithTag("slide").performTouchInput {
            down(centerLeft + androidx.compose.ui.geometry.Offset(30f, 0f))
            moveTo(center)
            up()
        }
        rule.waitForIdle()
        confirmed shouldBe 0
    }

    @Test
    fun `a screen reader's click confirms, a second one while it is busy does not`() {
        var confirmed = 0
        slide { confirmed++ }
        rule.onNodeWithTag("slide").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("slide").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        confirmed shouldBe 1
    }

    @Test
    fun `a disabled slide neither slides nor confirms`() {
        var confirmed = 0
        slide(enabled = false) { confirmed++ }
        rule.onNodeWithTag("slide").performTouchInput { swipeRight() }
        rule.onNodeWithTag("slide").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        confirmed shouldBe 0
    }
}
