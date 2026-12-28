package com.orbit.app

import android.content.Context
import androidx.compose.ui.graphics.Brush
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.PI
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** Keeps the countdown on the phone, so leaving the screen or restarting does not lose it. */
class CountdownStore(context: Context) {
    private val prefs = context.getSharedPreferences("cockpit", Context.MODE_PRIVATE)
    var value by mutableStateOf(Countdown(prefs.getLong("total", 25 * 60_000L), prefs.getLong("endAt", 0),
        prefs.getLong("left", 25 * 60_000L), prefs.getBoolean("begun", false)))
        private set

    fun set(next: Countdown) {
        value = next
        prefs.edit().putLong("total", next.total).putLong("endAt", next.endAt).putLong("left", next.left)
            .putBoolean("begun", next.begun).apply()
    }
}

private val Pale = Color(0xFFF7F5FF)
private val Faint = Color(0xFFC6BCEB)
private val Glass = Color(0xCC2C2158)
private val Rim = Color(0xFF3A2C78)
// The cockpit is night-sky dark in both themes.
private val Night = Brush.verticalGradient(listOf(Color(0xFF0E0826), Color(0xFF241558)))
private val Go = Brush.horizontalGradient(listOf(Color(0xFF5B3DF5), Color(0xFFD1478F)))

/** The control room: a countdown that does nothing else, and how the PC is doing. */
@Composable
fun CockpitScreen(link: Link, store: CountdownStore) {
    val owner = LocalLifecycleOwner.current
    val orbit = LocalPuffy.current
    val state by link.state.collectAsStateWithLifecycle()
    val stats by link.pc.collectAsStateWithLifecycle()
    var silent by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val downloads = remember { mutableStateListOf<Long>() }
    // One clock for everything that moves. It is read only while drawing, and stops when nobody can see it.
    val seconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(owner, orbit.covered, orbit.still) {
        if (orbit.covered || orbit.still) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            while (true) withFrameNanos { nanos ->
                // About 30 pictures a second is smooth enough and easy on the J6.
                if (nanos - last >= 32_000_000) { seconds.floatValue = (nanos / 1_000_000L % 3_600_000L) / 1000f; last = nanos }
            }
        }
    }

    // Readings are asked for only while this screen is in front.
    LaunchedEffect(owner, orbit.covered) {
        if (orbit.covered) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var asked = 0
            while (true) {
                link.loadPc()
                delay(2000)
                link.pc.value?.down?.let { downloads.add(it); if (downloads.size > 40) downloads.removeAt(0) }
                asked = if (link.pc.value == null && link.state.value.status == Status.CONNECTED) asked + 1 else 0
                silent = asked >= 3
            }
        }
    }
    LaunchedEffect(store.value) {
        while (true) {
            now = System.currentTimeMillis()
            if (!store.value.running(now)) break
            delay(200)
        }
    }

    val problem = when {
        state.status != Status.CONNECTED -> "Your PC is not connected."
        stats == null && silent -> "Update Puffy on your PC to see its readings."
        stats == null -> "Reading your PC…"
        else -> ""
    }
    val timer: @Composable (Modifier) -> Unit = { TimerCard(store, now, seconds, it) }

    if (isWide()) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        timer(Modifier.weight(1f).fillMaxHeight())
        PcCards(stats, problem, seconds, downloads, Modifier.weight(1f).fillMaxHeight(), stretch = true)
    } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        timer(Modifier.weight(1f).fillMaxWidth())
        PcCards(stats, problem, seconds, downloads, Modifier.fillMaxWidth(), stretch = false)
    }
}

