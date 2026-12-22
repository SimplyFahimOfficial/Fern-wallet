package com.fernwallet.design.system.motion

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VectorConverter
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.shouldBe
import kotlin.math.abs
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

    @Test
    fun `the notice springs have the damping and response they are named for`() {
        // stiffness = (2 pi / response)^2
        FernMotion.Springs.enter<Float>().let {
            it.dampingRatio shouldBe 0.75f
            it.stiffness shouldBe (322.3f plusOrMinus 0.5f)
        }
        FernMotion.Springs.morph<Float>().let {
            it.dampingRatio shouldBe 0.8f
            it.stiffness shouldBe (341.5f plusOrMinus 0.5f)
        }
        FernMotion.Springs.shake<Float>().let {
            it.dampingRatio shouldBe 0.3f
            it.stiffness shouldBe (503.5f plusOrMinus 0.5f)
        }
    }

    @Test
    fun `a spring started from rest with a velocity swings out and comes back, which is what a shake needs`() {
        val spec = FernMotion.Springs.shake<Float>()
        val converter = Float.VectorConverter
        val animation = spec.vectorize(converter)
        val zero = AnimationVector1D(0f)
        val kick = AnimationVector1D(500f)
        val samples = (0..60).map { animation.getValueFromNanos(it * 10_000_000L, zero, zero, kick).value }

        samples.max() shouldBeGreaterThan 3f
        samples.min() shouldBeLessThan -0.5f // swings back the other way
        abs(samples.last()) shouldBeLessThan 1f // and is nearly still after 600 ms
    }

    @Test
    fun `stretch is none at rest, grows with speed in either direction and stops at its cap`() {
        FernMotion.velocityStretch(0f) shouldBe 0f
        FernMotion.velocityStretch(300f) shouldBe 0.05f
        FernMotion.velocityStretch(-300f) shouldBe FernMotion.velocityStretch(300f)
        FernMotion.velocityStretch(1_000_000f) shouldBe FernMotion.MaxVelocityStretch
    }

    @Test
    fun `a staggered group starts in order, ends together and never leaves 0 to 1`() {
        val starts = (0 until 4).map { index -> (0..100).first { FernMotion.staggered(it / 100f, index, 4) > 0f } }
        (starts == starts.sorted() && starts.distinct().size == 4) shouldBe true
        (0 until 4).forEach { index ->
            FernMotion.staggered(0f, index, 4) shouldBe 0f
            FernMotion.staggered(1f, index, 4) shouldBe 1f
            // A spring that overshoots the group's progress must not carry an item past its end or before its start.
            FernMotion.staggered(1.05f, index, 4) shouldBe 1f
            FernMotion.staggered(-0.05f, index, 4) shouldBe 0f
        }
    }

    @Test
    fun `selection bounces normally and does not when animations are removed`() {
        FernMotion.Springs.selection<Float>().dampingRatio shouldBe 0.55f
        MotionPreferences.reduceMotion = true
        FernMotion.Springs.selection<Float>().dampingRatio shouldBe 1f
    }
}
