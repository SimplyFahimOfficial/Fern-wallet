@file:Suppress("MaximumLineLength", "MaxLineLength", "Wrapping", "ArgumentListWrapping", "VariableNaming", "MagicNumber")

package com.ivy.uitests

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivy.balance.BalanceEvent
import com.ivy.balance.BalanceState
import com.ivy.balance.InsightsScreenForTest
import com.ivy.base.legacy.Theme
import com.ivy.data.insights.MonthBucket
import com.ivy.design.system.motion.MotionPreferences
import com.ivy.domain.insights.CategoryComparison
import com.ivy.domain.insights.CategorySpend
import com.ivy.domain.insights.InsightsResult
import com.ivy.domain.insights.InsightsSpan
import com.ivy.domain.insights.TrendPoint
import com.ivy.domain.insights.TrendSeries
import com.ivy.legacy.IvyWalletPreview
import com.ivy.ui.component.chart.rememberAnimatedValues
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import kotlinx.collections.immutable.persistentMapOf
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/** NEW-03 and MOT-06: the trends screen reads out, can be driven without touch, hides amounts, and moves calmly. */
@RunWith(AndroidJUnit4::class)
class InsightsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @After
    fun resetMotion() {
        MotionPreferences.reduceMotion = false
    }

    private val food = UUID.fromString("00000000-0000-0000-0000-00000000000f")

    private fun result(converted: Boolean = true): InsightsResult {
        fun bucket(i: Int) =
            MonthBucket(
                i,
                Instant.parse("2026-%02d-01T00:00:00Z".format(i + 7)),
                Instant.parse("2026-%02d-01T00:00:00Z".format(i + 8)),
            )
        val points = listOf(
            TrendPoint(bucket(0), BigDecimal(8000), BigDecimal(1500), BigDecimal(2900), BigDecimal(2300)),
            TrendPoint(bucket(1), BigDecimal(8600), BigDecimal(1400), BigDecimal(3100), BigDecimal(2500)),
            TrendPoint(bucket(2), BigDecimal(10900), BigDecimal(1100), BigDecimal(3200), BigDecimal(1200)),
        )
        return InsightsResult(
            baseCurrency = "EUR",
            series = TrendSeries(points, listOf("JPY"), convertedAtCurrentRates = converted),
            categories = CategoryComparison(
                listOf(
                    CategorySpend(food, BigDecimal(420), BigDecimal(380)),
                    CategorySpend(null, BigDecimal(90), null)
                ),
                periodsAveraged = 3,
                missingRates = emptyList(),
            ),
            netWorthAfterPlanned = BigDecimal(9500),
            plannedImpact = BigDecimal(-300),
            missingRates = listOf("JPY"),
        )
    }

    private fun show(state: BalanceState, events: MutableList<BalanceEvent> = mutableListOf()) = events.also {
        rule.setContent { IvyWalletPreview(Theme.LIGHT) { InsightsScreenForTest(state) { event -> it += event } } }
    }

    private val base get() = BalanceState(
        loading = false,
        insights = result(),
        selected = 2,
        categoryNames = persistentMapOf(food to "Food"),
    )

    @Test
    fun `the figures, the valuation note and the missing rate are on screen`() {
        show(base)

        rule.onNodeWithText("Net worth", useUnmergedTree = true).assertExistsCompat()
        rule.onNodeWithText("After planned payments in the next 30 days", substring = true).assertExistsCompat()
        scrollTo(hasText("Past months are valued", substring = true))
        rule.onAllNodesWithText("9,800.00 EUR", substring = true).assertCountAtLeast(1) // 10,900 - 1,100
        rule.onNodeWithText("Past months are valued at today's exchange rates", substring = true).assertExistsCompat()
        scrollTo(hasText("JPY", substring = true))
        rule.onNodeWithText("JPY", substring = true).assertExistsCompat()
    }

    @Test
    fun `the valuation note is only shown when something was converted`() {
        show(base.copy(insights = result(converted = false)))

        rule.onAllNodesWithText("Past months are valued", substring = true).assertCountAtLeast(0)
        rule.onAllNodesWithText("Past months are valued", substring = true).fetchSemanticsNodes().size shouldBe 0
    }

    @Test
    fun `the span buttons ask for the span`() {
        val events = show(base)

        rule.onNodeWithText("12 months").performClick()
        rule.onNodeWithText("All").performClick()

        events shouldBe listOf(
            BalanceEvent.OnSetSpan(InsightsSpan.TwelveMonths),
            BalanceEvent.OnSetSpan(InsightsSpan.AllHistory),
        )
    }

    @Test
    fun `every month is also a labelled row, so the charts are not the only way in`() {
        val events = show(base.copy(selected = 1))

        val row = hasContentDescription("Jul 26: net worth", substring = true)
        scrollTo(row)
        rule.onNode(row).assertExistsCompat()
        rule.onNode(hasContentDescription("Aug 26: net worth", substring = true)).apply {
            assertSelectedCompat()
        }
        rule.onNode(row).performClick()

        events shouldBe listOf(BalanceEvent.OnSelect(0))
    }

    @Test
    fun `a screen reader can move the chart between months`() {
        val events = show(base)

        val chart = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
            .fetchSemanticsNodes()
            .first { node ->
                node.config[SemanticsActions.CustomActions].any { it.label == "Previous month" }
            }
        val previous = chart.config[SemanticsActions.CustomActions].first { it.label == "Previous month" }
        val next = chart.config[SemanticsActions.CustomActions].first { it.label == "Next month" }
        rule.runOnIdle {
            previous.action() shouldBe true // from March (2) to February
            next.action() shouldBe false // already the latest month
        }

        events shouldBe listOf(BalanceEvent.OnSelect(1))
        chart.config[SemanticsProperties.ContentDescription].joinToString().contains("Net worth over 3 months") shouldBe true
    }

    @Test
    fun `with the balance hidden no amount is on screen or in what a screen reader reads`() {
        show(base.copy(hidden = true))

        rule.onAllNodesWithText("9,800", substring = true).fetchSemanticsNodes().size shouldBe 0
        rule.onAllNodesWithText("10,900", substring = true).fetchSemanticsNodes().size shouldBe 0
        val allDescriptions = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
            .fetchSemanticsNodes().joinToString { it.config[SemanticsProperties.ContentDescription].joinToString() }
        allDescriptions.contains("10,900") shouldBe false
        allDescriptions.contains("9,800") shouldBe false
        allDescriptions.contains("\u2022\u2022\u2022") shouldBe true
    }

    @Test
    fun `categories read as a sentence and say how far from the average`() {
        show(base)
        scrollTo(hasContentDescription("Food:", substring = true))
        rule.onNode(hasContentDescription("Food: 420.00 EUR this period, average 380.00 EUR", substring = true))
            .assertExistsCompat()
        rule.onNode(hasText("40.00 EUR more", substring = true)).assertExistsCompat()
    }

    @Test
    fun `chart values move through in-between values, unless motion is reduced`() {
        var values by mutableStateOf(listOf(listOf(10.0, 20.0)))
        val frames = mutableListOf<List<List<Double>>>()
        rule.setContent {
            frames += rememberAnimatedValues(values)
            Column { Text("x") }
        }
        rule.waitForIdle()

        rule.runOnUiThread { values = listOf(listOf(30.0, 40.0)) }
        rule.waitForIdle()
        frames.last() shouldBe listOf(listOf(30.0, 40.0)) // there at the end
        // and on the way: a frame that is neither where it was nor where it is going
        frames.any { it[0][1] > 20.0 && it[0][1] < 40.0 } shouldBe true

        MotionPreferences.reduceMotion = true
        frames.clear()
        rule.runOnUiThread { values = listOf(listOf(50.0, 60.0)) }
        rule.waitForIdle()
        frames.last() shouldBe listOf(listOf(50.0, 60.0))
        withClue("frames: $frames") { frames.none { it[0][1] > 40.0 && it[0][1] < 60.0 } shouldBe true }
    }

    /** The screen is a lazy list: bring [matcher] into the composition before looking for it. */
    private fun scrollTo(matcher: SemanticsMatcher) {
        rule.onNode(hasScrollAction()).performScrollToNode(matcher)
    }

    @Test
    fun `debug chart values settle`() {
        var values by mutableStateOf(listOf(listOf(10.0, 20.0)))
        var seen = listOf<List<Double>>()
        rule.setContent {
            seen = rememberAnimatedValues(values)
            Column { Text("x") }
        }
        rule.waitForIdle()
        rule.runOnUiThread { values = listOf(listOf(30.0, 40.0)) }
        rule.waitForIdle()
        seen shouldBe listOf(listOf(30.0, 40.0))
    }

    // Small adapters so the assertions read the same everywhere.
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsCompat() = assertExists()
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertSelectedCompat() =
        this.assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))

    private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertCountAtLeast(min: Int) {
        (fetchSemanticsNodes().size >= min) shouldBe true
    }
}
