package com.fernwallet.balance

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import app.cash.paparazzi.DeviceConfig
import com.fernwallet.ui.amount.ProvideAmountPrivacy
import com.fernwallet.ui.testing.PaparazziRenderTest
import io.kotest.matchers.shouldBe
import org.junit.Test

/**
 * The cash flow chart draws its axis with the larger of income and expenses. That figure is hidden whenever either of
 * them is, so "Hide balance" alone must hide it too: the chart's own pixels are the only place it can be checked.
 */
class InsightsAxisPrivacyTest : PaparazziRenderTest(DeviceConfig.PIXEL_6_PRO.copy(screenHeight = TallScreen)) {
    /** The pixels of the cash flow chart (bars and axis labels) for [content]. */
    private fun cashFlowChart(content: @Composable () -> Unit): List<Int> {
        var area: Rect? = null
        val image = render {
            val view = LocalView.current
            Box(
                Modifier.onGloballyPositioned {
                    area = (view as RootForTest).semanticsOwner.getAllSemanticsNodes(mergingEnabled = false)
                        .firstOrNull { node ->
                            node.config.getOrNull(SemanticsProperties.ContentDescription)
                                ?.any { it.startsWith("Income and expenses over") } == true
                        }?.boundsInRoot
                }
            ) { content() }
        }
        val chart = requireNotNull(area) { "the cash flow chart is not on screen" }
        // Paparazzi shrinks tall images: bounds are in screen pixels, the image is not.
        val scale = image.width.toFloat() / DeviceConfig.PIXEL_6_PRO.screenWidth
        return (chart.top * scale).toInt().until((chart.bottom * scale).toInt()).flatMap { y ->
            ((chart.left * scale).toInt() until (chart.right * scale).toInt()).map { x -> image.getRGB(x, y) }
        }
    }

    @Test
    fun `Hide balance alone hides the axis of the cash flow chart, as the screen's own switch does`() {
        // The screen's own switch hides every figure of the screen, the axis included: the reference.
        val allHidden = cashFlowChart { BalanceScreenHiddenUiTest(isDark = false) }
        val onlyBalanceHidden = cashFlowChart {
            ProvideAmountPrivacy(hideBalance = true, hideIncome = false) { BalanceScreenUiTest(isDark = false) }
        }
        val nothingHidden = cashFlowChart { BalanceScreenUiTest(isDark = false) }

        // Same bars, same axis: nothing of the larger figure is drawn.
        onlyBalanceHidden shouldBe allHidden
        // The chart does draw an axis figure when nothing is hidden, so the comparison above looks at something.
        (nothingHidden == allHidden) shouldBe false
    }

    private companion object {
        const val TallScreen = 4_000
    }
}
