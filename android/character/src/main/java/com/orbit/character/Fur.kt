package com.orbit.character

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Puffy's curly fur: ellipses with a scalloped edge. Each is drawn once, as a small picture for its coat and size,
 * and afterwards only moved, which is what keeps an older phone quick.
 */
internal object Fur {
    private data class Key(val rx: Int, val ry: Int, val curls: Int, val depth: Float, val top: Int, val bottom: Int, val seed: Int,
        val rim: Int, val scale: Int)

    private class Picture(val bitmap: Bitmap, val halfWide: Float, val halfTall: Float)

    private val kept = object : LruCache<Key, Picture>(24 * 1024 * 1024) {
        override fun sizeOf(key: Key, value: Picture) = value.bitmap.allocationByteCount
    }
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val box = RectF()

    /** [scale] is in quarters of a screen pixel per unit. */
    fun draw(canvas: Canvas, rx: Double, ry: Double, curls: Int, depth: Float, top: Int, bottom: Int, seed: Int, rim: Int,
        scale: Int, alpha: Float) {
        val key = Key(rx.roundToInt(), ry.roundToInt(), curls, depth, top, bottom, seed, rim, scale)
        val picture = kept.get(key) ?: make(key).also { kept.put(key, it) }
        paint.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
        box.set(-picture.halfWide, -picture.halfTall, picture.halfWide, picture.halfTall)
        canvas.drawBitmap(picture.bitmap, null, box, paint)
    }

    private fun make(k: Key): Picture {
        val scale = k.scale / 4f
        val halfWide = ceil(k.rx * 1.5f) + 3
        val halfTall = ceil(k.ry * 1.5f) + 3
        val bitmap = Bitmap.createBitmap(ceil(halfWide * 2 * scale).toInt().coerceAtLeast(1),
            ceil(halfTall * 2 * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(bitmap.width / (halfWide * 2), bitmap.height / (halfTall * 2))
        canvas.translate(halfWide, halfTall)
        val path = Path()
        for (i in 0..k.curls) {
            val a = i.toDouble() / k.curls * 2 * PI
            val x = (cos(a) * k.rx).toFloat()
            val y = (sin(a) * k.ry).toFloat()
            if (i == 0) { path.moveTo(x, y); continue }
            val m = (i - .5) / k.curls * 2 * PI
            val out = 1 + k.depth * (1.35 + .7 * hash((i + k.seed * 9).toDouble()))
            path.quadTo((cos(m) * k.rx * out * 1.06).toFloat(), (sin(m) * k.ry * out * 1.06).toFloat(), x, y)
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        if (k.top == k.bottom) fill.color = k.top
        else fill.shader = LinearGradient(0f, -k.ry.toFloat(), 0f, k.ry.toFloat(), k.top, k.bottom, Shader.TileMode.CLAMP)
        canvas.drawPath(path, fill)
        if (k.rim != 0) canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = k.rim; alpha = 107; strokeWidth = 2.2f; strokeJoin = Paint.Join.ROUND
        })
        return Picture(bitmap, halfWide, halfTall)
    }
}
