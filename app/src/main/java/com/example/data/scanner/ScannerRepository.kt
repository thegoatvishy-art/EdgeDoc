package com.example.data.scanner

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.data.db.PdfDao
import com.example.data.db.PdfDocumentEntity
import com.example.data.db.ScannedDocumentDao
import com.example.data.db.ScannedDocumentEntity
import com.example.data.ocr.OcrEngine
import com.example.data.ocr.OcrOutcome
import com.example.data.preferences.OcrLanguage
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class ScannerRepository(
    private val context: Context,
    private val scannedDocumentDao: ScannedDocumentDao,
    private val pdfDao: PdfDao,
    private val ocrEngine: OcrEngine
) {
    private val scannedPdfsDir: File by lazy {
        File(context.filesDir, "scanned_pdfs").apply { mkdirs() }
    }
    private val workspaceDir: File by lazy {
        File(context.filesDir, "scanner_workspace").apply { mkdirs() }
    }

    fun observeScannedDocuments(): Flow<List<ScannedDocumentEntity>> = scannedDocumentDao.observeAll()

    fun createWorkspaceFile(prefix: String = "scan_page", extension: String = "jpg"): File {
        workspaceDir.mkdirs()
        return File(workspaceDir, "${prefix}_${UUID.randomUUID().toString().take(8)}.$extension")
    }

    fun createDefaultDocumentName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "EdgeDoc_Scan_$stamp.pdf"
    }

    suspend fun importImageUriToPage(uri: Uri): Result<ScannedPage> = withContext(Dispatchers.IO) {
        val destFile = createWorkspaceFile("img")
        DocumentImageProcessor.copyUriToWorkspaceFile(context, uri, destFile).map { (file, aspect) ->
            val sampled = DocumentImageProcessor.decodeSampledBitmapFromFile(file.absolutePath, 420)
            val quad = if (sampled != null) {
                try {
                    DocumentImageProcessor.detectDocumentQuad(sampled)
                } finally {
                    if (!sampled.isRecycled) sampled.recycle()
                }
            } else {
                DocumentQuad.DEFAULT_INSET
            }
            ScannedPage(
                sourceFilePath = file.absolutePath,
                quad = quad,
                rotationDegrees = 0,
                filter = DocumentFilter.AUTO_ENHANCE,
                aspectRatio = aspect
            )
        }
    }

    /**
     * Imports pages of an existing unencrypted PDF into the Scanner workspace as editable page images,
     * capped safely for low-memory stability.
     */
    suspend fun importExistingPdfPages(uri: Uri, maxPagesToImport: Int = 24): Result<List<ScannedPage>> = withContext(Dispatchers.IO) {
        runCatching {
            val pages = mutableListOf<ScannedPage>()
            context.contentResolver.openInputStream(uri)?.use { stream ->
                PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    if (doc.isEncrypted) {
                        throw IllegalStateException("Password-protected PDFs cannot be imported directly into Scanner.")
                    }
                    val count = doc.numberOfPages.coerceAtMost(maxPagesToImport)
                    val renderer = PDFRenderer(doc)
                    for (i in 0 until count) {
                        val bmp = renderer.renderImage(i, 1.8f, ImageType.RGB)
                        val dest = createWorkspaceFile("pdf_p${i + 1}")
                        try {
                            FileOutputStream(dest).use { out ->
                                bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
                            }
                            val aspect = if (bmp.height > 0) bmp.width.toFloat() / bmp.height.toFloat() else 0.75f
                            pages += ScannedPage(
                                sourceFilePath = dest.absolutePath,
                                quad = DocumentQuad.FULL,
                                rotationDegrees = 0,
                                filter = DocumentFilter.ORIGINAL,
                                aspectRatio = aspect
                            )
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                    }
                }
            } ?: throw IllegalStateException("Unable to read selected PDF.")
            if (pages.isEmpty()) throw IllegalStateException("No readable pages found in PDF.")
            pages
        }
    }

    suspend fun recognizePageText(
        page: ScannedPage,
        language: OcrLanguage
    ): OcrOutcome = withContext(Dispatchers.IO) {
        val bmp = DocumentImageProcessor.renderProcessedPageBitmap(page, maxDimensionPx = 1800)
            ?: return@withContext OcrOutcome.Error("Unable to render scanned page for OCR.")
        try {
            ocrEngine.recognizeBitmap(bmp, language, enhanceContrast = false)
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    suspend fun exportPagesToPdf(
        pages: List<ScannedPage>,
        options: PdfCreationOptions,
        desiredName: String,
        onProgress: (PdfGenerationProgress) -> Unit
    ): Result<ScannedDocumentEntity> = withContext(Dispatchers.IO) {
        val cleanName = sanitizePdfFilename(desiredName)
        val outFile = uniqueFileInDir(scannedPdfsDir, cleanName)
        val result = ScannerPdfGenerator.generatePdf(
            context = context,
            pages = pages,
            options = options,
            destFile = outFile,
            ocrEngine = ocrEngine,
            onProgress = onProgress
        )
        result.map { generated ->
            val fileUri = Uri.fromFile(generated.file).toString()
            val now = System.currentTimeMillis()
            val thumbPath = renderFirstPageThumbnail(pages.first())
            pdfDao.upsert(
                PdfDocumentEntity(
                    uri = fileUri,
                    displayName = generated.file.name,
                    sizeBytes = generated.sizeBytes,
                    lastModified = now,
                    pageCount = generated.pageCount,
                    lastOpenedAt = now,
                    lastReadPage = 0,
                    thumbnailPath = thumbPath,
                    isEncrypted = false
                )
            )
            val entity = ScannedDocumentEntity(
                pdfUri = fileUri,
                displayName = generated.file.name,
                pageCount = generated.pageCount,
                sizeBytes = generated.sizeBytes,
                hasOcrTextLayer = generated.hasOcrTextLayer,
                ocrTextSummary = generated.ocrSummaryText.take(600),
                thumbnailPath = thumbPath,
                createdAt = now,
                updatedAt = now
            )
            val rowId = scannedDocumentDao.upsert(entity)
            entity.copy(id = rowId)
        }
    }

    suspend fun compressPdfDocument(
        sourceUri: Uri,
        sourceDisplayName: String,
        preset: PdfQualityPreset,
        onProgress: (PdfGenerationProgress) -> Unit = {}
    ): Result<PdfCompressionResult> = withContext(Dispatchers.IO) {
        val base = sanitizePdfFilename(sourceDisplayName).removeSuffix(".pdf")
        val destFile = uniqueFileInDir(scannedPdfsDir, "${base}_compressed.pdf")
        val compResult = ScannerPdfGenerator.compressExistingPdf(
            context = context,
            sourceUri = sourceUri,
            destFile = destFile,
            preset = preset,
            displayName = destFile.name,
            onProgress = onProgress
        )
        compResult.onSuccess { res ->
            val now = System.currentTimeMillis()
            pdfDao.upsert(
                PdfDocumentEntity(
                    uri = res.outputUri,
                    displayName = res.displayName,
                    sizeBytes = res.compressedBytes,
                    lastModified = now,
                    pageCount = res.pageCount,
                    lastOpenedAt = now,
                    lastReadPage = 0,
                    thumbnailPath = null,
                    isEncrypted = false
                )
            )
            scannedDocumentDao.upsert(
                ScannedDocumentEntity(
                    pdfUri = res.outputUri,
                    displayName = res.displayName,
                    pageCount = res.pageCount,
                    sizeBytes = res.compressedBytes,
                    hasOcrTextLayer = false,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
        compResult
    }

    suspend fun renameScannedDocument(
        entity: ScannedDocumentEntity,
        newRawName: String
    ): Result<ScannedDocumentEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanName = sanitizePdfFilename(newRawName)
            val oldUri = Uri.parse(entity.pdfUri)
            val oldFile = oldUri.path?.let { File(it) }
                ?: throw IllegalStateException("Local PDF file not found.")
            val targetFile = uniqueFileInDir(oldFile.parentFile ?: scannedPdfsDir, cleanName)
            if (oldFile.absolutePath != targetFile.absolutePath) {
                if (!oldFile.renameTo(targetFile)) {
                    oldFile.copyTo(targetFile, overwrite = true)
                    oldFile.delete()
                }
            }
            val newUri = Uri.fromFile(targetFile).toString()
            val now = System.currentTimeMillis()
            scannedDocumentDao.updateNameAndUri(entity.id, targetFile.name, newUri, now)
            pdfDao.deleteByUri(entity.pdfUri)
            pdfDao.upsert(
                PdfDocumentEntity(
                    uri = newUri,
                    displayName = targetFile.name,
                    sizeBytes = targetFile.length(),
                    lastModified = now,
                    pageCount = entity.pageCount,
                    lastOpenedAt = now,
                    lastReadPage = 0,
                    thumbnailPath = entity.thumbnailPath,
                    isEncrypted = false
                )
            )
            entity.copy(displayName = targetFile.name, pdfUri = newUri, updatedAt = now)
        }
    }

    suspend fun deleteScannedDocument(entity: ScannedDocumentEntity) = withContext(Dispatchers.IO) {
        scannedDocumentDao.deleteById(entity.id)
        pdfDao.deleteByUri(entity.pdfUri)
        runCatching {
            Uri.parse(entity.pdfUri).path?.let { File(it).delete() }
            entity.thumbnailPath?.let { File(it).delete() }
        }
    }

    suspend fun copyPdfToSafDestination(sourcePdfUri: String, destContentUri: Uri): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val srcUri = Uri.parse(sourcePdfUri)
                context.contentResolver.openInputStream(srcUri)?.use { input ->
                    context.contentResolver.openOutputStream(destContentUri)?.use { output ->
                        input.copyTo(output)
                    } ?: throw IllegalStateException("Unable to write to chosen destination.")
                } ?: throw IllegalStateException("Unable to read source PDF.")
                Unit
            }
        }

    fun getShareableContentUri(pdfUri: String): Uri? {
        val parsed = Uri.parse(pdfUri)
        if (parsed.scheme == "content") return parsed
        val file = parsed.path?.let { File(it) } ?: return null
        if (!file.exists()) return null
        return runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
    }

    fun resolveDisplayName(uri: Uri): String {
        if (uri.scheme == "file") return uri.lastPathSegment ?: "Document.pdf"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx) ?: "Document.pdf"
            }
        }
        return uri.lastPathSegment ?: "Document.pdf"
    }

    fun cleanupWorkspaceFiles(pages: List<ScannedPage>) {
        pages.forEach { page ->
            runCatching { File(page.sourceFilePath).delete() }
            page.previewFilePath?.let { path -> runCatching { File(path).delete() } }
        }
    }

    fun clearAllTempCache() {
        runCatching {
            workspaceDir.listFiles()?.forEach { it.delete() }
            File(context.cacheDir, "scanner_cache").listFiles()?.forEach { it.delete() }
        }
    }

    private fun renderFirstPageThumbnail(firstPage: ScannedPage): String? {
        return runCatching {
            val bmp = DocumentImageProcessor.renderProcessedPageBitmap(firstPage, maxDimensionPx = 280)
                ?: return null
            try {
                val thumbDir = File(context.cacheDir, "pdf_thumbs").apply { mkdirs() }
                val thumbFile = File(thumbDir, "scan_thumb_${System.currentTimeMillis()}.jpg")
                FileOutputStream(thumbFile).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
                thumbFile.absolutePath
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }.getOrNull()
    }

    private fun sanitizePdfFilename(raw: String): String {
        val trimmed = raw.trim().ifEmpty { createDefaultDocumentName() }
        val base = trimmed.removeSuffix(".pdf").removeSuffix(".PDF")
            .replace(Regex("[/\\\\:*?\"<>|]"), "_")
            .ifBlank { "EdgeDoc_Scan" }
        return "$base.pdf"
    }

    private fun uniqueFileInDir(dir: File, filename: String): File {
        dir.mkdirs()
        val candidate = File(dir, filename)
        if (!candidate.exists()) return candidate
        val stem = filename.removeSuffix(".pdf")
        var counter = 1
        while (true) {
            val next = File(dir, "${stem}_$counter.pdf")
            if (!next.exists()) return next
            counter++
        }
    }
}
