package com.example.data.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import com.example.data.ocr.OcrEngine
import com.example.data.ocr.OcrOutcome
import com.example.data.ocr.OcrWordBox
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class GeneratedPdfResult(
    val file: File,
    val pageCount: Int,
    val sizeBytes: Long,
    val hasOcrTextLayer: Boolean,
    val ocrSummaryText: String
)

object ScannerPdfGenerator {

    suspend fun generatePdf(
        context: Context,
        pages: List<ScannedPage>,
        options: PdfCreationOptions,
        destFile: File,
        ocrEngine: OcrEngine? = null,
        precomputedWordBoxes: Map<String, List<OcrWordBox>> = emptyMap(),
        onProgress: (PdfGenerationProgress) -> Unit = {}
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(pages.isNotEmpty()) { "Add at least one page before generating a PDF." }
            destFile.parentFile?.mkdirs()

            val ocrTexts = StringBuilder()
            var embeddedAnyTextLayer = false

            PDDocument().use { doc ->
                val unicodeFont = loadBestUnicodeFont(doc)

                pages.forEachIndexed { idx, pageSpec ->
                    coroutineContext.ensureActive()
                    onProgress(
                        PdfGenerationProgress(
                            currentPage = idx + 1,
                            totalPages = pages.size,
                            message = "Processing page ${idx + 1} of ${pages.size}…"
                        )
                    )

                    val bitmap = DocumentImageProcessor.renderProcessedPageBitmap(
                        page = pageSpec,
                        maxDimensionPx = options.quality.maxBitmapDimPx
                    ) ?: throw IllegalStateException("Failed to render page ${idx + 1}.")

                    try {
                        val pageRect = resolvePageRectangle(
                            imgWidth = bitmap.width,
                            imgHeight = bitmap.height,
                            options = options
                        )
                        val pdPage = PDPage(pageRect)
                        doc.addPage(pdPage)

                        val marginPts = when (options.margins) {
                            PdfMarginOption.CUSTOM -> options.customMarginPts.coerceIn(0f, 96f)
                            else -> options.margins.marginPts
                        }
                        val availW = (pageRect.width - 2f * marginPts).coerceAtLeast(32f)
                        val availH = (pageRect.height - 2f * marginPts).coerceAtLeast(32f)

                        val imgW = bitmap.width.toFloat().coerceAtLeast(1f)
                        val imgH = bitmap.height.toFloat().coerceAtLeast(1f)
                        val scale = min(availW / imgW, availH / imgH)
                        val drawW = imgW * scale
                        val drawH = imgH * scale
                        val drawX = marginPts + (availW - drawW) / 2f
                        val drawY = marginPts + (availH - drawH) / 2f

                        val imageXObject = JPEGFactory.createFromImage(
                            doc,
                            bitmap,
                            options.quality.jpegQuality
                        )

                        var pageWords: List<OcrWordBox> = precomputedWordBoxes[pageSpec.id].orEmpty()
                        if (pageWords.isEmpty() && options.includeOcrTextLayer && ocrEngine != null) {
                            onProgress(
                                PdfGenerationProgress(
                                    currentPage = idx + 1,
                                    totalPages = pages.size,
                                    message = "Running OCR on page ${idx + 1} of ${pages.size}…"
                                )
                            )
                            val boxResult = ocrEngine.recognizeBitmapWithBoxes(
                                sourceBitmap = bitmap,
                                language = options.ocrLanguage,
                                enhanceContrast = false,
                                collectBoxes = true
                            )
                            when (val outcome = boxResult.outcome) {
                                is OcrOutcome.Success -> {
                                    if (ocrTexts.isNotEmpty()) ocrTexts.append("\n\n")
                                    ocrTexts.append(outcome.text)
                                    pageWords = boxResult.wordBoxes.ifEmpty {
                                        buildFallbackLineBoxes(outcome.text, bitmap.width.toFloat(), bitmap.height.toFloat())
                                    }
                                }
                                else -> {
                                    pageSpec.recognizedText?.takeIf { it.isNotBlank() }?.let { cachedText ->
                                        if (ocrTexts.isNotEmpty()) ocrTexts.append("\n\n")
                                        ocrTexts.append(cachedText)
                                        pageWords = buildFallbackLineBoxes(cachedText, bitmap.width.toFloat(), bitmap.height.toFloat())
                                    }
                                }
                            }
                        } else if (pageWords.isNotEmpty()) {
                            if (ocrTexts.isNotEmpty()) ocrTexts.append("\n\n")
                            ocrTexts.append(pageWords.joinToString(" ") { it.text })
                        } else if (options.includeOcrTextLayer && !pageSpec.recognizedText.isNullOrBlank()) {
                            if (ocrTexts.isNotEmpty()) ocrTexts.append("\n\n")
                            ocrTexts.append(pageSpec.recognizedText)
                            pageWords = buildFallbackLineBoxes(
                                pageSpec.recognizedText,
                                bitmap.width.toFloat(),
                                bitmap.height.toFloat()
                            )
                        }

                        PDPageContentStream(doc, pdPage).use { cs ->
                            cs.drawImage(imageXObject, drawX, drawY, drawW, drawH)
                            if (options.includeOcrTextLayer && pageWords.isNotEmpty()) {
                                val wrote = embedInvisibleOcrTextLayer(
                                    contentStream = cs,
                                    words = pageWords,
                                    bitmapWidth = imgW,
                                    bitmapHeight = imgH,
                                    drawX = drawX,
                                    drawY = drawY,
                                    drawW = drawW,
                                    drawH = drawH,
                                    unicodeFont = unicodeFont
                                )
                                if (wrote) embeddedAnyTextLayer = true
                            }
                        }
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                }

                onProgress(
                    PdfGenerationProgress(
                        currentPage = pages.size,
                        totalPages = pages.size,
                        message = "Writing PDF file…"
                    )
                )
                doc.documentInformation.creator = "EdgeDoc PDF Scanner"
                doc.documentInformation.title = destFile.nameWithoutExtension
                doc.save(destFile)
            }

            GeneratedPdfResult(
                file = destFile,
                pageCount = pages.size,
                sizeBytes = destFile.length(),
                hasOcrTextLayer = embeddedAnyTextLayer,
                ocrSummaryText = ocrTexts.toString().trim()
            )
        }
    }

