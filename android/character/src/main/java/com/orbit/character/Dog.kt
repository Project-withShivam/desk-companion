package com.orbit.character

import kotlin.math.*

internal const val CX = 0; internal const val CY = 1; internal const val HX = 2; internal const val HY = 3; internal const val HDX = 4
internal const val HDY = 5; internal const val F1X = 6; internal const val F1Y = 7; internal const val F2X = 8; internal const val F2Y = 9
internal const val B1X = 10; internal const val B1Y = 11; internal const val B2X = 12; internal const val B2Y = 13; internal const val TH = 14
internal const val TA = 15; internal const val FR = 16; internal const val HR = 17; internal const val LX = 18; internal const val LY = 19
internal const val EAR = 20; internal const val EO = 21; internal const val EH = 22; internal const val BIG = 23; internal const val BROW = 24
internal const val MO = 25; internal const val TG = 26; internal const val TC = 27; internal const val WAG = 28; internal const val WF = 29
internal const val RR = 30; internal const val BLUSH = 31; internal const val SX = 32; internal const val SY = 33; internal const val DIR = 34
internal const val X = 35; internal const val Y = 36; internal const val PZ = 37; internal const val TOP = 38; internal const val DIZZY = 39
internal const val HEART = 40; internal const val GLASSES = 41; internal const val CAP = 42; internal const val PHONES = 43
internal const val NIGHT = 44; internal const val LAP = 45; internal const val PAD = 46; internal const val BAT = 47; internal const val BA = 48
internal const val BUB = 49; internal const val CROSS = 50; internal const val ANG = 51; internal const val INV = 52; internal const val PUFFC = 53
private const val COUNT = 54

internal const val G = 120.0
private const val TAU = PI * 2

// cx, cy, hx, hy, hdx, hdy, f1x, f1y, f2x, f2y, b1x, b1y, b2x, b2y, th, ta, fr
private val STAND = doubleArrayOf(30.0, 66.0, -36.0, 68.0, 44.0, -16.0, 46.0, G, 20.0, G, -30.0, G, -54.0, G, .2, 1.25, 0.0)
private val SIT = doubleArrayOf(10.0, 58.0, -14.0, 80.0, 10.0, -24.0, 30.0, G, 2.0, G, 2.0, G, -38.0, G, 1.0, .42, 0.0)
private val BOW = doubleArrayOf(38.0, 90.0, -40.0, 52.0, 58.0, 42.0, 94.0, G, 72.0, G, -32.0, G, -56.0, G, .2, 1.5, 0.0)
private val LIE = doubleArrayOf(26.0, 88.0, -38.0, 86.0, 50.0, 52.0, 88.0, G, 60.0, G, -12.0, G, -50.0, G, 1.0, 1.0, 0.0)
private val UP = doubleArrayOf(0.0, 52.0, 0.0, 82.0, 0.0, -28.0, 44.0, 74.0, -44.0, 74.0, 31.0, G, -31.0, G, 0.0, .75, 1.0)

private val REST = DoubleArray(COUNT).also {
    SIT.copyInto(it)
    it[EAR] = .3; it[EO] = 1.0; it[BIG] = 1.0; it[TC] = .5; it[WAG] = .3; it[WF] = 9.0; it[BLUSH] = .45
    it[SX] = 1.0; it[SY] = 1.0; it[DIR] = 1.0; it[PZ] = 1.0; it[BA] = .6
}

private val STIFF = DoubleArray(COUNT) { 190.0 }.also {
    for (i in intArrayOf(F1X, F1Y, F2X, F2Y, B1X, B1Y, B2X, B2Y, EO)) it[i] = 900.0
    it[SY] = 420.0; it[SX] = 420.0; it[LX] = 240.0; it[LY] = 240.0; it[HR] = 180.0; it[X] = 420.0; it[DIR] = 260.0; it[TG] = 320.0
    it[MO] = 320.0; it[BA] = 460.0; it[CROSS] = 400.0; it[INV] = 95.0; it[ANG] = 300.0
}

/** How much each spring is damped: 1 never overshoots, lower is bouncier. */
private val DAMP = DoubleArray(COUNT) { .52 }.also {
    for (i in intArrayOf(F1X, F1Y, F2X, F2Y, B1X, B1Y, B2X, B2Y, BIG, BROW, BLUSH, BA, BUB)) it[i] = .8
    for (i in intArrayOf(EO, X, RR, CAP, NIGHT, PHONES, GLASSES, LAP, PAD, BAT, FR, DIZZY, HEART, CROSS, TOP, ANG, INV)) it[i] = 1.0
}

/** The extra things a moment can ask for, besides the puppy's own pose. */
internal class Extras {
    var woof: Double? = null; var stars = false; var sad = false; var bowl = false; var lap = false; var cb: Double? = null
    var dream = false; var paper = false; var sweat = false; var steam = false; var bf: DoubleArray? = null; var achoo: Double? = null
    var moon = false; var hole = false; var bone = false; var spin: Double? = null; var hic: Double? = null; var ball = false
    var thrown: Double? = null; var treat: Double? = null; var drool = false; var flip: Double? = null
}

internal class Bit(val type: String, var x: Double, var y: Double, var vx: Double, var vy: Double, val g: Double, val life: Double,
    var r: Double, val vr: Double, val s: Double, val colour: Int) {
    var age = 0.0
}

/** The ball or the treat, which the finger can pick up and throw. */
internal class Item(val home: Double, var x: Double) {
    var y = 134.0; var vx = 0.0; var vy = 0.0; var r = 0.0
    var held = false; var loose = false; var gone = false; var mouth = false; var back = 0.0
}

internal class World {
    val ball = Item(.8, 150.0)
    val treat = Item(-.8, -150.0)
    var x = 0.0; var fed = 0; var burp = false
    /** Set once the game has settled down again. */
    var idle = false
}

/**
 * All of Puffy's motion, as in the reference page: springs, the mood and reaction scripts, blinking, glances,
 * floppy ears, particles and the ball and treat. No Android in here.
 */
internal class Dog(private val random: () -> Double = { Math.random() }) {
    val p = REST.copyOf()
    val v = DoubleArray(COUNT)
    var mood = "idle"
        private set
    var t = 0.0
        private set
    var clock = random() * 9
    var wp = 0.0
    val e = doubleArrayOf(.3, .3)
    private val ev = doubleArrayOf(0.0, 0.0)
    private var blinkAt = 1.5
    var blink = 0.0
        private set
    private var gazeAt = 0.0
    private var gx = 0.0
    private var gy = 0.0
    /** Where the finger is, -1..1, so the eyes follow it. */
    var look: Pair<Double, Double>? = null
    val parts = ArrayList<Bit>()
    var x = Extras()
        private set
    var knock: Double? = null
        private set
    var upside = false
    var world: World? = null
        private set
    var step = "sit"
    private var stepTime = 0.0
    private var dt = .016
    private val fired = HashMap<String, Int>()
    /** Each sound or action cue, by name, once when its moment comes. */
    var onCue: (String) -> Unit = {}

