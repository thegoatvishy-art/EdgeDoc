package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "pdf_documents")
data class PdfDocumentEntity(
    @PrimaryKey val uri: String,
    val displayName: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val pageCount: Int = 0,
    val lastOpenedAt: Long = 0L,
    val lastReadPage: Int = 0,
    val thumbnailPath: String? = null,
    val isEncrypted: Boolean = false
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String = "",
    val content: String = "",
    val isPinned: Boolean = false,
    val isChecklistMode: Boolean = false,
    val attachedPdfUri: String? = null,
    val attachedPdfName: String? = null,
    val sourceOcrId: Long? = null,
    val richSpansJson: String = "[]",
    val extraNotesJson: String = "[]",
    val fontFamily: String = "PLUS_JAKARTA",
    val fontSizeSp: Int = 16,
    val textAlignment: String = "START",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "ocr_history")
data class OcrHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val extractedText: String,
    val languageCode: String,
    val detectedScript: String,
    val sourceLabel: String,
    val imageUri: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "pdf_highlights",
    indices = [Index(value = ["documentUri"])]
)
data class PdfHighlightEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentUri: String,
    val pageIndex: Int,
    val selectedText: String,
    val colorKey: String,
    val rectsJson: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "pdf_notes",
    indices = [Index(value = ["documentUri"])]
)
data class PdfNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentUri: String,
    val pageIndex: Int,
    val anchorText: String = "",
    val normX: Float = 0.5f,
    val normY: Float = 0.25f,
    val title: String = "",
    val content: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_signatures")
data class SavedSignatureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val label: String,
    val strokesJson: String,
    val strokeColorArgb: Int,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "pdf_placed_signatures",
    indices = [Index(value = ["documentUri"])]
)
data class PdfPlacedSignatureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentUri: String,
    val pageIndex: Int,
    val signatureId: Long? = null,
    val strokesJson: String,
    val strokeColorArgb: Int,
    val normX: Float,
    val normY: Float,
    val normWidth: Float,
    val normHeight: Float,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "online_pdf_cache")
data class OnlinePdfCacheEntity(
    @PrimaryKey val url: String,
    val localFileUri: String,
    val displayName: String,
    val sizeBytes: Long,
    val etag: String? = null,
    val lastModifiedHeader: String? = null,
    val downloadedAt: Long = System.currentTimeMillis(),
    val lastAccessedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "scanned_documents")
data class ScannedDocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val pdfUri: String,
    val displayName: String,
    val pageCount: Int,
    val sizeBytes: Long,
    val hasOcrTextLayer: Boolean = false,
    val ocrTextSummary: String = "",
    val thumbnailPath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

