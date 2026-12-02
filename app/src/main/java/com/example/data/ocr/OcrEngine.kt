package com.example.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.example.data.preferences.OcrLanguage
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

sealed interface OcrOutcome {
    data class Success(
        val text: String,
        val detectedScript: String,
        val languageUsed: String,
        val confidence: Int
    ) : OcrOutcome

    data class MissingModel(
        val requiredModel: OcrModelSpec,
        val message: String
    ) : OcrOutcome

    data class EmptyResult(val message: String) : OcrOutcome

    data class Error(val message: String) : OcrOutcome
}

data class OcrWordBox(
    val text: String,
    val leftPx: Float,
    val topPx: Float,
    val rightPx: Float,
    val bottomPx: Float
)

data class OcrPageBoxResult(
    val outcome: OcrOutcome,
    val wordBoxes: List<OcrWordBox> = emptyList()
)

data class OcrImageBoxResult(
    val outcome: OcrOutcome,
    val wordBoxes: List<OcrWordBox> = emptyList(),
    val imageWidth: Int = 0,
    val imageHeight: Int = 0
)

class OcrEngine(
    private val context: Context,
    private val modelManager: OcrModelManager
) {
    suspend fun loadOrientedBitmapForDisplay(imageUri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        loadOrientedBitmap(imageUri)
    }

    suspend fun recognizeText(
        imageUri: Uri,
        language: OcrLanguage,
        enhanceContrast: Boolean = true,
        onProgress: (String) -> Unit
    ): OcrOutcome {
        return recognizeImageWithBoxes(
            imageUri = imageUri,
            language = language,
            enhanceContrast = enhanceContrast,
            collectBoxes = false,
            onProgress = onProgress
        ).outcome
    }

    suspend fun recognizeImageWithBoxes(
        imageUri: Uri,
        language: OcrLanguage,
        enhanceContrast: Boolean = true,
        collectBoxes: Boolean = true,
        onProgress: (String) -> Unit
    ): OcrImageBoxResult = withContext(Dispatchers.IO) {
        onProgress("Loading & orienting image…")
        val sourceBitmap = loadOrientedBitmap(imageUri)
            ?: return@withContext OcrImageBoxResult(
                OcrOutcome.Error("Unable to open the selected image. The file may be unsupported or inaccessible.")
            )
        val imgW = sourceBitmap.width
        val imgH = sourceBitmap.height

        val processedBitmap = if (enhanceContrast) {
            onProgress("Enhancing readability…")
            preprocessForOcr(sourceBitmap).also {
                if (it !== sourceBitmap) sourceBitmap.recycle()
            }
        } else {
            sourceBitmap
        }

        try {
            coroutineContext.ensureActive()
            val pageResult = when (language) {
                OcrLanguage.ENGLISH_LATIN -> {
                    if (!modelManager.isModelUsable(OcrModelSpec.LATIN)) {
                        OcrPageBoxResult(
                            OcrOutcome.MissingModel(
                                requiredModel = OcrModelSpec.LATIN,
                                message = "English / Latin OCR model is required for English and Hinglish text."
                            )
                        )
                    } else {
                        onProgress("Extracting English / Hinglish text…")
                        runSingleModel(processedBitmap, OcrModelSpec.LATIN, collectBoxes)
                    }
                }

                OcrLanguage.HINDI_DEVANAGARI -> {
                    if (!modelManager.isModelUsable(OcrModelSpec.DEVANAGARI)) {
                        OcrPageBoxResult(
                            OcrOutcome.MissingModel(
                                requiredModel = OcrModelSpec.DEVANAGARI,
                                message = "Hindi / Devanagari OCR model is required for Devanagari script."
                            )
                        )
                    } else {
                        onProgress("Extracting Hindi Devanagari text…")
                        runSingleModel(processedBitmap, OcrModelSpec.DEVANAGARI, collectBoxes)
                    }
                }

                OcrLanguage.AUTO -> {
                    val hasLatin = modelManager.isModelUsable(OcrModelSpec.LATIN)
                    val hasDevanagari = modelManager.isModelUsable(OcrModelSpec.DEVANAGARI)

                    when {
                        !hasLatin && !hasDevanagari -> OcrPageBoxResult(
                            OcrOutcome.MissingModel(
                                requiredModel = OcrModelSpec.LATIN,
                                message = "No offline OCR model is installed yet. Download English / Latin or Hindi / Devanagari to extract text offline."
                            )
                        )
                        hasLatin && !hasDevanagari -> {
                            onProgress("Auto-detecting using English / Latin model…")
                            runSingleModel(processedBitmap, OcrModelSpec.LATIN, collectBoxes)
                        }
                        !hasLatin && hasDevanagari -> {
                            onProgress("Auto-detecting using Hindi / Devanagari model…")
                            runSingleModel(processedBitmap, OcrModelSpec.DEVANAGARI, collectBoxes)
                        }
                        else -> {
                            onProgress("Auto-detecting script (Latin vs Devanagari)…")
                            val latinRes = runSingleModel(processedBitmap, OcrModelSpec.LATIN, collectBoxes)
                            coroutineContext.ensureActive()
                            val hinRes = runSingleModel(processedBitmap, OcrModelSpec.DEVANAGARI, collectBoxes)
                            val best = pickBestAutoResult(latinRes.outcome, hinRes.outcome)
                            if (best === hinRes.outcome) hinRes else latinRes
                        }
                    }
                }
            }
            OcrImageBoxResult(
                outcome = pageResult.outcome,
                wordBoxes = pageResult.wordBoxes,
                imageWidth = imgW,
                imageHeight = imgH
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            OcrImageBoxResult(OcrOutcome.Error(e.message ?: "Unexpected error during OCR processing."))
        } finally {
            if (!processedBitmap.isRecycled) {
                processedBitmap.recycle()
            }
        }
    }

    suspend fun recognizeBitmap(
        sourceBitmap: Bitmap,
        language: OcrLanguage = OcrLanguage.AUTO,
        enhanceContrast: Boolean = true
    ): OcrOutcome = recognizeBitmapWithBoxes(sourceBitmap, language, enhanceContrast, collectBoxes = false).outcome

    suspend fun recognizeBitmapWithBoxes(
        sourceBitmap: Bitmap,
        language: OcrLanguage = OcrLanguage.AUTO,
        enhanceContrast: Boolean = true,
        collectBoxes: Boolean = true
    ): OcrPageBoxResult = withContext(Dispatchers.IO) {
        val processedBitmap = if (enhanceContrast) {
            preprocessForOcr(sourceBitmap)
        } else {
            sourceBitmap
        }
        try {
            coroutineContext.ensureActive()
            when (language) {
                OcrLanguage.ENGLISH_LATIN -> {
                    if (!modelManager.isModelUsable(OcrModelSpec.LATIN)) {
                        OcrPageBoxResult(
                            OcrOutcome.MissingModel(
                                requiredModel = OcrModelSpec.LATIN,
                                message = "English / Latin OCR model is required."
                            )
                        )
                    } else {
                        runSingleModel(processedBitmap, OcrModelSpec.LATIN, collectBoxes)
                    }
                }
                OcrLanguage.HINDI_DEVANAGARI -> {
                    if (!modelManager.isModelUsable(OcrModelSpec.DEVANAGARI)) {
                        OcrPageBoxResult(
                            OcrOutcome.MissingModel(
                                requiredModel = OcrModelSpec.DEVANAGARI,
                                message = "Hindi / Devanagari OCR model is required."
                            )
                        )
                    } else {
                        runSingleModel(processedBitmap, OcrModelSpec.DEVANAGARI, collectBoxes)
                    }
                }
                OcrLanguage.AUTO -> {
                    val hasLatin = modelManager.isModelUsable(OcrModelSpec.LATIN)
                    val hasDevanagari = modelManager.isModelUsable(OcrModelSpec.DEVANAGARI)
                    when {
                        !hasLatin && !hasDevanagari -> OcrPageBoxResult(
                            OcrOutcome.MissingModel(
                                requiredModel = OcrModelSpec.LATIN,
                                message = "No offline OCR model is installed yet."
                            )
                        )
                        hasLatin && !hasDevanagari -> runSingleModel(processedBitmap, OcrModelSpec.LATIN, collectBoxes)
                        !hasLatin && hasDevanagari -> runSingleModel(processedBitmap, OcrModelSpec.DEVANAGARI, collectBoxes)
                        else -> {
                            val latinRes = runSingleModel(processedBitmap, OcrModelSpec.LATIN, collectBoxes)
                            coroutineContext.ensureActive()
                            val hinRes = runSingleModel(processedBitmap, OcrModelSpec.DEVANAGARI, collectBoxes)
                            val best = pickBestAutoResult(latinRes.outcome, hinRes.outcome)
                            if (best === hinRes.outcome) hinRes else latinRes
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            OcrPageBoxResult(OcrOutcome.Error(e.message ?: "Unexpected error during OCR processing."))
        } finally {
            if (processedBitmap !== sourceBitmap && !processedBitmap.isRecycled) {
                processedBitmap.recycle()
            }
        }
    }

    private fun runSingleModel(
        bitmap: Bitmap,
        spec: OcrModelSpec,
        collectBoxes: Boolean = false
    ): OcrPageBoxResult {
        modelManager.acquireModelUse(spec.id)
        val tess = TessBaseAPI()
        return try {
            val initialized = tess.init(modelManager.tessDataParentDir.absolutePath, spec.id)
            if (!initialized) {
                modelManager.refreshLocalModelStates()
                return OcrPageBoxResult(
                    OcrOutcome.MissingModel(
                        requiredModel = spec,
                        message = "${spec.displayName} could not be initialized or may be corrupted."
                    )
                )
            }
            tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
            tess.setImage(bitmap)
            val rawText = tess.utF8Text?.trim().orEmpty()
            val confidence = runCatching { tess.meanConfidence() }.getOrDefault(0)
            val boxes = if (collectBoxes && rawText.isNotBlank()) {
                val hocr = runCatching { tess.getHOCRText(0) }.getOrNull().orEmpty()
                parseHocrWordBoxes(hocr)
            } else {
                emptyList()
            }

            if (rawText.isBlank()) {
                OcrPageBoxResult(
                    OcrOutcome.EmptyResult(
                        "No readable text was detected in this image. Try better lighting or verify the selected script."
                    )
                )
            } else {
                val scriptLabel = if (spec == OcrModelSpec.DEVANAGARI) "Devanagari" else "Latin"
                OcrPageBoxResult(
                    outcome = OcrOutcome.Success(
                        text = rawText,
                        detectedScript = scriptLabel,
                        languageUsed = spec.id,
                        confidence = confidence
                    ),
                    wordBoxes = boxes
                )
            }
        } finally {
            runCatching { tess.recycle() }
            modelManager.releaseModelUse(spec.id)
        }
    }

    companion object {
        internal fun parseHocrWordBoxes(hocr: String): List<OcrWordBox> {
            if (hocr.isBlank()) return emptyList()
            val regex = Regex(
                """<span[^>]*class=['"]ocrx_word['"][^>]*title=['"][^'"]*bbox\s+(\d+)\s+(\d+)\s+(\d+)\s+(\d+)[^'"]*['"][^>]*>(.*?)</span>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            )
            val out = mutableListOf<OcrWordBox>()
            for (match in regex.findAll(hocr)) {
                val l = match.groupValues[1].toFloatOrNull() ?: continue
                val t = match.groupValues[2].toFloatOrNull() ?: continue
                val r = match.groupValues[3].toFloatOrNull() ?: continue
                val b = match.groupValues[4].toFloatOrNull() ?: continue
                val innerHtml = match.groupValues[5]
                    .replace(Regex("<[^>]+>"), "")
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&quot;", "\"")
                    .replace("&#39;", "'")
                    .replace("&apos;", "'")
                    .trim()
                if (innerHtml.isNotEmpty() && r > l && b > t) {
                    out += OcrWordBox(innerHtml, l, t, r, b)
                }
            }
            return out
        }
    }

    private fun pickBestAutoResult(latin: OcrOutcome, devanagari: OcrOutcome): OcrOutcome {
        if (latin !is OcrOutcome.Success && devanagari !is OcrOutcome.Success) {
            return if (latin is OcrOutcome.EmptyResult) latin else devanagari
        }
        if (latin is OcrOutcome.Success && devanagari !is OcrOutcome.Success) return latin
        if (devanagari is OcrOutcome.Success && latin !is OcrOutcome.Success) return devanagari

        val lat = latin as OcrOutcome.Success
        val hin = devanagari as OcrOutcome.Success

        val devanagariChars = hin.text.count { it in '\u0900'..'\u097F' }
        val latinLetters = lat.text.count { it in 'A'..'Z' || it in 'a'..'z' }

        val hinScore = hin.confidence + (devanagariChars.coerceAtMost(40))
        val latScore = lat.confidence + (latinLetters.coerceAtMost(40))

        return if (devanagariChars >= 4 && hinScore >= latScore) hin else lat
    }

    private fun loadOrientedBitmap(uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val rotationDegrees = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        var sampleSize = 1
        while (maxDim / sampleSize > 2200) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        if (rotationDegrees == 0f) return decoded

        val matrix = Matrix().apply { postRotate(rotationDegrees) }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    private fun preprocessForOcr(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Grayscale + moderate contrast boost for clearer character edges on low-light scans
        val contrast = 1.25f
        val translate = (-0.5f * contrast + 0.5f) * 255f
        val grayMatrix = ColorMatrix().apply { setSaturation(0f) }
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        grayMatrix.postConcat(contrastMatrix)
        paint.colorFilter = ColorMatrixColorFilter(grayMatrix)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }
}