    fun resolvePageRectangle(
        imgWidth: Int,
        imgHeight: Int,
        options: PdfCreationOptions
    ): PDRectangle {
        val baseRect = when (options.pageSize) {
            PdfPageSizeOption.ORIGINAL_IMAGE -> {
                val aspect = if (imgHeight > 0) imgWidth.toFloat() / imgHeight.toFloat() else 0.75f
                val wPts = 595f
                val hPts = (wPts / aspect).coerceIn(220f, 1800f)
                PDRectangle(wPts, hPts)
            }
            PdfPageSizeOption.CUSTOM -> {
                val wPts = (options.customWidthMm.coerceIn(50f, 600f) * 72f) / 25.4f
                val hPts = (options.customHeightMm.coerceIn(50f, 900f) * 72f) / 25.4f
                PDRectangle(wPts, hPts)
            }
            else -> PDRectangle(options.pageSize.widthPts, options.pageSize.heightPts)
        }

        val isImageLandscape = imgWidth > imgHeight
        val shouldBeLandscape = when (options.orientation) {
            PdfOrientationOption.PORTRAIT -> false
            PdfOrientationOption.LANDSCAPE -> true
            PdfOrientationOption.AUTOMATIC -> isImageLandscape
        }

        return if (shouldBeLandscape && baseRect.height > baseRect.width) {
            PDRectangle(baseRect.height, baseRect.width)
        } else if (!shouldBeLandscape && baseRect.width > baseRect.height && options.pageSize != PdfPageSizeOption.ORIGINAL_IMAGE) {
            PDRectangle(baseRect.height, baseRect.width)
        } else {
            baseRect
        }
    }

