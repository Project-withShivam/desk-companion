package com.orbit.character

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.*

private const val TAU = PI * 2
private const val DK = 0xFF2B1733.toInt()
private fun c(hex: Long) = hex.toInt()
private fun clear(rgb: Int, a: Double) = (rgb and 0x00FFFFFF) or ((255 * a).toInt() shl 24)
private fun mix(a: Int, b: Int, k: Double): Int {
    fun part(shift: Int) = (((a shr shift and 255) + ((b shr shift and 255) - (a shr shift and 255)) * k).roundToInt()) shl shift
    return 0xFF000000.toInt() or part(16) or part(8) or part(0)
}

/** Draws one Puffy, the same shapes in the same order as the reference page. */
internal class Painter(font: Typeface) {
    private val ink = Ink(font)

    /** Scene units to pixels, for a picture this size. */
    fun scale(view: PuffyView, w: Float, h: Float) = min(w / view.wide, h / view.tall)

    fun draw(canvas: Canvas, w: Float, h: Float, d: Dog, view: PuffyView, coat: Coat, eyes: Eyes, items: Boolean, night: Boolean = false) {
        if (w <= 0 || h <= 0) return
        val c = ink
        c.start(canvas)
        val p = d.p
        val x = d.x
        val K = coat
        val t = d.t
        val S = scale(view, w, h).toDouble()
        val sprite = ceil(S * 1.12 * 4).toInt().coerceAtLeast(2)
        fun fillEl(ex: Double, ey: Double, a: Double, b: Double, turn: Double = 0.0) { c.el(ex, ey, a, b, turn); c.fill() }
        fun puff(px: Double, py: Double, rx: Double, ry: Double, n: Int, depth: Double, top: Int, bottom: Int, rot: Double = 0.0, seed: Int = 0) {
            c.save(); c.translate(px, py); if (rot != 0.0) c.rotate(rot)
            val rim = if (K.rim != 0 && top != K.pale && top != -1) K.rim else 0
            Fur.draw(c.c, rx, ry, n, depth.toFloat(), top, bottom, seed, rim, sprite, c.alpha)
            c.restore()
        }
        fun curl(px: Double, py: Double, r: Double, a: Double, colour: Int) {
            c.stroke = colour; c.width = 3f; c.begin(); c.arc(px, py, r, r, a, a + 2.5); c.stroke()
        }
        fun heart() { c.begin(); c.move(0.0, 16.0); c.cubic(-26.0, -2.0, -14.0, -20.0, 0.0, -8.0); c.cubic(14.0, -20.0, 26.0, -2.0, 0.0, 16.0); c.fill() }
        fun star(px: Double, py: Double, r: Double) {
            c.fill = c(0xFFFFD07A); c.begin()
            for (i in 0 until 10) { val a = -PI / 2 + i * PI / 5; val rr = if (i % 2 == 1) r * .45 else r; c.line(px + cos(a) * rr, py + sin(a) * rr) }
            c.fill()
        }
        val dark = mix(K.b, c(0xFF5A2A3A), .3)
        val inkColour = K.ink
        val solid = K.solid

        c.save()
        if (view.face) {
            c.translate(w / 2.0, h / 2.0); c.scale(S)
            // The head stays in the middle wherever the puppy goes.
            c.translate(-(p[X] + p[DIR] * p[PZ] * p[HDX]) * 1.12, -(150 - G * 1.12) - (p[Y] + G + (p[HDY] - G) * p[PZ]) * 1.12)
        } else {
            if (view == PuffyView.STAGE) {
                c.fill = -1
                for (i in 0 until 46) {
                    c.alpha = (.12 + .25 * abs(sin(d.clock * .7 + i * 1.9))).toFloat()
                    fillEl(hash(i.toDouble()) * w, hash(i + 70.0) * h * .8, (if (i % 5 != 0) 1.0 else 1.9) * S, (if (i % 5 != 0) 1.0 else 1.9) * S)
                }
                c.alpha = 1f
            }
            c.translate(w / 2.0, h / 2.0); c.scale(S); c.translate(0.0, -10.0)
        }
        if (x.moon) {
            c.fill = c(0xFFFFF1C9); fillEl(96.0, -128.0, 34.0, 34.0)
            c.fill = c(0x8CE0C48C); fillEl(86.0, -136.0, 7.0, 7.0); fillEl(106.0, -118.0, 9.0, 9.0)
        }
        if (p[INV] > .002) { c.translate(0.0, 10.0); c.rotate(PI * p[INV]); c.translate(0.0, -10.0) }
        c.save(); c.translate(0.0, 150 - G * 1.12); c.scale(1.12)
        if (x.hole) {
            c.fill = c(0xFF4A2C22); fillEl(72.0, 125.0, 46.0, 10.0)
            c.fill = c(0xFF7A4B35); c.begin(); c.move(-112.0, 130.0); c.quad(-88.0, 84.0, -60.0, 130.0); c.fill()
        }
        val lift = (1 + p[Y] / 190).coerceIn(.4, 1.0)
        if (!view.face) { c.fill = c(0x6B0C0528); fillEl(p[X], 128.0, 84 * lift, 11 * lift) }
        if (x.bowl) { c.fill = c(0x80050212); fillEl(70.0, 128.0, 48.0, 8.0) }
        c.save(); c.translate(p[X], p[Y] + G); c.scale(p[DIR] * p[PZ], p[PZ]); c.scale(p[SX], p[SY]); c.translate(0.0, -G)
        x.spin?.let { c.scale(if (abs(it) < .12) .12 * (if (it < 0) -1 else 1) else it, 1.0) }
        x.flip?.let { c.translate(0.0, 40.0); c.rotate(it); c.translate(0.0, -40.0) }
        if (abs(p[RR]) > .02) { val k = (1 - cos(p[RR])) / 2; c.translate(0.0, 62 - k * 16); c.rotate(p[RR]); c.translate(0.0, -62.0) }
        val fr = p[FR].coerceIn(0.0, 1.0)
        // plume tail, curled over the back
        run {
            var tx = p[HX] - 24 + fr * 62; var ty = p[HY] - 14; var a = if (fr > .5) PI - p[TA] else p[TA]
            val radius = intArrayOf(13, 18, 22, 24, 24, 22, 18, 12)
            for (i in 0 until 8) {
                val wave = sin(d.wp - i * .4) * p[WAG] * (.22 + i * .04)
                a += (if (fr > .5) -1 else 1) * p[TC] * .42 + wave * .6
                tx -= cos(a) * 12; ty -= sin(a) * 12
                val r = radius[i].toDouble()
                puff(tx, min(ty, G - 10), r, r, 8, .16, if (i < 5) K.a else K.pale, if (i < 5) K.b else K.pale, 0.0, i)
            }
        }
        fun leg(jx: Double, jy: Double, fx: Double, fy: Double, far: Boolean, rear: Boolean) {
            val mx = (jx + fx) / 2 + (if (rear) -6 else 5) * (1 - fr); val my = (jy + fy) / 2
            c.stroke = if (far && fr < .5) K.b else K.a; c.width = if (rear) 31f else 29f
            c.begin(); c.move(jx, jy); c.quad(mx, my, fx, fy - 13); c.stroke()
            val f = far && fr < .5
            puff(fx + 1, fy - 19, 18.0, 12.0, 8, .16, if (f) K.b else K.a, K.b, 0.0, if (rear) 3 else 1)
            c.fill = if (f) mix(K.pale, K.b, .35) else K.pale
            fillEl(fx + 3 * (1 - fr), fy - 8, 17.5, 12.5)
            if (!f) {
                c.stroke = c(0x4746233C); c.width = 2.2f
                for (q in intArrayOf(-1, 6)) { c.begin(); c.move(fx + q + 5 * (1 - fr) - 3 * fr, fy - 9); c.line(fx + q + 6 * (1 - fr) - 3 * fr, fy - 1); c.stroke() }
            }
        }
        fun f1() = leg(p[CX] + 8 + fr * 24, p[CY] + 12 - fr * 8, p[F1X], p[F1Y], far = false, rear = false)
        fun f2() = leg(p[CX] - 6 - fr * 26, p[CY] + 12 - fr * 8, p[F2X], p[F2Y], far = true, rear = false)
        if (fr < .5) f2()
        leg(p[HX] - 4 - fr * 18, p[HY] + 8, p[B2X], p[B2Y], far = true, rear = true)
        if (fr >= .5) leg(p[HX] + 22, p[HY] + 8, p[B1X], p[B1Y], far = false, rear = true)
        // body
        c.stroke = K.b; c.width = 60f; c.begin(); c.move(p[CX], p[CY] - 6); c.line(p[HDX], p[HDY] + 20); c.stroke()
        puff(p[HX], p[HY], 47 + fr * 3, 43.0, 12, .1, K.a, K.b, 0.0, 2)
        c.width = 78f; c.stroke = mix(K.a, K.b, .5); c.begin(); c.move(p[HX], p[HY]); c.line(p[CX], p[CY]); c.stroke()
        puff(p[CX], p[CY], 45.0, 44.0, 12, .1, K.a, K.b, 0.0, 5)
        val cl = if (solid) c(0x61BEB4E1) else mix(K.b, dark, .45)
        curl(p[HX] - 16, p[HY] - 12, 8.0, .4, cl); curl((p[HX] + p[CX]) / 2 - 6, (p[HY] + p[CY]) / 2 - 22, 7.0, 3.4, cl)
        puff(p[CX] + 17 * (1 - fr), p[CY] + 4 + fr * 14, 29 + fr * 4, 35.0, 11, .14, K.pale, K.pale, 0.0, 7)
        if (fr < .5) leg(p[HX] + 2, p[HY] + 8, p[B1X], p[B1Y], far = false, rear = true)
        if (p[TH] > .05) { val k = .55 + .45 * p[TH]; puff(p[HX] + 4, p[HY] + 8, 34 * k, 34 * k, 10, .11, K.a, K.b, -.2, 9); curl(p[HX] + 2, p[HY] + 4, 10.0, 2.6, cl) }
        if (fr < .5 && p[TOP] < .5) f1()
        // collar with a star tag
        c.save()
        c.translate(p[HDX] * .6 + p[CX] * .4, (p[HDY] + 48) * .6 + p[CY] * .4 - 4); c.rotate(atan2(p[CY] - p[HDY], p[CX] - p[HDX]) - PI / 2)
        c.stroke = K.collar; c.width = 11f; c.begin(); c.arc(0.0, -6.0, 38.0, 16.0, .2, PI - .2); c.stroke()
        c.fill = c(0xFFFFD07A); fillEl(0.0, 21.0, 11.5, 11.5)
        c.fill = c(0xFFA65200); c.save(); c.translate(0.0, 21.0); c.scale(.42); heart(); c.restore()
        c.restore()
        // ---------------- head
        c.save(); c.translate(p[HDX], p[HDY]); c.rotate(p[HR])
        val lx = p[LX] * 13; val ly = p[LY] * 9
        fun ear(s: Int, j: Int) {
            val a = d.e[j]
            c.save(); c.translate(s * 50 - lx * .35, -36 - ly * .3); c.rotate(-s * a)
            puff(s * 9.0, 28.0, 21.0, 35.0, 10, .15, K.ear, mix(K.ear, DK, .12), -s * .12, s + 3)
            val flap = ((a - 1) * 2.2).coerceIn(0.0, 1.0)
            if (flap > .02) { c.alpha = flap.toFloat(); c.fill = c(0xFFFFB3C0); fillEl(s * 9.0, 30.0, 10.0, 20.0, -s * .1); c.alpha = 1f }
            curl(s * 8.0, 24.0, 8.0, if (s > 0) 3.6 else 5.4, c(0x38FFFFFF))
            c.restore()
        }
        puff(0.0, 1.0, 75.0, 64.0, 15, .085, K.a, K.b, 0.0, 1)
        puff(-lx * .2, -58.0, 35.0, 23.0, 9, .17, K.a, K.a, 0.0, 4)
        val pc = p[PUFFC]
        puff(-49 - pc * 7, 27.0, 27 + pc * 7, 25 + pc * 3, 9, .12, K.a, K.b, 0.0, 6)
        puff(49 + pc * 7, 27.0, 27 + pc * 7, 25 + pc * 3, 9, .12, K.a, K.b, 0.0, 8)
        curl(-lx * .2 - 13, -58.0, 8.0, 3.3, cl); curl(-lx * .2 + 12, -61.0, 8.0, 4.4, cl); curl(-50.0, -6.0, 6.0, 2.4, cl); curl(52.0, -4.0, 6.0, 5.6, cl)
        if (solid) puff(lx * 1.2, 33 + ly, 29.0, 18.0, 11, .13, K.pale, K.pale, 0.0, 3)
        else { puff(lx * 1.1, 29 + ly, 43.0, 26.0, 12, .12, K.pale, K.pale, 0.0, 3); puff(lx * .9, -6 + ly * .8, 13.0, 24.0, 8, .1, K.pale, K.pale, 0.0, 2) }
        ear(-1, 0); ear(1, 1)
        if (p[BLUSH] > .02) {
            c.alpha = ((if (solid) .8 else .62) * p[BLUSH].coerceIn(0.0, 1.0)).toFloat(); c.fill = c(0xFFFF7CA3)
            for (s in intArrayOf(-1, 1)) fillEl(s * 50 + lx * .7, 33 + ly, 13.0, 8.0)
            c.alpha = 1f
        }
        val bl = if (d.blink > 0) 1 - sin((d.blink / .16).coerceIn(0.0, 1.0) * PI) else 1.0
        val eyeY = 6 + ly
        for (s in intArrayOf(-1, 1)) {
            c.save(); c.translate(s * 32 + lx - s * p[CROSS] * 3, eyeY)
            c.fill = if (solid) c(0xFF8C83AB) else K.pale
            fillEl(0.0, -30 - p[BROW] * 6, 7.0, 4.0, s * (-.15 + p[BROW] * .55))
            when {
                p[DIZZY] > .5 -> {
                    c.rotate(d.clock * 5 * s); c.stroke = inkColour; c.width = 4f; c.begin()
                    var a = 0.0
                    while (a < 13) { c.line(cos(a) * a * 1.3, sin(a) * a * 1.3); a += .35 }
                    c.stroke()
                }
                p[HEART] > .5 -> { val k = 1.05 + .14 * sin(d.clock * 9); c.scale(k); c.fill = c(0xFFF0487A); heart() }
                p[EH] > .5 -> { c.stroke = inkColour; c.width = 6f; val k = (p[EH] - .5) * 2; c.begin(); c.move(-15.0, 6.0); c.quad(0.0, 6 - 24 * k, 15.0, 6.0); c.stroke() }
                else -> {
                    val o = max(0.0, p[EO]) * bl * (1 - p[EH].coerceIn(0.0, 1.0) * 1.6)
                    if (o < .16) { c.stroke = inkColour; c.width = 5f; c.begin(); c.move(-14.0, 1.0); c.quad(0.0, 11.0, 14.0, 1.0); c.stroke() }
                    else {
                        val R = 19.5 * p[BIG]; val ry = R * 1.08 * min(1.06, o); val sq = ry / R
                        c.save()
                        c.fill = if (solid) -1 else DK
                        fillEl(0.0, 0.0, R + (if (solid) 2.6 else 1.6), ry + (if (solid) 2.6 else 1.6))
                        c.shader = LinearGradient(0f, (-ry).toFloat(), 0f, ry.toFloat(), intArrayOf(eyes.dark, eyes.mid, eyes.light),
                            floatArrayOf(0f, .42f, 1f), Shader.TileMode.CLAMP)
                        fillEl(0.0, 0.0, R, ry)
                        c.shader = null
                        c.save(); c.el(0.0, 0.0, R, ry); c.clip()
                        val ox = p[LX] * 3.2 - s * p[CROSS] * 6; val oy = p[LY] * 2.4 + p[CROSS] * 3
                        c.fill = c(0xFF120A1E); fillEl(ox, oy - 1, R * .6, ry * .64)
                        c.fill = c(0x8CFFFFFF); fillEl(ox * .4, ry * .74, R * .56, ry * .17)
                        c.fill = -1
                        fillEl(ox - R * .27, oy - ry * .38, R * .33, R * .35 * min(1.0, sq * 1.1))
                        fillEl(ox + R * .36, oy + ry * .26, R * .17, R * .17 * min(1.0, sq * 1.2))
                        fillEl(ox + R * .3, oy - ry * .48, R * .09, R * .09)
                        c.restore()
                        c.stroke = if (solid) c(0xFF120A1E) else DK; c.width = 3.6f
                        c.begin(); c.arc(0.0, 0.0, R + 1.6, ry + 1.6, PI * 1.12, PI * 1.88); c.stroke()
                        c.begin(); c.move(s * (R * .86), -ry * .62); c.line(s * (R * 1.22), -ry * .98); c.move(s * (R + .6), -ry * .3); c.line(s * (R * 1.36), -ry * .52); c.stroke()
                        c.restore()
                        if (p[BROW] > .7) { c.alpha = .85f; c.fill = -1; fillEl(sin(d.clock * 6) * 1.5, ry * .7, R * .5, ry * .13); c.alpha = 1f }
                    }
                }
            }
            if (p[ANG] > .06 && p[EH] < .5) {
                val A = p[ANG]; val yi = -26 + 30 * A; val yo = -27 + 6 * A
                c.fill = mix(K.a, K.b, .35); c.begin(); c.move(-s * 27.0, -34.0); c.line(s * 27.0, -34.0); c.line(s * 27.0, yo); c.line(-s * 25.0, yi); c.fill()
                c.stroke = if (solid) c(0xFF0E0818) else mix(K.b, DK, .75); c.width = 6f; c.begin(); c.move(-s * 22.0, yi - 1); c.line(s * 24.0, yo); c.stroke()
            }
            c.restore()
        }
        // muzzle
        c.save(); c.translate(lx * 1.35, ly * 1.3 + 4); c.scale(.94)
        val mo = p[MO].coerceIn(0.0, 1.1)
        val free = !x.paper && !x.ball && !x.bone
        if (mo > .08 && free) {
            val hh = 7 + 18 * mo; val ww = 9 + 6 * mo
            c.fill = c(0xFF7A2340); c.begin(); c.move(-ww, 32.0); c.quad(0.0, 37.0, ww, 32.0); c.quad(ww * .95, 32 + hh, 0.0, 33 + hh)
            c.quad(-ww * .95, 32 + hh, -ww, 32.0); c.fill()
        }
        if (p[TG] > .08 && free) {
            val L = 9 + 17 * p[TG]; val sw = sin(d.clock * 7) * 1.5
            c.fill = c(0xFFFF7E9C); c.begin(); c.move(-7.5, 35.0); c.line(7.5, 35.0); c.cubic(10 + sw, 35 + L, -10 + sw, 38 + L, -7.5, 35.0); c.fill()
            c.stroke = c(0xFFE0557A); c.width = 2f; c.begin(); c.move(0.0, 36.0); c.line(sw * .6, 33 + L * .62); c.stroke()
        }
        c.fill = -1; fillEl(-10.0, 28.0, 14.0, 10.5); fillEl(10.0, 28.0, 14.0, 10.5)
        fun bone(cx: Double, cy: Double, half: Double, tall: Double, knob: Double, spreadY: Double) {
            c.begin(); c.round(cx - half, cy - tall / 2, half * 2, tall, 4.0); c.fill()
            for (bx in doubleArrayOf(-1.0, 1.0)) for (by in doubleArrayOf(-1.0, 1.0)) fillEl(cx + bx * (half + 1), cy + by * spreadY, knob, knob)
        }
        if (x.bone) { c.save(); c.translate(0.0, 42.0); c.rotate(-.08); c.fill = c(0xFFD9A15B); bone(0.0, .5, 34.0, 13.0, 9.5, 7.5); c.restore() }
        if (x.ball) {
            c.fill = c(0xFFE23B3B); fillEl(0.0, 48.0, 18.0, 18.0)
            c.fill = c(0x59FFFFFF); fillEl(-6.0, 42.0, 5.0, 3.5, -.5)
            c.stroke = -1; c.width = 3f; c.begin(); c.arc(-16.0, 57.0, 19.0, 19.0, -1.05, .3); c.stroke()
        }
        if (x.paper) {
            c.save(); c.translate(0.0, 43.0); c.rotate(-.07); c.fill = c(0xFFF7F5FF); c.begin(); c.round(-56.0, -12.0, 112.0, 25.0, 8.0); c.fill()
            c.fill = c(0xFFCFC3F5)
            for ((px, pw) in listOf(-45.0 to 28.0, -10.0 to 16.0, 25.0 to 22.0)) { c.rect(px, -4.0, pw, 3.0); c.rect(px, 3.0, pw * .7, 3.0) }
            c.fill = c(0xFFC82352); c.rect(9.0, -12.0, 9.0, 25.0); c.restore()
        }
        // lips and nose
        c.stroke = c(0xFF4A2740); c.width = 3.2f; c.begin()
        if (p[ANG] > .25) { c.move(-13.0, 38.0); c.quad(0.0, 28.0, 13.0, 38.0) }
        else { c.move(-17.0, 30.0); c.quad(-9.0, 40.0, 0.0, 30.0); c.quad(9.0, 40.0, 17.0, 30.0) }
        c.stroke()
        c.fill = DK; c.begin(); c.move(0.0, 15.0); c.cubic(-3.0, 9.5, -12.0, 10.5, -11.0, 17.0); c.cubic(-10.0, 22.0, -4.0, 25.0, 0.0, 28.0)
        c.cubic(4.0, 25.0, 10.0, 22.0, 11.0, 17.0); c.cubic(12.0, 10.5, 3.0, 9.5, 0.0, 15.0); c.fill()
        c.fill = c(0xB8FFFFFF); fillEl(-3.5, 15.5, 3.8, 2.0, -.2)
        c.restore()
        if (x.sweat) for ((s, o) in listOf(-1 to 0.0, 1 to .5)) {
            val k = (d.clock * .9 + o) % 1; val sx = s * (74 + k * 18); val sy = -40 + k * 34
            c.alpha = (1 - k).toFloat(); c.fill = c(0xFF5CD5F0); c.begin(); c.move(sx, sy - 11); c.quad(sx + 10, sy + 5, sx, sy + 7); c.quad(sx - 10, sy + 5, sx, sy - 11); c.fill(); c.alpha = 1f
        }
        if (p[GLASSES] > .05) {
            c.save(); c.translate(lx, eyeY - (1 - p[GLASSES]) * 46); c.alpha = p[GLASSES].coerceIn(0.0, 1.0).toFloat(); c.stroke = c(0xFFFFD07A); c.width = 5f
            for (s in intArrayOf(-1, 1)) { c.el(s * 32.0, 0.0, 27.0, 27.0); c.fill = c(0x29FFFFFF); c.fill(); c.stroke(); c.begin(); c.move(s * 59.0, -4.0); c.line(s * 72.0, -10.0); c.stroke() }
            c.begin(); c.move(-5.0, -3.0); c.quad(0.0, -8.0, 5.0, -3.0); c.stroke(); c.restore()
        }
        if (p[CAP] > .05) {
            c.save(); c.translate(lx * .3, -(1 - p[CAP]) * 80); c.alpha = (p[CAP] * 1.4).coerceIn(0.0, 1.0).toFloat()
            c.begin(); c.move(-58.0, -34.0); c.cubic(-58.0, -108.0, 58.0, -108.0, 58.0, -34.0); c.quad(0.0, -48.0, -58.0, -34.0); c.fill = c(0xFF1C6FE0); c.fill()
            c.save(); c.clip(); c.fill = c(0xFF0F4FAE); c.rect(14.0, -120.0, 60.0, 100.0); c.restore()
            c.fill = c(0xFFFF9A3D); fillEl(0.0, -90.0, 8.0, 5.5)
            val side = if (p[LX] < 0) -1 else 1
            c.fill = c(0xFF0C3F8F); c.begin(); c.move(-side * 10.0, -41.0); c.quad(side * 48.0, -58.0, side * 92.0, -32.0); c.quad(side * 56.0, -24.0, -side * 10.0, -32.0); c.fill(); c.restore()
        }
        if (p[NIGHT] > .05) {
            c.save(); c.translate(0.0, -(1 - p[NIGHT]) * 80); c.alpha = (p[NIGHT] * 1.4).coerceIn(0.0, 1.0).toFloat()
            val sway = sin(t * 1.5) * 6
            c.begin(); c.move(56.0, -36.0); c.quad(44.0, -114.0, -14.0, -118.0); c.quad(-82.0, -116.0, -102.0, -44 + sway); c.quad(-80.0, -78.0, -56.0, -36.0)
            c.quad(0.0, -58.0, 56.0, -36.0); c.fill = c(0xFF5B3DF5); c.fill()
            c.save(); c.clip(); c.stroke = c(0xFF8B7BFF); c.width = 10f
            for (sx in doubleArrayOf(-96.0, -50.0, -4.0, 42.0)) { c.begin(); c.move(sx, -20.0); c.line(sx + 30, -130.0); c.stroke() }
            c.restore()
            puff(-103.0, -38 + sway, 13.0, 13.0, 8, .15, -1, -1)
            c.stroke = c(0xFFF7F5FF); c.width = 16f; c.begin(); c.move(-56.0, -37.0); c.quad(0.0, -58.0, 56.0, -37.0); c.stroke(); c.restore()
        }
        if (p[PHONES] > .05) {
            c.save(); c.alpha = (p[PHONES] * 1.4).coerceIn(0.0, 1.0).toFloat(); c.translate(0.0, -(1 - p[PHONES]) * 70)
            c.stroke = c(0xFFF7F5FF); c.width = 11f; c.begin(); c.arc(0.0, -8.0, 75.0, 82.0, PI + .12, TAU - .12); c.stroke()
            for (s in intArrayOf(-1, 1)) {
                c.fill = c(0xFF5B3DF5); c.begin(); c.round(s * 75 - 15.0, -26.0, 30.0, 52.0, 14.0); c.fill()
                c.fill = c(0xFFA99CFF); c.begin(); c.round(s * 82 - 4.5, -17.0, 9.0, 34.0, 4.5); c.fill()
            }
            c.restore()
        }
        if (x.stars) for (i in 0 until 4) { val a = d.clock * 3.2 + i * PI / 2; star(cos(a) * 70, -92 + sin(a) * 16, 9 + sin(a) * 3) }
        if (x.steam) {
            c.fill = -1
            for (s in intArrayOf(-1, 1)) for (i in 0 until 2) {
                val k = (d.clock * 1.5 + i * .5 + if (s > 0) .25 else 0.0) % 1
                c.alpha = ((1 - k) * .85).toFloat(); fillEl(s * (70 + k * 36), -46 - k * 22, 6 + k * 9, 5 + k * 7)
            }
            c.alpha = 1f
        }
        if (x.drool) { val k = (d.clock * .8) % 1; c.alpha = (1 - k * k).toFloat(); c.fill = c(0xFF8BE6F5); fillEl(9.0, 52 + k * 34, 3.4, 5.0); c.alpha = 1f }
        x.bf?.let { bf ->
            val on = bf[2] > .5
            val fx = if (on) 0.0 else bf[0]; val flap = if (on) .55 + .45 * sin(d.clock * 4) else sin(d.clock * 26)
            c.save(); c.translate(lx * 1.35 + fx, ly * 1.3 + 12 + (if (on) -6.0 else bf[1] - 6)); c.rotate(if (on) 0.0 else .25)
            for (s in intArrayOf(-1, 1)) {
                c.save(); c.scale(s * max(.15, abs(flap)), 1.0)
                c.fill = c(0xFFFF85A6); fillEl(13.0, -10.0, 13.0, 11.0, -.5)
                c.fill = c(0xFFFFD07A); fillEl(10.0, 5.0, 9.0, 8.0, .5)
                c.fill = c(0xB3FFFFFF); fillEl(14.0, -11.0, 4.0, 3.4); c.restore()
            }
            c.stroke = DK; c.width = 4f; c.begin(); c.move(0.0, -9.0); c.line(0.0, 8.0); c.stroke()
            c.width = 1.8f; c.begin(); c.move(0.0, -9.0); c.quad(-3.0, -17.0, -8.0, -19.0); c.move(0.0, -9.0); c.quad(3.0, -17.0, 8.0, -19.0); c.stroke(); c.restore()
        }
        if (p[BUB] > .05) {
            c.save(); c.translate(p[DIR] * 88, -88 + sin(d.clock * 3) * 5); c.scale(p[BUB] * p[DIR], p[BUB]); c.rotate(sin(d.clock * 5) * .07)
            c.fill = c(0xFFFFD07A); fillEl(0.0, 0.0, 31.0, 31.0); c.begin(); c.move(-23.0, 13.0); c.line(-37.0, 37.0); c.line(-6.0, 28.0); c.fill()
            c.fill = c(0xFF1B1238); c.text("?", 0.0, 3.0, 42.0, middle = true); c.restore()
        }
        c.restore()
        // held things, then paws over them
        if (p[LAP] > .05) {
            c.save(); c.translate(0.0, (1 - p[LAP]) * 90); c.alpha = (p[LAP] * 1.4).coerceIn(0.0, 1.0).toFloat()
            c.fill = c(0xFFE8E0FF); c.begin(); c.round(-58.0, 56.0, 116.0, 66.0, 11.0); c.fill()
            c.fill = c(0xFFA99CFF); c.begin(); c.round(-64.0, 116.0, 128.0, 12.0, 6.0); c.fill()
            c.fill = c(0xFF5B3DF5); fillEl(0.0, 93.0, 9.0, 7.5)
            for ((px, py) in listOf(-11.0 to 82.0, -4.0 to 77.0, 4.0 to 77.0, 11.0 to 82.0)) fillEl(px, py, 3.4, 4.4)
            c.restore()
        }
        if (p[PAD] > .05) {
            c.save(); c.translate(0.0, (1 - p[PAD]) * 90 - 6); c.alpha = (p[PAD] * 1.4).coerceIn(0.0, 1.0).toFloat()
            c.fill = c(0xFFF7F5FF); c.begin(); c.move(-42.0, 68.0); c.line(42.0, 68.0); c.cubic(76.0, 68.0, 80.0, 124.0, 58.0, 124.0); c.quad(40.0, 122.0, 30.0, 109.0)
            c.line(-30.0, 109.0); c.quad(-40.0, 122.0, -58.0, 124.0); c.cubic(-80.0, 124.0, -76.0, 68.0, -42.0, 68.0); c.fill()
            c.fill = c(0xFF5B3DF5); c.begin(); c.round(-14.0, 78.0, 28.0, 14.0, 7.0); c.fill(); c.restore()
        }
        if (p[BAT] > .05) {
            val swung = p[BA] < -2.3
            c.save(); c.translate((p[F1X] * .7 + p[F2X] * .3) * (if (swung) 0 else 1) + (if (swung) p[F1X] else 0.0), if (swung) p[F1Y] - 10 else (p[F1Y] + p[F2Y]) / 2 - 8)
            c.rotate(p[BA]); c.alpha = (p[BAT] * 1.4).coerceIn(0.0, 1.0).toFloat()
            c.fill = c(0xFFC82352); c.begin(); c.round(-5.0, -24.0, 10.0, 46.0, 5.0); c.fill()
            c.fill = c(0xFFF3C98C); c.begin(); c.round(-13.0, 18.0, 26.0, 80.0, 8.0); c.fill()
            c.fill = c(0xFFD9A15B); c.begin(); c.round(3.0, 22.0, 8.0, 72.0, 4.0); c.fill(); c.restore()
        }
        fun pads(px: Double, py: Double) {
            c.fill = c(0xFFFF9DB2); fillEl(px + 3 * (1 - fr), py - 6, 6.6, 5.0)
            for (q in intArrayOf(-7, 0, 7)) fillEl(px + q + 3 * (1 - fr), py - 15, 3.0, 3.0)
        }
        if (fr >= .5) {
            f2(); f1()
            if (p[LAP] == 0.0 && p[PAD] == 0.0 && x.cb == null) { if (p[F1Y] < 44) pads(p[F1X], p[F1Y]); if (p[F2Y] < 44) pads(p[F2X], p[F2Y]) }
        } else if (p[TOP] >= .5) { f1(); if (p[F1Y] < 60) pads(p[F1X], p[F1Y]) }
        c.restore()
        if (x.bowl) {
            c.fill = c(0xFFD63864); c.begin(); c.move(34.0, 96.0); c.line(106.0, 96.0); c.line(116.0, 128.0); c.line(24.0, 128.0); c.fill()
            c.fill = c(0xFFFF85A6); fillEl(70.0, 96.0, 38.0, 8.5); c.fill = c(0xFF5CD5F0); fillEl(70.0, 97.0, 32.0, 6.0)
            c.fill = -1; c.save(); c.translate(70.0, 112.0); c.scale(.55); heart(); c.restore()
            if (x.lap) {
                c.fill = c(0xFF8BE6F5)
                for (i in 0 until 4) { val k = (t * 2.6 + i * .25) % 1; c.alpha = (1 - k).toFloat(); fillEl(70 + (i - 1.5) * 30 * k, 92 - sin(k * PI) * 28, 3.8, 3.8) }
                c.alpha = 1f
            }
        }
        d.knock?.let { at -> val k = at / .6; c.alpha = (1 - k).toFloat(); c.stroke = -1; c.width = (5 * (1 - k) + 1).toFloat(); c.el(p[X] + 66 * p[PZ], p[F1Y] - 8, 18 + k * 58, 18 + k * 58); c.stroke(); c.alpha = 1f }
        if (x.sad) {
            val k = (t * .8) % 1; c.alpha = (.9 * (1 - k)).toFloat(); c.stroke = c(0xFF8BE6F5); c.width = 4f
            for (s in intArrayOf(-1, 1)) { c.begin(); c.move(42 + s * 56.0, 2 - k * 8); c.line(42 + s * 68.0, -10 - k * 12); c.stroke() }
            c.alpha = 1f
        }
        x.woof?.let { k ->
            c.alpha = (1 - k * k).toFloat(); c.save(); c.translate(-66.0, -104 - k * 12); c.scale(.75 + k * .4); c.rotate(-.14)
            c.fill = c(0xFFFFD07A); c.text("Woof!", 0.0, 0.0, 34.0); c.restore(); c.alpha = 1f
        }
        fun word(text: String, wx: Double, wy: Double, k: Double, size: Double) {
            c.alpha = (1 - k * k).toFloat(); c.save(); c.translate(wx, wy - k * 14); c.scale(.75 + k * .4); c.rotate(-.1)
            c.fill = c(0xFFFFD07A); c.text(text, 0.0, 0.0, size); c.restore(); c.alpha = 1f
        }
        if (x.steam) word("Grrr!", -86.0, -96.0, (t * .57) % 1, 30.0)
        x.hic?.let { word("Hic!", 84.0, -84.0, it * .7, 32.0) }
        x.achoo?.let { k ->
            c.alpha = (1 - k).toFloat(); c.fill = c(0xFFCDEFFA)
            for (i in 0 until 9) { val a = -.3 + i * .45; fillEl(10 + cos(a) * (30 + k * 70), 32 + sin(a) * (16 + k * 44), 5 + k * 5, 5 + k * 5) }
            c.alpha = 1f
        }
        x.thrown?.let { k ->
            if (k < 1.4) {
                val bx = -100 + k / 1.4 * 285
                val by = min(if (k < .8) 50 - sin(k / .8 * PI) * 120 + k / .8 * 62 else 112 - abs(sin((k - .8) * 9)) * 36 * (1.6 - k), 112.0)
                c.fill = c(0xFFE23B3B); fillEl(bx, by, 16.0, 16.0); c.stroke = -1; c.width = 2.6f; c.begin(); c.arc(bx, by, 10.0, 10.0, k * 9, k * 9 + 2.2); c.stroke()
            }
        }
        x.treat?.let { k ->
            if (k < 1) { c.save(); c.translate(4.0, -150 + k * k * 104); c.rotate(k * 7); c.fill = c(0xFFD9A15B); bone(0.0, 0.0, 14.0, 10.0, 7.0, 6.0); c.restore() }
        }
        x.cb?.let { s ->
            var bx: Double; var by: Double; var ok = true
            if (s < 1.2) { val k = s / 1.2; bx = -230 + k * 200; by = -20 - abs(sin(k * PI * 1.5)) * 30 + k * 82 }
            else { val k = (s - 1.2) / .9; bx = -30 - k * 260; by = 62 - k * 310; ok = k < 1 }
            if (ok) { c.fill = c(0xFFE23B3B); fillEl(bx, by, 11.0, 11.0); c.stroke = -1; c.width = 2f; c.begin(); c.arc(bx, by, 7.0, 7.0, .6, 2.6); c.stroke() }
            if (s > 1.18 && s < 1.42) for (i in 0 until 8) {
                val a = i * PI / 4; val k = (s - 1.18) / .24
                c.stroke = c(0xFFFFD07A); c.width = 5f; c.begin(); c.move(-30 + cos(a) * (16 + k * 20), 62 + sin(a) * (16 + k * 20)); c.line(-30 + cos(a) * (24 + k * 32), 62 + sin(a) * (24 + k * 32)); c.stroke()
            }
        }
        if (x.dream) {
            val dx = 92.0; val dy = -70 + sin(t * 1.5) * 4
            c.alpha = .95f; c.fill = c(0xFFF7F5FF)
            for ((o, r) in listOf((-24.0 to 58.0) to 5.0, (-14.0 to 40.0) to 8.0, (-24.0 to 4.0) to 20.0, (0.0 to -10.0) to 25.0, (24.0 to 3.0) to 20.0, (2.0 to 10.0) to 23.0))
                fillEl(dx + o.first, dy + o.second, r, r)
            c.alpha = 1f; c.save(); c.translate(dx, dy); c.rotate(-.25 + sin(t) * .1); c.fill = c(0xFFD9A15B); bone(0.0, 0.0, 16.0, 10.0, 7.0, 6.0); c.restore()
        }
        for (q in d.parts) {
            c.save(); c.translate(q.x, q.y); c.alpha = (((q.life - q.age) * 2).coerceIn(0.0, 1.0) * (q.age * 8).coerceIn(0.0, 1.0)).toFloat(); c.fill = q.colour
            when (q.type) {
                "conf" -> { c.rotate(q.r); c.scale(1.0, cos(q.age * 9 + q.r)); c.begin(); c.round(-q.s / 2, -q.s / 3, q.s, q.s * .66, 2.0); c.fill() }
                "star" -> star(0.0, 0.0, 11.0)
                "dirt" -> { c.fill = c(0xFF7A4B35); fillEl(0.0, 0.0, 5.5, 4.6) }
                "crumb" -> { c.fill = c(0xFFD9A15B); fillEl(0.0, 0.0, 3.6, 3.6) }
                "heart" -> { c.scale(q.s); c.fill = c(0xFFFF85A6); heart() }
                "z" -> { c.fill = c(0xFFCDC3FF); c.text("z", 0.0, 0.0, 20 + q.age * 13, centre = false) }
                else -> {
                    fillEl(-6.0, 8.0, 8.0, 6.0, -.3); c.begin(); c.round(0.0, -24.0, 4.0, 32.0, 2.0); c.fill()
                    c.begin(); c.move(2.0, -24.0); c.quad(18.0, -18.0, 14.0, -4.0); c.line(10.0, -6.0); c.quad(12.0, -14.0, 2.0, -14.0); c.fill()
                }
            }
            c.restore()
        }
        c.restore()
        val world = d.world
        if (world != null && items) {
            val b = world.ball; val f = world.treat
            fun shadow(o: Item, r: Double) { c.fill = c(0x590C0528); fillEl(o.x, 155.0, r * (1 - (134 - o.y) / 420).coerceIn(.3, 1.0), 4.0) }
            if (!b.mouth) {
                shadow(b, 18.0); c.save(); c.translate(b.x, b.y); c.rotate(b.r); c.fill = c(0xFFE23B3B); fillEl(0.0, 0.0, 21.0, 21.0)
                c.stroke = -1; c.width = 3.4f; c.begin(); c.arc(-23.0, 0.0, 21.0, 21.0, -.85, .85); c.stroke(); c.begin(); c.arc(23.0, 0.0, 21.0, 21.0, PI - .85, PI + .85); c.stroke(); c.restore()
                c.fill = c(0x66FFFFFF); fillEl(b.x - 7, b.y - 9, 5.5, 4.0, -.5)
            }
            if (!f.gone) {
                shadow(f, 24.0); c.save(); c.translate(f.x, f.y + 4); c.rotate(-.2 + if (f.held) sin(d.clock * 7) * .12 else 0.0)
                c.fill = c(0xFFC98A45); bone(0.0, .5, 21.0, 15.0, 10.5, 8.5)
                c.fill = c(0xFFEBB673); c.begin(); c.round(-19.0, -7.0, 38.0, 9.0, 4.0); c.fill(); fillEl(-22.0, -9.0, 7.5, 6.5); fillEl(22.0, -9.0, 7.5, 6.5); c.restore()
            }
        }
        c.restore()
    }
}
