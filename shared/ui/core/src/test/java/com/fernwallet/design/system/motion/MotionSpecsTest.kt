package com.fernwallet.design.system.motion

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import org.junit.After
import org.junit.Test

class MotionSpecsTest {
    @After
    fun reset() {
        MotionPreferences.reduceMotion = false
    }

    @Test
    fun `landing keeps its small overshoot and the stiffness it is given`() {
        val spec = FernMotion.Springs.landing<Float>(FernMotion.Springs.Stiffness.Fast)
        spec.dampingRatio shouldBe 0.85f
        spec.stiffness shouldBe 2000f
    }

    @Test
    fun `with animations removed landing has no overshoot and is near instant`() {
        MotionPreferences.reduceMotion = true
        val spec = FernMotion.Springs.landing<Float>(FernMotion.Springs.Stiffness.Slow)
        spec.dampingRatio shouldBe Spring.DampingRatioNoBouncy
        spec.stiffness shouldBeGreaterThan 5_000f
    }

    @Test
    fun `the Material motion scheme never overshoots`() {
        listOf(
            FernMotionScheme.defaultSpatialSpec<Float>(),
            FernMotionScheme.fastSpatialSpec<Float>(),
            FernMotionScheme.slowSpatialSpec<Float>(),
        ).forEach { (it as SpringSpec<Float>).dampingRatio shouldBe 1f }
    }

    @Test
    fun `every stiffness step is a landing spring with its own value and the same small overshoot`() {
        mapOf(
            FernMotion.Springs.Stiffness.Fast to 2000f,
            FernMotion.Springs.Stiffness.Default to 500f,
            FernMotion.Springs.Stiffness.Medium to Spring.StiffnessLow, // 200
            FernMotion.Springs.Stiffness.Slow to Spring.StiffnessVeryLow, // 50
            FernMotion.Springs.Stiffness.VerySlow to 20f,
        ).forEach { (step, expected) ->
            val spec = FernMotion.Springs.landing<Float>(step)
            spec.stiffness shouldBe expected
            spec.dampingRatio shouldBe 0.85f
        }
        Spring.StiffnessLow shouldBe 200f
        Spring.StiffnessVeryLow shouldBe 50f
    }
}
