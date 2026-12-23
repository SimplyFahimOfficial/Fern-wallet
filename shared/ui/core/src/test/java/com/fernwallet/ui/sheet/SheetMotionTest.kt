package com.fernwallet.ui.sheet

import io.kotest.matchers.shouldBe
import org.junit.Test

/** When letting go of a sheet dismisses it: a slow pull past the threshold, a flick, never a flick upwards. */
class SheetMotionTest {
    private fun shouldDismiss(dragPx: Float, velocity: Float, heightPx: Float, dismissDistancePx: Float) =
        SheetMotion.shouldDismiss(dragPx, velocity, heightPx, dismissDistancePx)

    private val height = 1000f
    private val threshold = 160f

    @Test
    fun `a short pull released at rest settles back`() {
        shouldDismiss(dragPx = 40f, velocity = 0f, heightPx = height, dismissDistancePx = threshold) shouldBe false
    }

    @Test
    fun `a slow pull past the threshold dismisses`() {
        shouldDismiss(dragPx = 200f, velocity = 0f, heightPx = height, dismissDistancePx = threshold) shouldBe true
    }

    @Test
    fun `a short fast flick down dismisses`() {
        shouldDismiss(dragPx = 30f, velocity = 4000f, heightPx = height, dismissDistancePx = threshold) shouldBe true
    }

    @Test
    fun `a flick up never dismisses, however far the sheet was pulled`() {
        shouldDismiss(dragPx = 300f, velocity = -500f, heightPx = height, dismissDistancePx = threshold) shouldBe false
    }

    @Test
    fun `the threshold never exceeds half of a short sheet`() {
        shouldDismiss(dragPx = 120f, velocity = 0f, heightPx = 200f, dismissDistancePx = threshold) shouldBe true
    }

    @Test
    fun `a sheet that has no height yet never dismisses`() {
        shouldDismiss(dragPx = 500f, velocity = 5000f, heightPx = 0f, dismissDistancePx = threshold) shouldBe false
    }
}