    fun set(next: String) {
        mood = next
        t = 0.0
        fired.clear()
    }

    fun home(): Dog { world = World(); return this }

    fun squish() { v[SY] -= 3.4; v[SX] += 2.6 }

    private fun cue(name: String, at: Double, loop: Double): Boolean {
        val n = floor((t - at) / loop).toInt()
        val key = "$name$at"
        if (t < at || fired[key] == n) return false
        fired[key] = n
        onCue(name)
        return true
    }

    private fun emit(type: String, n: Int, atX: Double, atY: Double) {
        val colours = intArrayOf(0xFF5CF2B0.toInt(), 0xFFFFD07A.toInt(), 0xFFFF85A6.toInt(), 0xFF5CE6E6.toInt(), 0xFFA99CFF.toInt())
        repeat(n) {
            if (parts.size >= 90) return
            val spread = when (type) { "conf" -> 2.7; "crumb" -> 3.0; "star" -> 5.0; "dirt" -> .9; else -> 1.0 }
            val a = -PI / 2 + (random() - .5) * spread + if (type == "dirt") -.75 else 0.0
            val speed = when (type) {
                "conf" -> 330 + random() * 260; "crumb" -> 90 + random() * 70; "star" -> 260 + random() * 160
                "dirt" -> 210 + random() * 170; else -> 60 + random() * 40
            }
            parts += Bit(type, atX + (random() - .5) * (if (type == "heart") 70 else 20), atY, cos(a) * speed, sin(a) * speed,
                when (type) { "conf" -> 620.0; "crumb" -> 520.0; "star" -> 420.0; "dirt" -> 900.0; else -> 0.0 },
                when (type) { "crumb", "dirt" -> .75; "star" -> 1.1; "conf" -> 1.9; else -> 2.0 },
                random() * 6, (random() - .5) * 12, if (type == "conf") 7 + random() * 7 else .55 + random() * .45,
                colours[floor(random() * 5).toInt().coerceIn(0, 4)])
        }
    }

    private fun pose(T: DoubleArray, pose: DoubleArray) = pose.copyInto(T)

    private fun run(T: DoubleArray, time: Double) {
        val w = time * 18
        fun c(o: Double, k: Double) = cos(w + o) * k
        fun s(o: Double) = max(0.0, sin(w + o))
        pose(T, STAND)
        T[F1X] = 46 + c(0.0, 42.0); T[F1Y] = G - s(0.0) * 32; T[F2X] = 36 + c(.5, 42.0); T[F2Y] = G - s(.5) * 32
        T[B1X] = -38 + c(2.5, 42.0); T[B1Y] = G - s(2.5) * 28; T[B2X] = -48 + c(3.0, 42.0); T[B2Y] = G - s(3.0) * 28
        T[CY] = 60 + sin(w) * 9; T[HY] = 62 - sin(w) * 9; T[HDY] = -18 + sin(w + .6) * 7; T[Y] -= 8 + abs(sin(w * .5)) * 10
        T[MO] = .75; T[TG] = .7; T[EH] = 1.0; T[LX] = .6; T[WAG] = .5; T[WF] = 18.0
    }

    private fun walk(T: DoubleArray, time: Double) {
        val w = time * 11
        pose(T, STAND)
        fun foot(ix: Int, o: Double, base: Double) { T[ix] = base + cos(w + o) * 18; T[ix + 1] = G - max(0.0, sin(w + o)) * 16 }
        foot(F1X, 0.0, 42.0); foot(F2X, PI, 30.0); foot(B1X, PI * 1.25, -32.0); foot(B2X, PI * .25, -48.0)
        T[Y] -= abs(sin(w)) * 5; T[HDY] = -16 + sin(w * 2) * 2.5; T[HR] = sin(w) * .06; T[LX] = .5
    }

    private fun hop(T: DoubleArray, k: Double, h: Double) {
        val j = abs(sin(k))
        T[Y] = -j * h; T[SY] = if (j < .18) .82 else 1.05; T[SX] = if (j < .18) 1.12 else .98
    }

