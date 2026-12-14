package com.ivy.legacy.utils

import androidx.compose.animation.core.SpringSpec
import com.ivy.design.system.motion.IvyMotion

// The legacy names of IvyMotion.Springs.landing (MOT-02); new code uses that directly.
fun <T> springBounce(
    stiffness: Float = IvyMotion.Springs.Stiffness.Default,
): SpringSpec<T> = IvyMotion.Springs.landing(stiffness)

fun <T> springBounceFast(): SpringSpec<T> = IvyMotion.Springs.landing(IvyMotion.Springs.Stiffness.Fast)

fun <T> springBounceMedium(): SpringSpec<T> = IvyMotion.Springs.landing(IvyMotion.Springs.Stiffness.Medium)

fun <T> springBounceSlow(): SpringSpec<T> = IvyMotion.Springs.landing(IvyMotion.Springs.Stiffness.Slow)

fun <T> springBounceVerySlow(): SpringSpec<T> = IvyMotion.Springs.landing(IvyMotion.Springs.Stiffness.VerySlow)