    fun embedInvisibleOcrTextLayer(
        contentStream: PDPageContentStream,
        words: List<OcrWordBox>,
        bitmapWidth: Float,
        bitmapHeight: Float,
        drawX: Float,
        drawY: Float,
        drawW: Float,
        drawH: Float,
        unicodeFont: PDFont? = null
    ): Boolean {
        if (words.isEmpty() || bitmapWidth <= 0f || bitmapHeight <= 0f) return false
        var wroteAny = false
        contentStream.setRenderingMode(RenderingMode.NEITHER)

        for (word in words) {
            val rawWord = word.text.trim()
            if (rawWord.isEmpty()) continue

            val font: PDFont = if (unicodeFont != null && canEncode(unicodeFont, rawWord)) {
                unicodeFont
            } else {
                PDType1Font.HELVETICA
            }
            val safeText = if (font === PDType1Font.HELVETICA) {
                sanitizeWinAnsi(rawWord)
            } else {
                rawWord
            }
            if (safeText.isBlank()) continue

            val boxLeftPt = drawX + (word.leftPx / bitmapWidth) * drawW
            val boxWidthPt = (((word.rightPx - word.leftPx) / bitmapWidth) * drawW).coerceAtLeast(4f)
            val boxHeightPt = (((word.bottomPx - word.topPx) / bitmapHeight) * drawH).coerceIn(5f, 96f)
            // PDF origin is bottom-left; topPx is measured from top of image
            val baselineY = drawY + (1f - (word.bottomPx / bitmapHeight)) * drawH + (boxHeightPt * 0.14f)

            val fontSize = (boxHeightPt * 0.88f).coerceIn(5f, 72f)
            val renderedWidth = runCatching { (font.getStringWidth(safeText) / 1000f) * fontSize }
                .getOrDefault(boxWidthPt)
            val hScale = if (renderedWidth > 0.5f) {
                ((boxWidthPt / renderedWidth) * 100f).coerceIn(35f, 240f)
            } else 100f

            runCatching {
                contentStream.beginText()
                contentStream.setFont(font, fontSize)
                contentStream.setHorizontalScaling(hScale)
                contentStream.newLineAtOffset(boxLeftPt, baselineY)
                contentStream.showText(safeText)
                contentStream.endText()
                wroteAny = true
            }
        }
        contentStream.setRenderingMode(RenderingMode.FILL)
        return wroteAny
    }

