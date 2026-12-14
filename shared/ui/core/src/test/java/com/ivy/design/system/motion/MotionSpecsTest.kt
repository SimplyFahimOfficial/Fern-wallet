package com.ivy.design.system.motion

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
        val spec = IvyMotion.Springs.landing<Float>(IvyMotion.Springs.Stiffness.Fast)
        spec.dampingRatio shouldBe 0.85f
        spec.stiffness shouldBe 2000f
    }

    @Test
    fun `with animations removed landing has no overshoot and is near instant`() {
        MotionPreferences.reduceMotion = true
        val spec = IvyMotion.Springs.landing<Float>(IvyMotion.Springs.Stiffness.Slow)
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
    fun `the legacy spring names are the same springs as landing`() {
        IvyMotion.Springs.landing<Float>(IvyMotion.Springs.Stiffness.Medium) shouldBe
            IvyMotion.Springs.landing<Float>(Spring.StiffnessLow)
    }
}
