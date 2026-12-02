package com.example.ui.ocr

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.ocr.OcrWordBox
import com.example.ui.components.performDockTickHaptic
import com.example.ui.components.rememberFloatingDockStyle
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class OcrNormRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class OcrNormalizedWord(
    val index: Int,
    val text: String,
    val rect: OcrNormRect
)

data class OcrImageTextSelection(
    val startIndex: Int,
    val endIndex: Int,
    val selectedText: String,
    val mergedRects: List<OcrNormRect>,
    val startHandleRect: OcrNormRect,
    val endHandleRect: OcrNormRect
)

object OcrSelectionGeometry {

    fun normalizeWordBoxes(
        boxes: List<OcrWordBox>,
        imageWidth: Int,
        imageHeight: Int
    ): List<OcrNormalizedWord> {
        if (boxes.isEmpty() || imageWidth <= 0 || imageHeight <= 0) return emptyList()
        val w = imageWidth.toFloat()
        val h = imageHeight.toFloat()

        // Sort into natural reading lines (words sharing vertical band sorted left-to-right)
        val raw = boxes.mapNotNull { box ->
            val l = (box.leftPx / w).coerceIn(0f, 1f)
            val t = (box.topPx / h).coerceIn(0f, 1f)
            val r = (box.rightPx / w).coerceIn(0f, 1f)
            val b = (box.bottomPx / h).coerceIn(0f, 1f)
            if (r > l && b > t && box.text.isNotBlank()) {
                OcrNormRect(l, t, r, b) to box.text
            } else {
                null
            }
        }
        val lineTolerance = 0.018f
        val sorted = raw.sortedWith { a, b ->
            val ay = (a.first.top + a.first.bottom) / 2f
            val by = (b.first.top + b.first.bottom) / 2f
            if (abs(ay - by) <= lineTolerance) {
                a.first.left.compareTo(b.first.left)
            } else {
                ay.compareTo(by)
            }
        }
        return sorted.mapIndexed { idx, (rect, text) ->
            OcrNormalizedWord(index = idx, text = text, rect = rect)
        }
    }

    fun findNearestWordIndex(
        words: List<OcrNormalizedWord>,
        normX: Float,
        normY: Float,
        maxRadius: Float = 0.16f
    ): Int? {
        if (words.isEmpty()) return null
        val direct = words.indexOfFirst { w ->
            normX in (w.rect.left - 0.015f)..(w.rect.right + 0.015f) &&
                normY in (w.rect.top - 0.015f)..(w.rect.bottom + 0.015f)
        }
        if (direct >= 0) return direct

        var bestIdx = -1
        var bestDist = Float.MAX_VALUE
        words.forEachIndexed { idx, w ->
            val cx = ((w.rect.left + w.rect.right) / 2f)
            val cy = ((w.rect.top + w.rect.bottom) / 2f)
            val dx = (cx - normX)
            val dy = (cy - normY) * 1.35f
            val dist = hypot(dx, dy)
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = idx
            }
        }
        return if (bestIdx >= 0 && bestDist <= maxRadius) bestIdx else null
    }

    fun buildSelection(
        words: List<OcrNormalizedWord>,
        rawStartIdx: Int,
        rawEndIdx: Int
    ): OcrImageTextSelection? {
        if (words.isEmpty()) return null
        val start = min(rawStartIdx, rawEndIdx).coerceIn(0, words.lastIndex)
        val end = max(rawStartIdx, rawEndIdx).coerceIn(0, words.lastIndex)
        val slice = words.subList(start, end + 1)
        if (slice.isEmpty()) return null

        val mergedRects = mutableListOf<OcrNormRect>()
        val textBuilder = StringBuilder()
        var currentLine = slice.first().rect
        textBuilder.append(slice.first().text)

        for (i in 1 until slice.size) {
            val prev = slice[i - 1]
            val curr = slice[i]
            val sameLine = abs(
                ((prev.rect.top + prev.rect.bottom) / 2f) -
                    ((curr.rect.top + curr.rect.bottom) / 2f)
            ) <= 0.02f && curr.rect.left >= prev.rect.left - 0.05f

            if (sameLine) {
                textBuilder.append(' ').append(curr.text)
                currentLine = OcrNormRect(
                    left = min(currentLine.left, curr.rect.left),
                    top = min(currentLine.top, curr.rect.top),
                    right = max(currentLine.right, curr.rect.right),
                    bottom = max(currentLine.bottom, curr.rect.bottom)
                )
            } else {
                mergedRects += currentLine
                textBuilder.append('\n').append(curr.text)
                currentLine = curr.rect
            }
        }
        mergedRects += currentLine

        return OcrImageTextSelection(
            startIndex = start,
            endIndex = end,
            selectedText = textBuilder.toString(),
            mergedRects = mergedRects,
            startHandleRect = slice.first().rect,
            endHandleRect = slice.last().rect
        )
    }
}

