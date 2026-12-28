package com.orbit.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.orbit.character.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TEST_MS = 10 * 60_000L

/** Window frame times, including the graphics chip's work, which a timer around our drawing would miss. */
private class Frames {
    var worstSecond = 0.0
    var worstTest = 0.0
    var slowTest = 0
}

private fun temperature(context: Context): Double =
    (context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0

private fun clock() = SimpleDateFormat("HH:mm:ss", Locale.ENGLISH).format(Date())

@Composable
private fun Choice(text: String, selected: Boolean, onTap: () -> Unit) {
    val colors = LocalPalette.current
    Box(Modifier.height(48.dp).pressable(onTap = onTap).background(if (selected) Brand.primary else colors.card, CircleShape)
        .border(1.dp, colors.line, CircleShape).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text(text, style = Body, fontSize = fixed(14), fontWeight = FontWeight.SemiBold, color = if (selected) Color.White else colors.ink, maxLines = 1)
    }
}

@Composable
fun PuffyTestScreen(onBack: () -> Unit) {
    val colors = LocalPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val saved = remember { context.getSharedPreferences("puffy-test", Context.MODE_PRIVATE) }
    var mood by remember { mutableStateOf(Mood.HELLO) }
    var coat by remember { mutableStateOf(Coat.APRICOT) }
    var move by remember { mutableStateOf<String?>(null) }
    var size by remember { mutableStateOf(PuffyView.STAGE) }
    var taskDone by remember { mutableStateOf(false) }
    var still by remember { mutableStateOf(false) }
    var doing by remember { mutableStateOf<String?>(null) }
    val stats = remember { PuffyStats() }
    val frames = remember { Frames() }
    var reading by remember { mutableStateOf("Measuring…") }
    var running by remember { mutableStateOf(false) }
    var left by remember { mutableIntStateOf(0) }
    var interrupted by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf(saved.getString("result", "").orEmpty()) }

    DisposableEffect(Unit) {
        val window = (context as Activity).window
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            val ms = metrics.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6
            frames.worstSecond = maxOf(frames.worstSecond, ms)
            frames.worstTest = maxOf(frames.worstTest, ms)
            if (ms > 50) frames.slowTest++
        }
        window.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper()))
        onDispose { window.removeOnFrameMetricsAvailableListener(listener); view.keepScreenOn = false }
    }

    LaunchedEffect(Unit) {
        var drawn = 0
        var at = SystemClock.elapsedRealtime()
        while (true) {
            delay(1000)
            val now = SystemClock.elapsedRealtime()
            val total = stats.activeFrames + stats.quietFrames
            val rate = (total - drawn) * 1000.0 / (now - at)
            drawn = total
            at = now
            reading = String.format(Locale.ENGLISH, "%.0f frames a second · slowest %.0f ms · battery %.1f °C%s",
                rate, frames.worstSecond, temperature(context))
            frames.worstSecond = 0.0
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { if (running) interrupted = true }

    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        view.keepScreenOn = true
        interrupted = false
        stats.activeFrames = 0; stats.activeMs = 0.0; stats.quietFrames = 0; stats.quietMs = 0.0
        frames.worstTest = 0.0; frames.slowTest = 0
        val startTime = clock()
        val startHeat = temperature(context)
        val began = SystemClock.elapsedRealtime()
        // Every mood at both sizes, then the heaviest moves twice as long each, all within the ten minutes.
        val turns = listOf(PuffyView.CARD, PuffyView.STAGE).flatMap { view -> Mood.entries.map { Triple(view, it, null as String?) } } +
            PUFFY_HEAVY.flatMap { heavy -> listOf(Triple(PuffyView.STAGE, Mood.IDLE, heavy), Triple(PuffyView.STAGE, Mood.IDLE, heavy)) }
        while (SystemClock.elapsedRealtime() - began < TEST_MS) {
            val gone = SystemClock.elapsedRealtime() - began
            val turn = turns[(gone * turns.size / TEST_MS).toInt().coerceAtMost(turns.size - 1)]
            size = turn.first; mood = turn.second; move = turn.third; taskDone = false
            left = ((TEST_MS - gone) / 1000).toInt()
            delay(500)
        }
        move = null
        fun rate(count: Int, ms: Double) = if (ms > 0) String.format(Locale.ENGLISH, "%.1f frames a second", count * 1000 / ms) else "no frames"
        result = listOf(
            "Puffy 10 minute test, ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${coat.label}",
            "Started $startTime, battery ${startHeat} °C",
            "Ended ${clock()}, battery ${temperature(context)} °C",
            "While moving: ${rate(stats.activeFrames, stats.activeMs)}",
            "While floating: ${rate(stats.quietFrames, stats.quietMs)}",
            "Slowest frame: ${frames.worstTest.toInt()} ms (${frames.slowTest} over 50 ms)",
            "Reduce motion: ${if (still) "on" else "off"}",
            if (interrupted) "Interrupted: Puffy left the front during the test" else "Not interrupted",
        ).joinToString("\n")
        saved.edit().putString("result", result).apply()
        view.keepScreenOn = false
        running = false
    }

    val line = PuffyLines.say(mood, move ?: doing, taskDone)

    val stage: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.background(Color(0xFF5A46B4), RoundedCornerShape(26.dp)).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val space = when (size) {
                    PuffyView.FACE -> Modifier.size(48.dp)
                    PuffyView.CARD -> Modifier.size(132.dp)
                    else -> Modifier.fillMaxSize()
                }
                key(size) { Puffy(mood, coat, coat.eyes, size, space, still = still, onDoing = { doing = it }, stats = stats, demo = move) }
            }
            Box(Modifier.fillMaxWidth().background(Color(0xFFF7F5FF), RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center) {
                Text(line, style = Body, fontSize = fixed(14), fontWeight = FontWeight.Medium, color = Brand.ink, textAlign = TextAlign.Center)
            }
        }
    }

    val controls: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(reading, style = Body, fontSize = fixed(12), color = colors.soft)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Coat.entries.forEach { Choice(it.label, it == coat) { coat = it } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (PuffyView.entries - PuffyView.ICON).forEach { Choice(it.label, it == size) { size = it } }
            }
            Mood.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    pair.forEach { Box(Modifier.weight(1f), propagateMinConstraints = true) { Choice(it.label, it == mood && !taskDone) { mood = it; taskDone = false } } }
                }
            }
            Choice("Task done", taskDone) { mood = Mood.DONE; taskDone = true }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Reduce motion", Modifier.weight(1f), style = Body, color = colors.ink)
                Switch(still, { still = it })
            }
            Button(onClick = { running = !running }, Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (running) "Stop test (${left / 60}:${"%02d".format(left % 60)} left)" else "10 minute test")
            }
            if (result.isNotEmpty()) {
                Text(result, style = Body, fontSize = 13.sp, color = colors.ink)
                OutlinedButton(onClick = {
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("Puffy test", result))
                }, Modifier.fillMaxWidth().height(48.dp)) { Text("Copy") }
            }
            Text("Touch Puffy all over, rub it, or grab the ball and the treat on the Full size.",
                style = Body, fontSize = 12.sp, color = colors.soft)
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, Modifier.heightIn(min = 40.dp)) { Text("Back", style = Body, color = colors.ink) }
            Text("Puffy test", Modifier.weight(1f), style = Title, fontSize = 20.sp, color = colors.ink, textAlign = TextAlign.Center)
            Spacer(Modifier.width(64.dp))
        }
        if (isWide()) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            stage(Modifier.weight(1f).fillMaxHeight())
            controls(Modifier.weight(1f).fillMaxHeight())
        } else {
            stage(Modifier.fillMaxWidth().weight(1.1f))
            controls(Modifier.fillMaxWidth().weight(1f))
        }
    }
}
