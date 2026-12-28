package com.orbit.character

import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

private const val ACTIVE_MS = 33L
private const val QUIET_MS = 100L

/** Optional counters for a test screen. Not needed to show Puffy. */
class PuffyStats {
    var activeFrames = 0; var activeMs = 0.0
    var quietFrames = 0; var quietMs = 0.0
}

/** How long each reaction and surprise lasts, in seconds. */
private val LASTS = mapOf("fetch" to 4.6, "treat" to 4.0, "belly" to 4.2, "pat" to 1.8, "boop" to 3.2, "earflick" to 1.5, "tail" to 4.0,
    "paw" to 2.6, "angry" to 8.4, "flip5" to 5.0, "kiss" to 3.2, "butterfly" to 8.4, "howl" to 5.9, "dig" to 6.5, "sploot" to 6.0,
    "twirl" to 4.5, "peek" to 5.5, "hiccup" to 5.8)
private val SURPRISES = listOf("butterfly", "howl", "dig", "sploot", "twirl", "peek", "hiccup")

/** The heaviest moves, for the ten minute test. */
val PUFFY_HEAVY = listOf("done", "angry", "dig", "tail", "butterfly", "twirl", "fetch", "treat")

/** Which script runs: the mood from real events, with a reaction or surprise over it for a few seconds. */
internal class Actor {
    val dog = Dog().home()
    private var base = "idle"
    private var until: Double? = null
    private var calm = 0.0
    var finger = false

    fun mood(mood: Mood) {
        base = mood.act
        val busy = until != null || dog.mood == "free"
        // Claude waiting, finishing or failing is never hidden behind a game or a surprise.
        if (!busy || mood == Mood.NEED || mood == Mood.DONE || mood == Mood.ERROR) { until = null; dog.set(base) }
    }

    fun perform(act: String, seconds: Double = LASTS[act] ?: 2.0, restart: Boolean = false): Boolean {
        if (base == "need" || (act != "angry" && (base == "done" || base == "error"))) return false
        if (restart || dog.mood != act) dog.set(act)
        until = dog.t + seconds
        return true
    }

    fun grab() {
        if (dog.mood != "free") { dog.set("free"); dog.step = "sit"; dog.world!!.x = dog.p[X] }
        dog.world!!.idle = false
        until = null
    }

    /** A stroke along the body; a stroke while angry is an apology accepted. */
    fun stroke(act: String) {
        if (dog.mood == "angry") { if (dog.t > 1) perform("kiss") } else if (dog.mood != "kiss") perform(act, 1.1)
    }

    fun tick(dt: Double, play: Boolean, surprises: Boolean) {
        val end = until
        if (end != null && dog.t > end) { until = null; dog.set(base) }
        if (play) dog.items(dt)
        dog.step(dt)
        val w = dog.world!!
        if (dog.mood == "free") {
            calm = 0.0
            if (w.idle && !w.ball.held && !w.treat.held && !w.ball.loose && !w.ball.mouth && !w.treat.loose) { w.idle = false; dog.set(base) }
        } else if (surprises && dog.mood == "idle" && until == null && !finger) {
            calm += dt
            if (calm > 9) { calm = 0.0; perform(SURPRISES.random()) }
        } else calm = 0.0
    }

    /** What is happening beyond the mood, for the line Puffy says. */
    fun doing(): String? {
        val w = dog.world!!
        return when {
            dog.mood == "free" -> when {
                w.treat.held -> "treat held"; w.ball.held -> "ball held"; w.ball.loose -> "ball loose"
                else -> dog.step.takeIf { it in listOf("carry", "give", "eat", "yum", "full") }
            }
            until != null -> dog.mood
            else -> null
        }
    }

    fun quiet(): Boolean = dog.quiet() && dog.world!!.let { it.ball.vx == 0.0 && it.treat.vx == 0.0 && it.ball.vy == 0.0 && it.treat.vy == 0.0 }
}

/**
 * Puffy, the puppy. Give it a [mood], a [coat] and a [view]; the space comes from [modifier]. It draws about 30 times a
 * second while something moves, 10 while resting, and not at all while off screen. [still] is "Reduce motion".
 */
