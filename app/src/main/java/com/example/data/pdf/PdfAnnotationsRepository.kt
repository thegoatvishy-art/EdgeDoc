package com.example.data.pdf

import android.content.Context
import android.net.Uri
import com.example.data.db.PdfHighlightDao
import com.example.data.db.PdfHighlightEntity
import com.example.data.db.PdfNoteDao
import com.example.data.db.PdfNoteEntity
import com.example.data.db.PdfPlacedSignatureDao
import com.example.data.db.PdfPlacedSignatureEntity
import com.example.data.db.SavedSignatureDao
import com.example.data.db.SavedSignatureEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

data class PdfHighlightItem(
    val id: Long,
    val documentUri: String,
    val pageIndex: Int,
    val selectedText: String,
    val color: HighlightColorOption,
    val rects: List<NormRect>,
    val createdAt: Long,
    val updatedAt: Long
)

data class PdfPlacedSignatureItem(
    val id: Long,
    val documentUri: String,
    val pageIndex: Int,
    val signatureId: Long?,
    val strokes: List<SignatureStroke>,
    val strokeColorArgb: Int,
    val normX: Float,
    val normY: Float,
    val normWidth: Float,
    val normHeight: Float
)

data class SavedSignatureItem(
    val id: Long,
    val label: String,
    val strokes: List<SignatureStroke>,
    val strokeColorArgb: Int,
    val createdAt: Long
)

