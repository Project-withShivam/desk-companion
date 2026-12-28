package com.orbit.app

import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.CircleShape
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.orbit.character.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sin

/** What every Puffy on screen is doing right now. [covered] is true while the full screen hides the others. */
data class PuffyNow(
    val feeling: Feeling = Feeling(Mood.IDLE), val coat: Coat = Coat.APRICOT, val eyes: Eyes = Eyes.BROWN,
    val still: Boolean = false, val covered: Boolean = false,
)

val LocalPuffy = compositionLocalOf { PuffyNow() }

/** The face for the top corner. A tap opens the full screen. */
@Composable
fun CornerPuffy(size: Int, onOpen: () -> Unit) {
    val now = LocalPuffy.current
    Puffy(now.feeling.mood, now.coat, now.eyes, PuffyView.FACE,
        Modifier.size(size.dp).pressable("Play with Puffy", onTap = onOpen).clip(CircleShape).background(Color(0xFF5A46B4)),
        still = now.still, running = !now.covered, interactive = false)
}

/** The whole puppy in its own violet window. */
@Composable
fun WindowPuffy(size: Int, onDoing: (String?) -> Unit) {
    val now = LocalPuffy.current
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF5A46B4))) {
        Puffy(now.feeling.mood, now.coat, now.eyes, PuffyView.CARD, Modifier.fillMaxSize(), still = now.still, running = !now.covered, onDoing = onDoing)
    }
}

/**
 * The full screen: Puffy, the clock, and a ball and a treat on the floor. It comes by itself when the phone is left
 * alone. Puffy and its toys can be played with; a tap on empty space goes back.
 */
@Composable
fun IdleScreen(now: Calendar, waiting: Boolean, onPlay: () -> Unit, onWake: () -> Unit) {
    val puffy = LocalPuffy.current
    var seconds by remember { mutableStateOf(SystemClock.elapsedRealtime() / 1000.0) }
    var doing by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { while (true) { delay(1000); seconds = SystemClock.elapsedRealtime() / 1000.0 } }
    val time = SimpleDateFormat(if (android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current)) "HH:mm" else "h:mm",
        Locale.US).format(now.time)
    // A slow wander of a few dp, so nothing bright stays on the same pixels.
    val x = (sin(seconds / 53) * 10).roundToInt()
    val y = (sin(seconds / 71 + 1) * 10).roundToInt()

    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF2A1F66), Color(0xFF160F38), Color(0xFF0B0720)))).pointerInput(Unit) {
        awaitEachGesture {
            val first = awaitFirstDown()
            // Puffy takes the touches that land on it or its toys; everything else leaves.
            if (first.isConsumed) return@awaitEachGesture
            first.consume()
            while (awaitPointerEvent().changes.onEach { it.consume() }.any { it.pressed }) Unit
            onWake()
        }
    }) {
        val wide = maxWidth > maxHeight
        val sky = skyClock(evenCovered = true)
        if (!puffy.still) Canvas(Modifier.fillMaxSize()) { meteors(sky.floatValue, 3) }
        Puffy(puffy.feeling.mood, puffy.coat, puffy.eyes, PuffyView.STAGE,
            Modifier.fillMaxSize().padding(start = if (wide) 230.dp else 0.dp, top = if (wide) 0.dp else 130.dp),
            still = puffy.still, onMiss = onWake, onDoing = { doing = it; if (it != null) onPlay() })
        // The clock is drawn after the character: drawn before it, the text did not appear on the emulator.
        Column(Modifier.align(if (wide) Alignment.CenterStart else Alignment.TopCenter)
            .then(if (wide) Modifier.width(230.dp) else Modifier.fillMaxWidth())
            .padding(top = if (wide) 0.dp else 28.dp).offset(x.dp, y.dp).zIndex(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(time, style = Numbers.copy(fontWeight = FontWeight(800)), fontSize = fixed(if (wide) 46 else 56), color = Color(0xB3F7F5FF), maxLines = 1, softWrap = false)
            Text(SimpleDateFormat("EEE, d MMM", Locale.US).format(now.time), style = Body, fontSize = fixed(15), color = Color(0x99C6BCEB))
            if (waiting) Text("Claude needs you. Tap to answer.", Modifier.widthIn(max = 220.dp).padding(top = 6.dp), style = Body,
                fontSize = 13.sp, color = Color(0xFFFFD07A), textAlign = TextAlign.Center)
            else if (doing != null) Text(PuffyLines.say(puffy.feeling.mood, doing), Modifier.padding(top = 6.dp), style = Body,
                fontSize = 13.sp, color = Color(0xFFCDC3FF), textAlign = TextAlign.Center)
        }
    }
}
