package com.orbit.character

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint

/** Still pictures of Puffy, to compare with the reference page and to make the app's icon. */
object PuffySheet {
    private fun picture(context: Context, act: String, coat: Coat, view: PuffyView, side: Int): Bitmap {
        var seed = 7L
        val dog = Dog { seed = (seed * 48271) % 2147483647; seed / 2147483647.0 }
        if (act == "flip5") dog.upside = false
        dog.set(act)
        repeat(if (act == "idle" && view == PuffyView.FACE) 40 else 110) { dog.step(1.0 / 60) }
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        Painter(context.resources.getFont(R.font.syne)).draw(Canvas(bitmap), side.toFloat(), side.toFloat(), dog, view, coat, coat.eyes, false)
        return bitmap
    }

    fun icon(context: Context, side: Int) = picture(context, "idle", Coat.APRICOT, PuffyView.ICON, side)

    fun moods(context: Context): Bitmap {
        val acts = Mood.entries.map { it.act } + listOf("pat", "boop", "belly", "tail", "paw", "angry", "kiss", "butterfly", "howl", "dig",
            "sploot", "twirl", "peek", "hiccup")
        val side = 260
        val across = 4
        val sheet = Bitmap.createBitmap(side * across, side * ((acts.size + 3) / across), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(0xFF5A46B4.toInt())
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; textSize = 22f; textAlign = Paint.Align.CENTER }
        acts.forEachIndexed { i, act ->
            val x = (i % across) * side.toFloat()
            val y = (i / across) * side.toFloat()
            canvas.drawBitmap(picture(context, act, Coat.entries[if (i < 20) 0 else i % Coat.entries.size], PuffyView.CARD, side), x, y, null)
            canvas.drawText(act, x + side / 2, y + side - 6, label)
        }
        return sheet
    }
}
