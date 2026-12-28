package com.orbit.app

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser

/** Icon paths copied from the design files (24 x 24, 2 px stroke). */
object Icons {
    const val MOON = "M20 14a8 8 0 1 1-10-10 7 7 0 0 0 10 10z"
    const val SUN = "M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8zM12 2v3M12 19v3M2 12h3M19 12h3M5 5l2 2M17 17l2 2M19 5l-2 2M7 17l-2 2"
    const val CODE = "M8 7l-5 5 5 5M16 7l5 5-5 5"
    const val GLOBE = "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM3 12h18M12 3c5 5 5 13 0 18M12 3c-5 5-5 13 0 18"
    const val PAD = "M7 7h10a5 5 0 0 1 4 8c-1 3-4 3-5 0H8c-1 3-4 3-5 0a5 5 0 0 1 4-8zM8 10v3M6.500 11.500h3M16 11.500h.01"
    const val HOME = "M4 11l8-7 8 7v9h-5v-6H9v6H4z"
    const val DECK = "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z"
    const val ORBIT = "M12 3l2 7 7 2-7 2-2 7-2-7-7-2 7-2z"
    const val CLAUDE = "M3 5h18v14H3zM7 10l2.500 2-2.500 2M12 15h4"
    const val GEAR = "M4 7h10M18 7h2M14 5v4M4 17h4M12 17h8M8 15v4"
    const val DISCOVER = "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM15.500 8.500l-2 5-5 2 2-5z"
    const val PLUS = "M12 5v14M5 12h14"
    const val COCKPIT = "M4 17a8 8 0 1 1 16 0zM12 17l4-5"
    const val PENCIL = "M4 20h4L19 9l-4-4L4 16zM13.500 6.500l4 4"
    const val RUN = "M8 5l11 7-11 7z"
    const val VOL_DOWN = "M4 10v4h4l5 4V6L8 10zM17 12h4"
    const val MUTE = "M4 10v4h4l5 4V6L8 10zM17 10l4 4M21 10l-4 4"
    const val VOL_UP = "M4 10v4h4l5 4V6L8 10zM17 12h4M19 10v4"
    const val PLAY = "M5 6l8 6-8 6zM16 6v12M20 6v12"

    /** Key icons by the name the PC sends. */
    fun of(name: String) = when (name) {
        "code" -> CODE
        "claude" -> CLAUDE
        "terminal" -> "M5 8l4 4-4 4M12 17h7"
        "python" -> "M9 4C6 4 7 8 5 9.500S3 12 5 14.500 6 20 9 20M15 4c3 0 2 4 4 5.500s2 2.500 0 5-1 5.500-4 5.500"
        "branch" -> "M7 8v8M7 8a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM7 20a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM17 8a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM17 8c0 5-10 3-10 8"
        "server" -> "M4 4h16v6H4zM4 14h16v6H4zM8 7h.01M8 17h.01"
        "folder" -> "M3 6h6l2 3h10v11H3z"
        "globe" -> GLOBE
        "mail" -> "M3 6h18v13H3zM3 7l9 7 9-7"
        "video" -> "M3 6h18v12H3zM10 9.500l5 2.500-5 2.500z"
        "chat" -> "M4 5h16v11h-9l-4 4v-4H4z"
        "pad" -> PAD
        "headset" -> "M4 14v-2a8 8 0 0 1 16 0v2M4 14h4v6H4zM16 14h4v6h-4z"
        "shot" -> "M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M9 12h6M12 9v6"
        "download" -> "M12 4v11M7 11l5 5 5-5M4 20h16"
        "lock" -> "M6 11h12v9H6zM8.500 11V8a3.500 3.500 0 0 1 7 0v3"
        "restart" -> "M19 12a7 7 0 1 1-2-5l2 2M19 4v5h-5"
        "power" -> "M12 3v9M7 6a8 8 0 1 0 10 0"
        "tabs" -> "M3 8h14v12H3zM7 8V4h14v12h-4M8 12l4 4M12 12l-4 4"
        "rocket" -> "M12 15l-3-3c1-5 5-8 11-8 0 6-3 10-8 11zM9 12H5l2-3h3M12 15v4l3-2v-3M5 16l-1 4 4-1"
        else -> DECK
    }
}

