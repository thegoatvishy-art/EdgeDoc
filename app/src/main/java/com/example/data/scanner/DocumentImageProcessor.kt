package com.example.data.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object DocumentImageProcessor {

    /**
     * Copies any image URI (Photo Picker, SAF, Camera) into an EXIF-oriented, reasonably capped JPEG file
     * inside the private workspace so temporary content:// grants never expire during multi-page editing.
     */
    suspend fun copyUriToWorkspaceFile(
        context: Context,
        uri: Uri,
        destFile: File,
        maxDimensionPx: Int = 2400
    ): Result<Pair<File, Float>> = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = loadOrientedSampledBitmap(context, uri, maxDimensionPx)
                ?: throw IllegalStateException("Unsupported or unreadable image file.")
            try {
                destFile.parentFile?.mkdirs()
                FileOutputStream(destFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
                }
                val aspect = if (bitmap.height > 0) bitmap.width.toFloat() / bitmap.height.toFloat() else 0.75f
                destFile to aspect
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
    }

    fun loadOrientedSampledBitmap(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int
    ): Bitmap? {
        val resolver = context.contentResolver
        val rotationDegrees = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                readExifRotation(ExifInterface(stream))
            } ?: 0f
        }.getOrDefault(0f)

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val decoded = if (boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
            val maxDim = max(boundsOpts.outWidth, boundsOpts.outHeight)
            var sampleSize = 1
            while (maxDim / sampleSize > maxDimensionPx) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        } else {
            val filePath = if (uri.scheme == "file") uri.path else null
            if (filePath != null) {
                decodeSampledBitmapFromFile(filePath, maxDimensionPx)
            } else {
                resolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }
        } ?: return null

        if (rotationDegrees == 0f) return decoded
        val matrix = Matrix().apply { postRotate(rotationDegrees) }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    fun decodeSampledBitmapFromFile(filePath: String, maxDimensionPx: Int): Bitmap? {
        val file = File(filePath)
        if (!file.exists() || file.length() == 0L) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(filePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val maxDim = max(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (maxDim / sampleSize > maxDimensionPx) {
            sampleSize *= 2
        }

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(filePath, opts)
    }

    private fun readExifRotation(exif: ExifInterface): Float {
        return when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }

    /**
     * Detects the most likely rectangular document boundary on a bitmap using Sobel gradient energy,
     * adaptive thresholding, and outer quadrilateral corner projection.
     */
    fun detectDocumentQuad(bitmap: Bitmap): DocumentQuad {
        if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) {
            return DocumentQuad.DEFAULT_INSET
        }
        val targetMax = 160
        val scale = targetMax.toFloat() / max(bitmap.width, bitmap.height).toFloat()
        val w = (bitmap.width * scale).roundToInt().coerceIn(24, targetMax)
        val h = (bitmap.height * scale).roundToInt().coerceIn(24, targetMax)

        val small = if (w == bitmap.width && h == bitmap.height) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        }

        return try {
            val pixels = IntArray(w * h)
            small.getPixels(pixels, 0, w, 0, 0, w, h)
            detectQuadFromArgbPixels(pixels, w, h)
        } finally {
            if (small !== bitmap && !small.isRecycled) {
                small.recycle()
            }
        }
    }

    fun detectQuadFromLumaPlane(
        lumaBytes: ByteArray,
        srcWidth: Int,
        srcHeight: Int,
        rowStride: Int,
        rotationDegrees: Int
    ): DocumentQuad {
        if (srcWidth < 16 || srcHeight < 16) return DocumentQuad.DEFAULT_INSET
        val targetW = 128
        val targetH = 128
        val lum = IntArray(targetW * targetH)
        for (ty in 0 until targetH) {
            val ny = ty.toFloat() / (targetH - 1).coerceAtLeast(1)
            for (tx in 0 until targetW) {
                val nx = tx.toFloat() / (targetW - 1).coerceAtLeast(1)
                val (sxNorm, syNorm) = when (((rotationDegrees % 360) + 360) % 360) {
                    90 -> ny to (1f - nx)
                    180 -> (1f - nx) to (1f - ny)
                    270 -> (1f - ny) to nx
                    else -> nx to ny
                }
                val sx = (sxNorm * (srcWidth - 1)).roundToInt().coerceIn(0, srcWidth - 1)
                val sy = (syNorm * (srcHeight - 1)).roundToInt().coerceAtInRange(0, srcHeight - 1)
                val idx = sy * rowStride + sx
                lum[ty * targetW + tx] = if (idx in lumaBytes.indices) lumaBytes[idx].toInt() and 0xFF else 0
            }
        }
        return detectQuadFromLuminance(lum, targetW, targetH)
    }

    private fun Int.coerceAtInRange(minVal: Int, maxVal: Int): Int = coerceIn(minVal, maxVal)

    private fun detectQuadFromArgbPixels(pixels: IntArray, w: Int, h: Int): DocumentQuad {
        val lum = IntArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            lum[i] = (77 * r + 150 * g + 29 * b) ushr 8
        }
        return detectQuadFromLuminance(lum, w, h)
    }

    private fun detectQuadFromLuminance(lum: IntArray, w: Int, h: Int): DocumentQuad {
        // Compute Sobel gradient magnitude on interior pixels
        val grad = IntArray(w * h)
        var sum = 0L
        var count = 0
        for (y in 1 until h - 1) {
            val row = y * w
            val up = (y - 1) * w
            val dn = (y + 1) * w
            for (x in 1 until w - 1) {
                val gx = -lum[up + x - 1] + lum[up + x + 1] -
                    2 * lum[row + x - 1] + 2 * lum[row + x + 1] -
                    lum[dn + x - 1] + lum[dn + x + 1]
                val gy = -lum[up + x - 1] - 2 * lum[up + x] - lum[up + x + 1] +
                    lum[dn + x - 1] + 2 * lum[dn + x] + lum[dn + x + 1]
                val mag = abs(gx) + abs(gy)
                grad[row + x] = mag
                sum += mag
                count++
            }
        }
        if (count == 0) return DocumentQuad.DEFAULT_INSET
        val mean = (sum / count).toFloat()
        if (mean < 8f) return DocumentQuad.DEFAULT_INSET

        var varSum = 0.0
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val d = grad[row + x] - mean
                varSum += d * d
            }
        }
        val std = sqrt(varSum / count).toFloat()
        val threshold = (mean + 1.35f * std).coerceAtLeast(45f)

        // Scan inward from each border strip to locate outer boundary edges of the bright/distinct document
        var tlBest: Pair<Int, Int>? = null
        var trBest: Pair<Int, Int>? = null
        var brBest: Pair<Int, Int>? = null
        var blBest: Pair<Int, Int>? = null

        var tlScore = Int.MAX_VALUE
        var trScore = Int.MIN_VALUE
        var brScore = Int.MIN_VALUE
        var blScore = Int.MAX_VALUE

        val marginX = max(2, (w * 0.025f).roundToInt())
        val marginY = max(2, (h * 0.025f).roundToInt())

        // Collect outer perimeter strong edge points via inward ray scans from 4 sides
        val edgeCandidates = ArrayList<Pair<Int, Int>>(w * 2 + h * 2)
        for (y in marginY until (h - marginY) step 2) {
            // Left -> right
            for (x in marginX until (w / 2)) {
                if (grad[y * w + x] >= threshold) {
                    edgeCandidates += x to y
                    break
                }
            }
            // Right -> left
            for (x in (w - 1 - marginX) downTo (w / 2)) {
                if (grad[y * w + x] >= threshold) {
                    edgeCandidates += x to y
                    break
                }
            }
        }
        for (x in marginX until (w - marginX) step 2) {
            // Top -> bottom
            for (y in marginY until (h / 2)) {
                if (grad[y * w + x] >= threshold) {
                    edgeCandidates += x to y
                    break
                }
            }
            // Bottom -> top
            for (y in (h - 1 - marginY) downTo (h / 2)) {
                if (grad[y * w + x] >= threshold) {
                    edgeCandidates += x to y
                    break
                }
            }
        }

        if (edgeCandidates.size < 16) return DocumentQuad.DEFAULT_INSET

        for ((x, y) in edgeCandidates) {
            val s1 = x + y
            val s2 = x - y
            if (s1 < tlScore) {
                tlScore = s1
                tlBest = x to y
            }
            if (s2 > trScore) {
                trScore = s2
                trBest = x to y
            }
            if (s1 > brScore) {
                brScore = s1
                brBest = x to y
            }
            if (s2 < blScore) {
                blScore = s2
                blBest = x to y
            }
        }

        val tl = tlBest ?: return DocumentQuad.DEFAULT_INSET
        val tr = trBest ?: return DocumentQuad.DEFAULT_INSET
        val br = brBest ?: return DocumentQuad.DEFAULT_INSET
        val bl = blBest ?: return DocumentQuad.DEFAULT_INSET

        val nTl = NormPoint(tl.first.toFloat() / w, tl.second.toFloat() / h)
        val nTr = NormPoint(tr.first.toFloat() / w, tr.second.toFloat() / h)
        val nBr = NormPoint(br.first.toFloat() / w, br.second.toFloat() / h)
        val nBl = NormPoint(bl.first.toFloat() / w, bl.second.toFloat() / h)

        val quad = DocumentQuad(nTl, nTr, nBr, nBl, isDetectedPaper = true)
        return if (isValidDocumentQuad(quad)) quad else DocumentQuad.DEFAULT_INSET
    }

    fun isValidDocumentQuad(quad: DocumentQuad): Boolean {
        val pts = quad.asList()
        if (pts.any { it.x !in 0f..1f || it.y !in 0f..1f }) return false
        // Shoelace area in normalized [0..1]^2 space
        var area = 0f
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            area += (a.x * b.y - b.x * a.y)
        }
        val absArea = abs(area) * 0.5f
        if (absArea < 0.14f || absArea > 0.96f) return false

        // Check consistent winding (convexity)
        var sign = 0f
        for (i in 0 until 4) {
            val p0 = pts[i]
            val p1 = pts[(i + 1) % 4]
            val p2 = pts[(i + 2) % 4]
            val cross = (p1.x - p0.x) * (p2.y - p1.y) - (p1.y - p0.y) * (p2.x - p1.x)
            if (abs(cross) < 1e-4f) return false
            if (sign == 0f) sign = cross else if (sign * cross <= 0f) return false
        }
        return true
    }

    fun smoothQuad(previous: DocumentQuad?, current: DocumentQuad, alpha: Float = 0.35f): DocumentQuad {
        if (previous == null || !current.isDetectedPaper) return current
        fun lerpPt(a: NormPoint, b: NormPoint) = NormPoint(
            x = (a.x + (b.x - a.x) * alpha).coerceIn(0f, 1f),
            y = (a.y + (b.y - a.y) * alpha).coerceIn(0f, 1f)
        )
        return DocumentQuad(
            topLeft = lerpPt(previous.topLeft, current.topLeft),
            topRight = lerpPt(previous.topRight, current.topRight),
            bottomRight = lerpPt(previous.bottomRight, current.bottomRight),
            bottomLeft = lerpPt(previous.bottomLeft, current.bottomLeft),
            isDetectedPaper = current.isDetectedPaper
        )
    }

    fun maxCornerDelta(a: DocumentQuad, b: DocumentQuad): Float {
        return maxOf(
            hypot(a.topLeft.x - b.topLeft.x, a.topLeft.y - b.topLeft.y),
            hypot(a.topRight.x - b.topRight.x, a.topRight.y - b.topRight.y),
            hypot(a.bottomRight.x - b.bottomRight.x, a.bottomRight.y - b.bottomRight.y),
            hypot(a.bottomLeft.x - b.bottomLeft.x, a.bottomLeft.y - b.bottomLeft.y)
        )
    }

    /**
     * Applies projective 4-corner perspective correction using Matrix.setPolyToPoly.
     */
    fun applyPerspectiveWarp(
        source: Bitmap,
        quad: DocumentQuad,
        maxOutputDimPx: Int = 2200
    ): Bitmap {
        val sw = source.width.toFloat()
        val sh = source.height.toFloat()

        val tlX = quad.topLeft.x * sw
        val tlY = quad.topLeft.y * sh
        val trX = quad.topRight.x * sw
        val trY = quad.topRight.y * sh
        val brX = quad.bottomRight.x * sw
        val brY = quad.bottomRight.y * sh
        val blX = quad.bottomLeft.x * sw
        val blY = quad.bottomLeft.y * sh

        val topWidth = hypot(trX - tlX, trY - tlY)
        val bottomWidth = hypot(brX - blX, brY - blY)
        val leftHeight = hypot(blX - tlX, blY - tlY)
        val rightHeight = hypot(brX - trX, brY - trY)

        var outW = ((topWidth + bottomWidth) / 2f).coerceAtLeast(64f)
        var outH = ((leftHeight + rightHeight) / 2f).coerceAtLeast(64f)

        val maxSide = max(outW, outH)
        if (maxSide > maxOutputDimPx) {
            val ratio = maxOutputDimPx.toFloat() / maxSide
            outW *= ratio
            outH *= ratio
        }

        val targetW = outW.roundToInt().coerceAtLeast(32)
        val targetH = outH.roundToInt().coerceAtLeast(32)

        val srcPts = floatArrayOf(tlX, tlY, trX, trY, brX, brY, blX, blY)
        val dstPts = floatArrayOf(
            0f, 0f,
            targetW.toFloat(), 0f,
            targetW.toFloat(), targetH.toFloat(),
            0f, targetH.toFloat()
        )

        val polyMatrix = Matrix()
        val ok = polyMatrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)
        if (!ok) {
            return Bitmap.createScaledBitmap(source, targetW, targetH, true)
        }

        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, polyMatrix, paint)
        return out
    }

    fun rotateBitmap(source: Bitmap, rotationDegrees: Int): Bitmap {
        val deg = ((rotationDegrees % 360) + 360) % 360
        if (deg == 0) return source
        val matrix = Matrix().apply { postRotate(deg.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    /**
     * Applies clean, readable document enhancement filters while preserving glyph clarity.
     */
    fun applyDocumentFilter(source: Bitmap, filter: DocumentFilter): Bitmap {
        if (filter == DocumentFilter.ORIGINAL) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }

        return when (filter) {
            DocumentFilter.ORIGINAL -> source
            DocumentFilter.GRAYSCALE -> applyColorMatrixFilter(
                source,
                ColorMatrix().apply { setSaturation(0f) }
            )
            DocumentFilter.AUTO_ENHANCE -> {
                val cm = ColorMatrix(
                    floatArrayOf(
                        1.22f, 0f, 0f, 0f, -12f,
                        0f, 1.22f, 0f, 0f, -12f,
                        0f, 0f, 1.22f, 0f, -12f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                val sat = ColorMatrix().apply { setSaturation(1.12f) }
                cm.postConcat(sat)
                applyColorMatrixFilter(source, cm)
            }
            DocumentFilter.COLOR_DOCUMENT -> {
                val cm = ColorMatrix(
                    floatArrayOf(
                        1.32f, 0f, 0f, 0f, -20f,
                        0f, 1.32f, 0f, 0f, -20f,
                        0f, 0f, 1.32f, 0f, -20f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                val sat = ColorMatrix().apply { setSaturation(1.30f) }
                cm.postConcat(sat)
                applyColorMatrixFilter(source, cm)
            }
            DocumentFilter.HIGH_CONTRAST -> {
                val cm = ColorMatrix().apply { setSaturation(0.15f) }
                val contrast = 1.55f
                val translate = (-0.5f * contrast + 0.54f) * 255f
                cm.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            contrast, 0f, 0f, 0f, translate,
                            0f, contrast, 0f, 0f, translate,
                            0f, 0f, contrast, 0f, translate,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
                applyColorMatrixFilter(source, cm)
            }
            DocumentFilter.BLACK_AND_WHITE -> applyAdaptiveBinarizeFilter(source)
        }
    }

    private fun applyColorMatrixFilter(source: Bitmap, matrix: ColorMatrix): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    /**
     * Local-mean adaptive thresholding via integral image so uneven lighting/shadows never crush text.
     * Preserves soft edge anti-aliasing around ink boundaries for readable crisp B&W pages.
     */
    private fun applyAdaptiveBinarizeFilter(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val lum = IntArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            lum[i] = (77 * r + 150 * g + 29 * b) ushr 8
        }

        // Build integral image (Long avoids overflow up to high resolutions)
        val integral = LongArray((w + 1) * (h + 1))
        val stride = w + 1
        for (y in 0 until h) {
            var rowSum = 0L
            val yOff = y * w
            val iRow = (y + 1) * stride
            val pRow = y * stride
            for (x in 0 until w) {
                rowSum += lum[yOff + x]
                integral[iRow + x + 1] = integral[pRow + x + 1] + rowSum
            }
        }

        val radius = (min(w, h) / 24).coerceIn(8, 36)
        val outPixels = IntArray(w * h)
        for (y in 0 until h) {
            val y1 = (y - radius).coerceAtLeast(0)
            val y2 = (y + radius).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val x1 = (x - radius).coerceAtLeast(0)
                val x2 = (x + radius).coerceAtMost(w - 1)
                val area = ((x2 - x1 + 1) * (y2 - y1 + 1)).toLong()
                val sum = integral[(y2 + 1) * stride + (x2 + 1)] -
                    integral[y1 * stride + (x2 + 1)] -
                    integral[(y2 + 1) * stride + x1] +
                    integral[y1 * stride + x1]
                val localMean = (sum / area).toInt()
                val v = lum[y * w + x]
                val delta = localMean - v
                val outLum = when {
                    delta > 20 -> 18
                    delta > 8 -> (255 - (delta - 8) * 18).coerceIn(22, 235)
                    else -> 255
                }
                outPixels[y * w + x] = (0xFF shl 24) or (outLum shl 16) or (outLum shl 8) or outLum
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Full single-page render pipeline (decode sampled -> perspective warp -> rotate -> filter),
     * safely recycling intermediate bitmaps so only the final bitmap is returned.
     */
    fun renderProcessedPageBitmap(
        page: ScannedPage,
        maxDimensionPx: Int,
        overrideFilter: DocumentFilter? = null,
        applyCrop: Boolean = true
    ): Bitmap? {
        val decoded = decodeSampledBitmapFromFile(page.sourceFilePath, maxDimensionPx) ?: return null
        var current: Bitmap = decoded
        try {
            if (applyCrop && page.quad != DocumentQuad.FULL) {
                val warped = applyPerspectiveWarp(current, page.quad, maxDimensionPx)
                if (warped !== current) {
                    current.recycle()
                    current = warped
                }
            }
            if (page.rotationDegrees % 360 != 0) {
                val rotated = rotateBitmap(current, page.rotationDegrees)
                if (rotated !== current) {
                    current.recycle()
                    current = rotated
                }
            }
            val filterToApply = overrideFilter ?: page.filter
            if (filterToApply != DocumentFilter.ORIGINAL) {
                val filtered = applyDocumentFilter(current, filterToApply)
                if (filtered !== current) {
                    current.recycle()
                    current = filtered
                }
            }
            return current
        } catch (t: Throwable) {
            if (!current.isRecycled) current.recycle()
            return null
        }
    }
}
