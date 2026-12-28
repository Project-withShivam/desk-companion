package com.orbit.app

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Seconds for everything that moves in a sky: about 30 pictures a second, only while the app is in front, and still
 * under "Reduce motion" or behind the full screen. Read it only while drawing.
 */
@Composable
fun skyClock(evenCovered: Boolean = false): FloatState {
    val owner = LocalLifecycleOwner.current
    val puffy = LocalPuffy.current
    val seconds = remember { mutableFloatStateOf(7f) }
    LaunchedEffect(owner, puffy.covered, puffy.still) {
        if ((puffy.covered && !evenCovered) || puffy.still) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            while (true) withFrameNanos { nanos ->
                if (nanos - last >= 32_000_000) { seconds.floatValue = (nanos / 1_000_000L % 3_600_000L) / 1000f; last = nanos }
            }
        }
    }
    return seconds
}

private fun chance(i: Int, k: Float) = (i * k) % 1f

fun skyColours(phase: Phase, picture: Picture): List<Color> {
    val covered = picture !in listOf(Picture.CLEAR, Picture.PARTLY, Picture.UNKNOWN)
    return when (phase) {
        Phase.MORNING -> if (covered) listOf(Color(0xFF4A4A66), Color(0xFF6B6583), Color(0xFF8D7A8C))
            else listOf(Color(0xFF2456B0), Color(0xFF7C62B8), Color(0xFFD9707A))
        Phase.AFTERNOON -> if (covered) listOf(Color(0xFF38455F), Color(0xFF4C5B7C), Color(0xFF6C7A9C))
            else listOf(Color(0xFF1552B8), Color(0xFF2F6BD8), Color(0xFF5AA8E8))
        Phase.EVENING -> if (covered) listOf(Color(0xFF352F4A), Color(0xFF584660), Color(0xFF7A5866))
            else listOf(Color(0xFF3B2A86), Color(0xFF9A3C7A), Color(0xFFE0713A))
        Phase.NIGHT -> if (covered) listOf(Color(0xFF0E0D1A), Color(0xFF1D1C33), Color(0xFF33324F))
            else listOf(Color(0xFF0B0824), Color(0xFF1D154E), Color(0xFF3D2A9A))
    }
}

