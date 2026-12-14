package com.ivy.design.system.motion

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.material3.MotionScheme

/**
 * Material 3's motion scheme built from [IvyMotion], so a Material component (sheet, picker, switch, text
 * field) moves like the rest of the app. Based on the standard scheme, not the expressive one: no overshoot
 * on anything that touches money. Spatial specs are springs without bounce, effects specs are the
 * decelerating tweens of [IvyMotion.standard].
 */
object FernMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = IvyMotion.Springs.surface()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = IvyMotion.Springs.press()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = IvyMotion.Springs.spring(1f, SlowResponse)
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = IvyMotion.standard(IvyMotion.Duration.Short)
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = IvyMotion.standard(FastEffectsMillis)
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = IvyMotion.standard(IvyMotion.Duration.Medium)

    private const val SlowResponse = 0.45f
    private const val FastEffectsMillis = 100
}
