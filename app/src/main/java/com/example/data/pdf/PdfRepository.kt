package com.example.data.pdf

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import com.example.data.db.PdfDao
import com.example.data.db.PdfDocumentEntity
import com.example.data.ocr.OcrEngine
import com.example.data.ocr.OcrOutcome
import com.example.data.preferences.OcrLanguage
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

class PdfPageCache {
    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024).toInt()
    private val cacheSizeKb = (maxMemoryKb / 10).coerceIn(4096, 20480)

    private val lruCache = object : LruCache<String, Bitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, bitmap: Bitmap): Int {
            return bitmap.byteCount / 1024
        }
    }

    fun get(key: String): Bitmap? = lruCache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        if (get(key) == null) {
            lruCache.put(key, bitmap)
        }
    }

    fun evictUriKey(uriKey: String) {
        val snapshot = lruCache.snapshot().keys.filter {
            it.startsWith("${uriKey}_p") || it.startsWith("enc_${uriKey}_p")
        }
        snapshot.forEach { lruCache.remove(it) }
    }

    fun clear() {
        lruCache.evictAll()
    }
}

data class PdfWordHighlight(
    val pageIndex: Int,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float
)

data class PdfSearchMatch(
    val pageIndex: Int,
    val matchIndex: Int,
    val snippet: String,
    val highlights: List<PdfWordHighlight>
)

private data class CachedPageText(
    val text: String,
    val charBoxes: List<PdfWordHighlight?>
)