    /** The script of the current mood or reaction: where every part is heading right now. */
    private fun act(T: DoubleArray): Extras {
        val t = t
        val X_ = Extras()
        fun q(n: Double) = t % n
        T[LX] = gx; T[LY] = gy
        fun paws(y: Double) { T[F1Y] = y; T[F2Y] = y }
        fun spread(x: Double) { T[F1X] = x; T[F2X] = -x }
        when (mood) {
            "hello" -> {
                val s = q(6.4)
                if (s < .9) { run(T, t); T[X] = -370 + 370 * s / .9 }
                else {
                    pose(T, UP); cue("yip", .95, 6.4); cue("yip2", 1.3, 6.4); T[EH] = 1.0; T[MO] = .85; T[TG] = .6; T[WAG] = 1.0; T[WF] = 24.0
                    if (s < 2.6) { hop(T, (s - .9) * 5.5, 46.0); paws(20.0); spread(62.0) }
                    else {
                        T[F1X] = 70.0; T[F1Y] = -6 + sin(t * 13) * 17; T[HR] = -.1 + sin(t * 6.5) * .05
                        if (s > 4.6) { T[EH] = 0.0; T[BIG] = 1.08; T[BROW] = .3 }
                    }
                }
            }
            "idle" -> {
                val s = q(17.0)
                if (s > 2 && s < 4.4) { T[HR] = if (s < 3.2) .36 else -.36; T[EAR] = .75; T[BIG] = 1.1; T[BROW] = .6; T[LX] = 0.0; cue("huh", 2.1, 17.0) }
                else if (s > 5.6 && s < 8) { T[B1X] = -40 + sin(t * 38) * 9; T[B1Y] = 14 + cos(t * 38) * 13; T[HR] = -.3; T[HDX] = 2.0; T[EH] = 1.0; T[TG] = .4; T[MO] = .35; T[WAG] = 0.0 }
                else if (s > 9 && s < 10.8) { T[MO] = 1.0; T[TG] = .55; T[EO] = .03; T[HR] = -.1; T[HDY] = -34.0; T[SY] = 1.06; T[EAR] = .1; cue("yawn", 9.05, 17.0) }
                else if (s > 11.6 && s < 14) { pose(T, BOW); T[X] = -14.0; T[WAG] = 1.0; T[WF] = 20.0; T[MO] = .7; T[TG] = .6; T[EH] = if (s > 12.8) 1.0 else 0.0; T[LY] = -.3; cue("yip", 11.9, 17.0) }
                else if (s > 15 && s < 16.4) { T[SX] = 1 + sin(t * 45) * .03; T[HR] = sin(t * 38) * .2; T[EAR] = .9; T[EH] = 1.0; T[WAG] = .9; T[WF] = 34.0; cue("shake", 15.0, 17.0) }
            }
            "work" -> {
                val s = q(8.0)
                pose(T, UP); T[LAP] = 1.0; T[GLASSES] = 1.0; spread(30.0)
                T[F1Y] = 88.0 + if (sin(t * 18) > 0) -8 else 3; T[F2Y] = 88.0 + if (sin(t * 18 + 2.3) > 0) -8 else 3
                T[LY] = .75; T[LX] = sin(t * 2.2) * .4; T[EO] = .85; T[WAG] = .25; T[EAR] = .35; T[MO] = 0.0
                if (s > 4.8 && s < 6.2) { T[F1X] = 46.0; T[F1Y] = -14.0; T[LY] = 0.0; T[LX] = 0.0; T[TG] = .5; T[MO] = .12 }
                if (s > 6.6) { T[EH] = 1.0; T[HR] = .1 }
                if (s < 4.6) cue("tap", .1, .21)
            }
            "need" -> {
                val s = q(3.8)
                T[PZ] = 1.13; T[BIG] = 1.12; T[EAR] = .8; T[LX] = 0.0; T[LY] = -.1; T[WAG] = .7; T[WF] = 18.0; T[BUB] = 1.0
                if (s < 1.5) {
                    pose(T, STAND); T[X] = -6.0
                    val b = (s * 1.5) % 1
                    T[MO] = if (b < .4) 1.0 else .1; T[HDY] = -16.0 - (if (b < .4) 17 else 0); T[Y] = if (b < .4) -18.0 else 0.0
                    X_.woof = if (b < .55) b / .55 else null
                    cue("bark", .02, 3.8); cue("bark2", .69, 3.8)
                } else {
                    T[TOP] = 1.0; T[F1X] = 62.0
                    val k = ((s - 1.5) * 2.6) % 1
                    T[F1Y] = if (k < .4) 24.0 else 46.0; T[HR] = .12; T[BROW] = .8; T[BIG] = 1.22; T[MO] = .25
                    for (w in doubleArrayOf(1.55, 1.93, 2.32)) if (cue("knock", w, 3.8)) knock = 0.0
                }
            }
            "done" -> {
                val s = q(6.2)
                T[EH] = 1.0; T[MO] = .9; T[TG] = .8; T[WAG] = 1.0; T[WF] = 25.0
                if (s < .32) { pose(T, UP); T[SY] = .7; T[SX] = 1.2; T[EH] = 0.0; paws(96.0) }
                else if (s < 1.2) {
                    val k = (s - .32) / .88
                    pose(T, UP); T[Y] = -sin(k * PI) * 120; X_.flip = -ease(k) * TAU; spread(56.0); paws(40.0)
                    cue("tada", .34, 6.2); if (cue("pop", .75, 6.2)) emit("conf", 44, 0.0, -110.0)
                } else if (s < 1.5) { pose(T, UP); T[SY] = .8; T[SX] = 1.14 }
                else if (s < 4.3) {
                    run(T, t)
                    val k = (s - 1.5) / 2.8 * TAU
                    T[X] = sin(k) * 150; T[DIR] = if (cos(k) > 0) 1.0 else -1.0; cue("yip2", 2.2, 6.2); cue("yip", 3.4, 6.2)
                } else { pose(T, UP); T[WAG] = 1.0; hop(T, (s - 4.3) * 5, 40.0); paws(-2.0); spread(64.0) }
            }
            "error" -> {
                val s = q(6.4)
                if (s < 2.8) {
                    pose(T, STAND); T[X] = sin(t * 2.6) * 14 - 6; T[HR] = sin(t * 2.6) * .22; T[DIZZY] = 1.0; T[EAR] = .2 + sin(t * 5) * .2
                    T[WAG] = .1; T[TA] = .6; X_.stars = true; T[SX] = 1 + sin(t * 5.2) * .03; cue("woozy", .1, 6.4)
                } else {
                    pose(T, LIE); T[X] = -8.0; T[HDY] = 68.0; T[EAR] = .02; T[TA] = .1; T[TC] = .05; T[WAG] = 0.0; T[BROW] = 1.0; T[TOP] = 1.0
                    T[F1X] = 66.0; T[F1Y] = if (s < 5) 74.0 else 106.0; T[BIG] = 1.22; T[EO] = if (s < 5) .05 else 1.0; T[LX] = .1
                    T[LY] = if (s < 5) 0.0 else -.5; X_.sad = true; T[SY] = 1 + sin(t * 22) * .007; cue("whine", 3.0, 6.4); cue("whine2", 5.1, 6.4)
                }
            }
            "water" -> {
                val s = q(7.0)
                X_.bowl = true; T[X] = -34.0
                if (s < 4.4) {
                    pose(T, BOW); T[HY] = 60.0; T[CY] = 80.0; T[F1X] = 54.0; T[F2X] = 30.0; T[HDX] = 72.0; T[HDY] = 52 + sin(t * 17) * 4
                    T[LY] = .9; T[LX] = .3; T[MO] = .35; T[TG] = .75 + sin(t * 34) * .45; T[EO] = .6; T[WAG] = .5; T[WF] = 12.0; X_.lap = true
                    cue("lap", .1, .19)
                } else {
                    T[EH] = if (s > 5) 1.0 else 0.0; T[MO] = .5; T[TG] = if (s < 5.4) 1.1 else .4; T[LX] = sin(t * 9) * (if (s < 5.4) .5 else 0.0)
                    T[WAG] = .7; T[WF] = 16.0; cue("hum", 5.1, 7.0)
                }
            }
            "cricket" -> {
                val s = q(4.4)
                pose(T, UP); T[CAP] = 1.0; T[BAT] = 1.0; T[WAG] = .6; T[WF] = 15.0; X_.cb = s
                if (s < 1.1) { T[F1X] = 52.0; T[F1Y] = 66.0; T[F2X] = 30.0; T[F2Y] = 60.0; T[BA] = .5 + sin(t * 9) * .1; T[LX] = -1.0; T[LY] = .15; T[BIG] = 1.08 }
                else if (s < 1.6) { T[F1X] = 22.0; T[F1Y] = 40.0; T[F2X] = 0.0; T[F2Y] = 36.0; T[BA] = -2.1; T[HR] = -.14; T[LX] = -.6; T[MO] = .5; cue("crack", 1.18, 4.4) }
                else {
                    T[BA] = -2.6; T[F1X] = 66.0; T[F1Y] = -12.0; T[F2X] = -64.0; T[F2Y] = -4.0; T[EH] = if (s > 2.2) 1.0 else 0.0
                    T[MO] = .9; T[TG] = .6; T[LX] = -.4; T[LY] = -.6; T[WAG] = 1.0; T[WF] = 24.0; if (s > 2.2) hop(T, (s - 2.2) * 5, 30.0)
                    cue("yip", 2.25, 4.4)
                }
            }
            "game" -> {
                val s = q(6.4); val l = sin(t * 1.9)
                pose(T, UP); T[PAD] = 1.0; T[PHONES] = 1.0; T[HR] = l * .14; T[X] = l * 14; spread(32.0)
                T[F1Y] = 92.0 + if (sin(t * 19) > .3) -5 else 2; T[F2Y] = 92.0 + if (sin(t * 23) > .2) -5 else 2
                T[LY] = .55; T[BIG] = 1.1; T[TG] = .45; T[MO] = .1; T[WAG] = .4
                if (s < 4.6) cue("blip", .2, .43)
                else { T[EH] = 1.0; T[MO] = .9; T[LY] = 0.0; T[Y] = -abs(sin((s - 4.6) * 5.4)) * 24; T[WAG] = 1.0; T[WF] = 24.0; cue("win", 4.65, 6.4) }
            }
            "music" -> {
                val b = abs(sin(t * PI * 1.05)); val d = sin(t * PI * 1.05)
                pose(T, UP); T[PHONES] = 1.0; T[Y] = -b * 17; T[SY] = 1 - b * .06 + .02; T[SX] = 1 + b * .045; T[HR] = d * .2; T[X] = d * 18
                T[EH] = 1.0; T[MO] = .45; T[WAG] = .9; T[WF] = 6.6; spread(60.0)
                T[F1Y] = 30 - max(0.0, d) * 52; T[F2Y] = 30 - max(0.0, -d) * 52; T[B1Y] = G - max(0.0, d) * 14; T[B2Y] = G - max(0.0, -d) * 14
                if (cue("beat", .3, .476) && random() < .6) emit("note", 1, if (random() > .5) 100.0 else -100.0, -70.0)
            }
            "love", "belly" -> {
                pose(T, STAND); T[TA] = -.6; T[TC] = -.2; T[RR] = PI + sin(t * 3) * .1; T[X] = -14.0; T[CY] = 62.0; T[HY] = 62.0; T[HDX] = 56.0; T[HDY] = 54.0
                T[F1X] = 40 + sin(t * 3) * 5; T[F1Y] = 112.0; T[F2X] = 14.0; T[F2Y] = 108.0; T[B1X] = -28.0; T[B1Y] = 108 + sin(t * 30) * 12
                T[B2X] = -52.0; T[B2Y] = 112.0; T[TH] = .4; T[EH] = if (q(5.0) < 3.4) 1.0 else 0.0; T[HEART] = if (q(5.0) >= 3.4) 1.0 else 0.0
                T[MO] = .8; T[TG] = .8; T[BLUSH] = 1.0; T[WAG] = .8; T[WF] = 16.0; T[EAR] = .5
                if (cue("hum", .4, 1.7)) emit("heart", 2, 20.0, -10.0)
            }
            "sleep" -> {
                pose(T, LIE); T[X] = -10.0; T[NIGHT] = 1.0
                val b = sin(t * 1.5)
                T[HDY] = 70 + b * 2; T[HR] = .09; T[EO] = 0.0; T[SY] = 1 + b * .03; T[SX] = 1 - b * .012; T[EAR] = .08; T[TA] = .95; T[TC] = .62
                T[WAG] = if (q(9.0) > 6.4 && q(9.0) < 7.4) .35 else 0.0; T[LX] = .1; T[LY] = .3; T[MO] = .08
                if (q(9.0) > 5 && q(9.0) < 6.6) T[F1X] = 88 + sin(t * 21) * 6
                X_.dream = true; cue("snore", .6, 4.19); if (cue("zz", .5, 1.6)) emit("z", 1, -40.0, -10.0)
            }
            "news" -> {
                val s = q(7.0)
                X_.paper = true; T[MO] = 0.0
                if (s < 1.7) { walk(T, t); T[X] = -350 + 350 * s / 1.7; T[WAG] = .6; T[WF] = 12.0; cue("jingle", .1, 7.0) }
                else {
                    T[WAG] = .9; T[WF] = 17.0; T[EAR] = .5; T[HDY] = -30.0; T[HR] = if (s > 3.4 && s < 5) .27 else 0.0; T[BIG] = 1.1
                    T[LY] = -.2; T[LX] = 0.0; T[EH] = if (s > 5) 1.0 else 0.0; T[BROW] = .4; cue("hum", 5.1, 7.0)
                }
            }
            "hot" -> {
                T[MO] = .95; T[TG] = 1.15 + sin(t * 24) * .16; T[SY] = 1 + sin(t * 24) * .02; T[EO] = .62; T[BROW] = .3; T[EAR] = .1
                T[WAG] = .15; T[WF] = 6.0; T[HR] = sin(t * 1.4) * .06; T[HDY] = -24 + sin(t * 24) * 1.6; X_.sweat = true; cue("pant", .1, .262)
            }
            "angry" -> {
                val s = t
                T[TA] = .3; T[WAG] = 0.0
                if (s < .6) { pose(T, UP); T[Y] = -abs(sin(s * 5.2)) * 34; T[BIG] = 1.2; T[EAR] = 1.1; paws(20.0); spread(60.0); cue("yip2", .02, 99.0) }
                else if (s < 4.2) {
                    pose(T, STAND); T[X] = -4.0; T[ANG] = 1.0; T[PUFFC] = 1.0; T[EAR] = -.05; T[HR] = sin(t * 3) * .05; T[SX] = 1 + sin(t * 40) * .012
                    val k = (s * 2.1) % 1; val other = floor(s * 2.1).toInt() % 2 == 1
                    T[if (other) F1Y else F2Y] = G - (if (k < .45) sin(k / .45 * PI) * 26 else 0.0)
                    if (k < .5 && k > .4) T[SY] = .95
                    T[LX] = 0.0; T[LY] = .15; T[BROW] = -.3; X_.steam = true; cue("growl", .7, 1.75); cue("knock", .62, .476)
                } else {
                    T[DIR] = -1.0; T[X] = 12.0; T[PUFFC] = .8; T[ANG] = .35; T[HDY] = -38.0; T[HR] = -.14; T[LX] = .9; T[LY] = -.4
                    T[EO] = if (s > 6.2 && s < 7.4) .9 else .03
                    if (s > 6.2 && s < 7.4) { T[LX] = -1.0; T[LY] = .1 }
                    T[EAR] = 0.0; cue("hmph", 4.3, 99.0)
                }
            }
            "kiss" -> {
                pose(T, UP); T[EH] = 1.0; T[BLUSH] = 1.0; T[WAG] = 1.0; T[WF] = 24.0; T[PZ] = if (t < .35) 1.0 else 1.42
                T[Y] = if (t < .35) 0.0 else 18.0; T[MO] = .4; T[TG] = 1.2 + sin(t * 15) * .5; T[HDY] = -24 + sin(t * 15) * 6
                spread(58.0); paws(52.0); if (cue("lick", .4, .42)) emit("heart", 2, 0.0, -40.0)
            }
            "flip5" -> {
                val s = t
                pose(T, UP); T[INV] = if (upside) 1.0 else 0.0; T[WAG] = 1.0; T[WF] = 22.0; T[BIG] = 1.12
                if (s < .9) {
                    spread(70.0); T[F1Y] = sin(t * 26) * 14 + 10; T[F2Y] = -sin(t * 26) * 14 + 10
                    T[B1Y] = G - 14 + sin(t * 24) * 10; T[B2Y] = G - 14 - sin(t * 24) * 10; T[MO] = .8; T[EAR] = 1.2; cue("boing", .05, 99.0)
                } else {
                    val k = (s - .9) % 3.2
                    T[F1X] = 62.0; T[F1Y] = if (k < .3) 34.0 else if (k < 1.5) -6.0 else 36.0; T[EH] = if (k > .4) 1.0 else 0.0; T[MO] = .8; T[TG] = .6
                    if (cue("clap", 1.3, 3.2)) knock = 0.0
                    cue("yip", 1.5, 3.2)
                }
            }
            "butterfly" -> {
                val s = q(8.5)
                T[LX] = (cos(s * 2) * .9).coerceIn(-1.0, 1.0); T[BIG] = 1.12
                if (s < 3.6) {
                    val k = s / 3.6; val e2 = ease(k)
                    X_.bf = doubleArrayOf((-170 + sin(s * 2.6) * 70) * (1 - e2), -95 * (1 - e2) + sin(s * 4) * 16 * (1 - e2), 0.0, e2)
                    T[LX] = -.9 * (1 - e2); T[LY] = -.6 * (1 - e2) + .2 * e2; T[EAR] = .7; T[CROSS] = if (k > .86) 1.0 else 0.0; cue("flut", .2, .5)
                } else if (s < 5.9) { X_.bf = doubleArrayOf(0.0, 0.0, 1.0, 1.0); T[CROSS] = 1.0; T[LX] = 0.0; T[LY] = .25; T[BIG] = 1.24; T[BROW] = .7; T[WAG] = .12 }
                else if (s < 6.4) {
                    X_.bf = doubleArrayOf((s - 5.9) * 150, -(s - 5.9) * 160, 0.0, 1.0)
                    T[EO] = .03; T[HDY] = 6.0; T[MO] = 1.0; T[SY] = .9; T[EAR] = 1.5; X_.achoo = (s - 5.9) / .5; cue("sneeze", 5.92, 8.5)
                } else {
                    if (s < 7.6) X_.bf = doubleArrayOf(75 + (s - 6.4) * 150, -80 - (s - 6.4) * 90, 0.0, 1.0)
                    T[LX] = .8; T[LY] = -.6; T[WAG] = .8; T[WF] = 18.0; T[MO] = .5; T[TG] = .4
                }
            }
            "howl" -> {
                val s = q(6.0)
                X_.moon = true
                if ((s > .7 && s < 2.3) || (s > 3 && s < 4.6)) {
                    T[EO] = .03; T[HR] = -.3; T[HDY] = -42.0; T[MO] = .75; T[TG] = 0.0; T[EAR] = -.02; T[SY] = 1.05 + sin(t * 30) * .008; T[PUFFC] = .3
                    cue("howl", .7, 2.3); if (cue("nn", .9, .5)) emit("note", 1, 30.0, -90.0)
                } else { T[LX] = .4; T[LY] = -.7; T[WAG] = .6; T[EH] = if (s > 4.9) 1.0 else 0.0 }
            }
            "dig" -> {
                val s = q(6.6)
                X_.hole = s < 6
                if (s < 3.8) {
                    pose(T, BOW); T[X] = -22.0; T[HDX] = 60.0; T[HDY] = 56.0; T[LY] = .9; T[EO] = .75; T[WAG] = 1.0; T[WF] = 20.0
                    val d = sin(t * 21)
                    T[F1Y] = G - 4 - max(0.0, d) * 26; T[F1X] = 86 - d * 20; T[F2Y] = G - 4 - max(0.0, -d) * 26; T[F2X] = 78 + d * 20
                    T[SX] = 1 + d * .012; if (cue("dig", .1, .15)) emit("dirt", 3, 40.0, 112.0)
                } else {
                    X_.bone = true; T[X] = -6.0; T[MO] = .3; T[TG] = 0.0; T[WAG] = 1.0; T[WF] = 24.0; T[HDY] = -32.0
                    T[EAR] = if (s < 4.3) 1.1 else .5; T[EH] = if (s > 4.6) 1.0 else 0.0
                    T[Y] = if (s < 4.3) -abs(sin((s - 3.8) * 6.3)) * 26 else 0.0; cue("yip", 3.85, 6.6)
                }
            }
            "sploot" -> {
                val b = sin(t * 1.9)
                pose(T, UP); T[CY] = 96.0; T[HY] = 101.0; T[HDY] = 52 + b * 1.8; spread(78.0); paws(G); T[B1X] = 88.0; T[B2X] = -88.0
                T[B1Y] = G - 3; T[B2Y] = G - 3; T[SY] = 1 + b * .02; T[SX] = 1.04 - b * .01; T[EO] = if (q(6.0) > 4.4) 0.0 else .6
                T[TG] = .8; T[MO] = .3; T[WAG] = .45; T[WF] = 8.0; T[EAR] = .35; T[BLUSH] = .8; cue("sigh", .5, 6.0)
            }
            "twirl" -> {
                val s = q(4.6)
                pose(T, UP); T[WAG] = 1.0; T[WF] = 22.0; T[EH] = 1.0; T[MO] = .8; T[TG] = .4
                if (s < 2.4) {
                    val k = ease((s / 2.4).coerceIn(0.0, 1.0))
                    X_.spin = cos(k * TAU * 3); T[Y] = -10 - abs(sin(s * 6)) * 14; spread(34.0); paws(56.0); cue("jingle", .05, 4.6)
                } else { spread(72.0); paws(-10.0); T[HR] = .12; T[SY] = 1.03; if (cue("tada", 2.45, 4.6)) emit("star", 10, 0.0, -60.0) }
            }
            "peek" -> {
                val s = q(5.6)
                val hide = s < 1.7 || (s > 3 && s < 4.2)
                pose(T, UP); T[WAG] = if (hide) .3 else 1.0; T[WF] = 20.0
                if (hide) { spread(33.0); paws(-9.0); T[EO] = .03; T[EAR] = .05; T[MO] = 0.0; T[SX] = 1 + sin(t * 24) * .006; cue("giggle", 3.3, 5.6) }
                else {
                    spread(70.0); paws(2.0); T[BIG] = 1.18; T[MO] = 1.0; T[TG] = .6; T[EAR] = .9
                    T[EH] = if ((s > 2.3 && s < 3) || s > 4.8) 1.0 else 0.0
                    T[Y] = -abs(sin((if (s < 3) s - 1.7 else s - 4.2) * 5)) * 18; cue("boo", 1.72, 5.6); cue("boo", 4.22, 5.6)
                }
            }
            "hiccup" -> {
                val s = q(1.5)
                T[BIG] = 1.1; T[BROW] = .5; T[PUFFC] = .5; T[WAG] = .15
                if (s < .22) { T[Y] = -24.0; T[MO] = .6; T[EO] = .03; T[EAR] = 1.1; X_.hic = s / .22 }
                cue("hic", .02, 1.5)
            }
            "free" -> free(T, X_)
            // ---- touch
            "pat" -> {
                val l = look?.first ?: 0.0
                T[EH] = 1.0; T[BLUSH] = 1.0; T[HR] = l * .2 + sin(t * 5) * .03; T[HDX] = 10 + l * 12; T[HDY] = -15 + sin(t * 9) * 3
                T[EAR] = .02; T[SY] = .95; T[SX] = 1.05; T[MO] = .35; T[WAG] = 1.0; T[WF] = 21.0
                if (cue("hum", .05, .9)) emit("heart", 1, 0.0, -90.0)
            }
            "boop" -> {
                if (t < .55) { T[CROSS] = 1.0; T[BIG] = 1.22; T[LX] = 0.0; T[LY] = .3; T[BROW] = .7; T[WAG] = 0.0; cue("squeak", .01, 99.0) }
                else if (t < 1.05) { T[EO] = .03; T[HDY] = -38.0; T[HR] = -.08; T[MO] = .45; T[EAR] = .6 }
                else if (t < 1.4) { T[EO] = .03; T[HDY] = 8.0; T[MO] = 1.0; T[SY] = .88; T[EAR] = 1.6; X_.achoo = (t - 1.05) / .35; cue("sneeze", 1.06, 99.0) }
                else { T[HR] = if (t < 2) sin(t * 36) * .2 else 0.0; T[EAR] = .7; T[EH] = if (t > 2) 1.0 else 0.0; T[TG] = .4; T[MO] = .4; T[WAG] = .7; T[WF] = 18.0 }
            }
            "earflick" -> {
                T[HR] = sin(t * 30) * .16 * max(0.0, 1 - t); T[EH] = 1.0; T[MO] = .8; T[TG] = .4; T[BLUSH] = .9; T[EAR] = .9; T[WAG] = .9; T[WF] = 24.0
                cue("giggle", .02, 99.0)
            }
            "tail" -> {
                if (t < 2.1) {
                    run(T, t)
                    val k = t * 7.5
                    T[DIR] = if (cos(k) > 0) 1.0 else -1.0; T[X] = sin(k) * 26; T[LX] = -.9; T[EH] = 0.0; T[BIG] = 1.1
                    cue("yip2", .1, 99.0); cue("yip", 1.1, 99.0)
                } else {
                    T[DIZZY] = if (t < 3.3) 1.0 else 0.0; X_.stars = t < 3.3; T[HR] = sin(t * 4) * .16; T[MO] = .4; T[TG] = .5; cue("woozy", 2.15, 99.0)
                }
            }
            "paw" -> {
                pose(T, UP); T[F1X] = 62.0; T[F1Y] = if (t < 1.5) -2.0 + (if (t < .35) 30 else 0) else 40.0; T[BIG] = 1.12
                T[EH] = if (t > .5) 1.0 else 0.0; T[MO] = .75; T[TG] = .5; T[WAG] = 1.0; T[WF] = 22.0
                if (cue("clap", .4, 99.0)) knock = 0.0
                cue("yip", .62, 99.0)
            }
            "fetch" -> {
                X_.thrown = t
                if (t < .45) { pose(T, BOW); T[X] = -60.0; T[WAG] = 1.0; T[WF] = 22.0; T[EAR] = .7; cue("yip", .02, 99.0) }
                else if (t < 1.4) { run(T, t); T[X] = -60 + (t - .45) / .95 * 190 }
                else if (t < 1.65) { pose(T, BOW); T[X] = 130.0; X_.ball = true; cue("squeak", 1.42, 99.0) }
                else if (t < 2.6) { run(T, t); T[X] = 130 - (t - 1.65) / .95 * 130; T[DIR] = -1.0; X_.ball = true; T[TG] = 0.0 }
                else { X_.ball = true; T[WAG] = 1.0; T[WF] = 24.0; T[EH] = 1.0; T[HDY] = -32.0; cue("squeak", 2.9, 99.0) }
            }
            "treat" -> {
                X_.treat = t
                if (t < .7) { T[LY] = -1.0; T[LX] = 0.0; T[BIG] = 1.18; T[MO] = .5; T[TG] = .8; T[WAG] = 1.0; T[WF] = 24.0; T[EAR] = .6 }
                else if (t < 1.05) { pose(T, UP); T[Y] = -44.0; T[MO] = 1.0; paws(40.0); T[LY] = -.6; cue("snap", .98, 99.0) }
                else if (t < 2.7) {
                    T[EH] = 1.0; T[MO] = .12 + .5 * max(0.0, sin(t * 17)); T[HDY] = -24 + sin(t * 17) * 2.5; T[SX] = 1 + sin(t * 17) * .015
                    T[WAG] = .9; T[WF] = 18.0; T[BLUSH] = .9; if (cue("crunch", 1.1, .37)) emit("crumb", 4, 12.0, 8.0)
                } else { T[EH] = 1.0; T[TG] = 1.0; T[MO] = .4; T[WAG] = 1.0; T[WF] = 22.0; cue("hum", 2.75, 99.0) }
            }
        }
        return X_
    }

