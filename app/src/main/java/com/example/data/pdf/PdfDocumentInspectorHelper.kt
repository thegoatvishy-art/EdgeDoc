package com.example.data.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import com.example.util.Formatters
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDNamedDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

object PdfDocumentInspectorHelper {

    fun extractOutline(doc: PDDocument): List<PdfOutlineNode> {
        val outline = doc.documentCatalog?.documentOutline ?: return emptyList()
        val visited = HashSet<Any>()
        val idCounter = AtomicInteger(0)

        fun walk(first: PDOutlineItem?, level: Int): List<PdfOutlineNode> {
            if (first == null || level > 12) return emptyList()
            val result = mutableListOf<PdfOutlineNode>()
            var current: PDOutlineItem? = first
            while (current != null) {
                val cosObj = current.cosObject
                if (!visited.add(cosObj)) break

                val rawTitle = current.title?.trim().orEmpty()
                val pageIndex = resolveOutlinePageIndex(doc, current)
                val children = walk(current.firstChild, level + 1)
                if (rawTitle.isNotEmpty() || children.isNotEmpty()) {
                    result += PdfOutlineNode(
                        id = "toc_${idCounter.incrementAndGet()}",
                        title = rawTitle.ifEmpty { "Section" },
                        pageIndex = pageIndex,
                        level = level,
                        children = children
                    )
                }
                current = current.nextSibling
            }
            return result
        }

        return walk(outline.firstChild, 0)
    }

    private fun resolveOutlinePageIndex(doc: PDDocument, item: PDOutlineItem): Int? {
        runCatching {
            item.findDestinationPage(doc)?.let { page ->
                val idx = doc.pages.indexOf(page)
                if (idx >= 0) return idx
            }
        }
        val dest: PDDestination? = runCatching {
            item.destination ?: (item.action as? PDActionGoTo)?.destination
        }.getOrNull()
        return resolveDestinationPageIndex(doc, dest)
    }

    private fun resolveDestinationPageIndex(doc: PDDocument, rawDest: PDDestination?): Int? {
        if (rawDest == null) return null
        val resolvedDest: PDDestination? = when (rawDest) {
            is PDNamedDestination -> runCatching {
                doc.documentCatalog?.findNamedDestinationPage(rawDest)
            }.getOrNull()
            else -> rawDest
        }
        val pageDest = resolvedDest as? PDPageDestination ?: return null
        pageDest.page?.let { page ->
            val idx = doc.pages.indexOf(page)
            if (idx >= 0) return idx
        }
        val retrieved = runCatching { pageDest.retrievePageNumber() }.getOrDefault(-1)
        return retrieved.takeIf { it in 0 until doc.numberOfPages }
    }