@Composable
private fun TimerCard(store: CountdownStore, now: Long, seconds: FloatState, modifier: Modifier) {
    val still = LocalPuffy.current.still
    val timer = store.value
    val left = timer.remaining(now)
    val running = timer.running(now)
    val over = timer.begun && left == 0L
    val minutes = (timer.total / 60_000).toInt()
    val wide = isWide()
    // Before starting, the ring shows the time chosen (a full turn is an hour). Afterwards it empties.
    val fill by animateFloatAsState(if (over) 1f else if (timer.begun) left.toFloat() / timer.total else (minutes / 60f).coerceAtMost(1f),
        if (still) snap() else tween(500), label = "ring")
    var typing by remember { mutableStateOf(false) }
    if (typing) TypeTime(onDismiss = { typing = false }) { store.set(timer.choose(it)); typing = false }

    Column(modifier.clip(RoundedCornerShape(30.dp)).background(Night).drawBehind { stars(seconds.floatValue); meteors(seconds.floatValue) }
        .padding(if (wide) 10.dp else 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (wide) 4.dp else 8.dp)) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val ring = minOf(maxWidth, maxHeight)
            Canvas(Modifier.size(ring)) { dial(fill, seconds.floatValue, running, over) }
            Column(Modifier.pressable("Type the time") { typing = true },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Digits(Countdown.text(left), ring * 0.66f, still)
                Text(if (over) "Time is up!" else if (running) "of ${Countdown.words(minutes)}" else if (timer.begun) "Paused" else "Tap to type",
                    style = Body, fontSize = fixed(if (over) 15 else 12), fontWeight = FontWeight.SemiBold,
                    color = if (over) Brand.mint else Faint, maxLines = 1)
            }
        }
        Row(Modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val add = { by: Int -> store.set(timer.add(by, System.currentTimeMillis())) }
            if (!timer.begun) Chip("−5", "5 minutes less", Modifier.weight(1f)) { add(-5) }
            Chip("+5 min", "5 minutes more", Modifier.weight(1f)) { add(5) }
            Chip("+10 min", "10 minutes more", Modifier.weight(1f)) { add(10) }
            Chip("Type", "Type a new time", Modifier.weight(1f)) { typing = true }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val start = if (running) "Pause" else if (timer.begun) "Start again" else "Start"
            Button(start, Go, Modifier.weight(if (timer.begun) 1.4f else 1f)) {
                val at = System.currentTimeMillis()
                store.set(if (running) timer.pause(at) else timer.start(at))
            }
            if (timer.begun) {
                Button("Reset", Glass, Modifier.weight(1f)) { store.set(timer.reset()) }
                Button("Cancel", Glass, Modifier.weight(1f)) { store.set(timer.cancel()) }
            }
        }
    }
}