    /** Where the mouth is on the play floor. */
    private fun mouth(): Pair<Double, Double> {
        val k = 1.12
        return (p[X] + p[DIR] * p[PZ] * (p[HDX] + p[LX] * 17)) * k to 15.6 + (p[Y] + G + (p[HDY] + 44 - G) * p[PZ]) * k
    }

    private fun go(next: String) { step = next; stepTime = 0.0 }

    /** The real ball and treat: grab them, throw them, and Puffy goes to get them. */
    private fun free(T: DoubleArray, X_: Extras) {
        val w = world ?: return
        val b = w.ball; val f = w.treat
        val (mx, my) = mouth()
        fun aim(o: Item) {
            T[LX] = ((o.x - mx) / 70 * (if (p[DIR] < 0) -1 else 1)).coerceIn(-1.0, 1.0); T[LY] = ((o.y - my) / 90).coerceIn(-1.0, 1.0)
        }
        stepTime += dt
        val st = step; val since = stepTime
        fun chase(to: Double, speed: Double): Double {
            w.x += (to - w.x).coerceIn(-speed * dt, speed * dt)
            return abs(to - w.x)
        }
        fun up() = T[FR] > .5
        when {
            st == "eat" -> {
                pose(T, SIT); T[X] = w.x; T[EH] = 1.0; T[MO] = .12 + .5 * max(0.0, sin(since * 17)); T[HDY] = -24 + sin(since * 17) * 2.5
                T[WAG] = 1.0; T[WF] = 20.0; T[BLUSH] = .9; if (cue("crunch", 0.0, .37)) emit("crumb", 4, w.x * 1.12 + 10, 20.0)
                if (since > 1.7) { w.fed++; go(if (w.fed % 5 == 0) "full" else "yum") }
            }
            st == "yum" -> { T[X] = w.x; T[EH] = 1.0; T[TG] = 1.0; T[MO] = .4; T[WAG] = 1.0; T[WF] = 22.0; if (since < dt * 1.5) onCue("hum"); if (since > 1.1) go("home") }
            st == "full" -> {
                pose(T, UP); T[X] = w.x; T[CY] = 70.0; T[HY] = 92.0; T[HDY] = 0.0; T[SX] = 1.1; T[F1X] = 30.0; T[F2X] = -30.0; T[F1Y] = 92.0; T[F2Y] = 92.0
                T[B1X] = 60.0; T[B2X] = -60.0; T[B1Y] = G - 2; T[B2Y] = G - 2; T[EO] = .5; T[MO] = if (since > .9 && since < 1.4) .9 else .1; T[BLUSH] = 1.0
                if (since > .9 && !w.burp) { w.burp = true; onCue("burp") }
                if (since > 3.2) { w.burp = false; go("home") }
            }
            f.held -> {
                val high = f.y < my + 10
                pose(T, if (high) UP else SIT); T[X] = w.x; aim(f); T[BIG] = 1.2; T[EAR] = .8; T[TG] = .9; T[MO] = .55; T[WAG] = 1.0; T[WF] = 24.0; T[BROW] = .7
                if (high) { T[F1Y] = 52 + sin(t * 12) * 7; T[F2Y] = T[F1Y]; T[F1X] = 36.0; T[F2X] = -36.0; T[HDY] = -36.0 }
                T[DIR] = 1.0; T[HDX] = (if (high) 0.0 else 10.0) + T[LX] * 12; X_.drool = true; cue("whine2", .9, 3.0)
                if (hypot(f.x - mx, f.y - my) < 42) { f.held = false; f.gone = true; f.back = clock + 2.6; go("eat"); onCue("snap") } else go("sit")
            }
            !f.gone && f.loose -> {
                val d = if (f.x > w.x * 1.12) 1.0 else -1.0
                val left = chase(f.x / 1.12 - d * 46, 430.0)
                if (left > 4) { run(T, t); T[X] = w.x; T[DIR] = d; T[TG] = .8 }
                else { pose(T, BOW); T[X] = w.x; T[DIR] = d; aim(f); T[MO] = .6; if (f.y > 95) { f.gone = true; f.loose = false; f.back = clock + 2.6; go("eat"); onCue("snap") } }
            }
            b.held -> {
                val near = hypot(b.x - mx, b.y - my) < 62
                pose(T, if (b.y < my - 20) UP else BOW); T[X] = w.x; T[DIR] = if (b.x > w.x * 1.12) 1.0 else -1.0; aim(b); T[LX] = abs(T[LX])
                T[BIG] = 1.12; T[EAR] = .8; T[WAG] = 1.0; T[WF] = 24.0; T[MO] = if (near) 1.0 else .55; T[TG] = .6
                if (up()) { T[DIR] = 1.0; T[F1Y] = 30 + sin(t * 11) * 12; T[F2Y] = T[F1Y]; T[LX] = ((b.x - mx) / 70).coerceIn(-1.0, 1.0) }
                cue("yip", .5, 2.2); go("sit")
            }
            st == "carry" -> {
                X_.ball = true; b.x = mx; b.y = my
                val d = if (w.x > 0) -1.0 else 1.0
                if (chase(0.0, 360.0) > 3) { run(T, t); T[X] = w.x; T[DIR] = d; T[TG] = 0.0 } else go("give")
            }
            st == "give" -> {
                T[X] = w.x; T[WAG] = 1.0; T[WF] = 26.0; T[EH] = if (since > .5) 1.0 else 0.0; T[HDY] = -32.0
                if (since < 1) { X_.ball = true; b.x = mx; b.y = my }
                else if (b.mouth) { b.mouth = false; b.x = mx + 30; b.y = my + 10; b.vx = 230.0; b.vy = -120.0; b.loose = false; onCue("yip") }
                T[MO] = if (since > 1) .8 else .35; T[TG] = if (since > 1) .8 else 0.0; if (since > 2.2) go("sit")
            }
            b.loose -> {
                val d = if (b.x > w.x * 1.12) 1.0 else -1.0
                val left = chase((b.x / 1.12 - d * 46).coerceIn(-halfWidth + 60, max(-halfWidth + 60, halfWidth - 60)), 500.0)
                val rest = b.y > 108
                if (hypot(b.x - mx, b.y - my) < (if (rest) 46 else 40)) { b.loose = false; b.mouth = true; go("carry"); onCue("squeak") }
                else if (left > 5) { run(T, t); T[X] = w.x; T[DIR] = d }
                else if (rest) { pose(T, BOW); T[X] = w.x; T[DIR] = d; T[MO] = .8; aim(b); T[HDX] = 62.0; T[HDY] = 60.0 }
                else {
                    pose(T, UP); T[X] = w.x; T[DIR] = 1.0; aim(b); T[LX] = ((b.x - mx) / 70).coerceIn(-1.0, 1.0); T[MO] = 1.0; T[F1Y] = -4.0; T[F2Y] = -4.0
                    T[F1X] = 56.0; T[F2X] = -56.0; T[Y] = if (b.y < my - 10) -60 * abs(sin(t * 5)) else 0.0
                }
            }
            else -> {
                if (st == "home") {
                    val d = if (w.x > 0) -1.0 else 1.0
                    if (chase(0.0, 300.0) > 3) { walk(T, t); T[X] = w.x; T[DIR] = d; return }
                    go("sit")
                }
                T[X] = w.x; T[WAG] = .6; T[WF] = 15.0; T[MO] = .5; T[TG] = .5; if (since > 2.5) w.idle = true
            }
        }
    }

