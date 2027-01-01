package com.fernwallet.wallet.ui.theme.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.design.system.motion.MotionPreferences
import com.fernwallet.legacy.FernWalletComponentPreview
import com.fernwallet.wallet.ui.theme.*

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Composable
fun ProgressBar(
    modifier: Modifier = Modifier,
    notFilledColor: Color = UI.colors.pure,
    positiveProgress: Boolean = true,
    percent: Double
) {
    val fill = rememberFillProgress(percent.toFloat())
    Spacer(
        modifier = modifier
            .clip(UI.shapes.r4)
            .background(notFilledColor)
            .drawBehind {
                drawRect(
                    color = when {
                        percent <= 0.25 -> {
                            if (positiveProgress) Red else Green
                        }
                        percent <= 0.50 -> {
                            if (positiveProgress) Orange else Fern
                        }
                        percent <= 0.75 -> {
                            if (positiveProgress) Fern else Orange
                        }
                        else -> if (positiveProgress) Green else Red
                    },
                    size = size.copy(
                        width = size.width * fill()
                    )
                )
            },
    )
}

/**
 * Fills from 0 to [fraction] once; a row that scrolls back into view starts full. Call the result in the draw
 * phase, so the animation doesn't recompose.
 */
@Composable
internal fun rememberFillProgress(fraction: Float): () -> Float {
    val target = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
    val still = MotionPreferences.reduceMotion || LocalInspectionMode.current
    var filled by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (still || filled) target else 0f) }
    LaunchedEffect(target, still) {
        filled = true
        if (still) {
            progress.snapTo(target)
        } else {
            progress.animateTo(target, tween(FernMotion.Duration.Max, easing = FernMotion.Easings.EmphasizedDecelerate))
        }
    }
    return { if (still) target else progress.value }
}

@Preview
@Composable
private fun Preview() {
    FernWalletComponentPreview {
        ProgressBar(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .padding(horizontal = 16.dp),
            notFilledColor = Gray,
            percent = 0.6
        )
    }
}