/** The time, each figure rolling down as it changes. It shrinks to stay inside [room]. */
@Composable
private fun Digits(text: String, room: Dp, still: Boolean) {
    val colons = text.count { it == ':' }
    // This font is very wide and differs from figure to figure, so each box is measured to hold the widest one.
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val (figure, colon) = remember(measurer, density) {
        with(density) {
            val probe = Numbers.copy(fontWeight = FontWeight(800), fontSize = 100.dp.toSp())
            fun wide(c: Char) = measurer.measure(c.toString(), probe).size.width / 100.dp.toPx() + 0.02f
            ('0'..'9').maxOf(::wide) to wide(':')
        }
    }
    val size = minOf(58f, room.value / ((text.length - colons) * figure + colons * colon))
    val style = Numbers.copy(fontWeight = FontWeight(800), fontSize = with(density) { size.dp.toSp() }, textAlign = TextAlign.Center)
    Row {
        text.forEachIndexed { index, character ->
            // Keyed from the right, so seconds stay seconds when the hours disappear.
            key(text.length - index) {
                AnimatedContent(character, Modifier.width((size * if (character == ':') colon else figure).dp).clipToBounds(),
                    transitionSpec = {
                        if (still) EnterTransition.None togetherWith ExitTransition.None
                        else (slideInVertically { -it } + fadeIn()) togetherWith (slideOutVertically { it } + fadeOut())
                    }, label = "digit") {
                    Text(it.toString(), Modifier.fillMaxWidth(), style = style, color = Pale, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/** The same stars every time, each twinkling at its own pace. */
private fun DrawScope.stars(time: Float) {
    repeat(42) { i ->
        val x = (i * 0.6180339f % 1f) * size.width
        val y = (i * 0.7548777f % 1f) * size.height
        val glow = 0.18f + 0.32f * (sin(time * (0.7f + i % 5 * 0.25f) + i) + 1f) / 2f
        drawCircle(Color.White, (if (i % 7 == 0) 1.6f else 0.9f).dp.toPx(), Offset(x, y), alpha = glow)
    }
}

/** Sixty marks, a glowing arc with a comet at its end, and a small moon that goes round once a minute. */
private fun DrawScope.dial(fill: Float, time: Float, running: Boolean, over: Boolean) {
    val edge = 14.dp.toPx()
    val radius = size.minDimension / 2 - edge
    val middle = center
    fun at(turn: Float, r: Float): Offset {
        val angle = turn * 2 * PI.toFloat() - PI.toFloat() / 2
        return Offset(middle.x + cos(angle) * r, middle.y + sin(angle) * r)
    }
    val box = Size(radius * 2, radius * 2)
    val corner = Offset(middle.x - radius, middle.y - radius)
    drawCircle(Brush.radialGradient(listOf(Color(0x555B3DF5), Color.Transparent), middle, radius), radius, middle,
        alpha = if (running) 0.75f + 0.25f * sin(time * 2f) else 0.6f)
    repeat(60) { i ->
        val lit = i / 60f <= fill
        val long = i % 5 == 0
        drawLine(if (lit) Faint else Color(0xFF3A2C6E), at(i / 60f, radius - (if (long) 17 else 14).dp.toPx()),
            at(i / 60f, radius - 9.dp.toPx()), (if (long) 2.5f else 1.5f).dp.toPx(), StrokeCap.Round)
    }
    drawArc(Glass, 0f, 360f, false, corner, box, style = Stroke(7.dp.toPx()))
    if (fill > 0f) rotate(-90f) {
        val colours = Brush.sweepGradient(listOf(Brand.mint, Color(0xFF5CE6E6), Color(0xFF8E7BFF), Color(0xFFFF7AB8), Brand.mint), middle)
        // Wider, fainter strokes underneath make the glow; a real blur is not available on this phone.
        drawArc(colours, 0f, 360f * fill, false, corner, box, alpha = 0.16f, style = Stroke(20.dp.toPx(), cap = StrokeCap.Round))
        drawArc(colours, 0f, 360f * fill, false, corner, box, alpha = 0.3f, style = Stroke(13.dp.toPx(), cap = StrokeCap.Round))
        drawArc(colours, 0f, 360f * fill, false, corner, box, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round))
    }
    // The comet: a bright head with a tail fading behind it.
    if (!over) {
        for (i in 8 downTo 1) if (fill - i * 0.008f > 0f)
            drawCircle(Color.White, (6 - i * 0.55f).dp.toPx(), at(fill - i * 0.008f, radius), alpha = 0.45f * (1 - i / 9f))
        drawCircle(Color.White, (10 + sin(time * 4f)).dp.toPx(), at(fill, radius), alpha = 0.22f)
        drawCircle(Color.White, 5.5.dp.toPx(), at(fill, radius))
    }
    if (running) drawCircle(Color(0xFFFFD07A), 3.5.dp.toPx(), at(time % 60f / 60f, radius - 27.dp.toPx()))
    // Time is up: rings spread out and sparks fly, again and again until Reset or Cancel.
    if (over) {
        val phase = time % 1.6f / 1.6f
        drawCircle(Brand.mint, radius * (0.55f + 0.5f * phase), middle, alpha = 0.7f * (1 - phase), style = Stroke(3.dp.toPx()))
        val sparks = listOf(Brand.mint, Color(0xFFFFD07A), Color(0xFFFF7AB8), Color(0xFF5CE6E6))
        repeat(24) { i ->
            drawCircle(sparks[i % sparks.size], (3.5f * (1 - phase) + 1).dp.toPx(),
                at(i / 24f + phase * 0.04f, radius * (0.75f + phase * (0.25f + i % 3 * 0.07f))), alpha = 1 - phase)
        }
    }
}

@Composable
private fun TypeTime(onDismiss: () -> Unit, onSet: (Int) -> Unit) {
    // Empty boxes: what is typed is the time, with nothing to delete first.
    var hours by remember { mutableStateOf("") }
    var mins by remember { mutableStateOf("") }
    val time = Countdown.typed(hours, mins)
    val digits = KeyboardOptions(keyboardType = KeyboardType.Number)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set the time") },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(hours, { hours = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f),
                    label = { Text("Hours") }, keyboardOptions = digits, singleLine = true)
                OutlinedTextField(mins, { mins = it.filter(Char::isDigit).take(3) }, Modifier.weight(1f),
                    label = { Text("Minutes") }, keyboardOptions = digits, singleLine = true)
            }
        },
        confirmButton = { TextButton(onClick = { time?.let(onSet) }, enabled = time != null) { Text("Set") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Back") } },
    )
}

@Composable
private fun Chip(text: String, label: String, modifier: Modifier, onTap: () -> Unit) {
    Box(modifier.height(48.dp).pressable(label, onTap = onTap).background(Glass, CircleShape).border(1.dp, Rim, CircleShape),
        contentAlignment = Alignment.Center) {
        Text(text, style = Body, fontSize = fixed(15), fontWeight = FontWeight.SemiBold, color = Pale, maxLines = 1)
    }
}

@Composable
private fun Button(text: String, back: Color, modifier: Modifier, onTap: () -> Unit) {
    Button(text, SolidColor(back), modifier, onTap)
}

@Composable
private fun Button(text: String, back: Brush, modifier: Modifier, onTap: () -> Unit) {
    Box(modifier.height(48.dp).pressable(onTap = onTap).background(back, CircleShape), contentAlignment = Alignment.Center) {
        Text(text, style = Body, fontSize = fixed(14), fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
    }
}

/** [used] is 0..1 and sets how high the liquid stands. */
private data class Meter(val name: String, val value: String, val used: Float, val colour: Color)

@Composable
private fun PcCards(stats: PcStats?, problem: String, seconds: FloatState, downloads: List<Long>, modifier: Modifier, stretch: Boolean) {
    val readings = buildList {
        if (stats == null || problem.isNotEmpty()) return@buildList
        if (stats.ramUsed != null && stats.ramTotal != null) add(Meter("RAM",
            "${PcStats.gigabytes(stats.ramUsed)} / ${PcStats.gigabytes(stats.ramTotal)} GB", stats.ramUsed.toFloat() / stats.ramTotal,
            Color(0xFF2EC5E8)))
        stats.cpu?.let { add(Meter("Processor", "$it%", it / 100f, Color(0xFF8E6BFF))) }
        stats.gpu?.let { add(Meter("Graphics", "$it%", it / 100f, Color(0xFFFF5FA8))) }
        if (stats.diskFree != null && stats.diskTotal != null) add(Meter("Disk free", "${PcStats.gigabytes(stats.diskFree)} GB",
            1 - stats.diskFree.toFloat() / stats.diskTotal, Color(0xFF22C98A)))
    }
    val card = Modifier.clip(RoundedCornerShape(22.dp)).background(Night).border(1.dp, Rim, RoundedCornerShape(22.dp))
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (problem.isNotEmpty() || readings.isEmpty()) Box(Modifier.fillMaxWidth().then(if (stretch) Modifier.weight(1f) else Modifier.height(188.dp))
            .then(card).padding(16.dp), contentAlignment = Alignment.Center) {
            Text(problem.ifEmpty { "Your PC could not give any readings." }, style = Body, color = Faint, textAlign = TextAlign.Center)
        } else {
            readings.chunked(2).forEachIndexed { line, row ->
                Row(Modifier.fillMaxWidth().then(if (stretch) Modifier.weight(1f) else Modifier.height(68.dp)),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEachIndexed { i, meter -> Tank(meter, seconds, line * 2 + i, Modifier.weight(1f).fillMaxHeight().then(card)) }
                }
            }
            Box(Modifier.fillMaxWidth().height(44.dp).then(card), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) { graph(downloads) }
                val line = listOfNotNull(stats?.down?.let { "↓ ${PcStats.speed(it)}" }, stats?.up?.let { "↑ ${PcStats.speed(it)}" },
                    stats?.upSeconds?.let { "On ${PcStats.uptime(it)}" }).joinToString("   ")
                FitText(line, Body.copy(fontWeight = FontWeight.SemiBold), 13.sp, Pale)
            }
        }
    }
}

/** A card that fills with moving liquid; it turns red when nearly full. */
@Composable
private fun Tank(meter: Meter, seconds: FloatState, place: Int, modifier: Modifier) {
    val still = LocalPuffy.current.still
    val level by animateFloatAsState(meter.used.coerceIn(0f, 1f), if (still) snap() else tween(900), label = "level")
    val colour = if (meter.used >= .85f) Color(0xFFFF4D6D) else meter.colour
    Box(modifier.drawBehind {
        val top = size.height * (1 - level.coerceAtLeast(0.06f))
        listOf(0.28f to 0f, 0.42f to 2.4f).forEach { (alpha, shift) ->
            val wave = Path().apply {
                moveTo(0f, size.height)
                for (step in 0..24) {
                    val x = size.width * step / 24
                    lineTo(x, top + sin(step / 24f * 2 * PI.toFloat() + seconds.floatValue * (1.6f + shift / 6) + shift + place) * 3.dp.toPx())
                }
                lineTo(size.width, size.height)
                close()
            }
            drawPath(wave, colour, alpha = alpha)
        }
    }.padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(Modifier.align(Alignment.CenterStart)) {
            Text(meter.name, style = Body, fontSize = fixed(12), color = Pale, fontWeight = FontWeight.SemiBold, maxLines = 1)
            FitText(meter.value, Body.copy(fontWeight = FontWeight.SemiBold), 18.sp, Color.White, Modifier.fillMaxWidth())
        }
    }
}

/** The last minute or so of downloading, as a glowing line behind the numbers. */
private fun DrawScope.graph(downloads: List<Long>) {
    if (downloads.size < 2) return
    // At least 100 KB/s tall, so a quiet line stays low and does not look busy.
    val most = maxOf(downloads.max(), 102_400L).toFloat()
    val line = Path()
    downloads.forEachIndexed { i, speed ->
        val x = size.width * (40 - downloads.size + i) / 39
        val y = size.height - 3.dp.toPx() - speed / most * (size.height - 8.dp.toPx())
        if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
    }
    drawPath(line, Color(0xFF5CE6E6), alpha = 0.25f, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
    drawPath(line, Color(0xFF5CE6E6), alpha = 0.8f, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
}
