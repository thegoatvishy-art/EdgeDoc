package com.example.data.pdf

import androidx.compose.ui.graphics.Color
import kotlinx.serialization.Serializable

@Serializable
data class NormRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class PdfOutlineNode(
    val id: String,
    val title: String,
    val pageIndex: Int?,
    val level: Int,
    val children: List<PdfOutlineNode> = emptyList()
)

data class PdfSelectableWord(
    val index: Int,
    val text: String,
    val lineIndex: Int,
    val rect: NormRect
)

data class PdfPageTextContent(
    val pageIndex: Int,
    val plainText: String,
    val words: List<PdfSelectableWord>,
    val isOcrFallback: Boolean = false,
    val ocrUnavailableReason: String? = null
)

data class PdfTextSelection(
    val pageIndex: Int,
    val startWordIndex: Int,
    val endWordIndex: Int,
    val selectedText: String,
    val mergedRects: List<NormRect>,
    val startHandlePos: NormRect,
    val endHandlePos: NormRect
)

enum class HighlightColorOption(
    val key: String,
    val label: String,
    val swatchColor: Color,
    val overlayColor: Color
) {
    YELLOW("YELLOW", "Yellow", Color(0xFFFDE047), Color(0x66FACC15)),
    ORANGE("ORANGE", "Orange", Color(0xFFFB923C), Color(0x66FB923C)),
    GREEN("GREEN", "Green", Color(0xFF4ADE80), Color(0x664ADE80)),
    BLUE("BLUE", "Blue", Color(0xFF60A5FA), Color(0x6660A5FA)),
    PINK("PINK", "Pink", Color(0xFFF472B6), Color(0x66F472B6)),
    PURPLE("PURPLE", "Purple", Color(0xFFC084FC), Color(0x66C084FC));

    companion object {
        fun fromKey(key: String): HighlightColorOption {
            return entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: YELLOW
        }
    }
}

sealed interface PdfLinkTarget {
    data class InternalPage(val pageIndex: Int) : PdfLinkTarget
    data class ExternalUri(val uri: String) : PdfLinkTarget
}

data class PdfLinkAnnotationItem(
    val pageIndex: Int,
    val rect: NormRect,
    val target: PdfLinkTarget,
    val label: String
)

data class PdfFileProperties(
    val fileName: String,
    val fileSizeFormatted: String,
    val sizeBytes: Long,
    val location: String,
    val format: String,
    val pageCount: Int,
    val pdfVersion: String? = null,
    val isEncrypted: Boolean = false,
    val title: String? = null,
    val author: String? = null,
    val subject: String? = null,
    val keywords: String? = null,
    val creator: String? = null,
    val producer: String? = null,
    val creationDate: String? = null,
    val modificationDate: String? = null,
    val pageDimensions: String? = null
)

@Serializable
data class SignaturePoint(
    val x: Float,
    val y: Float
)

@Serializable
data class SignatureStroke(
    val points: List<SignaturePoint>
)

sealed interface OnlineDownloadProgress {
    data class Downloading(val bytesRead: Long, val totalBytes: Long) : OnlineDownloadProgress
    data class Completed(
        val localUri: String,
        val displayName: String,
        val sizeBytes: Long,
        val fromCache: Boolean
    ) : OnlineDownloadProgress
    data class Error(val message: String) : OnlineDownloadProgress
}

enum class TranslationLanguage(val code: String, val displayName: String) {
    ENGLISH("en", "English"),
    HINDI("hi", "Hindi"),
    SPANISH("es", "Spanish"),
    FRENCH("fr", "French"),
    GERMAN("de", "German"),
    JAPANESE("ja", "Japanese")
}
