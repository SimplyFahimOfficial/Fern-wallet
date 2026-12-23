@file:Suppress("MagicNumber")

package com.fernwallet.ui.glass

import androidx.compose.foundation.background
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import androidx.compose.foundation.shape.RoundedCornerShape

/*
 * Fern's glass, in one place (master plan 6.4, DSN-10).
 *
 *  - A surface over scrolling content (the floating bar): [glassSurface], one [GlassState] per screen, backed by
 *    Haze. One effect (the bar) samples the subtrees marked with [glassSource]: Home and Accounts, so two source
 *    nodes once both tabs have been visited, both of which can be placed while the tabs cross-fade. It samples
 *    only those subtrees (`HazeInput.Sources`), never the window, so nothing from another screen, a sheet, the
 *    lock screen or recents can end up in it. Locked, the app shows `AppLockedScreen` instead of the screens,
 *    so there is no source to sample at all.
 *  - A control whose background is its own content (switch, segmented control, FAB, day picker): [drawGlassLens].
 *    Drawn, never captured.
 *
 * Haze is only imported here, so it can be swapped for the platform's backdrop API.
 */

/**
 * The gradients a lens draws with, kept while their position and size do not change, so a lens that only moves
 * sideways (or rests) builds none per frame. While its height changes (held, stretched) they are rebuilt.
 */
@Stable
class GlassBrushes {
    private var rimTop = Float.NaN
    private var rimHeight = Float.NaN
    private var rimDark = false
    private var rimBrush: Brush? = null

    private var sheenTop = Float.NaN
    private var sheenHeight = Float.NaN
    private var sheenDark = false
    private var sheenStrength = Float.NaN
    private var sheenBrush: Brush? = null

    @Suppress("ComplexCondition")
    internal fun rim(top: Float, height: Float, dark: Boolean): Brush {
        val cached = rimBrush
        if (cached != null && rimTop == top && rimHeight == height && rimDark == dark) return cached
        val bright = Color.White.copy(alpha = if (dark) 0.30f else 0.95f)
        val edge = Color.Black.copy(alpha = if (dark) 0.40f else 0.12f)
        return Brush.verticalGradient(listOf(bright, edge), startY = top, endY = top + height).also {
            rimBrush = it
            rimTop = top
            rimHeight = height
            rimDark = dark
        }
    }

    @Suppress("ComplexCondition")
    internal fun sheen(top: Float, height: Float, dark: Boolean, strength: Float): Brush {
        val cached = sheenBrush
        if (cached != null && sheenTop == top && sheenHeight == height && sheenDark == dark &&
            sheenStrength == strength
        ) {
            return cached
        }
        val top0 = Color.White.copy(alpha = (if (dark) 0.16f else 0.55f) * strength)
        return Brush.verticalGradient(listOf(top0, Color.Transparent), startY = top, endY = top + height).also {
            sheenBrush = it
            sheenTop = top
            sheenHeight = height
            sheenDark = dark
            sheenStrength = strength
        }
    }
}

@Composable
fun rememberGlassBrushes(): GlassBrushes = remember { GlassBrushes() }

/**
 * Haze picks its light or dark glass from the system's night mode, not from the app's theme. Fern lets the user
 * force light or dark, so the glass below this follows the app's [dark] instead of the system.
 */
@Composable
fun ProvideGlassAppearance(dark: Boolean, content: @Composable () -> Unit) {
    val base = LocalConfiguration.current
    val configuration = remember(base, dark) {
        Configuration(base).apply {
            val night = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        }
    }
    CompositionLocalProvider(LocalConfiguration provides configuration, content = content)
}

/** The backdrop shared by one screen's glass surfaces. */
@Stable
class GlassState internal constructor() {
    internal val haze = HazeState()
}

@Composable
fun rememberGlassState(): GlassState = remember { GlassState() }

/** Marks the content a [glassSurface] may sample. In the [GlassTier.Opaque] tier it does nothing: no capture. */
fun Modifier.glassSource(state: GlassState, tier: GlassTier): Modifier =
    if (tier == GlassTier.Opaque) this else hazeSource(state.haze)

/**
 * The floating bar's lens: the bar colour moved part of the way to the sheet colour, so it is visible on the
 * bar yet keeps the selected label's 4.5:1 (the full sheet colour does not in the dark themes, GlassContrastTest).
 */
fun barLensFill(navBar: Color, elevated: Color): Color =
    androidx.compose.ui.graphics.lerp(navBar, elevated, BarLensTone)

private const val BarLensTone = 0.12f

/** How much of the palette colour stays over the blurred content; bar icons keep their contrast (GlassContrastTest). */
const val GlassTintAlpha = 0.86f

/**
 * A floating glass surface. [surface] is the opaque palette colour (the nav bar colour): it is the whole
 * surface in the opaque tier and the tint over blurred content in the others.
 */
