package com.quadrant.app.data

import com.quadrant.ui.*

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.quadrant.core.data.ScanMath
import java.io.File
import kotlin.math.max

/**
 * The phone's side of the scanner: photos in and out of pixel arrays for [ScanMath], which
 * does the finding, straightening and cleaning (the desktop uses the same arithmetic).
 */
object ScanPipeline {

    /** The photo, upright, no longer than [maxEdge] on its long side. */
    fun decode(context: Context, uri: Uri, maxEdge: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
        val raw = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 })
        } ?: return null
        val up = PdfTools.upright(context, uri, raw)
        val scale = maxEdge.toFloat() / max(up.width, up.height)
        if (scale < 1f) Bitmap.createScaledBitmap(up, (up.width * scale).toInt(), (up.height * scale).toInt(), true) else up
    }.getOrNull()

    private fun pixels(b: Bitmap): IntArray = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    /** Where the page is in [photo], from a small copy. */
    fun corners(photo: Bitmap): FloatArray {
        val scale = 360f / max(photo.width, photo.height)
        val small = Bitmap.createScaledBitmap(photo, max(8, (photo.width * scale).toInt()), max(8, (photo.height * scale).toInt()), true)
        return ScanMath.findCorners(pixels(small), small.width, small.height)
    }

    /** The page cut out of [photo] at [corners], straightened, cleaned to [look], then turned [turns] quarter turns. */
    fun process(photo: Bitmap, corners: FloatArray, look: ScanMath.Look, turns: Int, tilt: Float = 0f): Bitmap {
        val (ow, oh) = ScanMath.outputSize(corners, photo.width, photo.height)
        var px = ScanMath.warp(pixels(photo), photo.width, photo.height, corners, ow, oh)
        px = ScanMath.enhance(px, ow, oh, look)
        var w = ow; var h = oh
        repeat(((turns % 4) + 4) % 4) { px = ScanMath.rotate(px, w, h); val t = w; w = h; h = t }
        px = ScanMath.rotateBy(px, w, h, tilt)
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    fun saveJpeg(bmp: Bitmap, file: File, quality: Int = 90): File {
        file.parentFile?.mkdirs()
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        return file
    }

    fun dir(context: Context): File = File(context.cacheDir, "scans").apply { mkdirs() }
}