@Composable
fun Puffy(
    mood: Mood,
    coat: Coat,
    eyes: Eyes,
    view: PuffyView,
    modifier: Modifier = Modifier,
    still: Boolean = false,
    /** False while something covers Puffy. */
    running: Boolean = true,
    /** Whether touching it does anything. */
    interactive: Boolean = true,
    /** A tap on empty space, where nothing of Puffy's is. */
    onMiss: (() -> Unit)? = null,
    /** A reaction, surprise or game step began or ended. */
    onDoing: (String?) -> Unit = {},
    stats: PuffyStats? = null,
    /** A move to hold on screen, for the test. */
    demo: String? = null,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val actor = remember { Actor() }
    val painter = remember { Painter(context.resources.getFont(R.font.syne)) }
    var frame by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(false) }
    var animationsOff by remember { mutableStateOf(false) }
    var touches by remember { mutableIntStateOf(0) }
    val reduce = still || animationsOff
    val play = view == PuffyView.STAGE
    val items = play && (mood == Mood.IDLE || mood == Mood.HELLO || mood == Mood.SLEEP)
    val report by rememberUpdatedState(onDoing)
    val miss by rememberUpdatedState(onMiss)
    val itemsNow by rememberUpdatedState(items)

    LaunchedEffect(mood) { actor.mood(mood); touches++ }
    LaunchedEffect(demo) { if (demo != null) actor.perform(demo, 1e9, restart = true) else actor.mood(mood) }

    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            animationsOff = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }
    }

    // The clock: runs only while Puffy is on screen and the screen is on.
    LaunchedEffect(owner, visible, running, reduce, mood, touches) {
        if (!visible || !running) return@LaunchedEffect
        if (reduce) {
            actor.dog.settle(actor.dog.mood)
            frame++
            return@LaunchedEffect
        }
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = withFrameNanos { it }
            var said: String? = null
            while (true) {
                var quiet = actor.quiet()
                // While resting, sleep between frames, but wake at once for a finger.
                while (quiet && System.nanoTime() - last < (QUIET_MS - 20) * 1_000_000) {
                    delay(15)
                    quiet = actor.quiet()
                }
                val wanted = if (quiet) QUIET_MS else ACTIVE_MS
                var now = withFrameNanos { it }
                while (now - last < (wanted - 5) * 1_000_000) now = withFrameNanos { it }
                val gap = (now - last) / 1e6
                last = now
                // The real time passed moves everything, so changing the frame rate never makes it jump.
                actor.tick(min(.1, gap / 1000), play && itemsNow, surprises = view != PuffyView.FACE)
                frame++
                val doing = actor.doing()
                if (doing != said) { said = doing; report(doing) }
                if (stats != null) {
                    if (quiet) { stats.quietFrames++; stats.quietMs += gap } else { stats.activeFrames++; stats.activeMs += gap }
                }
            }
        }
    }

    val touching = if (view == PuffyView.FACE || !interactive) Modifier else Modifier.pointerInput(view) {
        awaitEachGesture {
            val first = awaitFirstDown()
            val dog = actor.dog
            val s = painter.scale(view, size.width.toFloat(), size.height.toFloat()).toDouble()
            fun x(px: Float) = (px - size.width / 2) / s
            fun y(py: Float) = (py - size.height / 2) / s + 10
            var lastX = x(first.position.x)
            var lastY = y(first.position.y)
            fun gaze() {
                dog.look = (lastX / 130 * (if (dog.p[DIR] < 0) -1 else 1)).coerceIn(-1.0, 1.0) to ((lastY + 10) / 110).coerceIn(-1.0, 1.0)
            }
            val world = dog.world!!
            val held = if (!itemsNow && dog.mood != "free") null else listOf(world.treat, world.ball).firstOrNull {
                !it.gone && !it.mouth && hypot(lastX - it.x, lastY - it.y) < 46
            }
            val part = if (held == null) dog.hit(lastX, lastY) else null
            if (held == null && part == null) {
                val tap = miss ?: return@awaitEachGesture
                first.consume()
                while (awaitPointerEvent().changes.onEach { it.consume() }.any { it.pressed }) Unit
                tap()
                return@awaitEachGesture
            }
            first.consume()
            actor.finger = true
            gaze()
            val began = SystemClock.elapsedRealtime()
            // The last moments of a drag, to know how hard it was thrown.
            val trail = ArrayDeque<Triple<Long, Double, Double>>()
            var far = 0.0
            var rubbed = false
            var mad = false
            if (held != null) {
                actor.grab(); held.held = true; held.loose = false; held.vx = 0.0; held.vy = 0.0
                trail.add(Triple(began, lastX, lastY))
                touches++
            } else dog.squish()
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                    if (!change.pressed) break
                    change.consume()
                    val nx = x(change.position.x)
                    val ny = y(change.position.y)
                    far += hypot(nx - lastX, ny - lastY)
                    lastX = nx
                    lastY = ny
                    gaze()
                    val ms = SystemClock.elapsedRealtime() - began
                    if (held != null) {
                        if (!held.held) break // eaten
                        held.x = nx; held.y = min(ny, 134.0)
                        trail.add(Triple(SystemClock.elapsedRealtime(), nx, ny))
                        if (trail.size > 6) trail.removeFirst()
                    } else if (far > 1300 && ms < 1300 && !mad) { mad = true; dog.set("idle"); actor.perform("angry", restart = true) }
                    else if (far > 70 && !mad) { rubbed = true; actor.stroke(if (part == "belly") "belly" else "pat") }
                }
            } finally {
                if (held != null && held.held) {
                    held.held = false; held.loose = true
                    val now = SystemClock.elapsedRealtime()
                    val recent = trail.filter { now - it.first < 120 }
                    val from = recent.firstOrNull()
                    val to = recent.lastOrNull()
                    if (from != null && to != null && to.first - from.first > 12) {
                        val d = (to.first - from.first) / 1000.0
                        held.vx = ((to.second - from.second) / d).coerceIn(-1100.0, 1100.0)
                        held.vy = ((to.third - from.third) / d).coerceIn(-1200.0, 900.0)
                    } else if (held === world.ball && held.y > 110) { held.vx = (Math.random() - .7) * 420; held.vy = -760.0 }
                }
                dog.look = null
                actor.finger = false
                touches++
            }
            if (held == null && !rubbed && !mad && part != null) {
                val act = when (part) { "nose" -> "boop"; "ear" -> "earflick"; "head" -> "pat"; else -> part }
                if (dog.mood == "angry") actor.stroke("pat") else actor.perform(act, restart = true)
                touches++
            }
        }
    }

    Canvas(
        modifier
            .semantics { contentDescription = "Puffy, ${mood.label}" }
            .onGloballyPositioned {
                visible = it.boundsInWindow().let { b -> b.width > 1 && b.height > 1 }
                val s = painter.scale(view, it.size.width.toFloat(), it.size.height.toFloat())
                if (s > 0) {
                    actor.dog.halfWidth = it.size.width / s / 2.0
                    actor.dog.ceiling = -it.size.height / s / 2.0 + 30
                }
            }
            .then(touching),
    ) {
        frame // reading it here redraws the picture, and nothing else, on each step
        drawIntoCanvas { painter.draw(it.nativeCanvas, size.width, size.height, actor.dog, view, coat, eyes, items || actor.dog.mood == "free") }
    }
}
