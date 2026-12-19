package com.fernwallet.design.system.motion

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.material3.MotionScheme

/**
 * Material 3's motion scheme built from [FernMotion], so a Material component (sheet, picker, switch, text
 * field) moves like the rest of the app. Based on the standard scheme, not the expressive one: no overshoot
 * on anything that touches money. Spatial specs are springs without bounce, effects specs are the
 * decelerating tweens of [FernMotion.standard].
 */
object FernMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = FernMotion.Springs.surface()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = FernMotion.Springs.press()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = FernMotion.Springs.spring(1f, SlowResponse)
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = FernMotion.standard(FernMotion.Duration.Short)
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = FernMotion.standard(FastEffectsMillis)
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = FernMotion.standard(FernMotion.Duration.Medium)

    private const val SlowResponse = 0.45f
    private const val FastEffectsMillis = 100
}
