package com.orbit.app

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shrinks on touch down, so a tap feels instant. */
@Composable
fun Modifier.pressable(label: String? = null, onHold: (() -> Unit)? = null, onTap: () -> Unit): Modifier {
    var down by remember { mutableStateOf(false) }
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    return scale(if (down) 0.95f else 1f)
        .pointerInput(onHold == null) {
            detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }, onTap = { tap() },
                onLongPress = if (onHold == null) null else { _ -> hold?.invoke() })
        }
        .semantics(mergeDescendants = true) {
            role = Role.Button
            if (label != null) contentDescription = label
            onClick { tap(); true }
        }
}

/** One line of text at the largest size up to [max] that fits the width. */
@Composable
fun FitText(text: String, style: TextStyle, max: TextUnit, color: Color, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val size = remember(text, style, max, width) {
            val full = measurer.measure(text, style.copy(fontSize = max), maxLines = 1, softWrap = false).size.width
            if (full <= width) max else (max.value * width / full * 0.98f).sp
        }
        // Titles need a taller line than the theme's, or the tails of g, y and p are cut off.
        // The extra height must not be trimmed away again, above or below.
        val sized = if (max.value < 40) style.copy(fontSize = size, lineHeight = size * 1.7f,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)) else style.copy(fontSize = size)
        Text(text, style = sized, color = color, maxLines = 1, softWrap = false)
    }
}

/** Text in fixed-height bars keeps one size, whatever the system font setting. */
@Composable
fun fixed(size: Int): TextUnit = with(LocalDensity.current) { size.dp.toSp() }

/** The phone is lying sideways: little height, so screens use two columns. */
@Composable
fun isWide(): Boolean = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }

/** Headings. Not Syne: its "g" has a short flat tail that looks cut off (the user's choice). */
val Title = TextStyle(fontFamily = Poppins, fontWeight = FontWeight.SemiBold)

/** Big figures only. Numbers of one height: this font's usual 3 and 4 hang below the line and get cut off. */
val Numbers = TextStyle(fontFamily = Syne, fontWeight = FontWeight(700), fontFeatureSettings = "lnum")
val Body = TextStyle(fontFamily = Poppins, fontSize = 15.sp)
