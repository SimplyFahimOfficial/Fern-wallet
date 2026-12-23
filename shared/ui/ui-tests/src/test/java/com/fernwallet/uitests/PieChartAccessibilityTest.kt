package com.fernwallet.uitests

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.piechart.CategoryAmount
import com.fernwallet.piechart.PieChart
import io.kotest.matchers.shouldBe
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * The chart for a screen reader: a node holds fewer than 32 custom actions (more makes the platform throw when an
 * accessibility service asks for it), so each category is its own node. Names and percentages only, never amounts.
 */
@RunWith(AndroidJUnit4::class)
class PieChartAccessibilityTest {
    @get:Rule
    val rule = createComposeRule()

    private fun category(name: String) = Category(
        name = NotBlankTrimmedString.unsafe(name),
        color = ColorInt(0xFF3366CC.toInt()),
        icon = null,
        id = CategoryId(UUID.randomUUID()),
        orderNum = 0.0,
    )

    private fun show(count: Int, onClick: (Category?) -> Unit = {}): List<Category> {
        val categories = (1..count).map { category("Category $it") }
        // Distinct amounts, so every category has its own wedge and its own rank.
        val amounts = categories.mapIndexed { i, c -> CategoryAmount(category = c, amount = 1000.0 - i * 10.0) }
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                PieChart(
                    type = TransactionType.EXPENSE,
                    categoryAmounts = amounts.toImmutableList(),
                    selectedCategory = null,
                    onCategoryClick = onClick,
                )
            }
        }
        rule.waitForIdle()
        return categories
    }

    @Test
    fun `a chart with more categories than a node has action slots stays within the limit`() {
        show(count = 80)

        val chart = rule.onNode(
            SemanticsMatcher("the chart's summary") {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.singleOrNull()?.contains(", ") == true
            },
        ).fetchSemanticsNode()
        val actions = chart.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        (actions.size < 32) shouldBe true

        // Every category is still reachable, each as its own node.
        rule.onAllNodes(hasClickAction()).assertCountEquals(80)
    }

    @Test
    fun `selecting a category from its own node reports that category`() {
        val clicked = mutableListOf<Category?>()
        val categories = show(count = 5, onClick = { clicked += it })

        rule.onAllNodes(hasClickAction())[2].performSemanticsAction(SemanticsActions.OnClick)

        clicked shouldBe listOf(categories[2])
    }

    @Test
    fun `descriptions carry the name and the percentage and never an amount`() {
        show(count = 3)

        val labels = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            .map { it.config[SemanticsProperties.ContentDescription].single() }
        labels.size shouldBe 3
        labels.all { it.startsWith("Category ") && it.endsWith("%") } shouldBe true
        labels.none { label -> Regex("""\d{3,}""").containsMatchIn(label) } shouldBe true
    }

    @Test
    fun `touching a category node's own spot selects that wedge, as painted`() {
        val clicked = mutableListOf<Category?>()
        val categories = show(count = 6, onClick = { clicked += it })

        // The node sits on its wedge, so a real touch there lands on the same category.
        for ((index, category) in categories.withIndex()) {
            clicked.clear()
            rule.onAllNodes(hasClickAction())[index].performTouchInput { click(Offset(width / 2f, height / 2f)) }
            clicked shouldBe listOf(category)
        }
    }

    @Test
    fun `tiny neighbouring wedges still get nodes of their own, none hidden behind another`() {
        val categories = listOf(category("Big"), category("Tiny one"), category("Tiny two"))
        val amounts = listOf(10_000.0, 1.0, 1.0).mapIndexed { i, a -> CategoryAmount(categories[i], a) }
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                PieChart(
                    type = TransactionType.EXPENSE,
                    categoryAmounts = amounts.toImmutableList(),
                    selectedCategory = null,
                )
            }
        }
        rule.waitForIdle()

        val bounds = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
        bounds.size shouldBe 3
        bounds.toSet().size shouldBe 3
    }

    @Test
    fun `with many tiny categories every node keeps a spot no later node covers, so none is dropped from traversal`() {
        // Android's accessibility traversal drops a node that the nodes drawn after it cover completely.
        val big = (1..4).map { category("Big $it") }
        val tiny = (1..60).map { category("Tiny $it") }
        val amounts = big.map { CategoryAmount(it, 10_000.0) } + tiny.map { CategoryAmount(it, 1.0) }
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                PieChart(
                    type = TransactionType.EXPENSE,
                    categoryAmounts = amounts.toImmutableList(),
                    selectedCategory = null,
                )
            }
        }
        rule.waitForIdle()

        val nodes = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        nodes.size shouldBe amounts.size
        val bounds = nodes.map { it.boundsInRoot }
        val covered = mutableListOf<String>()
        for ((index, own) in bounds.withIndex()) {
            val later = bounds.drop(index + 1)
            var free = false
            var y = own.top.toInt()
            while (y < own.bottom.toInt() && !free) {
                var x = own.left.toInt()
                while (x < own.right.toInt() && !free) {
                    free = later.none { it.contains(Offset(x + 0.5f, y + 0.5f)) }
                    x++
                }
                y++
            }
            if (!free) covered += nodes[index].config[SemanticsProperties.ContentDescription].single()
        }
        covered shouldBe emptyList<String>()
    }
}
