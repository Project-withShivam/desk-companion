package com.orbit.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val Pale = Color(0xFFF7F5FF)
private val NightPalette = DarkPalette.copy(card = Color(0xFF241A55), cont = Color(0xFF33256F), line = Color(0xFF45358F))

/**
 * A Cockpit-style window into space for a whole screen: drifting coloured light, twinkling stars and falling meteors,
 * with everything on it in night colours. Without [on] it is only a plain box.
 */
@Composable
fun NightPanel(on: Boolean, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    if (!on) {
        Box(modifier, content = content)
        return
    }
    val seconds = skyClock()
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFCDC3FF), background = NightPalette.top, onBackground = Pale,
        surface = NightPalette.card, onSurface = Pale), typography = AppType) {
        CompositionLocalProvider(LocalPalette provides NightPalette, LocalContentColor provides Pale) {
            Box(modifier.clip(RoundedCornerShape(30.dp)).drawBehind {
                val time = seconds.floatValue
                drawRect(Brush.verticalGradient(listOf(Color(0xFF100A2C), Color(0xFF1C1248))))
                // Three soft lights, each on its own slow path.
                listOf(Color(0xFF5B3DF5), Color(0xFF0097A7), Color(0xFFC8236E)).forEachIndexed { i, colour ->
                    val turn = time * (0.09f + i * 0.03f) + i * 2 * PI.toFloat() / 3
                    val middle = Offset(size.width * (0.5f + 0.45f * cos(turn)), size.height * (0.5f + 0.4f * sin(turn * 0.8f)))
                    val radius = size.width * 0.75f
                    drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = 0.34f), Color.Transparent), middle, radius), radius, middle)
                }
                repeat(46) { i ->
                    val x = (i * 0.618034f % 1f) * size.width
                    val y = (i * 0.754877f % 1f) * size.height
                    val glow = 0.16f + 0.34f * (sin(time * (0.7f + i % 5 * 0.25f) + i) + 1f) / 2f
                    drawCircle(Color.White, (if (i % 7 == 0) 1.6f else 0.9f).dp.toPx(), Offset(x, y), glow)
                }
                meteors(time)
            }.padding(horizontal = 10.dp, vertical = 12.dp), content = content)
        }
    }
}

private val streaks = listOf(Color(0xFFFFFFFF), Color(0xFFCDC3FF), Color(0xFF8FE9FF), Color(0xFFFFD9A0))

/** A shower of falling meteors. Each takes its own time, and starts somewhere new every time round. */
fun DrawScope.meteors(time: Float, count: Int = 5) {
    val u = 1.dp.toPx()
    repeat(count) { i ->
        val every = 0.75f + (i * 0.318f % 1f) * 1.3f
        val at = time + i * 0.47f
        val round = (at / every).toInt()
        val k = at / every - round
        fun chance(salt: Float) = abs(sin(round * 12.9898f + i * 78.233f + salt) * 43758.547f) % 1f
        val long = (40f + chance(1f) * 80f) * u
        val fall = size.height * (0.55f + chance(2f) * 0.55f)
        // Down and to the left, all at the same slant.
        val start = Offset(chance(3f) * size.width * 1.35f, chance(4f) * size.height * 0.5f - long)
        val head = start + Offset(-fall * 0.55f * k, fall * k)
        val tail = head + Offset(long * 0.48f, -long * 0.88f)
        val colour = streaks[i % streaks.size]
        val glow = minOf(1f, k * 6f, (1f - k) * 3f)
        drawLine(Brush.linearGradient(listOf(Color.Transparent, colour), tail, head), tail, head, (1.2f + i % 3 * 0.7f) * u,
            StrokeCap.Round, alpha = glow)
        drawCircle(colour, (1.3f + i % 3 * 0.6f) * u, head, glow)
    }
}
