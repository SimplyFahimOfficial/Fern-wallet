package com.fernwallet.ui.component.chart

import io.kotest.matchers.shouldBe
import org.junit.Test

class TrendChartMathTest {
    @Test
    fun `a tap picks the nearest month of a line chart, edges included`() {
        // 5 months across 400 px with 40 px at the start and 20 px at the end: 85 px apart
        fun at(x: Float) = monthAt(x, width = 400, count = 5, startPadding = 40f, endPadding = 20f, bars = false)

        at(0f) shouldBe 0
        at(40f) shouldBe 0
        at(82f) shouldBe 0 // just before the half way point to month 1
        at(84f) shouldBe 1 // just past it
        at(380f) shouldBe 4
        at(10_000f) shouldBe 4
        at(-50f) shouldBe 0
    }

    @Test
    fun `bar charts give every month an equal slot`() {
        fun at(x: Float) = monthAt(x, width = 400, count = 4, startPadding = 0f, endPadding = 0f, bars = true)

        at(0f) shouldBe 0
        at(99f) shouldBe 0
        at(100f) shouldBe 1
        at(399f) shouldBe 3
        at(5_000f) shouldBe 3
    }

    @Test
    fun `one month, or none, is always the first`() {
        monthAt(100f, 400, 1, 40f, 20f, false) shouldBe 0
        monthAt(100f, 400, 0, 40f, 20f, true) shouldBe 0
        monthAt(100f, 30, 3, 40f, 20f, false) shouldBe 0 // no room to plot
    }

    @Test
    fun `lines move from the old values to the new ones, aligned on the latest month`() {
        val old = listOf(listOf(10.0, 20.0, 30.0))
        val new = listOf(listOf(0.0, 0.0, 40.0, 50.0, 60.0))

        lerpAll(old, new, 0f) shouldBe listOf(listOf(0.0, 0.0, 10.0, 20.0, 30.0))
        lerpAll(old, new, 1f) shouldBe new
        lerpAll(old, new, 0.5f)[0][4] shouldBe 45.0 // 30 -> 60
    }

    @Test
    fun `a month that was not there grows from the baseline`() {
        val old = listOf(listOf(100.0))
        val new = listOf(listOf(50.0, 80.0))

        lerpAll(old, new, 0f) shouldBe listOf(listOf(0.0, 100.0))
        lerpAll(old, new, 0.5f) shouldBe listOf(listOf(25.0, 90.0))
    }

    @Test
    fun `an axis amount is short and keeps its sign`() {
        compactAmount(0.0) shouldBe "0"
        compactAmount(999.0) shouldBe "999"
        compactAmount(1_500.0) shouldBe "1.5k"
        compactAmount(-12_000.0) shouldBe "-12k"
        compactAmount(250_000.0) shouldBe "250k"
        compactAmount(3_400_000.0) shouldBe "3.4M"
        compactAmount(2_000_000_000.0) shouldBe "2B"
    }
}
