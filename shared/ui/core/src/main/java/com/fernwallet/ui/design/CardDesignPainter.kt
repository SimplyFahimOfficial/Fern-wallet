@file:Suppress("MagicNumber") // proportions of the drawn patterns, tuned by eye

package com.fernwallet.ui.design

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val LineAlpha = 0.09f
private const val FillAlpha = 0.06f
private const val StrokeDp = 1f

/**
 * Paints [design] behind the content: its colours, then its pattern. Everything is drawn from paths and
 * gradients, built once per size and reused by every frame; nothing animates and no bitmap is decoded.
 */
fun Modifier.cardDesign(design: CardDesign): Modifier = drawWithCache {
    val base = if (design.colors.size >= 2) {
        val (start, end) = gradientEnds(size, design.angle)
        Brush.linearGradient(design.colors.map { Color(it) }, start = start, end = end)
    } else {
        null
    }
    val first = Color(design.colors.first())
    val pattern = patternPainter(design, size, density)
    onDrawBehind {
        if (base != null) drawRect(base) else drawRect(first)
        pattern(this)
    }
}

// Line through the centre along the angle, long enough to span the whole rectangle.
private fun gradientEnds(size: Size, angleDegrees: Float): Pair<Offset, Offset> {
    val radians = Math.toRadians(angleDegrees.toDouble())
    val dx = cos(radians).toFloat()
    val dy = sin(radians).toFloat()
    val half = (abs(size.width * dx) + abs(size.height * dy)) / 2f
    val center = Offset(size.width / 2f, size.height / 2f)
    return Offset(center.x - dx * half, center.y - dy * half) to Offset(center.x + dx * half, center.y + dy * half)
}

private fun patternPainter(design: CardDesign, size: Size, density: Float): DrawScope.() -> Unit {
    val ink = design.ink
    val line = ink.copy(alpha = LineAlpha)
    val stroke = Stroke(width = StrokeDp * density)
    val unit = size.height / 5f
    return when (design.pattern) {
        DesignPattern.None -> ({})
        DesignPattern.Grid -> strokes(gridPath(size, unit), line, stroke)
        DesignPattern.Diamonds -> strokes(diagonalPath(size, unit, both = true), line, stroke)
        DesignPattern.Hex -> strokes(hexPath(size, unit * 0.62f), line, stroke)
        DesignPattern.Triangles -> strokes(trianglePath(size, unit), line, stroke)
        DesignPattern.Waves -> strokes(wavesPath(size), line, Stroke(width = 1.5f * density))
        DesignPattern.Arcs -> arcsPainter(size, ink, density)
        DesignPattern.Lines -> strokes(
            diagonalPath(size, unit * 0.32f, both = false),
            line,
            Stroke(width = 0.75f * density)
        )
        DesignPattern.Contour -> strokes(contourPath(size), line, stroke)
        DesignPattern.Frost -> frostPainter(size, design.dark)
        DesignPattern.Grain -> grainPainter(size, ink, density)
        DesignPattern.Glow -> glowPainter(size, Color(design.colors.last()))
    }
}

private fun strokes(path: Path, color: Color, stroke: Stroke): DrawScope.() -> Unit = {
    drawPath(
    path,
    color,
    style = stroke
)
}

private fun Path.line(x1: Float, y1: Float, x2: Float, y2: Float) {
    moveTo(x1, y1)
    lineTo(x2, y2)
}

private fun gridPath(size: Size, step: Float): Path = Path().apply {
    var x = step
    while (x < size.width) {
        line(x, 0f, x, size.height)
        x += step
    }
    horizontals(size, step)
}

private fun Path.horizontals(size: Size, step: Float) {
    var y = step
    while (y < size.height) {
        line(0f, y, size.width, y)
        y += step
    }
}

// Lines at 45 degrees (and the opposite family for diamonds), step apart.
private fun diagonalPath(size: Size, step: Float, both: Boolean): Path = Path().apply {
    var offset = -size.height
    while (offset < size.width) {
        line(offset, 0f, offset + size.height, size.height)
        offset += step
    }
    var back = 0f
    while (both && back < size.width + size.height) {
        line(back, 0f, back - size.height, size.height)
        back += step
    }
}

private fun trianglePath(size: Size, step: Float): Path = Path().apply {
    addPath(diagonalPath(size, step, both = true))
    horizontals(size, step)
}

private fun Path.hexagon(x: Float, y: Float, radius: Float) {
    for (corner in 0..5) {
        val angle = PI.toFloat() / 3f * corner
        val px = x + radius * cos(angle)
        val py = y + radius * sin(angle)
        if (corner == 0) moveTo(px, py) else lineTo(px, py)
    }
    close()
}