@Composable
fun OcrInteractiveImageCanvas(
    bitmap: Bitmap?,
    normalizedWords: List<OcrNormalizedWord>,
    activeSelection: OcrImageTextSelection?,
    showWordBoxes: Boolean,
    hapticsEnabled: Boolean,
    onLongPressWordAt: (normX: Float, normY: Float) -> Unit,
    onDragStartHandle: (normX: Float, normY: Float) -> Unit,
    onDragEndHandle: (normX: Float, normY: Float) -> Unit,
    onClearSelection: () -> Unit,
    onCopySelection: (String) -> Unit,
    onShareSelection: (String) -> Unit,
    onSearchOnlineSelection: (String) -> Unit,
    onTranslateSelection: (String) -> Unit,
    onSelectAllWords: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val primaryColor = MaterialTheme.colorScheme.primary

    var scale by remember(bitmap) { mutableFloatStateOf(1f) }
    var panX by remember(bitmap) { mutableFloatStateOf(0f) }
    var panY by remember(bitmap) { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clipToBounds()
            .testTag("ocr_interactive_image_canvas")
    ) {
        val boxW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val boxH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        val imgAspect = if (bitmap != null && bitmap.height > 0) {
            bitmap.width.toFloat() / bitmap.height.toFloat()
        } else {
            1f
        }
        val boxAspect = boxW / boxH
        val imgDisplayW: Float
        val imgDisplayH: Float
        if (imgAspect > boxAspect) {
            imgDisplayW = boxW
            imgDisplayH = (boxW / imgAspect).coerceAtLeast(1f)
        } else {
            imgDisplayH = boxH
            imgDisplayW = (boxH * imgAspect).coerceAtLeast(1f)
        }
        val imgOffsetX = (boxW - imgDisplayW) / 2f
        val imgOffsetY = (boxH - imgDisplayH) / 2f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(bitmap, boxW, boxH) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var multiTouch = false
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.count { it.pressed }
                            if (pressed == 0) break
                            if (pressed >= 2) {
                                multiTouch = true
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                val prev = scale
                                val next = (prev * zoomChange).coerceIn(1f, 5f)
                                val factor = if (prev > 0f) next / prev else 1f
                                scale = next
                                if (next <= 1.01f) {
                                    panX = 0f
                                    panY = 0f
                                } else {
                                    val cx = centroid.x - boxW / 2f
                                    val cy = centroid.y - boxH / 2f
                                    val maxPx = (boxW * (next - 1f)) / 2f
                                    val maxPy = (boxH * (next - 1f)) / 2f
                                    panX = ((panX - cx) * factor + cx + panChange.x).coerceIn(-maxPx, maxPx)
                                    panY = ((panY - cy) * factor + cy + panChange.y).coerceIn(-maxPy, maxPy)
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (multiTouch && scale > 1.02f) {
                                val pan = event.calculatePan()
                                val maxPx = (boxW * (scale - 1f)) / 2f
                                val maxPy = (boxH * (scale - 1f)) / 2f
                                panX = (panX + pan.x).coerceIn(-maxPx, maxPx)
                                panY = (panY + pan.y).coerceIn(-maxPy, maxPy)
                            }
                        }
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = panX
                        translationY = panY
                    }
                    .pointerInput(bitmap, normalizedWords, imgOffsetX, imgOffsetY, imgDisplayW, imgDisplayH) {
                        detectTapGestures(
                            onTap = {
                                if (activeSelection != null) onClearSelection()
                            },
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    panX = 0f
                                    panY = 0f
                                } else {
                                    scale = 2.2f
                                }
                            },
                            onLongPress = { offset ->
                                val nx = ((offset.x - imgOffsetX) / imgDisplayW).coerceIn(0f, 1f)
                                val ny = ((offset.y - imgOffsetY) / imgDisplayH).coerceIn(0f, 1f)
                                performDockTickHaptic(view, hapticsEnabled)
                                onLongPressWordAt(nx, ny)
                            }
                        )
                    }
            ) {
                if (bitmap != null && !bitmap.isRecycled) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "OCR image for text selection",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Word boxes & active highlight overlay
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (showWordBoxes && normalizedWords.isNotEmpty()) {
                        normalizedWords.forEach { word ->
                            val x = imgOffsetX + word.rect.left * imgDisplayW
                            val y = imgOffsetY + word.rect.top * imgDisplayH
                            val w = ((word.rect.right - word.rect.left) * imgDisplayW).coerceAtLeast(4f)
                            val h = ((word.rect.bottom - word.rect.top) * imgDisplayH).coerceAtLeast(4f)
                            drawRoundRect(
                                color = primaryColor.copy(alpha = 0.08f),
                                topLeft = Offset(x, y),
                                size = Size(w, h),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                            drawRoundRect(
                                color = primaryColor.copy(alpha = 0.25f),
                                topLeft = Offset(x, y),
                                size = Size(w, h),
                                cornerRadius = CornerRadius(4f, 4f),
                                style = Stroke(width = 1.5f)
                            )
                        }
                    }

                    activeSelection?.mergedRects?.forEach { r ->
                        val x = imgOffsetX + r.left * imgDisplayW
                        val y = imgOffsetY + r.top * imgDisplayH
                        val w = ((r.right - r.left) * imgDisplayW).coerceAtLeast(6f)
                        val h = ((r.bottom - r.top) * imgDisplayH).coerceAtLeast(6f)
                        drawRoundRect(
                            color = primaryColor.copy(alpha = 0.34f),
                            topLeft = Offset(x, y),
                            size = Size(w, h),
                            cornerRadius = CornerRadius(5f, 5f)
                        )
                        drawRoundRect(
                            color = primaryColor,
                            topLeft = Offset(x, y),
                            size = Size(w, h),
                            cornerRadius = CornerRadius(5f, 5f),
                            style = Stroke(width = 2f)
                        )
                    }
                }

                // Draggable Start & End Selection Handles
                if (activeSelection != null) {
                    val handleRadiusPx = with(density) { 12.dp.toPx() }
                    var startDragX by remember(activeSelection.startHandleRect) {
                        mutableFloatStateOf(imgOffsetX + activeSelection.startHandleRect.left * imgDisplayW)
                    }
                    var startDragY by remember(activeSelection.startHandleRect) {
                        mutableFloatStateOf(imgOffsetY + activeSelection.startHandleRect.bottom * imgDisplayH)
                    }
                    var endDragX by remember(activeSelection.endHandleRect) {
                        mutableFloatStateOf(imgOffsetX + activeSelection.endHandleRect.right * imgDisplayW)
                    }
                    var endDragY by remember(activeSelection.endHandleRect) {
                        mutableFloatStateOf(imgOffsetY + activeSelection.endHandleRect.bottom * imgDisplayH)
                    }

                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (imgOffsetX + activeSelection.startHandleRect.left * imgDisplayW - handleRadiusPx).roundToInt(),
                                    (imgOffsetY + activeSelection.startHandleRect.bottom * imgDisplayH).roundToInt()
                                )
                            }
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(primaryColor)
                            .pointerInput(imgDisplayW, imgDisplayH, imgOffsetX, imgOffsetY) {
                                detectDragGestures(
                                    onDragStart = {
                                        startDragX = imgOffsetX + activeSelection.startHandleRect.left * imgDisplayW
                                        startDragY = imgOffsetY + activeSelection.startHandleRect.bottom * imgDisplayH
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        startDragX = (startDragX + dragAmount.x).coerceIn(imgOffsetX, imgOffsetX + imgDisplayW)
                                        startDragY = (startDragY + dragAmount.y).coerceIn(imgOffsetY, imgOffsetY + imgDisplayH)
                                        onDragStartHandle(
                                            ((startDragX - imgOffsetX) / imgDisplayW).coerceIn(0f, 1f),
                                            ((startDragY - imgOffsetY) / imgDisplayH).coerceIn(0f, 1f)
                                        )
                                    }
                                )
                            }
                            .testTag("ocr_sel_start_handle")
                    )

                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (imgOffsetX + activeSelection.endHandleRect.right * imgDisplayW - handleRadiusPx).roundToInt(),
                                    (imgOffsetY + activeSelection.endHandleRect.bottom * imgDisplayH).roundToInt()
                                )
                            }
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(primaryColor)
                            .pointerInput(imgDisplayW, imgDisplayH, imgOffsetX, imgOffsetY) {
                                detectDragGestures(
                                    onDragStart = {
                                        endDragX = imgOffsetX + activeSelection.endHandleRect.right * imgDisplayW
                                        endDragY = imgOffsetY + activeSelection.endHandleRect.bottom * imgDisplayH
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        endDragX = (endDragX + dragAmount.x).coerceIn(imgOffsetX, imgOffsetX + imgDisplayW)
                                        endDragY = (endDragY + dragAmount.y).coerceIn(imgOffsetY, imgOffsetY + imgDisplayH)
                                        onDragEndHandle(
                                            ((endDragX - imgOffsetX) / imgDisplayW).coerceIn(0f, 1f),
                                            ((endDragY - imgOffsetY) / imgDisplayH).coerceIn(0f, 1f)
                                        )
                                    }
                                )
                            }
                            .testTag("ocr_sel_end_handle")
                    )
                }
            }
        }

        // Helper hint pill when no selection is active
        if (activeSelection == null && normalizedWords.isNotEmpty()) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(10.dp)
            ) {
                Text(
                    text = "Long-press text on image to select · Pinch to zoom",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }

        // Contextual floating toolbar positioned away from the active selection
        if (activeSelection != null) {
            val avgY = activeSelection.mergedRects.map { it.top }.average().toFloat()
            val toolbarAlignment = if (avgY < 0.45f) Alignment.BottomCenter else Alignment.TopCenter
            OcrImageSelectionToolbar(
                selectedText = activeSelection.selectedText,
                onCopy = { onCopySelection(activeSelection.selectedText) },
                onShare = { onShareSelection(activeSelection.selectedText) },
                onSearchOnline = { onSearchOnlineSelection(activeSelection.selectedText) },
                onTranslate = { onTranslateSelection(activeSelection.selectedText) },
                onSelectAll = onSelectAllWords,
                onClose = onClearSelection,
                modifier = Modifier
                    .align(toolbarAlignment)
                    .padding(10.dp)
            )
        }
    }
}