private class PdfTextSearchHelper(
    private val pageCountProvider: () -> Int,
    private val documentProvider: () -> PDDocument?,
    private val accessMutex: Mutex
) {
    private val cachedPages = ConcurrentHashMap<Int, CachedPageText>()

    suspend fun searchWord(query: String): List<PdfSearchMatch> = withContext(Dispatchers.IO) {
        val needle = query.trim()
        if (needle.isEmpty()) return@withContext emptyList()
        val totalPages = pageCountProvider()
        if (totalPages <= 0) return@withContext emptyList()

        val results = mutableListOf<PdfSearchMatch>()
        val lowerNeedle = needle.lowercase()

        for (pageIndex in 0 until totalPages) {
            val pageData = getOrExtractPageText(pageIndex) ?: continue
            val pageText = pageData.text
            if (pageText.isEmpty()) continue
            val lowerPage = pageText.lowercase()

            var searchFrom = 0
            while (searchFrom < lowerPage.length) {
                val foundIdx = lowerPage.indexOf(lowerNeedle, startIndex = searchFrom)
                if (foundIdx < 0) break

                val endIdx = (foundIdx + needle.length).coerceAtMost(pageText.length)
                val snippetStart = (foundIdx - 24).coerceAtLeast(0)
                val snippetEnd = (endIdx + 28).coerceAtMost(pageText.length)
                val snippet = pageText.substring(snippetStart, snippetEnd)
                    .replace('\n', ' ')
                    .replace('\r', ' ')
                    .trim()

                val highlights = buildMergedHighlights(pageIndex, pageData.charBoxes, foundIdx, endIdx)
                results += PdfSearchMatch(
                    pageIndex = pageIndex,
                    matchIndex = results.size,
                    snippet = snippet,
                    highlights = highlights
                )
                searchFrom = endIdx.coerceAtLeast(foundIdx + 1)
            }
        }
        results
    }

    private suspend fun getOrExtractPageText(pageIndex: Int): CachedPageText? {
        cachedPages[pageIndex]?.let { return it }
        return accessMutex.withLock {
            cachedPages[pageIndex]?.let { return@withLock it }
            val doc = documentProvider() ?: return@withLock null
            if (pageIndex !in 0 until doc.numberOfPages) return@withLock null

            val extracted = runCatching {
                val builder = StringBuilder()
                val boxes = ArrayList<PdfWordHighlight?>()

                val stripper = object : PDFTextStripper() {
                    override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                        if (text.isNullOrEmpty()) return
                        val positions = textPositions.orEmpty()
                        for (i in text.indices) {
                            val ch = text[i]
                            builder.append(ch)
                            val tp = when {
                                positions.isEmpty() -> null
                                i < positions.size -> positions[i]
                                else -> positions.last()
                            }
                            if (tp != null && tp.pageWidth > 0f && tp.pageHeight > 0f) {
                                val left = (tp.xDirAdj / tp.pageWidth).coerceIn(0f, 1f)
                                val right = ((tp.xDirAdj + tp.widthDirAdj) / tp.pageWidth).coerceIn(left, 1f)
                                val top = ((tp.yDirAdj - tp.heightDir) / tp.pageHeight).coerceIn(0f, 1f)
                                val bottom = ((tp.yDirAdj + tp.heightDir * 0.25f) / tp.pageHeight).coerceIn(top, 1f)
                                boxes.add(PdfWordHighlight(pageIndex, left, top, right, bottom))
                            } else {
                                boxes.add(null)
                            }
                        }
                    }

                    override fun writeWordSeparator() {
                        builder.append(' ')
                        boxes.add(null)
                    }

                    override fun writeLineSeparator() {
                        builder.append('\n')
                        boxes.add(null)
                    }
                }
                stripper.startPage = pageIndex + 1
                stripper.endPage = pageIndex + 1
                stripper.getText(doc)
                CachedPageText(builder.toString(), boxes)
            }.getOrNull()

            if (extracted != null) {
                cachedPages[pageIndex] = extracted
            }
            extracted
        }
    }

    private fun buildMergedHighlights(
        pageIndex: Int,
        charBoxes: List<PdfWordHighlight?>,
        startIdx: Int,
        endIdx: Int
    ): List<PdfWordHighlight> {
        val merged = mutableListOf<PdfWordHighlight>()
        var current: PdfWordHighlight? = null

        for (i in startIdx until endIdx.coerceAtMost(charBoxes.size)) {
            val box = charBoxes[i] ?: continue
            val prev = current
            if (prev == null) {
                current = box
            } else if (kotlin.math.abs(prev.topNorm - box.topNorm) < 0.025f) {
                current = PdfWordHighlight(
                    pageIndex = pageIndex,
                    leftNorm = minOf(prev.leftNorm, box.leftNorm),
                    topNorm = minOf(prev.topNorm, box.topNorm),
                    rightNorm = maxOf(prev.rightNorm, box.rightNorm),
                    bottomNorm = maxOf(prev.bottomNorm, box.bottomNorm)
                )
            } else {
                merged += prev
                current = box
            }
        }
        if (current != null) merged += current
        return merged
    }
    suspend fun getOutline(): List<PdfOutlineNode> = withContext(Dispatchers.IO) {
        accessMutex.withLock {
            val doc = documentProvider() ?: return@withLock emptyList()
            PdfDocumentInspectorHelper.extractOutline(doc)
        }
    }

    suspend fun getPageLinks(pageIndex: Int): List<PdfLinkAnnotationItem> = withContext(Dispatchers.IO) {
        accessMutex.withLock {
            val doc = documentProvider() ?: return@withLock emptyList()
            PdfDocumentInspectorHelper.extractPageLinks(doc, pageIndex)
        }
    }

    suspend fun getSinglePageTextContent(pageIndex: Int): PdfPageTextContent = withContext(Dispatchers.IO) {
        accessMutex.withLock {
            val doc = documentProvider()
                ?: return@withLock PdfPageTextContent(pageIndex, "", emptyList())
            PdfDocumentInspectorHelper.extractSinglePageTextAndWords(doc, pageIndex)
        }
    }

    suspend fun <T> withDocumentLock(block: (PDDocument?) -> T): T = withContext(Dispatchers.IO) {
        accessMutex.withLock {
            block(documentProvider())
        }
    }
}

interface PdfReaderSession {
    val pageCount: Int
    val isEncryptedSession: Boolean
    suspend fun getPageAspectRatio(pageIndex: Int): Float
    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap?
    suspend fun searchWord(query: String): List<PdfSearchMatch>
    suspend fun getOutline(): List<PdfOutlineNode>
    suspend fun getPageTextContent(pageIndex: Int, allowOcrFallback: Boolean = false): PdfPageTextContent
    suspend fun getPageLinks(pageIndex: Int): List<PdfLinkAnnotationItem>
    suspend fun getFileProperties(
        displayName: String,
        sizeBytes: Long,
        uriString: String,
        isEncrypted: Boolean,
        sourceUrl: String? = null
    ): PdfFileProperties
    suspend fun closeSafely() {
        close()
    }
    fun close()
}

