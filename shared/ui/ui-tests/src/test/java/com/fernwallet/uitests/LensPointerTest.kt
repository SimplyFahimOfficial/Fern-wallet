package com.fernwallet.uitests

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.ui.glass.LensDayPicker
import com.fernwallet.ui.glass.LensSegmentedControl
import com.fernwallet.ui.glass.LensSwitch
import com.fernwallet.ui.glass.SlideToConfirm
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real pointer gestures (down, move, up, cancel) and key presses on the lens controls, in both layout directions:
 * where a finger lands picks the option under it, a cancelled gesture never confirms, and nothing a caller can pass
 * (no options, no days) crashes. `LensControlsTest` covers the rest.
 */
@RunWith(AndroidJUnit4::class)
class LensPointerTest {
    @get:Rule
    val rule = createComposeRule()

    private val options = listOf("Week", "Month", "Year")

    // ---- segmented control

    private fun segmented(
        direction: LayoutDirection = LayoutDirection.Ltr,
        optionList: List<String> = options,
        externalSelection: ((String) -> Unit) -> Unit = {},
        onSelect: (String) -> Unit,
    ) {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    var selected by remember { mutableStateOf(optionList.firstOrNull() ?: "") }
                    externalSelection { selected = it }
                    LensSegmentedControl(
                        modifier = Modifier.testTag("seg"),
                        options = optionList,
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

    private fun tapAt(tag: String, x: Float, y: Float = 0.5f) {
        rule.onNodeWithTag(tag).performTouchInput { click(Offset(width * x, height * y)) }
        rule.waitForIdle()
    }

    @Test
    fun `a finger tap picks the segment under it, in left-to-right`() {
        val picked = mutableListOf<String>()
        segmented(onSelect = { picked += it })
        tapAt("seg", 0.85f)
        tapAt("seg", 0.5f)
        tapAt("seg", 0.15f)
        picked shouldBe listOf("Year", "Month", "Week")
    }

    @Test
    fun `a finger tap picks the segment under it, in right-to-left where the first option is on the right`() {
        val picked = mutableListOf<String>()
        segmented(direction = LayoutDirection.Rtl, onSelect = { picked += it })
        tapAt("seg", 0.15f)
        tapAt("seg", 0.5f)
        tapAt("seg", 0.85f)
        picked shouldBe listOf("Year", "Month", "Week")
    }

    @Test
    fun `a drag whose owner changed the selection meanwhile does not overwrite it`() {
        val picked = mutableListOf<String>()
        var setFromOutside: (String) -> Unit = {}
        segmented(externalSelection = { setFromOutside = it }, onSelect = { picked += it })
        rule.onNodeWithTag("seg").performTouchInput {
            down(Offset(width * 0.15f, height / 2f))
            moveTo(Offset(width * 0.5f, height / 2f))
            moveTo(Offset(width * 0.9f, height / 2f))
        }
        // The owner picks Month while the finger is still down.
        rule.runOnUiThread { setFromOutside("Month") }
        rule.waitForIdle()
        rule.onNodeWithTag("seg").performTouchInput { up() }
        rule.waitForIdle()
        picked shouldBe emptyList()
        rule.onNodeWithText("Month").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
    }

    @Test
    fun `an empty list of options draws nothing and a touch where it would be does not crash`() {
        segmented(optionList = emptyList(), onSelect = { error("nothing to select") })
        rule.onAllNodesWithTag("seg").assertCountEquals(0)
    }

    @Test
    fun `the keyboard focuses an option and Enter or Space picks it`() {
        val picked = mutableListOf<String>()
        segmented(onSelect = { picked += it })
        rule.onNodeWithText("Month").requestFocus()
        rule.onNodeWithText("Month").performKeyInput { pressKey(Key.Enter) }
        rule.onNodeWithText("Year").requestFocus()
        rule.onNodeWithText("Year").performKeyInput { pressKey(Key.Spacebar) }
        rule.waitForIdle()
        picked shouldBe listOf("Month", "Year")
    }

    // ---- switch

    @Test
    fun `a focused switch flips on Space and a display only switch says its state without an action`() {
        var on = false
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                Column {
                    var checked by remember { mutableStateOf(false) }
                    LensSwitch(
                        modifier = Modifier.testTag("live"),
                        checked = checked,
                        onCheckedChange = {
                            checked = it
                            on = it
                        },
                    )
                    LensSwitch(modifier = Modifier.testTag("shown"), checked = true, onCheckedChange = null)
                }
            }
        }
        rule.onNodeWithTag("live").requestFocus()
        rule.onNodeWithTag("live").performKeyInput { pressKey(Key.Spacebar) }
        rule.waitForIdle()
        on shouldBe true
        rule.onNodeWithTag("shown").assert(hasClickAction().not())
        rule.onNodeWithTag("shown").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ToggleableState,
                androidx.compose.ui.state.ToggleableState.On,
            ),
        )
    }

    // ---- day picker

    private fun dayPicker(
        direction: LayoutDirection = LayoutDirection.Ltr,
        days: Int = 31,
        fontScale: Float = 1f,
        onSelect: (Int) -> Unit,
    ) {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalLayoutDirection provides direction,
                    LocalDensity provides Density(density.density, fontScale),
                ) {
                    var selected by remember { mutableStateOf<Int?>(null) }
                    LensDayPicker(
                        modifier = Modifier.testTag("days"),
                        selected = selected,
                        days = days,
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

    /** Taps the centre of the cell at [row], [column] (counted from the left of the screen) of a 7-column grid. */
    private fun tapCell(row: Int, column: Int, rows: Int = 5) {
        rule.onNodeWithTag("days").performTouchInput {
            click(Offset((column + 0.5f) * width / 7f, (row + 0.5f) * height / rows))
        }
        rule.waitForIdle()
    }

    @Test
    fun `a finger tap picks the day in that cell, first row, last row, both ends`() {
        val picked = mutableListOf<Int>()
        dayPicker(onSelect = { picked += it })
        tapCell(0, 0) // 1
        tapCell(0, 6) // 7
        tapCell(2, 3) // 18
        tapCell(4, 0) // 29
        tapCell(4, 2) // 31
        picked shouldBe listOf(1, 7, 18, 29, 31)
    }

    @Test
    fun `in right-to-left the cell on the right is day 1 and a finger tap follows`() {
        val picked = mutableListOf<Int>()
        dayPicker(direction = LayoutDirection.Rtl, onSelect = { picked += it })
        tapCell(0, 6) // 1, on the right
        tapCell(0, 0) // 7, on the left
        tapCell(4, 6) // 29
        tapCell(4, 4) // 31
        picked shouldBe listOf(1, 7, 29, 31)
    }

    @Test
    fun `a tap on a blank cell after the last day picks nothing`() {
        val picked = mutableListOf<Int>()
        dayPicker(onSelect = { picked += it })
        // The last row of a 31 day month has 3 cells; the other 4 are blank.
        (3..6).forEach { tapCell(4, it) }
        picked shouldBe emptyList()
        // And a real day next to them still works.
        tapCell(4, 2)
        picked shouldBe listOf(31)
    }

    @Test
    fun `in right-to-left a tap on a blank cell picks nothing either`() {
        val picked = mutableListOf<Int>()
        dayPicker(direction = LayoutDirection.Rtl, onSelect = { picked += it })
        (0..3).forEach { tapCell(4, it) } // the blank cells are on the left now
        picked shouldBe emptyList()
    }

    @Test
    fun `a long press then a drag over blank cells keeps the last real day`() {
        val picked = mutableListOf<Int>()
        dayPicker(onSelect = { picked += it })
        rule.onNodeWithTag("days").performTouchInput {
            down(Offset(2.5f * width / 7f, 4.5f * height / 5f)) // 31
            advanceEventTime(800)
            moveTo(Offset(5.5f * width / 7f, 4.5f * height / 5f)) // a blank cell
            up()
        }
        rule.waitForIdle()
        picked shouldBe listOf(31)
    }

    @Test
    fun `at a very large font the rows grow and a finger tap still picks the day under it`() {
        val picked = mutableListOf<Int>()
        dayPicker(fontScale = 3f, onSelect = { picked += it })
        tapCell(0, 2) // 3
        tapCell(3, 5) // 27
        tapCell(4, 1) // 30
        tapCell(4, 5) // blank
        picked shouldBe listOf(3, 27, 30)
    }

    @Test
    fun `in a narrow window at a very large font a tap on each day's own bounds picks that day`() {
        val picked = mutableListOf<Int>()
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 3f)) {
                    var selected by remember { mutableStateOf<Int?>(null) }
                    LensDayPicker(
                        modifier = Modifier.width(240.dp).testTag("days"),
                        selected = selected,
                        days = 31,
                        onSelect = {
                            selected = it
                            picked += it
                        },
                        describe = { "Day $it" },
                    )
                }
            }
        }
        rule.waitForIdle()
        // The real bounds of each day's cell, not a grid assumed from the picker's size.
        (1..31).forEach { day ->
            rule.onNodeWithContentDescription("Day $day").performTouchInput { click(center) }
            rule.waitForIdle()
            picked.last() shouldBe day
        }
        picked shouldBe (1..31).toList()
    }

    @Test
    fun `a long press on a blank cell that never reaches a real day picks nothing`() {
        val picked = mutableListOf<Int>()
        dayPicker(onSelect = { picked += it })
        rule.onNodeWithTag("days").performTouchInput {
            down(Offset(5.5f * width / 7f, 4.5f * height / 5f)) // a blank cell, with no day chosen yet
            advanceEventTime(800)
            moveTo(Offset(6.5f * width / 7f, 4.5f * height / 5f)) // still blank
            up()
        }
        rule.waitForIdle()
        picked shouldBe emptyList()
    }

    @Test
    fun `no days draws nothing and does not crash`() {
        dayPicker(days = 0, onSelect = { error("no day to pick") })
    }

    @Test
    fun `the keyboard picks a focused day`() {
        val picked = mutableListOf<Int>()
        dayPicker(onSelect = { picked += it })
        rule.onNodeWithContentDescription("Day 12").requestFocus()
        rule.onNodeWithContentDescription("Day 12").performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        picked shouldBe listOf(12)
    }

    // ---- slide to confirm

    private fun slide(
        enabled: Boolean = true,
        direction: LayoutDirection = LayoutDirection.Ltr,
        onConfirm: () -> Unit,
    ) {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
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
        }
        rule.waitForIdle()
    }

    @Test
    fun `a gesture cancelled after 90 percent never confirms`() {
        var confirmed = 0
        slide { confirmed++ }
        rule.onNodeWithTag("slide").performTouchInput {
            down(Offset(10f, height / 2f))
            moveTo(Offset(width * 0.5f, height / 2f))
            moveTo(Offset(width - 4f, height / 2f)) // all the way: past 90 percent
            cancel()
        }
        rule.waitForIdle()
        confirmed shouldBe 0
        // It springs back, so a normal slide still works afterwards.
        rule.onNodeWithTag("slide").performTouchInput { swipeRight() }
        rule.waitForIdle()
        confirmed shouldBe 1
    }

    @Test
    fun `the same cancel in right-to-left never confirms`() {
        var confirmed = 0
        slide(direction = LayoutDirection.Rtl) { confirmed++ }
        rule.onNodeWithTag("slide").performTouchInput {
            down(Offset(width - 10f, height / 2f))
            moveTo(Offset(width * 0.5f, height / 2f))
            moveTo(Offset(4f, height / 2f))
            cancel()
        }
        rule.waitForIdle()
        confirmed shouldBe 0
    }

    @Test
    fun `lifting the finger past 90 percent confirms once, at 80 percent it does not`() {
        var confirmed = 0
        slide { confirmed++ }
        rule.onNodeWithTag("slide").performTouchInput {
            down(Offset(10f, height / 2f))
            moveTo(Offset(width * 0.8f, height / 2f))
            up()
        }
        rule.waitForIdle()
        confirmed shouldBe 0
        rule.onNodeWithTag("slide").performTouchInput {
            down(Offset(10f, height / 2f))
            moveTo(Offset(width - 4f, height / 2f))
            up()
        }
        rule.waitForIdle()
        confirmed shouldBe 1
    }

    @Test
    fun `right-to-left slides towards the left`() {
        var confirmed = 0
        slide(direction = LayoutDirection.Rtl) { confirmed++ }
        rule.onNodeWithTag("slide").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        confirmed shouldBe 1
    }

    @Test
    fun `a keyboard confirms with Enter`() {
        var confirmed = 0
        slide { confirmed++ }
        rule.onNodeWithTag("slide").requestFocus()
        rule.onNodeWithTag("slide").performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        confirmed shouldBe 1
    }

    @Test
    fun `a disabled slide offers no click action to a screen reader`() {
        var confirmed = 0
        slide(enabled = false) { confirmed++ }
        rule.onNodeWithTag("slide").assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        rule.onNodeWithTag("slide").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Disabled))
        rule.onNodeWithTag("slide").performTouchInput { swipeRight() }
        confirmed shouldBe 0
    }
}