    /** Half the width of the play floor, in scene units. Set by whoever draws it. */
    var halfWidth = 170.0
    /** How high a thrown thing may go, in scene units above the middle. */
    var ceiling = -190.0

    fun items(dt: Double) {
        val w = world ?: return
        val floor = 134.0
        val lim = halfWidth - 20
        for (o in listOf(w.ball, w.treat)) {
            val ball = o === w.ball
            if (o.gone) { if (clock > o.back) { o.gone = false; o.loose = false; o.x = o.home * lim; o.y = -160.0; o.vx = 0.0; o.vy = 0.0 }; continue }
            if (o.held || o.mouth) continue
            o.vy += 1500 * dt; o.x += o.vx * dt; o.y += o.vy * dt; o.r += o.vx * dt * .06
            if (o.y > floor) {
                o.y = floor
                if (o.vy > 120) onCue(if (ball) "bounce" else "tap")
                o.vy *= if (ball) -.62 else -.25
                if (abs(o.vy) < 60) o.vy = 0.0
                o.vx *= if (ball) .8 else .4
            }
            if (o.y < ceiling) { o.y = ceiling; o.vy = abs(o.vy) * .6 }
            if (abs(o.x) > lim) { o.x = lim * sign(o.x); o.vx *= -.7 }
            if (abs(o.vx) < 9 && o.y >= floor - 1) o.vx = 0.0
            if (!o.loose && o.vx == 0.0 && o.y >= floor - 1 && mood != "free") o.x += (o.home * lim - o.x) * min(1.0, dt * 3)
        }
    }