class NativePdfReaderSession(
    private val context: Context,
    private val uri: Uri,
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    private val pageCache: PdfPageCache,
    private val uriKey: String,
    private val ocrEngine: OcrEngine? = null
) : PdfReaderSession {
    private val renderMutex = Mutex()
    private val textMutex = Mutex()
    @Volatile
    private var isClosed = false
    private var textDoc: PDDocument? = null
    private var textDocAttempted = false
    private val outlineCache = Mutex()
    private var cachedOutline: List<PdfOutlineNode>? = null
    private val linksCache = ConcurrentHashMap<Int, List<PdfLinkAnnotationItem>>()
    private val pageTextCache = ConcurrentHashMap<Int, PdfPageTextContent>()

    private val searchHelper = PdfTextSearchHelper(
        pageCountProvider = { if (isClosed) 0 else renderer.pageCount },
        documentProvider = {
            if (isClosed) return@PdfTextSearchHelper null
            if (!textDocAttempted) {
                textDocAttempted = true
                textDoc = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly())
                    }
                }.getOrNull()
            }
            if (isClosed) null else textDoc
        },
        accessMutex = textMutex
    )

    override val pageCount: Int get() = if (isClosed) 0 else runCatching { renderer.pageCount }.getOrDefault(0)
    override val isEncryptedSession: Boolean get() = false

    override suspend fun getPageAspectRatio(pageIndex: Int): Float = withContext(Dispatchers.IO) {
        if (isClosed) return@withContext 0.707f
        renderMutex.withLock {
            if (isClosed) return@withLock 0.707f
            runCatching {
                if (pageIndex !in 0 until renderer.pageCount) return@runCatching 0.707f
                renderer.openPage(pageIndex).use { page ->
                    if (page.height > 0) page.width.toFloat() / page.height.toFloat() else 0.707f
                }
            }.getOrDefault(0.707f)
        }
    }

    override suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (isClosed) return@withContext null
        val safeWidth = targetWidthPx.coerceIn(320, 2200)
        val cacheKey = "${uriKey}_p${pageIndex}_w${safeWidth}"
        pageCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        renderMutex.withLock {
            if (isClosed || pageIndex !in 0 until renderer.pageCount) return@withLock null
            pageCache.get(cacheKey)?.let { cached ->
                if (!cached.isRecycled) return@withLock cached
            }
            runCatching {
                renderer.openPage(pageIndex).use { page ->
                    val aspect = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.414f
                    val targetHeight = (safeWidth * aspect).toInt().coerceIn(320, 3200)
                    val bitmap = Bitmap.createBitmap(safeWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    pageCache.put(cacheKey, bitmap)
                    bitmap
                }
            }.getOrNull()
        }
    }

    override suspend fun searchWord(query: String): List<PdfSearchMatch> {
        return searchHelper.searchWord(query)
    }

    override suspend fun getOutline(): List<PdfOutlineNode> {
        return outlineCache.withLock {
            cachedOutline ?: searchHelper.getOutline().also { cachedOutline = it }
        }
    }

    override suspend fun getPageTextContent(pageIndex: Int, allowOcrFallback: Boolean): PdfPageTextContent {
        val existing = pageTextCache[pageIndex]
        if (existing != null && (existing.plainText.isNotBlank() || !allowOcrFallback || existing.isOcrFallback)) {
            return existing
        }
        val base = existing ?: searchHelper.getSinglePageTextContent(pageIndex).also {
            pageTextCache[pageIndex] = it
        }
        if (base.plainText.isNotBlank() || !allowOcrFallback || ocrEngine == null) {
            return base
        }
        val bmp = renderPage(pageIndex, 1400) ?: return base
        return when (val outcome = ocrEngine.recognizeBitmap(bmp, OcrLanguage.AUTO)) {
            is OcrOutcome.Success -> {
                val ocrContent = base.copy(
                    plainText = outcome.text,
                    isOcrFallback = true,
                    ocrUnavailableReason = null
                )
                pageTextCache[pageIndex] = ocrContent
                ocrContent
            }
            is OcrOutcome.MissingModel -> base.copy(ocrUnavailableReason = outcome.message)
            is OcrOutcome.EmptyResult -> base.copy(ocrUnavailableReason = outcome.message)
            is OcrOutcome.Error -> base.copy(ocrUnavailableReason = outcome.message)
        }
    }

    override suspend fun getPageLinks(pageIndex: Int): List<PdfLinkAnnotationItem> {
        linksCache[pageIndex]?.let { return it }
        return searchHelper.getPageLinks(pageIndex).also { linksCache[pageIndex] = it }
    }

    override suspend fun getFileProperties(
        displayName: String,
        sizeBytes: Long,
        uriString: String,
        isEncrypted: Boolean,
        sourceUrl: String?
    ): PdfFileProperties {
        return searchHelper.withDocumentLock { doc ->
            PdfDocumentInspectorHelper.extractFileProperties(
                doc = doc,
                displayName = displayName,
                sizeBytes = sizeBytes,
                uriString = uriString,
                isEncrypted = isEncrypted,
                pageCount = pageCount,
                sourceUrl = sourceUrl
            )
        }
    }

    override suspend fun closeSafely() {
        isClosed = true
        withContext(Dispatchers.IO) {
            textMutex.withLock {
                runCatching { textDoc?.close() }
                textDoc = null
            }
            renderMutex.withLock {
                runCatching { renderer.close() }
                runCatching { pfd.close() }
            }
        }
    }

    override fun close() {
        isClosed = true
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            textMutex.withLock {
                runCatching { textDoc?.close() }
                textDoc = null
            }
            renderMutex.withLock {
                runCatching { renderer.close() }
                runCatching { pfd.close() }
            }
        }
    }
}