private fun hexPath(size: Size, radius: Float): Path = Path().apply {
    val height = sqrt(3f) * radius
    var row = 0
    var y = 0f
    while (y < size.height + height) {
        var x = if (row % 2 == 0) 0f else radius * 1.5f
        while (x < size.width + radius * 2) {
            hexagon(x, y, radius)
            x += radius * 3f
        }
        y += height / 2f
        row++
    }
}

private fun wavesPath(size: Size): Path = Path().apply {
    val amplitude = size.height * 0.07f
    for (k in 0 until 6) {
        val baseY = size.height * (0.38f + k * 0.12f)
        val phase = k * 0.7f
        moveTo(0f, baseY + amplitude * sin(phase))
        var x = 0f
        while (x <= size.width) {
            lineTo(x, baseY + amplitude * sin(x / size.width * 2f * PI.toFloat() * 1.5f + phase))
            x += size.width / 48f
        }
    }
}

private fun arcsPainter(size: Size, ink: Color, density: Float): DrawScope.() -> Unit = {
    val center = Offset(size.width * 1.02f, size.height * 1.15f)
    for (k in 1..6) {
        val radius = size.height * 0.28f * k
        if (k >= 5) drawCircle(ink.copy(alpha = FillAlpha / 2), radius, center)
        drawCircle(ink.copy(alpha = LineAlpha), radius, center, style = Stroke(width = StrokeDp * density))
    }
}

// Closed, slightly wobbling rings around two centres, like the contour lines of a map.
private fun contourPath(size: Size): Path = Path().apply {
    val first = Offset(size.width * 0.78f, size.height * 0.35f)
    val second = Offset(size.width * 0.18f, size.height * 0.95f)
    for (ring in 1..9) {
        val base = size.height * 0.11f * ring
        wobblyRing(first, base, phase = 0f, ring = ring)
        wobblyRing(second, base, phase = 2f, ring = ring)
    }
}

private fun Path.wobblyRing(centre: Offset, base: Float, phase: Float, ring: Int) {
    for (step in 0..72) {
        val theta = step / 72f * 2f * PI.toFloat()
        val wobble = 1f + 0.09f * sin(3f * theta + phase + ring * 0.3f) + 0.05f * sin(5f * theta - phase)
        val x = centre.x + base * wobble * cos(theta) * 1.25f
        val y = centre.y + base * wobble * sin(theta)
        if (step == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

// Translucent glass-like bands and a highlight in the top-left corner.
private fun frostPainter(size: Size, dark: Boolean): DrawScope.() -> Unit {
    val band = Color.White.copy(alpha = if (dark) 0.07f else 0.30f)
    val bands = Path().apply {
        moveTo(size.width * 0.15f, 0f)
        lineTo(size.width * 0.55f, 0f)
        lineTo(size.width * 0.25f, size.height)
        lineTo(0f, size.height)
        close()
        moveTo(size.width * 0.7f, 0f)
        lineTo(size.width, 0f)
        lineTo(size.width, size.height)
        lineTo(size.width * 0.6f, size.height)
        close()
    }
    val dots = dotGrid(size, size.height / 28f, Color.White, 1f)
    return {
        drawPath(bands, band)
        drawRect(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = if (dark) 0.14f else 0.45f), Color.Transparent),
                center = Offset(size.width * 0.1f, 0f),
                radius = size.maxDimension * 0.7f,
            )
        )
        dots(this)
    }
}

private fun grainPainter(size: Size, ink: Color, density: Float): DrawScope.() -> Unit =
    dotGrid(size, size.height / 40f, ink, density)

// A jittered lattice of tiny dots: a cheap, deterministic grain drawn in one call.
private fun dotGrid(size: Size, step: Float, color: Color, density: Float): DrawScope.() -> Unit {
    val points = ArrayList<Offset>()
    var j = 0
    var y = step / 2f
    while (y < size.height) {
        var i = 0
        var x = step / 2f
        while (x < size.width) {
            val hash = (i * 73856093) xor (j * 19349663)
            val jitterX = (hash and 0xFF) / 255f * step * 0.8f
            val jitterY = ((hash shr 8) and 0xFF) / 255f * step * 0.8f
            points += Offset(x + jitterX, y + jitterY)
            x += step
            i++
        }
        y += step
        j++
    }
    return { drawPoints(points, PointMode.Points, color.copy(alpha = 0.10f), strokeWidth = 1.2f * density) }
}

private fun glowPainter(size: Size, glow: Color): DrawScope.() -> Unit = {
    drawRect(
        Brush.radialGradient(
            listOf(glow.copy(alpha = 0.85f), glow.copy(alpha = 0.25f), Color.Transparent),
            center = Offset(size.width * 0.95f, size.height * 1.05f),
            radius = size.maxDimension * 0.75f,
        )
    )
}