@Composable
fun OcrImageSelectionToolbar(
    selectedText: String,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onSearchOnline: () -> Unit,
    onTranslate: () -> Unit,
    onSelectAll: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dockStyle = rememberFloatingDockStyle()
    Surface(
        modifier = modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .testTag("ocr_sel_toolbar"),
        shape = RoundedCornerShape(22.dp),
        color = dockStyle.pillBackground,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, dockStyle.pillBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${selectedText.split(Regex("\\s+")).count { it.isNotBlank() }} word(s) selected",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("ocr_sel_close")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close selection",
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectionActionChip(
                    icon = Icons.Outlined.ContentCopy,
                    label = "Copy",
                    testTag = "ocr_sel_copy",
                    onClick = onCopy
                )
                SelectionActionChip(
                    icon = Icons.Outlined.Share,
                    label = "Share",
                    testTag = "ocr_sel_share",
                    onClick = onShare
                )
                SelectionActionChip(
                    icon = Icons.Outlined.Search,
                    label = "Search",
                    testTag = "ocr_sel_search",
                    onClick = onSearchOnline
                )
                SelectionActionChip(
                    icon = Icons.Outlined.Translate,
                    label = "Translate",
                    testTag = "ocr_sel_translate",
                    onClick = onTranslate
                )
                SelectionActionChip(
                    icon = Icons.Outlined.SelectAll,
                    label = "Select All",
                    testTag = "ocr_sel_select_all",
                    onClick = onSelectAll
                )
            }
        }
    }
}

@Composable
private fun SelectionActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    FilledTonalButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        modifier = Modifier.testTag(testTag)
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(modifier = Modifier.size(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
