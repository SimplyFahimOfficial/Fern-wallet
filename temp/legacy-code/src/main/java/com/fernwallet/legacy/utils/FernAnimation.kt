package com.fernwallet.legacy.utils

import androidx.compose.animation.core.SpringSpec
import com.fernwallet.design.system.motion.FernMotion

// The legacy names of FernMotion.Springs.landing (MOT-02); new code uses that directly.
fun <T> springBounce(
    stiffness: Float = FernMotion.Springs.Stiffness.Default,
): SpringSpec<T> = FernMotion.Springs.landing(stiffness)

fun <T> springBounceFast(): SpringSpec<T> = FernMotion.Springs.landing(FernMotion.Springs.Stiffness.Fast)

fun <T> springBounceMedium(): SpringSpec<T> = FernMotion.Springs.landing(FernMotion.Springs.Stiffness.Medium)

fun <T> springBounceSlow(): SpringSpec<T> = FernMotion.Springs.landing(FernMotion.Springs.Stiffness.Slow)

fun <T> springBounceVerySlow(): SpringSpec<T> = FernMotion.Springs.landing(FernMotion.Springs.Stiffness.VerySlow)