/** The whole living sky: sun or moon, drifting clouds, rain, snow, lightning, fog and two hills. */
fun DrawScope.weatherScene(phase: Phase, picture: Picture, day: Boolean, time: Float) {
    val w = size.width
    val h = size.height
    val u = 1.dp.toPx()
    drawRect(Brush.verticalGradient(skyColours(phase, picture)))
    if (Daytime.stars(day, picture)) {
        repeat(46) { i ->
            val glow = 0.25f + 0.6f * (sin(time * (0.8f + i % 5 * 0.3f) + i) + 1f) / 2f
            drawCircle(Color.White, (if (i % 9 == 0) 1.8f else 1f) * u, Offset(chance(i, 0.618034f) * w, chance(i, 0.754877f) * h * 0.7f), glow)
        }
    }
    val body = Offset(w - 62 * u, 58 * u)
    val bright = picture in listOf(Picture.CLEAR, Picture.PARTLY)
    if (bright && day) {
        val breathe = 1f + 0.05f * sin(time * 1.4f)
        drawCircle(Brush.radialGradient(listOf(Color(0x99FFD98A), Color.Transparent), body, 84 * u * breathe), 84 * u * breathe, body)
        repeat(12) { i ->
            val a = i * PI.toFloat() / 6 + time * 0.25f
            val long = if (i % 2 == 0) 50f else 42f
            drawLine(Color(0xCCFFD07A), body + Offset(cos(a), sin(a)) * (34 * u), body + Offset(cos(a), sin(a)) * (long * u * breathe),
                3.5f * u, StrokeCap.Round)
        }
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF0B8), Color(0xFFFFC14D)), body, 27 * u), 27 * u, body)
    } else if (bright) {
        drawCircle(Brush.radialGradient(listOf(Color(0x66CDC3FF), Color.Transparent), body, 64 * u), 64 * u, body)
        drawCircle(Color(0xFFF3EDFF), 25 * u, body)
        drawCircle(Color(0xFFD9CFF5), 5 * u, body + Offset(-8 * u, -6 * u))
        drawCircle(Color(0xFFD9CFF5), 7 * u, body + Offset(7 * u, 7 * u))
    }
    val clouds = when (picture) {
        Picture.PARTLY -> 3
        Picture.CLOUDY, Picture.DRIZZLE, Picture.RAIN, Picture.SNOW -> 6
        Picture.STORM -> 7
        Picture.FOG -> 2
        else -> 0
    }
    val heavy = picture == Picture.RAIN || picture == Picture.STORM
    val tint = if (heavy) Color(0xFFAAB3CC) else if (day) Color.White else Color(0xFFB9B4DA)
    repeat(clouds) { i ->
        val wide = (90 + i % 3 * 34) * u
        val x = ((chance(i, 0.381966f) * (w + wide) + time * (7 + i % 3 * 4) * u) % (w + wide)) - wide
        cloud(Offset(x, (6 + i * 23 % 50) * u), wide, tint.copy(alpha = if (i % 2 == 0) 0.62f else 0.4f))
    }
    if (heavy || picture == Picture.DRIZZLE) {
        val drops = if (picture == Picture.DRIZZLE) 34 else 70
        repeat(drops) { i ->
            val y = ((chance(i, 0.754877f) * h + time * (260 + i % 4 * 40) * u) % (h + 30 * u)) - 20 * u
            val x = (chance(i, 0.618034f) * (w + 40 * u) - y * 0.16f)
            drawLine(Color(0x99C9E8FF), Offset(x, y), Offset(x - 2.5f * u, y + (if (picture == Picture.DRIZZLE) 7 else 14) * u),
                1.6f * u, StrokeCap.Round)
        }
    }
    if (picture == Picture.SNOW) repeat(55) { i ->
        val y = (chance(i, 0.754877f) * h + time * (22 + i % 5 * 9) * u) % h
        val x = chance(i, 0.618034f) * w + sin(time * 0.9f + i) * 10 * u
        drawCircle(Color.White, (1.4f + i % 3) * u, Offset(x, y), 0.85f)
    }
    if (picture == Picture.STORM) {
        val k = time % 4.3f
        if (k < 0.28f) {
            drawRect(Color.White, alpha = 0.28f * (1f - k / 0.28f))
            val x = w * (0.3f + 0.4f * ((time / 4.3f).toInt() % 2))
            val bolt = Path().apply {
                moveTo(x, 40 * u); lineTo(x - 18 * u, 84 * u); lineTo(x - 4 * u, 84 * u); lineTo(x - 20 * u, 134 * u)
                lineTo(x + 18 * u, 72 * u); lineTo(x + 3 * u, 72 * u); lineTo(x + 16 * u, 40 * u); close()
            }
            drawPath(bolt, Color(0xFFFFE08A))
        }
    }
    if (picture == Picture.FOG) repeat(5) { i ->
        val x = sin(time * 0.25f + i * 1.7f) * 34 * u
        drawRoundRect(Color.White, Offset(-40 * u + x, h * (0.34f + i * 0.12f)), Size(w + 80 * u, 13 * u), CornerRadius(7 * u), alpha = 0.18f)
    }
    fun hill(base: Float, rise: Float, shift: Float, colour: Color) = drawPath(Path().apply {
        moveTo(0f, h)
        lineTo(0f, h - base * u)
        cubicTo(w * (0.2f + shift), h - (base + rise) * u, w * (0.35f + shift), h - (base - rise * 0.4f) * u, w * 0.62f, h - base * u)
        cubicTo(w * 0.8f, h - (base + rise * 0.8f) * u, w * 0.92f, h - (base + rise * 0.2f) * u, w, h - (base + 4) * u)
        lineTo(w, h)
        close()
    }, colour)
    hill(30f, 30f, 0.05f, Color(0x3D0B0720))
    hill(14f, 20f, -0.05f, Color(0x590B0720))
}

private fun DrawScope.cloud(at: Offset, wide: Float, colour: Color) {
    val high = wide * 0.36f
    val path = Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(at.x, at.y + high * 0.45f, at.x + wide, at.y + high, CornerRadius(high * 0.3f)))
        addOval(androidx.compose.ui.geometry.Rect(Offset(at.x + wide * 0.34f, at.y + high * 0.45f), high * 0.42f))
        addOval(androidx.compose.ui.geometry.Rect(Offset(at.x + wide * 0.6f, at.y + high * 0.5f), high * 0.34f))
        addOval(androidx.compose.ui.geometry.Rect(Offset(at.x + wide * 0.17f, at.y + high * 0.62f), high * 0.26f))
    }
    drawPath(path, colour)
}
