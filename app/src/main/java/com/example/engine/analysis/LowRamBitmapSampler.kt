package com.example.engine.analysis

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlin.math.max
import kotlin.math.min

data class SampledPhotoMetrics(
    val bitmap: Bitmap,
    val originalWidth: Int,
    val originalHeight: Int,
    val isBlurry: Boolean,
    val qualityScore: Int,
    val pHash64: Long,
    val cameraMakeModel: String,
    val isEditedByExif: Boolean
)

object LowRamBitmapSampler {

    fun decodeSampledBitmap(
        context: Context,
        uri: Uri,
        targetMaxDim: Int,
        lowRamRgb565: Boolean
    ): Pair<Bitmap, Pair<Int, Int>>? {
        val resolver = context.contentResolver
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, boundsOpts)
        } ?: return null

        val origW = boundsOpts.outWidth
        val origH = boundsOpts.outHeight
        if (origW <= 0 || origH <= 0) return null

        var sampleSize = 1
        while ((origW / sampleSize) > targetMaxDim * 2 || (origH / sampleSize) > targetMaxDim * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = if (lowRamRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            inMutable = false
        }

        val rawBitmap = resolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, decodeOpts)
        } ?: return null

        if (max(rawBitmap.width, rawBitmap.height) <= targetMaxDim) {
            return rawBitmap to (origW to origH)
        }

        val scale = targetMaxDim.toFloat() / max(rawBitmap.width, rawBitmap.height).toFloat()
        val dstW = max(1, (rawBitmap.width * scale).toInt())
        val dstH = max(1, (rawBitmap.height * scale).toInt())
        val scaled = Bitmap.createScaledBitmap(rawBitmap, dstW, dstH, true)
        if (scaled !== rawBitmap) {
            rawBitmap.recycle()
        }
        return scaled to (origW to origH)
    }

    fun inspectPhoto(
        context: Context,
        uri: Uri,
        targetMaxDim: Int,
        lowRamRgb565: Boolean
    ): SampledPhotoMetrics? {
        val (bitmap, dims) = decodeSampledBitmap(context, uri, targetMaxDim, lowRamRgb565) ?: return null
        val (origW, origH) = dims

        val pHash = computeDHash64(bitmap)
        val laplacianVar = estimateLaplacianVariance(bitmap)
        val isBlurry = laplacianVar < 42.0
        val resScore = when {
            min(origW, origH) >= 2160 -> 35
            min(origW, origH) >= 1080 -> 28
            min(origW, origH) >= 720 -> 18
            else -> 8
        }
        val sharpnessScore = (laplacianVar / 3.5).toInt().coerceIn(0, 65)
        val quality = (resScore + sharpnessScore).coerceIn(10, 100)

        var makeModel = ""
        var editedExif = false
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val exif = ExifInterface(input)
                val make = exif.getAttribute(ExifInterface.TAG_MAKE).orEmpty().trim()
                val model = exif.getAttribute(ExifInterface.TAG_MODEL).orEmpty().trim()
                val software = exif.getAttribute(ExifInterface.TAG_SOFTWARE).orEmpty().lowercase()
                makeModel = listOf(make, model).filter { it.isNotBlank() }.joinToString(" ")
                editedExif = "snapseed" in software || "photoshop" in software ||
                    "lightroom" in software || "picsart" in software || "editor" in software
            }
        }

        return SampledPhotoMetrics(
            bitmap = bitmap,
            originalWidth = origW,
            originalHeight = origH,
            isBlurry = isBlurry,
            qualityScore = quality,
            pHash64 = pHash,
            cameraMakeModel = makeModel,
            isEditedByExif = editedExif
        )
    }

    /**
     * Computes a 64-bit Difference Hash (dHash) on a 9x8 grayscale sample.
     * Resilient to recompression, resizing, and brightness shifts.
     */
    fun computeDHash64(source: Bitmap): Long {
        val tiny = Bitmap.createScaledBitmap(source, 9, 8, true)
        var hash = 0L
        var bit = 0
        try {
            for (y in 0 until 8) {
                for (x in 0 until 8) {
                    val left = luma(tiny.getPixel(x, y))
                    val right = luma(tiny.getPixel(x + 1, y))
                    if (left > right) {
                        hash = hash or (1L shl bit)
                    }
                    bit++
                }
            }
        } finally {
            if (tiny !== source) tiny.recycle()
        }
        return hash
    }

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    private fun estimateLaplacianVariance(source: Bitmap): Double {
        val tiny = Bitmap.createScaledBitmap(source, 64, 64, true)
        try {
            var sum = 0.0
            var sumSq = 0.0
            var count = 0
            for (y in 1 until 63) {
                for (x in 1 until 63) {
                    val center = luma(tiny.getPixel(x, y))
                    val lap = (
                        luma(tiny.getPixel(x - 1, y)) +
                            luma(tiny.getPixel(x + 1, y)) +
                            luma(tiny.getPixel(x, y - 1)) +
                            luma(tiny.getPixel(x, y + 1)) -
                            4 * center
                        ).toDouble()
                    sum += lap
                    sumSq += lap * lap
                    count++
                }
            }
            if (count == 0) return 0.0
            val mean = sum / count
            return (sumSq / count) - (mean * mean)
        } finally {
            if (tiny !== source) tiny.recycle()
        }
    }

    private fun luma(pixel: Int): Int {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return (r * 30 + g * 59 + b * 11) / 100
    }
}