@Composable
fun Icon(path: String, color: Color, modifier: Modifier) {
    val parsed = remember(path) { PathParser().parsePathString(path).toPath() }
    Canvas(modifier) {
        scale(size.width / 24f, Offset.Zero) {
            drawPath(parsed, color, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** The real weather, by day or night (150 x 150 design units). */
@Composable
fun Sky(day: Boolean, picture: Picture, modifier: Modifier) {
    val cloud = remember {
        PathParser().parsePathString("M88 72a10 10 0 0 1 3-20 15 15 0 0 1 28-2 11 11 0 0 1 14 11 8 8 0 0 1-3 11z").toPath()
    }
    val bolt = remember { PathParser().parsePathString("M112 68l-12 18h9l-5 16 17-22h-10l6-12z").toPath() }
    Canvas(modifier) {
        scale(size.width / 150f, Offset.Zero) {
            fun dot(x: Float, y: Float, r: Float, c: Color = Color.White) = drawCircle(c, r, Offset(x, y))
            fun line(x1: Float, y1: Float, x2: Float, y2: Float, c: Color) =
                drawLine(c, Offset(x1, y1), Offset(x2, y2), 3.5f, StrokeCap.Round)
            if (Daytime.stars(day, picture)) {
                dot(20f, 30f, 1.5f); dot(48f, 16f, 1.2f); dot(34f, 66f, 1.2f); dot(138f, 84f, 1.5f)
            }
            if (picture == Picture.CLEAR || picture == Picture.PARTLY) {
                if (day) dot(94f, 42f, 23f, Brand.amberBadge)
                else {
                    dot(100f, 46f, 24f, Color(0xFFF3EDFF))
                    dot(92f, 40f, 4f, Brand.violetTile)
                    dot(107f, 52f, 6f, Brand.violetTile)
                }
            }
            val rain = Color(0xFFA9E9F2)
            when (picture) {
                Picture.PARTLY -> drawPath(cloud, Color.White)
                Picture.CLOUDY -> {
                    translate(-22f, -16f) { drawPath(cloud, Color(0xFFB9C2D8)) }
                    drawPath(cloud, Color.White)
                }
                Picture.FOG -> {
                    translate(0f, -10f) { drawPath(cloud, Color(0xFFDDE2EE)) }
                    line(82f, 70f, 134f, 70f, Color(0xFFDDE2EE))
                    line(92f, 80f, 140f, 80f, Color(0xFFDDE2EE))
                    line(78f, 90f, 122f, 90f, Color(0xFFDDE2EE))
                }
                Picture.DRIZZLE -> {
                    drawPath(cloud, Color.White)
                    for (x in listOf(94f, 108f, 122f)) { dot(x, 80f, 2f, rain); dot(x - 4f, 91f, 2f, rain) }
                }
                Picture.RAIN -> {
                    drawPath(cloud, Color.White)
                    for (x in listOf(94f, 108f, 122f)) line(x, 78f, x - 7f, 95f, rain)
                }
                Picture.SNOW -> {
                    drawPath(cloud, Color.White)
                    for (x in listOf(94f, 108f, 122f)) { dot(x, 81f, 3f); dot(x - 6f, 93f, 3f) }
                }
                Picture.STORM -> {
                    drawPath(cloud, Color(0xFFB9C2D8))
                    drawPath(bolt, Brand.amberBadge)
                    line(92f, 78f, 87f, 92f, rain); line(128f, 78f, 123f, 92f, rain)
                }
                else -> Unit
            }
        }
    }
}