@Composable
fun Modifier.glassSurface(
    state: GlassState,
    tier: GlassTier,
    surface: Color,
    cornerRadius: Dp,
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    val dark = surface.isDarkTone()
    val brushes = rememberGlassBrushes()
    val style = remember(surface, cornerRadius) {
        GlassStyle.regular.then {
            shape(shape)
            tint(surface.copy(alpha = GlassTintAlpha))
            backgroundColor(surface)
            fallbackColor(surface)
        }
    }
    val lifted = this.shadow(
        elevation = 10.dp,
        shape = shape,
        ambientColor = Color.Black.copy(alpha = if (dark) 0.5f else 0.25f),
        spotColor = Color.Black.copy(alpha = if (dark) 0.5f else 0.25f),
    )
    return when (tier) {
        GlassTier.Opaque -> lifted.background(surface, shape).drawWithContent {
            drawContent()
            drawGlassRim(Offset.Zero, size, cornerRadius.toPx(), dark, brushes)
        }
        // Haze draws the rim and refraction itself.
        else -> lifted.hazeGlass(input = HazeInput.Sources(state.haze), style = style)
    }
}

private const val DarkLuminance = 0.4f

/** True for a dark surface colour: shadows deepen and the rim highlight dims. */
fun Color.isDarkTone(): Boolean = luminance() < DarkLuminance

/** The lit rim: bright along the top edge, a dark hairline along the bottom, so a light bar still has an edge. */
fun DrawScope.drawGlassRim(
    topLeft: Offset,
    size: Size,
    radius: Float,
    dark: Boolean,
    brushes: GlassBrushes = GlassBrushes(),
) {
    drawRoundRect(
        brush = brushes.rim(topLeft.y, size.height, dark),
        topLeft = topLeft,
        size = size,
        cornerRadius = CornerRadius(radius),
        style = Stroke(width = 1.dp.toPx()),
    )
}

/**
 * One piece of drawn glass: soft neutral shadow, [fill], a sheen over its top half and the lit rim.
 * [lift] (0..1) is how far the control is held: the shadow deepens. Pill shaped unless [radius] says otherwise.
 * [fill] should be translucent or a palette colour, never a coloured glow.
 */
fun DrawScope.drawGlassLens(
    rect: Rect,
    fill: Color,
    dark: Boolean,
    lift: Float = 0f,
    radius: Float = rect.minDimension / 2f,
    shadow: Boolean = true,
    rim: Boolean = true,
    sheen: Float = 1f,
    brushes: GlassBrushes = GlassBrushes(),
) {
    if (rect.width <= 0f || rect.height <= 0f) return
    if (shadow) {
        val strength = (if (dark) 0.34f else 0.16f) * (0.7f + 0.3f * lift)
        repeat(ShadowLayers) { i ->
            val grow = (i + 1) * (1.5f + 1.5f * lift) * density
            drawRoundRect(
                color = Color.Black.copy(alpha = strength / (i + 2)),
                topLeft = Offset(rect.left - grow, rect.top - grow * 0.4f + (2f + 3f * lift) * density),
                size = Size(rect.width + 2 * grow, rect.height + 2 * grow),
                cornerRadius = CornerRadius(radius + grow),
            )
        }
    }
    drawRoundRect(fill, rect.topLeft, rect.size, CornerRadius(radius))
    drawRoundRect(
        brush = brushes.sheen(rect.top, rect.height * SheenHeight, dark, sheen),
        topLeft = rect.topLeft,
        size = rect.size,
        cornerRadius = CornerRadius(radius),
    )
    if (rim) drawGlassRim(rect.topLeft, rect.size, radius, dark, brushes)
}

private const val ShadowLayers = 3
private const val SheenHeight = 0.55f

/**
 * Draws a glass lens over the content it is applied to, and bends what is under it: the content is drawn
 * once outside the lens and once inside, [magnify] times larger around the lens centre, which is the
 * "magnified label" of a lens. The content is composed once; this only draws it twice.
 *
 * [rect] returns the lens in this node's coordinates, or null while it is hidden or not measured.
 * Put it before any padding so the coordinates match the children's `positionInParent`.
 */
@Composable
fun Modifier.glassLens(
    fill: Color,
    dark: Boolean,
    magnify: Float = 1.1f,
    lift: () -> Float = { 0f },
    rect: DrawScope.() -> Rect?,
): Modifier {
    // One Path and one set of gradients per modifier instance, reused while the lens moves sideways.
    val path = remember { Path() }
    val brushes = rememberGlassBrushes()
    return drawWithContent {
        val lens = rect()
        if (lens == null || lens.width <= 0f || lens.height <= 0f) {
            drawContent()
            return@drawWithContent
        }
        val held = lift()
        val radius = lens.minDimension / 2f
        drawGlassLens(lens, fill, dark, lift = held, radius = radius, rim = false, brushes = brushes)
        path.rewind()
        path.addRoundRect(androidx.compose.ui.geometry.RoundRect(lens, CornerRadius(radius)))
        clipPath(path, ClipOp.Difference) { this@drawWithContent.drawContent() }
        clipPath(path) {
            scale(magnify, magnify, pivot = lens.center) { this@drawWithContent.drawContent() }
        }
        drawGlassRim(lens.topLeft, lens.size, radius, dark, brushes)
    }
}
