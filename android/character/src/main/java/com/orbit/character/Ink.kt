package com.orbit.character

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface

/** The few drawing commands of the reference page's canvas, on Android's canvas, so the drawing reads the same. */
internal class Ink(private val font: Typeface) {
    lateinit var c: Canvas
    var fill = 0
    var shader: Shader? = null
    var stroke = 0
    var width = 1f
    var alpha = 1f
    private val path = Path()
    private val turned = Path()
    private val matrix = Matrix()
    private val box = RectF()
    private val filling = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lining = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val writing = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = font; fontVariationSettings = "'wght' 800" }
    private val alphas = FloatArray(32)
    private var depth = 0

    fun start(canvas: Canvas) { c = canvas; alpha = 1f; depth = 0 }
    fun save() { alphas[depth++] = alpha; c.save() }
    fun restore() { alpha = alphas[--depth]; c.restore() }
    fun translate(x: Double, y: Double) = c.translate(x.toFloat(), y.toFloat())
    fun scale(x: Double, y: Double = x) = c.scale(x.toFloat(), y.toFloat())
    fun rotate(radians: Double) = c.rotate(Math.toDegrees(radians).toFloat())

    fun begin() = path.rewind()
    fun move(x: Double, y: Double) = path.moveTo(x.toFloat(), y.toFloat())
    fun line(x: Double, y: Double) = if (path.isEmpty) move(x, y) else path.lineTo(x.toFloat(), y.toFloat())
    fun quad(ax: Double, ay: Double, x: Double, y: Double) = path.quadTo(ax.toFloat(), ay.toFloat(), x.toFloat(), y.toFloat())
    fun cubic(ax: Double, ay: Double, bx: Double, by: Double, x: Double, y: Double) =
        path.cubicTo(ax.toFloat(), ay.toFloat(), bx.toFloat(), by.toFloat(), x.toFloat(), y.toFloat())
    fun close() = path.close()

    private fun set(x: Double, y: Double, a: Double, b: Double) =
        box.set((x - a).toFloat(), (y - b).toFloat(), (x + a).toFloat(), (y + b).toFloat())

    /** Part of an ellipse, from angle [from] to [to]. */
    fun arc(x: Double, y: Double, a: Double, b: Double, from: Double, to: Double) {
        set(x, y, a, b)
        path.arcTo(box, Math.toDegrees(from).toFloat(), Math.toDegrees(to - from).toFloat(), false)
    }

    /** Starts a new shape that is one whole ellipse. */
    fun el(x: Double, y: Double, a: Double, b: Double, turn: Double = 0.0) {
        path.rewind()
        set(x, y, maxOf(0.0, a), maxOf(0.0, b))
        if (turn == 0.0) path.addOval(box, Path.Direction.CW)
        else {
            turned.rewind()
            turned.addOval(box, Path.Direction.CW)
            matrix.setRotate(Math.toDegrees(turn).toFloat(), x.toFloat(), y.toFloat())
            path.addPath(turned, matrix)
        }
    }

    fun round(x: Double, y: Double, w: Double, h: Double, r: Double) =
        path.addRoundRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), r.toFloat(), r.toFloat(), Path.Direction.CW)

    private fun Paint.colourOf(colour: Int) {
        color = colour
        this.alpha = ((colour ushr 24) * this@Ink.alpha.coerceIn(0f, 1f)).toInt()
    }

    fun fill() {
        val gradient = shader
        filling.shader = gradient
        filling.colourOf(if (gradient == null) fill else 0xFF000000.toInt())
        c.drawPath(path, filling)
    }

    fun stroke() {
        lining.colourOf(stroke)
        lining.strokeWidth = width
        c.drawPath(path, lining)
    }

    fun rect(x: Double, y: Double, w: Double, h: Double) {
        filling.shader = null
        filling.colourOf(fill)
        c.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), filling)
    }

    fun clip() = c.clipPath(path)

    fun text(text: String, x: Double, y: Double, size: Double, middle: Boolean = false, centre: Boolean = true) {
        writing.textSize = size.toFloat()
        writing.textAlign = if (centre) Paint.Align.CENTER else Paint.Align.LEFT
        writing.colourOf(fill)
        val drop = if (middle) -(writing.ascent() + writing.descent()) / 2 else 0f
        c.drawText(text, x.toFloat(), y.toFloat() + drop, writing)
    }
}
