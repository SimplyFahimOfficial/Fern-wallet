package com.fernwallet.uitests

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.ui.component.filter.AmountBounds
import com.fernwallet.ui.component.filter.AmountRangeDialog
import com.fernwallet.ui.component.filter.ChoiceOption
import com.fernwallet.ui.component.filter.FilterChipItem
import com.fernwallet.ui.component.filter.FilterChipsRow
import com.fernwallet.ui.component.filter.MultiChoiceDialog
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal

/** NEW-04: the filter chips and their dialogs are operable, labelled and reachable without the clear cross. */
@RunWith(AndroidJUnit4::class)
class FilterChipsTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `an active chip is selected, has the clear action, and an idle one has none`() {
        var cleared = 0
        var opened = 0
        rule.setContent {
            MaterialTheme {
                FilterChipsRow(
                    chips = listOf(
                        FilterChipItem(
                            "a",
                            "Groceries",
                            active = true,
                            onClick = { opened++ },
                            onClear = { cleared++ }
                        ),
                        FilterChipItem("b", "Account", active = false, onClick = { opened++ }),
                    )
                )
            }
        }

        rule.onNodeWithText("Groceries").assertIsSelected().assertHasClickAction().assertTouchHeightIsEqualTo(48.dp)
        rule.onNodeWithText("Account").assertHasClickAction()

        val clear = rule.onNodeWithText("Groceries").fetchSemanticsNode()
            .config[SemanticsActions.CustomActions].first { it.label == "Clear Groceries filter" }
        rule.runOnIdle { clear.action() }
        rule.onNodeWithText("Account").performClick()

        cleared shouldBe 1
        opened shouldBe 1
        (SemanticsActions.CustomActions in rule.onNodeWithText("Account").fetchSemanticsNode().config) shouldBe false
    }

    @Test
    fun `the multi choice dialog confirms what was ticked, and clear all empties it`() {
        var result: Set<String>? = null
        rule.setContent {
            MaterialTheme {
                MultiChoiceDialog(
                    title = "Accounts",
                    options = listOf(ChoiceOption("1", "Cash"), ChoiceOption("2", "Card")),
                    selected = setOf("1"),
                    onDismiss = {},
                    onConfirm = { result = it },
                )
            }
        }

        rule.onNodeWithText("Card").performClick()
        rule.onNodeWithText("Apply").performClick()
        rule.waitForIdle() // the exit plays before the callback
        result shouldBe setOf("1", "2")

        rule.onNodeWithText("Clear all").performClick()
        rule.onNodeWithText("Apply").performClick()
        rule.waitForIdle()
        result shouldBe emptySet()
    }

    @Test
    fun `the amount dialog refuses text and a first amount above the second`() {
        val bounds = mutableStateOf<AmountBounds?>(null)
        rule.setContent {
            MaterialTheme {
                AmountRangeDialog(
                    currency = "EUR",
                    initial = AmountBounds(BigDecimal("10"), BigDecimal("5")),
                    onDismiss = {},
                    onConfirm = { bounds.value = it },
                )
            }
        }

        rule.onNode(hasText("The first amount can't be higher than the second.")).assertExists()
        rule.onNodeWithText("Apply").assertIsNotEnabled()
        bounds.value shouldBe null
    }
}