class PdfAnnotationsRepository(
    private val context: Context,
    private val highlightDao: PdfHighlightDao,
    private val noteDao: PdfNoteDao,
    private val savedSignatureDao: SavedSignatureDao,
    private val placedSignatureDao: PdfPlacedSignatureDao
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun observeHighlights(documentUri: String): Flow<List<PdfHighlightItem>> {
        return highlightDao.observeByDocument(documentUri).map { list ->
            list.map { entity ->
                PdfHighlightItem(
                    id = entity.id,
                    documentUri = entity.documentUri,
                    pageIndex = entity.pageIndex,
                    selectedText = entity.selectedText,
                    color = HighlightColorOption.fromKey(entity.colorKey),
                    rects = decodeRects(entity.rectsJson),
                    createdAt = entity.createdAt,
                    updatedAt = entity.updatedAt
                )
            }
        }
    }

    suspend fun addHighlight(
        documentUri: String,
        pageIndex: Int,
        selectedText: String,
        color: HighlightColorOption,
        rects: List<NormRect>
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        highlightDao.insert(
            PdfHighlightEntity(
                documentUri = documentUri,
                pageIndex = pageIndex,
                selectedText = selectedText,
                colorKey = color.key,
                rectsJson = json.encodeToString(rects),
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun updateHighlightColor(id: Long, color: HighlightColorOption) = withContext(Dispatchers.IO) {
        highlightDao.updateColor(id, color.key, System.currentTimeMillis())
    }

    suspend fun deleteHighlight(id: Long) = withContext(Dispatchers.IO) {
        highlightDao.deleteById(id)
    }

    fun observeDocumentNotes(documentUri: String): Flow<List<PdfNoteEntity>> {
        return noteDao.observeByDocument(documentUri)
    }

    suspend fun saveDocumentNote(
        id: Long = 0L,
        documentUri: String,
        pageIndex: Int,
        anchorText: String = "",
        normX: Float = 0.5f,
        normY: Float = 0.2f,
        title: String,
        content: String,
        createdAt: Long = System.currentTimeMillis()
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        noteDao.upsert(
            PdfNoteEntity(
                id = id,
                documentUri = documentUri,
                pageIndex = pageIndex,
                anchorText = anchorText,
                normX = normX.coerceIn(0.05f, 0.95f),
                normY = normY.coerceIn(0.05f, 0.95f),
                title = title.trim(),
                content = content.trim(),
                createdAt = if (id == 0L) now else createdAt,
                updatedAt = now
            )
        )
    }

    suspend fun deleteDocumentNote(id: Long) = withContext(Dispatchers.IO) {
        noteDao.deleteById(id)
    }

    fun observeSavedSignatures(): Flow<List<SavedSignatureItem>> {
        return savedSignatureDao.observeAll().map { items ->
            items.map { entity ->
                SavedSignatureItem(
                    id = entity.id,
                    label = entity.label,
                    strokes = decodeStrokes(entity.strokesJson),
                    strokeColorArgb = entity.strokeColorArgb,
                    createdAt = entity.createdAt
                )
            }
        }
    }

    suspend fun saveSignatureTemplate(
        label: String,
        strokes: List<SignatureStroke>,
        strokeColorArgb: Int
    ): Long = withContext(Dispatchers.IO) {
        savedSignatureDao.insert(
            SavedSignatureEntity(
                label = label.ifBlank { "Signature" },
                strokesJson = json.encodeToString(strokes),
                strokeColorArgb = strokeColorArgb,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteSignatureTemplate(id: Long) = withContext(Dispatchers.IO) {
        savedSignatureDao.deleteById(id)
    }

    fun observePlacedSignatures(documentUri: String): Flow<List<PdfPlacedSignatureItem>> {
        return placedSignatureDao.observeByDocument(documentUri).map { items ->
            items.map { entity ->
                PdfPlacedSignatureItem(
                    id = entity.id,
                    documentUri = entity.documentUri,
                    pageIndex = entity.pageIndex,
                    signatureId = entity.signatureId,
                    strokes = decodeStrokes(entity.strokesJson),
                    strokeColorArgb = entity.strokeColorArgb,
                    normX = entity.normX,
                    normY = entity.normY,
                    normWidth = entity.normWidth,
                    normHeight = entity.normHeight
                )
            }
        }
    }

    suspend fun placeSignatureOnPage(
        id: Long = 0L,
        documentUri: String,
        pageIndex: Int,
        signatureId: Long?,
        strokes: List<SignatureStroke>,
        strokeColorArgb: Int,
        normX: Float,
        normY: Float,
        normWidth: Float,
        normHeight: Float
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        placedSignatureDao.upsert(
            PdfPlacedSignatureEntity(
                id = id,
                documentUri = documentUri,
                pageIndex = pageIndex,
                signatureId = signatureId,
                strokesJson = json.encodeToString(strokes),
                strokeColorArgb = strokeColorArgb,
                normX = normX.coerceIn(0.02f, 0.90f),
                normY = normY.coerceIn(0.02f, 0.90f),
                normWidth = normWidth.coerceIn(0.12f, 0.85f),
                normHeight = normHeight.coerceIn(0.06f, 0.55f),
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun deletePlacedSignature(id: Long) = withContext(Dispatchers.IO) {
        placedSignatureDao.deleteById(id)
    }

    /**
     * Exports a visual signed PDF copy into app-private signed_pdfs/ or returns false if encrypted/unavailable.
     */
    suspend fun exportSignedPdfCopy(
        documentUri: String,
        placedSignatures: List<PdfPlacedSignatureItem>,
        displayName: String
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val outDir = File(context.filesDir, "signed_pdfs").apply { mkdirs() }
            val safeBase = displayName.removeSuffix(".pdf").replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val tempSource = File(context.cacheDir, "sign_src_${System.currentTimeMillis()}.pdf")
            val destFile = File(outDir, "${safeBase}_signed_${System.currentTimeMillis()}.pdf")

            try {
                val uri = Uri.parse(documentUri)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tempSource.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Cannot read PDF stream to export signed copy.")

                val grouped = placedSignatures.groupBy { it.pageIndex }.mapValues { (_, list) ->
                    list.map { item ->
                        item.strokes to Triple(
                            NormRect(
                                left = item.normX,
                                top = item.normY,
                                right = (item.normX + item.normWidth).coerceAtMost(0.98f),
                                bottom = (item.normY + item.normHeight).coerceAtMost(0.98f)
                            ),
                            item.strokeColorArgb,
                            1f
                        )
                    }
                }
                val ok = PdfDocumentInspectorHelper.embedSignaturesIntoLocalFile(
                    sourceFile = tempSource,
                    destFile = destFile,
                    signaturesByPage = grouped
                )
                if (!ok || !destFile.exists()) {
                    throw IllegalStateException("Unable to embed signature into this PDF (it may be encrypted).")
                }
                destFile
            } finally {
                tempSource.delete()
            }
        }
    }

    private fun decodeRects(raw: String): List<NormRect> {
        return runCatching { json.decodeFromString<List<NormRect>>(raw) }.getOrDefault(emptyList())
    }

    private fun decodeStrokes(raw: String): List<SignatureStroke> {
        return runCatching { json.decodeFromString<List<SignatureStroke>>(raw) }.getOrDefault(emptyList())
    }
}