    fun step(dt: Double) {
        this.dt = dt
        t += dt
        clock += dt
        val follow = look
        if (follow != null) { gx = follow.first; gy = follow.second }
        else if (clock > gazeAt) {
            gazeAt = clock + .9 + random() * 2
            val c = random() < .45
            gx = if (c) 0.0 else (random() - .5) * 1.5
            gy = if (c) 0.0 else (random() - .6) * .8
        }
        if (clock > blinkAt) { blink = .001; blinkAt = clock + if (random() < .2) .27 else 2 + random() * 3 }
        if (blink > 0) { blink += dt; if (blink > .16) blink = 0.0 }
        knock = knock?.let { if (it + dt > .6) null else it + dt }
        val goal = REST.copyOf()
        goal[SY] = 1 + sin(clock * 2.6) * .013
        x = act(goal)
        goal[INV] = if (upside) 1.0 else 0.0
        val n = max(1, ceil(dt / .008).toInt())
        val h = dt / n
        repeat(n) {
            for (i in 0 until COUNT) {
                val k = STIFF[i]
                v[i] += ((goal[i] - p[i]) * k - v[i] * 2 * sqrt(k) * DAMP[i]) * h
                p[i] += v[i] * h
            }
            val vy = v[HDY] + v[Y]; val vx = v[HDX] + v[X] * .28 * p[DIR]
            for (j in 0..1) {
                val s = if (j == 0) -1 else 1
                val f = (p[EAR] - e[j]) * 150 - ev[j] * 8.5 + vy.coerceIn(-600.0, 600.0) * .1 - s * vx.coerceIn(-300.0, 300.0) * .09 - s * v[HR] * 7
                ev[j] += f * h
                e[j] = (e[j] + ev[j] * h).coerceIn(-.2, 1.9)
            }
        }
        wp += p[WF] * dt
        val iterator = parts.iterator()
        while (iterator.hasNext()) {
            val q = iterator.next()
            q.age += dt; q.vy += q.g * dt; q.x += q.vx * dt + (if (q.g != 0.0) 0.0 else sin(q.age * 4 + q.r) * 22 * dt); q.y += q.vy * dt
            if (q.g != 0.0) q.r += q.vr * dt
            if (q.age >= q.life) iterator.remove()
        }
    }

