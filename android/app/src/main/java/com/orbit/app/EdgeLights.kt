package com.orbit.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private const val SECONDS_EACH = 12f
private const val STEPS = 48

private fun wrap(x: Float) = ((x % 1f) + 1f) % 1f
private fun hue(x: Float) = Color.hsv(wrap(x) * 360f, .85f, 1f)

/** The colour at [at] (0 to 1 round the screen) at [t] seconds. Each design must meet itself where the circle closes. */
private fun light(design: Int, at: Float, t: Float): Color = when (design) {
    // Rainbow going round.
    0 -> hue(at - t * .2f)
    // Two comets chasing each other.
    1 -> {
        val tail = wrap((t * .3f - at) * 2f)
        hue(if (wrap(at - t * .3f + .25f) < .5f) .5f else .85f).copy(alpha = (1f - tail * 1.6f).coerceAtLeast(0f))
    }
    // The whole edge breathing, drifting through colours.
    2 -> hue(t * .06f + .06f * sin(at * 2f * PI.toFloat())).copy(alpha = .35f + .65f * abs(sin(t * 1.6f)))
    // Neon dashes running.
    else -> hue(.55f + .4f * abs(wrap(at + t * .1f) * 2f - 1f))
}

/** Gaming lights round the edge of the screen (the user's request); the design changes every few seconds. */
@Composable
fun EdgeLights() {
    val clock = skyClock(evenCovered = true)
    Canvas(Modifier.fillMaxSize()) {
        val t = clock.floatValue
        val design = (t / SECONDS_EACH).toInt() % 4
        val brush = Brush.sweepGradient(*Array(STEPS + 1) { it / STEPS.toFloat() to light(design, it / STEPS.toFloat(), t) })
        val dashes = if (design == 3) PathEffect.dashPathEffect(floatArrayOf(34.dp.toPx(), 18.dp.toPx()), t * 90.dp.toPx() % 52.dp.toPx()) else null
        // A wide faint line under a thin bright one looks like a glow.
        for ((width, alpha) in listOf(14.dp to .12f, 8.dp to .3f, 3.dp to 1f)) {
            val w = width.toPx()
            val inset = 1.5.dp.toPx()
            drawRect(brush, Offset(inset, inset), Size(size.width - inset * 2, size.height - inset * 2),
                style = Stroke(w, pathEffect = dashes), alpha = alpha)
        }
    }
}
