package com.fernwallet.legacy.utils

import io.kotest.matchers.shouldBe
import org.junit.Test

/** The old spring names are kept for the legacy screens; each one is the landing spring with a fixed stiffness. */
class FernAnimationTest {
    @Test
    fun `the legacy spring names keep their stiffness and the landing overshoot`() {
        listOf(
            springBounce<Float>() to 500f,
            springBounceFast<Float>() to 2000f,
            springBounceMedium<Float>() to 200f,
            springBounceSlow<Float>() to 50f,
            springBounceVerySlow<Float>() to 20f,
        ).forEach { (spec, stiffness) ->
            spec.stiffness shouldBe stiffness
            spec.dampingRatio shouldBe 0.85f
        }
    }
}