    /** Puts Puffy straight into a pose, for "Reduce motion". */
    fun settle(next: String) {
        REST.copyInto(p); v.fill(0.0); parts.clear(); set(next); blinkAt = clock + 60
        repeat(72) { step(1.0 / 60) }
    }

    /** Which part is under the finger, in scene units; null for none. */
    fun hit(px: Double, py: Double): String? {
        val k = 1.12 * p[PZ]
        val lx = ((px - p[X] * 1.12) / k) * (if (p[DIR] < 0) -1 else 1)
        val ly = (py - p[Y] * 1.12 - (150 - G * 1.12) - G * 1.12) / k + G
        val dx = lx - p[HDX]; val dy = ly - p[HDY]
        val head = hypot(dx / 78, dy / 72)
        if (abs(p[RR]) > 1) return if (hypot(lx, ly - 70) < 110) "belly" else null
        return when {
            hypot(dx - p[LX] * 17, dy - 20 - p[LY] * 12) < 17 -> "nose"
            abs(dx) > 50 && abs(dx) < 100 && dy > -60 && dy < 48 -> "ear"
            head < 1.12 -> "head"
            p[FR] < .5 && lx < p[HX] - 28 && ly < p[HY] + 20 && ly > p[HY] - 90 -> "tail"
            ly > 98 && ly < 140 && abs(lx) < 80 -> "paw"
            abs(lx - (p[CX] + p[HX]) / 2) < 74 && ly > p[CY] - 46 && ly < 128 -> "belly"
            else -> null
        }
    }

    /** Barely anything is moving, so fewer frames are enough. */
    fun quiet(): Boolean {
        if (look != null || parts.isNotEmpty() || knock != null || blink > 0) return false
        if (mood != "idle" && mood != "sleep") return false
        if (abs(v[HDY]) > 14 || abs(v[HDX]) > 14 || abs(v[HR]) > .25 || abs(v[X]) > 20 || abs(v[Y]) > 20 || abs(v[F1Y]) > 30) return false
        val s = t % 17
        return mood == "sleep" || !((s > 5.6 && s < 8) || (s > 15 && s < 16.4))
    }
}

internal fun ease(p: Double) = if (p < .5) 2 * p * p else 1 - (-2 * p + 2).pow(2.0) / 2
internal fun hash(i: Double) = abs(sin(i * 127.1 + 3.7) * 43758.5) % 1
