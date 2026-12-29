package com.fernwallet.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.design.system.motion.MotionPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.math.hypot
import kotlin.math.max

/** Runs [change] and lets what it draws grow in a circle from [origin] (root coordinates) over the old picture. */
fun interface ThemeReveal {
    fun reveal(origin: Offset, change: () -> Unit)
}

/** Without a [ThemeRevealHost] (previews, tests of one screen) the change just happens. */
val LocalThemeReveal = staticCompositionLocalOf { ThemeReveal { _, change -> change() } }

/** Put at the root of the window: [ThemeReveal] origins are relative to it. */
@Composable
fun ThemeRevealHost(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    // Set while the next draw has to record the screen; completed by that draw.
    var capture by remember { mutableStateOf<CompletableDeferred<Unit>?>(null) }
    var before by remember { mutableStateOf<ImageBitmap?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val progress = remember { Animatable(0f) }

    val reveal = remember {
        ThemeReveal { from, change ->
            if (MotionPreferences.reduceMotion) {
                change()
            } else if (!running) {
                running = true
                scope.launch {
                    var changed = false
                    try {
                        val drawn = CompletableDeferred<Unit>()
                        capture = drawn
                        checkNotNull(withTimeoutOrNull(CaptureTimeoutMillis) { drawn.await() }) { "Nothing was drawn" }
                        val picture = layer.toImageBitmap()
                        progress.snapTo(0f)
                        origin = from
                        before = picture
                        capture = null
                        changed = true
                        change()
                        repeat(FramesToDraw) { withFrameNanos {} }
                        progress.animateTo(1f, FernMotion.standard(FernMotion.Duration.Max))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // No picture of the screen: switch without the animation.
                        Timber.w(e, "Theme reveal failed")
                        if (!changed) change()
                    } finally {
                        before = null
                        capture = null
                        running = false
                    }
                }
            }
        }
    }

    CompositionLocalProvider(LocalThemeReveal provides reveal) {
        Box(
            modifier = modifier
                .drawWithContent {
                    val recording = capture
                    if (recording != null) {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                        recording.complete(Unit)
                    } else {
                        drawContent()
                    }
                    before?.let { old ->
                        // The farthest corner from the origin, so the circle ends covering everything.
                        val radius = progress.value * hypot(
                            max(origin.x, size.width - origin.x),
                            max(origin.y, size.height - origin.y),
                        )
                        val circle = Path().apply { addOval(Rect(origin, radius)) }
                        clipPath(circle, ClipOp.Difference) { drawImage(old) }
                    }
                }
                .then(if (running) Modifier.swallowTouches() else Modifier),
            propagateMinConstraints = true,
        ) {
            content()
        }
    }
}

private fun Modifier.swallowTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}

private const val FramesToDraw = 2
private const val CaptureTimeoutMillis = 500L
