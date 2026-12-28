package com.orbit.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Key logos: 128 pixel square PNG files. */
object Logo {
    private const val SIDE = 128

    fun decode(base64: String): ImageBitmap? = try {
        val data = Base64.decode(base64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(data, 0, data.size)?.asImageBitmap()
    } catch (e: IllegalArgumentException) {
        null
    }

    /** Shrinks a picture from the phone and crops its middle to a square. Only this small copy is sent. */
    fun fromPhone(context: Context, uri: Uri): ByteArray? = try {
        val source = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val scale = SIDE.toFloat() / minOf(info.size.width, info.size.height)
                if (scale < 1) decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val options = BitmapFactory.Options().apply { inSampleSize = Integer.highestOneBit((minOf(bounds.outWidth, bounds.outHeight) / SIDE).coerceAtLeast(1)) }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        }
        source?.let { picture ->
            val square = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
            val scale = SIDE.toFloat() / minOf(picture.width, picture.height)
            Canvas(square).apply {
                translate((SIDE - picture.width * scale) / 2, (SIDE - picture.height * scale) / 2)
                scale(scale, scale)
                drawBitmap(picture, 0f, 0f, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            }
            ByteArrayOutputStream().also { square.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        }
    } catch (e: IOException) {
        null
    } catch (e: SecurityException) {
        null
    }
}