    fun extractSinglePageTextAndWords(doc: PDDocument, pageIndex: Int): PdfPageTextContent {
        if (pageIndex !in 0 until doc.numberOfPages) {
            return PdfPageTextContent(pageIndex, "", emptyList())
        }

        return runCatching {
            val plainBuilder = StringBuilder()
            val words = mutableListOf<PdfSelectableWord>()
            val currentWordChars = StringBuilder()
            var currentWordRect: NormRect? = null
            var lineCounter = 0

            fun flushWord() {
                val wordText = currentWordChars.toString()
                val rect = currentWordRect
                if (wordText.isNotEmpty() && rect != null) {
                    words += PdfSelectableWord(
                        index = words.size,
                        text = wordText,
                        lineIndex = lineCounter,
                        rect = rect
                    )
                }
                currentWordChars.setLength(0)
                currentWordRect = null
            }

            val stripper = object : PDFTextStripper() {
                init {
                    sortByPosition = true
                }

                override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                    if (text.isNullOrEmpty()) return
                    val positions = textPositions.orEmpty()
                    for (i in text.indices) {
                        val ch = text[i]
                        plainBuilder.append(ch)
                        if (ch.isWhitespace()) {
                            flushWord()
                            continue
                        }
                        val tp = when {
                            positions.isEmpty() -> null
                            i < positions.size -> positions[i]
                            else -> positions.last()
                        }
                        val charRect = if (tp != null && tp.pageWidth > 0f && tp.pageHeight > 0f) {
                            val left = (tp.xDirAdj / tp.pageWidth).coerceIn(0f, 1f)
                            val right = ((tp.xDirAdj + tp.widthDirAdj) / tp.pageWidth).coerceIn(left, 1f)
                            val top = ((tp.yDirAdj - tp.heightDir) / tp.pageHeight).coerceIn(0f, 1f)
                            val bottom = ((tp.yDirAdj + tp.heightDir * 0.25f) / tp.pageHeight).coerceIn(top, 1f)
                            NormRect(left, top, right, bottom)
                        } else {
                            null
                        }

                        if (charRect != null) {
                            currentWordChars.append(ch)
                            val prev = currentWordRect
                            currentWordRect = if (prev == null) {
                                charRect
                            } else {
                                NormRect(
                                    left = minOf(prev.left, charRect.left),
                                    top = minOf(prev.top, charRect.top),
                                    right = maxOf(prev.right, charRect.right),
                                    bottom = maxOf(prev.bottom, charRect.bottom)
                                )
                            }
                        }
                    }
                }

                override fun writeWordSeparator() {
                    flushWord()
                    if (plainBuilder.isNotEmpty() && !plainBuilder.last().isWhitespace()) {
                        plainBuilder.append(' ')
                    }
                }

                override fun writeLineSeparator() {
                    flushWord()
                    lineCounter++
                    if (plainBuilder.isNotEmpty() && plainBuilder.last() != '\n') {
                        plainBuilder.append('\n')
                    }
                }

                override fun writeParagraphEnd() {
                    flushWord()
                    lineCounter++
                    if (!plainBuilder.endsWith("\n\n")) {
                        if (!plainBuilder.endsWith("\n")) plainBuilder.append('\n')
                        plainBuilder.append('\n')
                    }
                }
            }

            stripper.startPage = pageIndex + 1
            stripper.endPage = pageIndex + 1
            stripper.getText(doc)
            flushWord()

            val cleanedText = plainBuilder.toString()
                .replace(Regex("\n{3,}"), "\n\n")
                .trim()

            PdfPageTextContent(
                pageIndex = pageIndex,
                plainText = cleanedText,
                words = words
            )
        }.getOrElse {
            PdfPageTextContent(pageIndex, "", emptyList())
        }
    }

    fun buildSelectionFromWordIndices(
        words: List<PdfSelectableWord>,
        pageIndex: Int,
        rawStartIdx: Int,
        rawEndIdx: Int
    ): PdfTextSelection? {
        if (words.isEmpty()) return null
        val start = minOf(rawStartIdx, rawEndIdx).coerceIn(0, words.lastIndex)
        val end = maxOf(rawStartIdx, rawEndIdx).coerceIn(start, words.lastIndex)
        val slice = words.subList(start, end + 1)
        if (slice.isEmpty()) return null

        val mergedRects = mergeWordsIntoLineRects(slice)
        val text = buildSelectedText(slice)

        return PdfTextSelection(
            pageIndex = pageIndex,
            startWordIndex = start,
            endWordIndex = end,
            selectedText = text,
            mergedRects = mergedRects,
            startHandlePos = slice.first().rect,
            endHandlePos = slice.last().rect
        )
    }

    private fun buildSelectedText(slice: List<PdfSelectableWord>): String {
        val sb = StringBuilder()
        var lastLine = slice.first().lineIndex
        slice.forEachIndexed { idx, word ->
            if (idx > 0) {
                sb.append(if (word.lineIndex != lastLine) '\n' else ' ')
            }
            sb.append(word.text)
            lastLine = word.lineIndex
        }
        return sb.toString()
    }

    fun mergeWordsIntoLineRects(words: List<PdfSelectableWord>): List<NormRect> {
        if (words.isEmpty()) return emptyList()
        val merged = mutableListOf<NormRect>()
        var current: NormRect? = null
        var currentLine = words.first().lineIndex

        for (w in words) {
            val r = w.rect
            val prev = current
            if (prev == null) {
                current = r
                currentLine = w.lineIndex
            } else if (w.lineIndex == currentLine && abs(prev.top - r.top) < 0.03f) {
                current = NormRect(
                    left = minOf(prev.left, r.left),
                    top = minOf(prev.top, r.top),
                    right = maxOf(prev.right, r.right),
                    bottom = maxOf(prev.bottom, r.bottom)
                )
            } else {
                merged += prev
                current = r
                currentLine = w.lineIndex
            }
        }
        if (current != null) merged += current
        return merged
    }

    fun findNearestWordIndex(
        words: List<PdfSelectableWord>,
        normX: Float,
        normY: Float,
        maxRadius: Float = 0.09f
    ): Int? {
        if (words.isEmpty()) return null
        // Exact hit test first (with small padding)
        words.forEachIndexed { index, word ->
            val r = word.rect
            if (normX in (r.left - 0.015f)..(r.right + 0.015f) &&
                normY in (r.top - 0.015f)..(r.bottom + 0.015f)
            ) {
                return index
            }
        }
        // Fallback nearest center within maxRadius
        var bestIdx: Int? = null
        var bestDistSq = maxRadius * maxRadius
        words.forEachIndexed { index, word ->
            val r = word.rect
            val cx = ((r.left + r.right) / 2f).coerceIn(r.left, r.right)
            val cy = ((r.top + r.bottom) / 2f).coerceIn(r.top, r.bottom)
            val dx = normX - cx
            val dy = normY - cy
            val distSq = dx * dx + dy * dy
            if (distSq < bestDistSq) {
                bestDistSq = distSq
                bestIdx = index
            }
        }
        return bestIdx
    }

    fun extractPageLinks(doc: PDDocument, pageIndex: Int): List<PdfLinkAnnotationItem> {
        if (pageIndex !in 0 until doc.numberOfPages) return emptyList()
        return runCatching {
            val page = doc.getPage(pageIndex)
            val box = page.cropBox ?: page.mediaBox ?: return emptyList()
            val annotations = page.annotations ?: return emptyList()
            val results = mutableListOf<PdfLinkAnnotationItem>()

            for (ann in annotations) {
                if (ann !is PDAnnotationLink) continue
                val pdfRect = ann.rectangle ?: continue
                val normRect = pdfRectToNormalizedDisplayRect(pdfRect, box, page.rotation) ?: continue

                val target: PdfLinkTarget? = when (val action = ann.action) {
                    is PDActionURI -> {
                        val safeUri = sanitizeExternalLinkUri(action.uri)
                        safeUri?.let { PdfLinkTarget.ExternalUri(it) }
                    }
                    is PDActionGoTo -> {
                        resolveDestinationPageIndex(doc, action.destination)
                            ?.let { PdfLinkTarget.InternalPage(it) }
                    }
                    else -> {
                        val dest = runCatching { ann.destination }.getOrNull()
                        resolveDestinationPageIndex(doc, dest)
                            ?.let { PdfLinkTarget.InternalPage(it) }
                    }
                }

                if (target != null) {
                    val label = when (target) {
                        is PdfLinkTarget.InternalPage -> "Go to page ${target.pageIndex + 1}"
                        is PdfLinkTarget.ExternalUri -> target.uri
                    }
                    results += PdfLinkAnnotationItem(
                        pageIndex = pageIndex,
                        rect = normRect,
                        target = target,
                        label = label
                    )
                }
            }
            results
        }.getOrDefault(emptyList())
    }

    fun sanitizeExternalLinkUri(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.ROOT)
        return when {
            lower.startsWith("https://") || lower.startsWith("http://") || lower.startsWith("mailto:") -> trimmed
            lower.startsWith("www.") -> "https://$trimmed"
            else -> null
        }
    }

    private fun pdfRectToNormalizedDisplayRect(
        rect: PDRectangle,
        cropBox: PDRectangle,
        rotationDeg: Int
    ): NormRect? {
        val boxW = cropBox.width
        val boxH = cropBox.height
        if (boxW <= 0f || boxH <= 0f) return null

        // Unrotated relative bottom-left coordinates [0..1]
        val uLeft = ((rect.lowerLeftX - cropBox.lowerLeftX) / boxW).coerceIn(0f, 1f)
        val uRight = ((rect.upperRightX - cropBox.lowerLeftX) / boxW).coerceIn(0f, 1f)
        val uBottom = ((rect.lowerLeftY - cropBox.lowerLeftY) / boxH).coerceIn(0f, 1f)
        val uTop = ((rect.upperRightY - cropBox.lowerLeftY) / boxH).coerceIn(0f, 1f)

        val norm = ((rotationDeg % 360) + 360) % 360
        val (l, t, r, b) = when (norm) {
            90 -> listOf(uBottom, uLeft, uTop, uRight)
            180 -> listOf(1f - uRight, uBottom, 1f - uLeft, uTop)
            270 -> listOf(1f - uTop, 1f - uRight, 1f - uBottom, 1f - uLeft)
            else -> listOf(uLeft, 1f - uTop, uRight, 1f - uBottom)
        }
        val minL = minOf(l, r).coerceIn(0f, 1f)
        val maxR = maxOf(l, r).coerceIn(0f, 1f)
        val minT = minOf(t, b).coerceIn(0f, 1f)
        val maxB = maxOf(t, b).coerceIn(0f, 1f)
        if (maxR - minL <= 0.002f || maxB - minT <= 0.002f) return null
        return NormRect(minL, minT, maxR, maxB)
    }

    fun extractFileProperties(
        doc: PDDocument?,
        displayName: String,
        sizeBytes: Long,
        uriString: String,
        isEncrypted: Boolean,
        pageCount: Int,
        sourceUrl: String? = null
    ): PdfFileProperties {
        val info = runCatching { doc?.documentInformation }.getOrNull()
        val versionStr = runCatching {
            doc?.version?.takeIf { it > 0f }?.let { String.format(Locale.US, "PDF %.1f", it) }
        }.getOrNull()

        val pageDimStr = runCatching {
            val page: PDPage? = doc?.takeIf { it.numberOfPages > 0 }?.getPage(0)
            val box = page?.cropBox ?: page?.mediaBox
            if (box != null && box.width > 0f && box.height > 0f) {
                val rot = (((page?.rotation ?: 0) % 360) + 360) % 360
                val wPts = if (rot == 90 || rot == 270) box.height else box.width
                val hPts = if (rot == 90 || rot == 270) box.width else box.height
                val wMm = (wPts * 25.4f / 72f).toInt()
                val hMm = (hPts * 25.4f / 72f).toInt()
                "${wPts.toInt()} × ${hPts.toInt()} pt ($wMm × $hMm mm)"
            } else null
        }.getOrNull()

        val locationLabel = when {
            !sourceUrl.isNullOrBlank() -> sourceUrl
            uriString.startsWith("file://") -> Uri.parse(uriString).path ?: uriString
            else -> Uri.decode(uriString)
        }

        return PdfFileProperties(
            fileName = displayName,
            fileSizeFormatted = Formatters.formatBytes(sizeBytes),
            sizeBytes = sizeBytes,
            location = locationLabel,
            format = "PDF",
            pageCount = pageCount,
            pdfVersion = versionStr,
            isEncrypted = isEncrypted,
            title = info?.title?.trim()?.takeIf { it.isNotEmpty() },
            author = info?.author?.trim()?.takeIf { it.isNotEmpty() },
            subject = info?.subject?.trim()?.takeIf { it.isNotEmpty() },
            keywords = info?.keywords?.trim()?.takeIf { it.isNotEmpty() },
            creator = info?.creator?.trim()?.takeIf { it.isNotEmpty() },
            producer = info?.producer?.trim()?.takeIf { it.isNotEmpty() },
            creationDate = formatCalendar(runCatching { info?.creationDate }.getOrNull()),
            modificationDate = formatCalendar(runCatching { info?.modificationDate }.getOrNull()),
            pageDimensions = pageDimStr
        )
    }

    private fun formatCalendar(cal: Calendar?): String? {
        if (cal == null) return null
        return runCatching {
            SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault()).format(cal.time)
        }.getOrNull()
    }

    /**
     * Renders signature strokes cleanly to a transparent Bitmap and embeds it onto a local writable PDF file.
     * Used when saving an exported signed PDF copy or updating writable local files.
     */
    fun embedSignaturesIntoLocalFile(
        sourceFile: File,
        destFile: File,
        signaturesByPage: Map<Int, List<Pair<List<SignatureStroke>, Triple<NormRect, Int, Float>>>>,
        password: String? = null
    ): Boolean {
        return runCatching {
            val doc = if (!password.isNullOrEmpty()) {
                PDDocument.load(sourceFile, password)
            } else {
                PDDocument.load(sourceFile)
            }
            doc.use { pdDoc ->
                for ((pageIndex, items) in signaturesByPage) {
                    if (pageIndex !in 0 until pdDoc.numberOfPages) continue
                    val page = pdDoc.getPage(pageIndex)
                    val box = page.cropBox ?: page.mediaBox ?: continue
                    PDPageContentStream(
                        pdDoc,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    ).use { cs ->
                        for ((strokes, placement) in items) {
                            val (normRect, colorArgb, _) = placement
                            val bmpW = 600
                            val rectAspect = ((normRect.right - normRect.left) * box.width) /
                                ((normRect.bottom - normRect.top) * box.height).coerceAtLeast(1f)
                            val bmpH = (bmpW / rectAspect.coerceIn(0.3f, 5f)).toInt().coerceIn(120, 900)
                            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                            try {
                                val canvas = Canvas(bmp)
                                canvas.drawColor(AndroidColor.TRANSPARENT)
                                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                    color = colorArgb
                                    style = Paint.Style.STROKE
                                    strokeCap = Paint.Cap.ROUND
                                    strokeJoin = Paint.Join.ROUND
                                    strokeWidth = 7f
                                }
                                for (stroke in strokes) {
                                    if (stroke.points.isEmpty()) continue
                                    val path = Path()
                                    val first = stroke.points.first()
                                    path.moveTo(first.x * bmpW, first.y * bmpH)
                                    for (i in 1 until stroke.points.size) {
                                        val pt = stroke.points[i]
                                        path.lineTo(pt.x * bmpW, pt.y * bmpH)
                                    }
                                    canvas.drawPath(path, paint)
                                }
                                val xObject = LosslessFactory.createFromImage(pdDoc, bmp)
                                val pdfW = (normRect.right - normRect.left) * box.width
                                val pdfH = (normRect.bottom - normRect.top) * box.height
                                val pdfX = box.lowerLeftX + normRect.left * box.width
                                val pdfY = box.lowerLeftY + (1f - normRect.bottom) * box.height
                                cs.drawImage(xObject, pdfX, pdfY, pdfW, pdfH)
                            } finally {
                                bmp.recycle()
                            }
                        }
                    }
                }
                pdDoc.save(destFile)
            }
            true
        }.getOrDefault(false)
    }
}
