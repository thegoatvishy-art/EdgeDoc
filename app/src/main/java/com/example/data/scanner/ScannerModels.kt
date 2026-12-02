package com.example.data.scanner

import com.example.data.preferences.OcrLanguage
import java.util.UUID

data class NormPoint(
    val x: Float,
    val y: Float
)

data class DocumentQuad(
    val topLeft: NormPoint = NormPoint(0.06f, 0.06f),
    val topRight: NormPoint = NormPoint(0.94f, 0.06f),
    val bottomRight: NormPoint = NormPoint(0.94f, 0.94f),
    val bottomLeft: NormPoint = NormPoint(0.06f, 0.94f),
    val isDetectedPaper: Boolean = false
) {
    fun asList(): List<NormPoint> = listOf(topLeft, topRight, bottomRight, bottomLeft)

    companion object {
        val FULL = DocumentQuad(
            topLeft = NormPoint(0f, 0f),
            topRight = NormPoint(1f, 0f),
            bottomRight = NormPoint(1f, 1f),
            bottomLeft = NormPoint(0f, 1f),
            isDetectedPaper = false
        )

        val DEFAULT_INSET = DocumentQuad(
            topLeft = NormPoint(0.08f, 0.08f),
            topRight = NormPoint(0.92f, 0.08f),
            bottomRight = NormPoint(0.92f, 0.92f),
            bottomLeft = NormPoint(0.08f, 0.92f),
            isDetectedPaper = false
        )
    }
}

enum class DocumentFilter(val label: String) {
    ORIGINAL("Original"),
    AUTO_ENHANCE("Auto Enhance"),
    BLACK_AND_WHITE("B&W"),
    GRAYSCALE("Grayscale"),
    COLOR_DOCUMENT("Color Doc"),
    HIGH_CONTRAST("High Contrast")
}

enum class PdfPageSizeOption(
    val label: String,
    val widthPts: Float,
    val heightPts: Float
) {
    A4("A4", 595f, 842f),
    A3("A3", 842f, 1191f),
    A5("A5", 420f, 595f),
    LETTER("Letter", 612f, 792f),
    LEGAL("Legal", 612f, 1008f),
    ORIGINAL_IMAGE("Original Size", 0f, 0f),
    CUSTOM("Custom Size", 595f, 842f)
}

enum class PdfOrientationOption(val label: String) {
    AUTOMATIC("Auto"),
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class PdfMarginOption(val label: String, val marginPts: Float) {
    NONE("No Margins", 0f),
    SMALL("Small", 14f),
    NORMAL("Normal", 32f),
    CUSTOM("Custom", 24f)
}

enum class PdfQualityPreset(
    val label: String,
    val subtitle: String,
    val jpegQuality: Float,
    val maxBitmapDimPx: Int
) {
    HIGH("High Quality", "Sharp detail, larger file", 0.92f, 2200),
    BALANCED("Balanced", "Clear text, optimized size", 0.78f, 1600),
    SMALL_FILE("Smaller File Size", "Compact storage & fast share", 0.56f, 1100)
}

data class ScannedPage(
    val id: String = UUID.randomUUID().toString(),
    val sourceFilePath: String,
    val previewFilePath: String? = null,
    val quad: DocumentQuad = DocumentQuad.DEFAULT_INSET,
    val rotationDegrees: Int = 0,
    val filter: DocumentFilter = DocumentFilter.AUTO_ENHANCE,
    val aspectRatio: Float = 0.75f,
    val recognizedText: String? = null,
    val revision: Int = 0
)

data class PdfCreationOptions(
    val pageSize: PdfPageSizeOption = PdfPageSizeOption.A4,
    val customWidthMm: Float = 210f,
    val customHeightMm: Float = 297f,
    val orientation: PdfOrientationOption = PdfOrientationOption.AUTOMATIC,
    val margins: PdfMarginOption = PdfMarginOption.SMALL,
    val customMarginPts: Float = 20f,
    val quality: PdfQualityPreset = PdfQualityPreset.BALANCED,
    val includeOcrTextLayer: Boolean = false,
    val ocrLanguage: OcrLanguage = OcrLanguage.AUTO
)

data class PdfGenerationProgress(
    val currentPage: Int,
    val totalPages: Int,
    val message: String
)

data class PdfCompressionResult(
    val outputFilePath: String,
    val outputUri: String,
    val displayName: String,
    val originalBytes: Long,
    val compressedBytes: Long,
    val pageCount: Int
) {
    val savedPercent: Int
        get() = if (originalBytes > 0L) {
            (((originalBytes - compressedBytes).toFloat() / originalBytes.toFloat()) * 100f)
                .toInt()
                .coerceIn(-100, 99)
        } else 0
}