class EncryptedPdfReaderSession(
    private val document: PDDocument,
    private val pageCache: PdfPageCache,
    private val uriKey: String,
    private val ocrEngine: OcrEngine? = null
) : PdfReaderSession {
    private val renderMutex = Mutex()
    @Volatile
    private var isClosed = false
    private val cachedTotalPages = document.numberOfPages
    private val pdfRenderer = PDFRenderer(document)
    private val outlineCache = Mutex()
    private var cachedOutline: List<PdfOutlineNode>? = null
    private val linksCache = ConcurrentHashMap<Int, List<PdfLinkAnnotationItem>>()
    private val pageTextCache = ConcurrentHashMap<Int, PdfPageTextContent>()

    private val searchHelper = PdfTextSearchHelper(
        pageCountProvider = { if (isClosed) 0 else cachedTotalPages },
        documentProvider = { if (isClosed) null else document },
        accessMutex = renderMutex
    )

    override val pageCount: Int get() = cachedTotalPages
    override val isEncryptedSession: Boolean get() = true

    override suspend fun getPageAspectRatio(pageIndex: Int): Float = withContext(Dispatchers.IO) {
        if (isClosed) return@withContext 0.707f
        renderMutex.withLock {
            if (isClosed || pageIndex !in 0 until cachedTotalPages) return@withLock 0.707f
            runCatching {
                val page = document.getPage(pageIndex)
                val box = page.cropBox ?: page.mediaBox ?: return@runCatching 0.707f
                val rotation = ((page.rotation % 360) + 360) % 360
                val w = if (rotation == 90 || rotation == 270) box.height else box.width
                val h = if (rotation == 90 || rotation == 270) box.width else box.height
                if (h > 0f) w / h else 0.707f
            }.getOrDefault(0.707f)
        }
    }

    override suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (isClosed || pageIndex !in 0 until cachedTotalPages) return@withContext null
        val safeWidth = targetWidthPx.coerceIn(320, 2200)
        val cacheKey = "enc_${uriKey}_p${pageIndex}_w${safeWidth}"
        pageCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        renderMutex.withLock {
            if (isClosed) return@withLock null
            pageCache.get(cacheKey)?.let { cached ->
                if (!cached.isRecycled) return@withLock cached
            }
            runCatching {
                val page = document.getPage(pageIndex)
                val box = page.cropBox ?: page.mediaBox
                val rotation = ((page.rotation % 360) + 360) % 360
                val pageWidthPts = if (box != null) {
                    if (rotation == 90 || rotation == 270) box.height else box.width
                } else {
                    595f
                }
                val scale = (safeWidth.toFloat() / pageWidthPts.coerceAtLeast(100f)).coerceIn(0.5f, 4.0f)
                val bitmap = pdfRenderer.renderImage(pageIndex, scale, ImageType.RGB)
                pageCache.put(cacheKey, bitmap)
                bitmap
            }.getOrNull()
        }
    }

    override suspend fun searchWord(query: String): List<PdfSearchMatch> {
        return searchHelper.searchWord(query)
    }

    override suspend fun getOutline(): List<PdfOutlineNode> {
        return outlineCache.withLock {
            cachedOutline ?: searchHelper.getOutline().also { cachedOutline = it }
        }
    }

    override suspend fun getPageTextContent(pageIndex: Int, allowOcrFallback: Boolean): PdfPageTextContent {
        val existing = pageTextCache[pageIndex]
        if (existing != null && (existing.plainText.isNotBlank() || !allowOcrFallback || existing.isOcrFallback)) {
            return existing
        }
        val base = existing ?: searchHelper.getSinglePageTextContent(pageIndex).also {
            pageTextCache[pageIndex] = it
        }
        if (base.plainText.isNotBlank() || !allowOcrFallback || ocrEngine == null) {
            return base
        }
        val bmp = renderPage(pageIndex, 1400) ?: return base
        return when (val outcome = ocrEngine.recognizeBitmap(bmp, OcrLanguage.AUTO)) {
            is OcrOutcome.Success -> {
                val ocrContent = base.copy(
                    plainText = outcome.text,
                    isOcrFallback = true,
                    ocrUnavailableReason = null
                )
                pageTextCache[pageIndex] = ocrContent
                ocrContent
            }
            is OcrOutcome.MissingModel -> base.copy(ocrUnavailableReason = outcome.message)
            is OcrOutcome.EmptyResult -> base.copy(ocrUnavailableReason = outcome.message)
            is OcrOutcome.Error -> base.copy(ocrUnavailableReason = outcome.message)
        }
    }

    override suspend fun getPageLinks(pageIndex: Int): List<PdfLinkAnnotationItem> {
        linksCache[pageIndex]?.let { return it }
        return searchHelper.getPageLinks(pageIndex).also { linksCache[pageIndex] = it }
    }

    override suspend fun getFileProperties(
        displayName: String,
        sizeBytes: Long,
        uriString: String,
        isEncrypted: Boolean,
        sourceUrl: String?
    ): PdfFileProperties {
        return searchHelper.withDocumentLock { doc ->
            PdfDocumentInspectorHelper.extractFileProperties(
                doc = doc,
                displayName = displayName,
                sizeBytes = sizeBytes,
                uriString = uriString,
                isEncrypted = isEncrypted,
                pageCount = pageCount,
                sourceUrl = sourceUrl
            )
        }
    }

    override suspend fun closeSafely() {
        isClosed = true
        withContext(Dispatchers.IO) {
            renderMutex.withLock {
                runCatching { document.close() }
            }
        }
    }

    override fun close() {
        isClosed = true
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            renderMutex.withLock {
                runCatching { document.close() }
            }
        }
    }
}