    private fun buildFallbackLineBoxes(
        fullText: String,
        imgW: Float,
        imgH: Float
    ): List<OcrWordBox> {
        val lines = fullText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()
        val lineStep = (imgH * 0.85f) / lines.size.coerceAtLeast(1)
        val out = mutableListOf<OcrWordBox>()
        lines.forEachIndexed { lineIdx, line ->
            val words = line.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) return@forEachIndexed
            val yTop = (imgH * 0.06f) + lineIdx * lineStep
            val yBot = (yTop + (lineStep * 0.72f)).coerceAtMost(imgH * 0.96f)
            val wordSlot = (imgW * 0.88f) / words.size
            words.forEachIndexed { wIdx, w ->
                val xL = (imgW * 0.06f) + wIdx * wordSlot
                val xR = (xL + wordSlot * 0.85f).coerceAtMost(imgW * 0.96f)
                out += OcrWordBox(w, xL, yTop, xR, yBot)
            }
        }
        return out
    }

    private fun loadBestUnicodeFont(doc: PDDocument): PDFont? {
        val candidates = listOf(
            "/system/fonts/NotoSansDevanagari-Regular.ttf",
            "/system/fonts/Roboto-Regular.ttf",
            "/system/fonts/DroidSans.ttf"
        )
        for (path in candidates) {
            val f = File(path)
            if (f.exists() && f.canRead()) {
                val loaded = runCatching { PDType0Font.load(doc, f) }.getOrNull()
                if (loaded != null) return loaded
            }
        }
        return null
    }

    private fun canEncode(font: PDFont, text: String): Boolean {
        return runCatching {
            font.getStringWidth(text)
            true
        }.getOrDefault(false)
    }

    private fun sanitizeWinAnsi(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch.code in 0x20..0x7E || ch.code in 0xA0..0xFF) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Compresses an existing PDF without overwriting the original file.
     * Re-compresses embedded raster images in place so native vector text stays crisp and selectable.
     */
    suspend fun compressExistingPdf(
        context: Context,
        sourceUri: Uri,
        destFile: File,
        preset: PdfQualityPreset,
        displayName: String,
        onProgress: (PdfGenerationProgress) -> Unit = {}
    ): Result<PdfCompressionResult> = withContext(Dispatchers.IO) {
        runCatching {
            destFile.parentFile?.mkdirs()
            val tempCopy = File(context.cacheDir, "compress_src_${System.currentTimeMillis()}.pdf")
            try {
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    tempCopy.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Cannot read selected PDF file.")

                val originalBytes = tempCopy.length().coerceAtLeast(1L)
                var pageCount = 0

                PDDocument.load(tempCopy, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    if (doc.isEncrypted) {
                        throw IllegalStateException("Cannot compress a password-protected PDF without unlocking it first.")
                    }
                    pageCount = doc.numberOfPages
                    require(pageCount > 0) { "PDF has no pages to compress." }

                    var reencodedImages = 0
                    for (i in 0 until pageCount) {
                        coroutineContext.ensureActive()
                        onProgress(PdfGenerationProgress(i + 1, pageCount, "Optimizing page ${i + 1} of $pageCount…"))
                        val page = doc.getPage(i)
                        val resources = page.resources ?: continue
                        for (name in resources.xObjectNames.toList()) {
                            val xObj = runCatching { resources.getXObject(name) }.getOrNull()
                            if (xObj is PDImageXObject) {
                                val rawBmp = runCatching { xObj.image }.getOrNull() ?: continue
                                try {
                                    val scaled = scaleBitmapDownIfNeeded(rawBmp, preset.maxBitmapDimPx)
                                    try {
                                        val optimized = JPEGFactory.createFromImage(doc, scaled, preset.jpegQuality)
                                        resources.put(name, optimized)
                                        reencodedImages++
                                    } finally {
                                        if (scaled !== rawBmp && !scaled.isRecycled) scaled.recycle()
                                    }
                                } finally {
                                    if (!rawBmp.isRecycled) rawBmp.recycle()
                                }
                            }
                        }
                    }

                    // Only fall back to raster compression for purely scanned/image-only PDFs with zero selectable text
                    if (reencodedImages == 0) {
                        val extractedText = runCatching { PDFTextStripper().getText(doc).trim() }.getOrDefault("")
                        if (extractedText.isEmpty()) {
                            val renderer = PDFRenderer(doc)
                            val compressedDoc = PDDocument()
                            try {
                                val dpiScale = when (preset) {
                                    PdfQualityPreset.HIGH -> 2.0f
                                    PdfQualityPreset.BALANCED -> 1.4f
                                    PdfQualityPreset.SMALL_FILE -> 1.0f
                                }
                                for (i in 0 until pageCount) {
                                    coroutineContext.ensureActive()
                                    val bmp = renderer.renderImage(i, dpiScale, ImageType.RGB)
                                    try {
                                        val srcBox = doc.getPage(i).cropBox ?: doc.getPage(i).mediaBox ?: PDRectangle.A4
                                        val newPage = PDPage(PDRectangle(srcBox.width, srcBox.height))
                                        compressedDoc.addPage(newPage)
                                        val imgXObj = JPEGFactory.createFromImage(compressedDoc, bmp, preset.jpegQuality)
                                        PDPageContentStream(compressedDoc, newPage).use { cs ->
                                            cs.drawImage(imgXObj, 0f, 0f, srcBox.width, srcBox.height)
                                        }
                                    } finally {
                                        if (!bmp.isRecycled) bmp.recycle()
                                    }
                                }
                                compressedDoc.save(destFile)
                            } finally {
                                compressedDoc.close()
                            }
                            val finalBytes = destFile.length()
                            return@runCatching PdfCompressionResult(
                                outputFilePath = destFile.absolutePath,
                                outputUri = Uri.fromFile(destFile).toString(),
                                displayName = destFile.name,
                                originalBytes = originalBytes,
                                compressedBytes = finalBytes,
                                pageCount = pageCount
                            )
                        }
                    }

                    doc.save(destFile)
                }

                if (destFile.length() > originalBytes) {
                    tempCopy.copyTo(destFile, overwrite = true)
                }
                val compressedBytes = destFile.length()
                PdfCompressionResult(
                    outputFilePath = destFile.absolutePath,
                    outputUri = Uri.fromFile(destFile).toString(),
                    displayName = displayName,
                    originalBytes = originalBytes,
                    compressedBytes = compressedBytes,
                    pageCount = pageCount
                )
            } finally {
                tempCopy.delete()
            }
        }
    }

    private fun scaleBitmapDownIfNeeded(source: Bitmap, maxDim: Int): Bitmap {
        val w = source.width
        val h = source.height
        val curMax = max(w, h)
        if (curMax <= maxDim || curMax <= 0) {
            return if (source.config == Bitmap.Config.ARGB_8888 || source.config == Bitmap.Config.RGB_565) {
                source
            } else {
                source.copy(Bitmap.Config.RGB_565, false)
            }
        }
        val ratio = maxDim.toFloat() / curMax.toFloat()
        val newW = (w * ratio).roundToInt().coerceAtLeast(32)
        val newH = (h * ratio).roundToInt().coerceAtLeast(32)
        return Bitmap.createScaledBitmap(source, newW, newH, true)
    }
}
