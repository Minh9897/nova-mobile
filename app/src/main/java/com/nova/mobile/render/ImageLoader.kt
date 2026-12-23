package com.nova.mobile.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import kotlin.math.max

object ImageLoader {
    const val PREVIEW_MAX_DIM = 768

    /**
     * Decodes a user-selected photo read-only, respecting EXIF rotation and
     * sampling large images for screen use. Never writes to the source URI.
     */
    fun loadSampled(context: Context, uri: Uri, maxDim: Int = PREVIEW_MAX_DIM): Bitmap {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= 28) {
            val source = ImageDecoder.createSource(resolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val longest = max(w, h)
                val sample = if (longest > maxDim) (longest + maxDim - 1) / maxDim else 1
                decoder.setTargetSampleSize(sample.coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: error("Cannot open selected photo")
        val longest = max(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) error("Selected file is not a readable image")
        var sample = 1
        while (longest / sample > maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: error("Cannot decode selected photo")
        val orientation = try {
            resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        } ?: ExifInterface.ORIENTATION_NORMAL
        return rotateForExif(decoded, orientation)
    }

    private fun rotateForExif(src: Bitmap, orientation: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            else -> return src
        }
        val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        if (out !== src) src.recycle()
        return out
    }

    /** License-cleared generated chart used when no photo is selected. */
    fun createTestChart(width: Int = 768, height: Int = 512): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint()
        // Horizontal neutral ramp on top.
        for (x in 0 until width) {
            val v = (x * 255 / (width - 1)).coerceIn(0, 255)
            p.color = Color.rgb(v, v, v)
            c.drawRect(x.toFloat(), 0f, (x + 1).toFloat(), height * 0.22f, p)
        }
        val patches = intArrayOf(
            Color.rgb(178, 120, 96), Color.rgb(230, 190, 160), Color.rgb(60, 40, 30),
            Color.rgb(220, 40, 40), Color.rgb(40, 190, 60), Color.rgb(40, 80, 220),
            Color.rgb(40, 200, 220), Color.rgb(210, 60, 200), Color.rgb(230, 210, 40),
            Color.rgb(250, 250, 250), Color.rgb(128, 128, 128), Color.rgb(8, 8, 8),
            Color.rgb(230, 140, 80), Color.rgb(120, 190, 100), Color.rgb(90, 140, 200),
            Color.rgb(200, 100, 140), Color.rgb(100, 60, 160), Color.rgb(240, 220, 180),
        )
        val cols = 6
        val rows = 3
        val top = 0.24f * height
        val cellW = width / cols
        val cellH = ((height - top) * 0.72f) / rows
        for (i in patches.indices) {
            val x = (i % cols) * cellW
            val y = top + (i / cols) * cellH
            p.color = patches[i]
            c.drawRect(x + 4f, y + 4f, x + cellW - 4f, y + cellH - 4f, p)
        }
        p.color = Color.rgb(20, 20, 24)
        c.drawRect(0f, height * 0.88f, width.toFloat(), height.toFloat(), p)
        p.color = Color.WHITE
        p.textSize = height * 0.045f
        c.drawText("NOVA generated test chart (no photo selected)", 18f, height * 0.95f, p)
        return bmp
    }
}