sealed interface OpenPdfResult {
    data class Opened(val session: PdfReaderSession) : OpenPdfResult
    data class PasswordRequired(val errorMessage: String? = null) : OpenPdfResult
    data class Failure(val message: String) : OpenPdfResult
}

data class PdfInspectResult(
    val pageCount: Int,
    val thumbnailPath: String?,
    val isEncrypted: Boolean
)

class PdfRepository(
    private val context: Context,
    private val pdfDao: PdfDao,
    val pageCache: PdfPageCache,
    private val ocrEngine: OcrEngine? = null
) {
    private val thumbMutex = Mutex()
    private val pendingUnlockedSessions = ConcurrentHashMap<String, PdfReaderSession>()
    private val thumbsDir: File by lazy {
        File(context.cacheDir, "pdf_thumbs").apply { mkdirs() }
    }

    init {
        runCatching { PDFBoxResourceLoader.init(context.applicationContext) }
    }

    fun observeAllPdfs(): Flow<List<PdfDocumentEntity>> = pdfDao.observeAll()

    fun observeRecentPdfs(): Flow<List<PdfDocumentEntity>> = pdfDao.observeRecent()

    fun searchPdfs(query: String): Flow<List<PdfDocumentEntity>> = pdfDao.searchByName(query)

    suspend fun getPdfByUri(uri: String): PdfDocumentEntity? = pdfDao.getByUri(uri)

    /**
     * Scans accessible PDFs from MediaStore and validates any existing persisted SAF entries.
     * Detects password-protected PDFs safely without failing on encrypted files.
     */
    suspend fun scanAccessiblePdfs(): Int = withContext(Dispatchers.IO) {
        var foundCount = 0
        val resolver = context.contentResolver

        // 1. Validate existing entries in Room
        val existing = pdfDao.getAllSnapshot()
        for (doc in existing) {
            val uri = Uri.parse(doc.uri)
            val accessible = runCatching {
                resolver.openFileDescriptor(uri, "r")?.use { true } ?: false
            }.getOrDefault(false)

            if (!accessible) {
                pdfDao.deleteByUri(doc.uri)
            } else if (!doc.isEncrypted && (doc.thumbnailPath == null || !File(doc.thumbnailPath).exists() || doc.pageCount <= 0)) {
                val inspected = inspectPdf(uri)
                pdfDao.updateMetadata(
                    uri = doc.uri,
                    thumbnailPath = inspected.thumbnailPath ?: doc.thumbnailPath,
                    pageCount = inspected.pageCount,
                    isEncrypted = inspected.isEncrypted
                )
            }
        }

        // 2. Query MediaStore.Files for accessible PDFs without broad storage permissions
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }

        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED
        )
        val selection = "${MediaStore.Files.FileColumns.MIME_TYPE} = ?"
        val selectionArgs = arrayOf("application/pdf")
        val sortOrder = "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"

        runCatching {
            resolver.query(collection, projection, selection, selectionArgs, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: "Document.pdf"
                    val size = cursor.getLong(sizeCol)
                    val modSeconds = cursor.getLong(modCol)
                    val contentUri = ContentUris.withAppendedId(collection, id)
                    val uriStr = contentUri.toString()

                    val canOpen = runCatching {
                        resolver.openFileDescriptor(contentUri, "r")?.use { true } ?: false
                    }.getOrDefault(false)

                    if (canOpen) {
                        foundCount++
                        val existingDoc = pdfDao.getByUri(uriStr)
                        if (existingDoc == null) {
                            val inspected = inspectPdf(contentUri)
                            pdfDao.insertIgnore(
                                PdfDocumentEntity(
                                    uri = uriStr,
                                    displayName = name,
                                    sizeBytes = size,
                                    lastModified = modSeconds * 1000L,
                                    pageCount = inspected.pageCount,
                                    thumbnailPath = inspected.thumbnailPath,
                                    isEncrypted = inspected.isEncrypted
                                )
                            )
                        }
                    }
                }
            }
        }

        foundCount
    }

    /**
     * Imports/registers a user-selected PDF from Storage Access Framework and takes persistable read access.
     * Supports both normal and password-protected PDFs.
     */
    suspend fun registerPickedPdf(uri: Uri): Result<PdfDocumentEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            runCatching {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            var displayName = uri.lastPathSegment ?: "Document.pdf"
            var sizeBytes = 0L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                    if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
                }
            }

            val inspected = inspectPdf(uri)
            if (inspected.pageCount <= 0 && !inspected.isEncrypted) {
                throw IllegalStateException("Cannot render PDF. The file may be corrupted or unsupported.")
            }

            val existing = pdfDao.getByUri(uri.toString())
            val entity = PdfDocumentEntity(
                uri = uri.toString(),
                displayName = displayName,
                sizeBytes = sizeBytes,
                lastModified = System.currentTimeMillis(),
                pageCount = inspected.pageCount,
                lastOpenedAt = existing?.lastOpenedAt ?: if (inspected.isEncrypted) 0L else System.currentTimeMillis(),
                lastReadPage = existing?.lastReadPage ?: 0,
                thumbnailPath = inspected.thumbnailPath ?: existing?.thumbnailPath,
                isEncrypted = inspected.isEncrypted
            )
            pdfDao.upsert(entity)
            entity
        }
    }

    /**
     * Validates a password against an encrypted PDF and stages the unlocked session for immediate reader handoff.
     * Wipes the input CharArray immediately after load attempt.
     */
    suspend fun validateAndStageUnlock(uriString: String, passwordChars: CharArray): OpenPdfResult {
        val result = openReaderSession(uriString, passwordChars)
        if (result is OpenPdfResult.Opened) {
            pendingUnlockedSessions.put(uriString, result.session)?.close()
        }
        return result
    }

    suspend fun openReaderSession(
        uriString: String,
        passwordChars: CharArray? = null
    ): OpenPdfResult = withContext(Dispatchers.IO) {
        // Consume any staged session unlocked via the entry password dialog
        if (passwordChars == null) {
            pendingUnlockedSessions.remove(uriString)?.let { staged ->
                return@withContext OpenPdfResult.Opened(staged)
            }
        }

        val uri = Uri.parse(uriString)

        if (passwordChars == null) {
            // Fast path: try Android's native PdfRenderer for normal PDFs
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                ?: return@withContext OpenPdfResult.Failure("Unable to open PDF file descriptor.")
            try {
                val renderer = PdfRenderer(pfd)
                if (renderer.pageCount <= 0) {
                    renderer.close()
                    pfd.close()
                    return@withContext OpenPdfResult.Failure("PDF document contains no readable pages.")
                }
                pdfDao.updateEncrypted(uriString, false)
                pdfDao.markOpened(uriString, System.currentTimeMillis(), renderer.pageCount)
                return@withContext OpenPdfResult.Opened(
                    NativePdfReaderSession(
                        context = context,
                        uri = uri,
                        pfd = pfd,
                        renderer = renderer,
                        pageCache = pageCache,
                        uriKey = uriString.hashCode().toString(),
                        ocrEngine = ocrEngine
                    )
                )
            } catch (_: SecurityException) {
                runCatching { pfd.close() }
                // Confirm whether user password is required via PDFBox
                return@withContext tryOpenWithPdfBox(uriString, uri, charArrayOf(), isInitialProbe = true)
            } catch (e: Throwable) {
                runCatching { pfd.close() }
                // Fallback probe with PDFBox in case PdfRenderer rejected an encrypted stream with IOException
                val probe = tryOpenWithPdfBox(uriString, uri, charArrayOf(), isInitialProbe = true)
                return@withContext if (probe is OpenPdfResult.PasswordRequired) {
                    probe
                } else if (probe is OpenPdfResult.Opened) {
                    probe
                } else {
                    OpenPdfResult.Failure(e.message ?: "Unable to render PDF document.")
                }
            }
        } else {
            return@withContext tryOpenWithPdfBox(uriString, uri, passwordChars, isInitialProbe = false)
        }
    }

    private suspend fun tryOpenWithPdfBox(
        uriString: String,
        uri: Uri,
        passwordChars: CharArray,
        isInitialProbe: Boolean
    ): OpenPdfResult {
        val passwordStr = if (passwordChars.isEmpty()) "" else String(passwordChars)
        return try {
            val doc = context.contentResolver.openInputStream(uri)?.use { stream ->
                if (passwordStr.isEmpty()) {
                    PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly())
                } else {
                    PDDocument.load(stream, passwordStr, MemoryUsageSetting.setupTempFileOnly())
                }
            } ?: return OpenPdfResult.Failure("Unable to open PDF input stream.")

            if (doc.numberOfPages <= 0) {
                runCatching { doc.close() }
                return OpenPdfResult.Failure("PDF document contains no readable pages.")
            }

            if (isInitialProbe) {
                // Opened without user password (owner-only restriction or normal PDF)
                pdfDao.updateEncrypted(uriString, false)
            }
            pdfDao.markOpened(uriString, System.currentTimeMillis(), doc.numberOfPages)
            OpenPdfResult.Opened(
                EncryptedPdfReaderSession(
                    document = doc,
                    pageCache = pageCache,
                    uriKey = uriString.hashCode().toString(),
                    ocrEngine = ocrEngine
                )
            )
        } catch (_: InvalidPasswordException) {
            pdfDao.updateEncrypted(uriString, true)
            if (isInitialProbe) {
                OpenPdfResult.PasswordRequired(errorMessage = null)
            } else {
                OpenPdfResult.PasswordRequired(errorMessage = "Incorrect password. Please try again.")
            }
        } catch (e: Throwable) {
            OpenPdfResult.Failure(e.message ?: "Unable to open PDF document.")
        } finally {
            // Immediately wipe sensitive password characters from memory
            passwordChars.fill('\u0000')
        }
    }

    suspend fun updateReadingPosition(uriString: String, pageIndex: Int) {
        withContext(Dispatchers.IO) {
            pdfDao.updateReadingPosition(uriString, pageIndex)
        }
    }

    suspend fun inspectPdf(uri: Uri): PdfInspectResult = thumbMutex.withLock {
        val nativeAttempt = runCatching {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                ?: return@runCatching PdfInspectResult(0, null, false)
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val count = renderer.pageCount
                    if (count <= 0) return@use PdfInspectResult(0, null, false)
                    val thumbFile = File(thumbsDir, "thumb_${uri.toString().hashCode()}.png")
                    if (!thumbFile.exists() || thumbFile.length() == 0L) {
                        renderer.openPage(0).use { page ->
                            val targetW = 200
                            val ratio = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.4f
                            val targetH = (targetW * ratio).toInt().coerceIn(180, 340)
                            val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            try {
                                Canvas(bmp).drawColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                FileOutputStream(thumbFile).use { out ->
                                    bmp.compress(Bitmap.CompressFormat.PNG, 85, out)
                                }
                            } finally {
                                bmp.recycle()
                            }
                        }
                    }
                    PdfInspectResult(count, thumbFile.absolutePath, isEncrypted = false)
                }
            }
        }

        if (nativeAttempt.isSuccess) {
            return@withLock nativeAttempt.getOrThrow()
        }

        // Fallback / encryption check via PDFBox without bypassing passwords
        return@withLock runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    val count = doc.numberOfPages
                    PdfInspectResult(count, null, isEncrypted = false)
                }
            } ?: PdfInspectResult(0, null, false)
        }.getOrElse { err ->
            if (err is InvalidPasswordException) {
                PdfInspectResult(0, null, isEncrypted = true)
            } else {
                PdfInspectResult(0, null, false)
            }
        }
    }

    fun evictDocumentCache(uriString: String) {
        pageCache.evictUriKey(uriString.hashCode().toString())
        val thumbFile = File(thumbsDir, "thumb_${uriString.hashCode()}.png")
        if (thumbFile.exists()) {
            thumbFile.delete()
        }
    }

    suspend fun refreshDocumentMetadata(uriString: String): PdfDocumentEntity? = withContext(Dispatchers.IO) {
        val uri = Uri.parse(uriString)
        val existing = pdfDao.getByUri(uriString) ?: return@withContext null
        val resolver = context.contentResolver
        var updatedSize = existing.sizeBytes
        var updatedMod = existing.lastModified

        if (uri.scheme == "file" && uri.path != null) {
            val file = File(uri.path!!)
            if (file.exists()) {
                updatedSize = file.length()
                updatedMod = file.lastModified()
            }
        } else {
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0) {
                        val queriedSize = cursor.getLong(sizeIdx)
                        if (queriedSize > 0L) updatedSize = queriedSize
                    }
                }
            }
        }

        val inspected = inspectPdf(uri)
        val refreshed = existing.copy(
            sizeBytes = updatedSize,
            lastModified = updatedMod,
            pageCount = if (inspected.pageCount > 0) inspected.pageCount else existing.pageCount,
            thumbnailPath = inspected.thumbnailPath ?: existing.thumbnailPath,
            isEncrypted = inspected.isEncrypted
        )
        pdfDao.upsert(refreshed)
        refreshed
    }

    fun clearTemporaryCache(): Long {
        pageCache.clear()
        var freed = 0L
        thumbsDir.listFiles()?.forEach { file ->
            freed += file.length()
            file.delete()
        }
        return freed
    }
}
