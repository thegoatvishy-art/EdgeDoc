package com.example.ui.ocr

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ZoomOutMap
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.ocr.OcrWordBox
import com.example.ui.components.performDockTickHaptic
import com.example.ui.components.rememberFloatingDockStyle
import kotlinx.coroutines.delay
import java.util.Locale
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

data class OcrImageViewport(
    val boxWidth: Float,
    val boxHeight: Float,
    val imgOffsetX: Float,
    val imgOffsetY: Float,
    val imgDisplayWidth: Float,
    val imgDisplayHeight: Float
)

object OcrSelectionGeometry {

    fun computeImageViewport(
        boxWidth: Float,
        boxHeight: Float,
        imageWidth: Int,
        imageHeight: Int
    ): OcrImageViewport {
        val safeBoxW = boxWidth.coerceAtLeast(1f)
        val safeBoxH = boxHeight.coerceAtLeast(1f)
        val imgAspect = if (imageWidth > 0 && imageHeight > 0) {
            imageWidth.toFloat() / imageHeight.toFloat()
        } else {
            1f
        }
        val boxAspect = safeBoxW / safeBoxH
        val imgDisplayW: Float
        val imgDisplayH: Float
        if (imgAspect > boxAspect) {
            imgDisplayW = safeBoxW
            imgDisplayH = (safeBoxW / imgAspect).coerceAtLeast(1f)
        } else {
            imgDisplayH = safeBoxH
            imgDisplayW = (safeBoxH * imgAspect).coerceAtLeast(1f)
        }
        val imgOffsetX = (safeBoxW - imgDisplayW) / 2f
        val imgOffsetY = (safeBoxH - imgDisplayH) / 2f
        return OcrImageViewport(
            boxWidth = safeBoxW,
            boxHeight = safeBoxH,
            imgOffsetX = imgOffsetX,
            imgOffsetY = imgOffsetY,
            imgDisplayWidth = imgDisplayW,
            imgDisplayHeight = imgDisplayH
        )
    }

    /**
     * Converts a pointer offset in the viewport container's coordinates into unclamped normalized
     * image coordinates (`0f..1f` spans the actual rendered image inside `ContentScale.Fit`).
     */
    fun screenToNormalizedUnclamped(
        screenPos: Offset,
        viewport: OcrImageViewport,
        scale: Float,
        panX: Float,
        panY: Float
    ): Offset {
        val safeScale = scale.coerceAtLeast(0.1f)
        val centerX = viewport.boxWidth / 2f
        val centerY = viewport.boxHeight / 2f
        val localX = (screenPos.x - panX - centerX) / safeScale + centerX
        val localY = (screenPos.y - panY - centerY) / safeScale + centerY
        val normX = (localX - viewport.imgOffsetX) / viewport.imgDisplayWidth
        val normY = (localY - viewport.imgOffsetY) / viewport.imgDisplayHeight
        return Offset(normX, normY)
    }

    fun screenToNormalized(
        screenPos: Offset,
        viewport: OcrImageViewport,
        scale: Float,
        panX: Float,
        panY: Float
    ): Offset {
        val raw = screenToNormalizedUnclamped(screenPos, viewport, scale, panX, panY)
        return Offset(raw.x.coerceIn(0f, 1f), raw.y.coerceIn(0f, 1f))
    }

    fun isInsideImageBounds(unclampedNorm: Offset, margin: Float = 0.025f): Boolean {
        return unclampedNorm.x in -margin..(1f + margin) &&
            unclampedNorm.y in -margin..(1f + margin)
    }

    fun normalizedToScreen(
        normX: Float,
        normY: Float,
        viewport: OcrImageViewport,
        scale: Float,
        panX: Float,
        panY: Float
    ): Offset {
        val centerX = viewport.boxWidth / 2f
        val centerY = viewport.boxHeight / 2f
        val localX = viewport.imgOffsetX + normX * viewport.imgDisplayWidth
        val localY = viewport.imgOffsetY + normY * viewport.imgDisplayHeight
        val screenX = (localX - centerX) * scale + centerX + panX
        val screenY = (localY - centerY) * scale + centerY + panY
        return Offset(screenX, screenY)
    }

    fun normalizeWordBoxes(
        boxes: List<OcrWordBox>,
        imageWidth: Int,
        imageHeight: Int
    ): List<OcrNormalizedWord> {
        if (boxes.isEmpty() || imageWidth <= 0 || imageHeight <= 0) return emptyList()
        val w = imageWidth.toFloat()
        val h = imageHeight.toFloat()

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
        val sortedByTop = raw.sortedBy { (it.first.top + it.first.bottom) / 2f }
        val lines = mutableListOf<MutableList<Pair<OcrNormRect, String>>>()
        for (item in sortedByTop) {
            val itemMidY = (item.first.top + item.first.bottom) / 2f
            val itemHeight = item.first.bottom - item.first.top
            val targetLine = lines.lastOrNull()?.let { line ->
                val ref = line.first().first
                val refMidY = (ref.top + ref.bottom) / 2f
                val refHeight = ref.bottom - ref.top
                val tolerance = max(0.014f, min(itemHeight, refHeight) * 0.55f)
                if (abs(itemMidY - refMidY) <= tolerance) line else null
            }
            if (targetLine != null) {
                targetLine += item
            } else {
                lines += mutableListOf(item)
            }
        }
        val ordered = lines.flatMap { line -> line.sortedBy { it.first.left } }
        return ordered.mapIndexed { idx, (rect, text) ->
            OcrNormalizedWord(index = idx, text = text, rect = rect)
        }
    }

    /**
     * Strict hit-test for tap selection so tapping blank background returns `null` cleanly
     * instead of matching distant words.
     */
    fun findWordIndexAtTap(
        words: List<OcrNormalizedWord>,
        normX: Float,
        normY: Float,
        hitPadding: Float = 0.016f
    ): Int? {
        if (words.isEmpty()) return null
        var bestIdx: Int? = null
        var bestDist = Float.MAX_VALUE
        words.forEachIndexed { idx, w ->
            if (normX in (w.rect.left - hitPadding)..(w.rect.right + hitPadding) &&
                normY in (w.rect.top - hitPadding)..(w.rect.bottom + hitPadding)
            ) {
                val cx = (w.rect.left + w.rect.right) / 2f
                val cy = (w.rect.top + w.rect.bottom) / 2f
                val dist = hypot(cx - normX, cy - normY)
                if (dist < bestDist) {
                    bestDist = dist
                    bestIdx = idx
                }
            }
        }
        return bestIdx
    }

    fun findNearestWordIndex(
        words: List<OcrNormalizedWord>,
        normX: Float,
        normY: Float,
        maxRadius: Float = 0.16f
    ): Int? {
        if (words.isEmpty()) return null
        findWordIndexAtTap(words, normX, normY, hitPadding = 0.015f)?.let { return it }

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
            val prevH = prev.rect.bottom - prev.rect.top
            val currH = curr.rect.bottom - curr.rect.top
            val lineTol = max(0.018f, min(prevH, currH) * 0.58f)
            val sameLine = abs(
                ((prev.rect.top + prev.rect.bottom) / 2f) -
                    ((curr.rect.top + curr.rect.bottom) / 2f)
            ) <= lineTol && curr.rect.left >= prev.rect.left - 0.05f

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

private enum class CanvasGestureMode {
    PENDING,
    DRAG_START_HANDLE,
    DRAG_END_HANDLE,
    LONG_PRESS_DRAG_SELECT,
    SINGLE_FINGER_PAN,
    MULTI_TOUCH_TRANSFORM
}

@Composable
fun OcrInteractiveImageCanvas(
    bitmap: Bitmap?,
    normalizedWords: List<OcrNormalizedWord>,
    activeSelection: OcrImageTextSelection?,
    @Suppress("UNUSED_PARAMETER") showWordBoxes: Boolean,
    hapticsEnabled: Boolean,
    onTapWordAt: (normX: Float, normY: Float) -> Unit,
    onLongPressWordAt: (normX: Float, normY: Float) -> Unit,
    onDragSelectionTo: (normX: Float, normY: Float) -> Unit,
    onDragStartHandle: (normX: Float, normY: Float) -> Unit,
    onDragEndHandle: (normX: Float, normY: Float) -> Unit,
    onClearSelection: () -> Unit,
    onCopySelection: (String) -> Unit,
    onShareSelection: (String) -> Unit,
    onSelectAllWords: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val primaryColor = MaterialTheme.colorScheme.primary

    val imageBitmap = remember(bitmap) {
        if (bitmap != null && !bitmap.isRecycled) bitmap.asImageBitmap() else null
    }

    var scale by remember(bitmap) { mutableFloatStateOf(1f) }
    var panX by remember(bitmap) { mutableFloatStateOf(0f) }
    var panY by remember(bitmap) { mutableFloatStateOf(0f) }
    var copiedFeedbackCount by remember { mutableStateOf(0) }
    var showCopiedPill by remember { mutableStateOf(false) }

    LaunchedEffect(copiedFeedbackCount) {
        if (copiedFeedbackCount > 0) {
            showCopiedPill = true
            delay(1800)
            showCopiedPill = false
        }
    }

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
        val viewport = remember(boxW, boxH, bitmap?.width, bitmap?.height) {
            OcrSelectionGeometry.computeImageViewport(
                boxWidth = boxW,
                boxHeight = boxH,
                imageWidth = bitmap?.width ?: 1,
                imageHeight = bitmap?.height ?: 1
            )
        }

        val currentViewport by rememberUpdatedState(viewport)
        val currentSelection by rememberUpdatedState(activeSelection)
        val currentWords by rememberUpdatedState(normalizedWords)
        val currentScale by rememberUpdatedState(scale)
        val currentPanX by rememberUpdatedState(panX)
        val currentPanY by rememberUpdatedState(panY)
        val currentOnTapWordAt by rememberUpdatedState(onTapWordAt)
        val currentOnLongPressWordAt by rememberUpdatedState(onLongPressWordAt)
        val currentOnDragSelectionTo by rememberUpdatedState(onDragSelectionTo)
        val currentOnDragStartHandle by rememberUpdatedState(onDragStartHandle)
        val currentOnDragEndHandle by rememberUpdatedState(onDragEndHandle)
        val currentOnClearSelection by rememberUpdatedState(onClearSelection)

        val handleHitRadiusPx = with(density) { 28.dp.toPx() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(bitmap, boxW, boxH) {
                    var lastTapUptime = -1L
                    var lastTapPos = Offset.Zero

                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val downPos = firstDown.position
                        val downTime = firstDown.uptimeMillis
                        val vp = currentViewport
                        val sel = currentSelection

                        var mode = CanvasGestureMode.PENDING
                        if (sel != null) {
                            val startScreen = OcrSelectionGeometry.normalizedToScreen(
                                normX = sel.startHandleRect.left,
                                normY = sel.startHandleRect.bottom,
                                viewport = vp,
                                scale = currentScale,
                                panX = currentPanX,
                                panY = currentPanY
                            )
                            val endScreen = OcrSelectionGeometry.normalizedToScreen(
                                normX = sel.endHandleRect.right,
                                normY = sel.endHandleRect.bottom,
                                viewport = vp,
                                scale = currentScale,
                                panX = currentPanX,
                                panY = currentPanY
                            )
                            val distStart = (downPos - startScreen).getDistance()
                            val distEnd = (downPos - endScreen).getDistance()
                            if (distStart <= handleHitRadiusPx && distStart <= distEnd) {
                                mode = CanvasGestureMode.DRAG_START_HANDLE
                                firstDown.consume()
                            } else if (distEnd <= handleHitRadiusPx) {
                                mode = CanvasGestureMode.DRAG_END_HANDLE
                                firstDown.consume()
                            }
                        }

                        var lastSinglePos = downPos
                        var lastEventUptime = downTime

                        while (true) {
                            val event = if (mode == CanvasGestureMode.PENDING) {
                                val elapsedSinceDown = (lastEventUptime - downTime).coerceAtLeast(0L)
                                val remaining = (viewConfiguration.longPressTimeoutMillis - elapsedSinceDown).coerceAtLeast(1L)
                                val nextEvent = withTimeoutOrNull(remaining) {
                                    awaitPointerEvent()
                                }
                                if (nextEvent == null) {
                                    // Long press fired while finger stayed stationary
                                    val unclamped = OcrSelectionGeometry.screenToNormalizedUnclamped(
                                        screenPos = lastSinglePos,
                                        viewport = currentViewport,
                                        scale = currentScale,
                                        panX = currentPanX,
                                        panY = currentPanY
                                    )
                                    mode = CanvasGestureMode.LONG_PRESS_DRAG_SELECT
                                    if (OcrSelectionGeometry.isInsideImageBounds(unclamped)) {
                                        performDockTickHaptic(view, hapticsEnabled)
                                        currentOnLongPressWordAt(
                                            unclamped.x.coerceIn(0f, 1f),
                                            unclamped.y.coerceIn(0f, 1f)
                                        )
                                    }
                                    continue
                                }
                                nextEvent
                            } else {
                                awaitPointerEvent()
                            }
                            lastEventUptime = event.changes.firstOrNull()?.uptimeMillis ?: lastEventUptime

                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount == 0) {
                                if (mode == CanvasGestureMode.PENDING) {
                                    val upChange = event.changes.firstOrNull()
                                    val upTime = upChange?.uptimeMillis ?: downTime
                                    val tapPos = upChange?.position ?: downPos
                                    val isDoubleTap = lastTapUptime >= 0L &&
                                        (upTime - lastTapUptime) <= viewConfiguration.doubleTapTimeoutMillis &&
                                        (tapPos - lastTapPos).getDistance() <= viewConfiguration.touchSlop * 4f

                                    if (isDoubleTap) {
                                        lastTapUptime = -1L
                                        if (scale > 1.2f) {
                                            scale = 1f
                                            panX = 0f
                                            panY = 0f
                                        } else {
                                            val targetScale = 2.2f
                                            val factor = targetScale / scale.coerceAtLeast(1f)
                                            val cx = tapPos.x - currentViewport.boxWidth / 2f
                                            val cy = tapPos.y - currentViewport.boxHeight / 2f
                                            val maxPx = (currentViewport.boxWidth * (targetScale - 1f)) / 2f
                                            val maxPy = (currentViewport.boxHeight * (targetScale - 1f)) / 2f
                                            panX = ((panX - cx) * factor + cx).coerceIn(-maxPx, maxPx)
                                            panY = ((panY - cy) * factor + cy).coerceIn(-maxPy, maxPy)
                                            scale = targetScale
                                        }
                                        if (currentSelection != null) {
                                            currentOnClearSelection()
                                        }
                                    } else {
                                        lastTapUptime = upTime
                                        lastTapPos = tapPos
                                        val unclamped = OcrSelectionGeometry.screenToNormalizedUnclamped(
                                            screenPos = tapPos,
                                            viewport = currentViewport,
                                            scale = currentScale,
                                            panX = currentPanX,
                                            panY = currentPanY
                                        )
                                        if (OcrSelectionGeometry.isInsideImageBounds(unclamped)) {
                                            val nx = unclamped.x.coerceIn(0f, 1f)
                                            val ny = unclamped.y.coerceIn(0f, 1f)
                                            val hitIdx = OcrSelectionGeometry.findWordIndexAtTap(currentWords, nx, ny)
                                            if (hitIdx != null) {
                                                performDockTickHaptic(view, hapticsEnabled)
                                                currentOnTapWordAt(nx, ny)
                                            } else if (currentSelection != null) {
                                                currentOnClearSelection()
                                            }
                                        } else if (currentSelection != null) {
                                            currentOnClearSelection()
                                        }
                                    }
                                }
                                break
                            }

                            if (pressedCount >= 2 &&
                                mode != CanvasGestureMode.DRAG_START_HANDLE &&
                                mode != CanvasGestureMode.DRAG_END_HANDLE &&
                                mode != CanvasGestureMode.LONG_PRESS_DRAG_SELECT
                            ) {
                                mode = CanvasGestureMode.MULTI_TOUCH_TRANSFORM
                            }

                            when (mode) {
                                CanvasGestureMode.DRAG_START_HANDLE -> {
                                    val change = event.changes.firstOrNull { it.pressed } ?: event.changes.first()
                                    if (change.positionChanged()) {
                                        val norm = OcrSelectionGeometry.screenToNormalized(
                                            screenPos = change.position,
                                            viewport = currentViewport,
                                            scale = currentScale,
                                            panX = currentPanX,
                                            panY = currentPanY
                                        )
                                        currentOnDragStartHandle(norm.x, norm.y)
                                    }
                                    event.changes.forEach { it.consume() }
                                }

                                CanvasGestureMode.DRAG_END_HANDLE -> {
                                    val change = event.changes.firstOrNull { it.pressed } ?: event.changes.first()
                                    if (change.positionChanged()) {
                                        val norm = OcrSelectionGeometry.screenToNormalized(
                                            screenPos = change.position,
                                            viewport = currentViewport,
                                            scale = currentScale,
                                            panX = currentPanX,
                                            panY = currentPanY
                                        )
                                        currentOnDragEndHandle(norm.x, norm.y)
                                    }
                                    event.changes.forEach { it.consume() }
                                }

                                CanvasGestureMode.LONG_PRESS_DRAG_SELECT -> {
                                    val change = event.changes.firstOrNull { it.pressed } ?: event.changes.first()
                                    if (change.positionChanged()) {
                                        val norm = OcrSelectionGeometry.screenToNormalized(
                                            screenPos = change.position,
                                            viewport = currentViewport,
                                            scale = currentScale,
                                            panX = currentPanX,
                                            panY = currentPanY
                                        )
                                        currentOnDragSelectionTo(norm.x, norm.y)
                                    }
                                    event.changes.forEach { it.consume() }
                                }

                                CanvasGestureMode.MULTI_TOUCH_TRANSFORM -> {
                                    if (pressedCount >= 2) {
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
                                            val cx = centroid.x - currentViewport.boxWidth / 2f
                                            val cy = centroid.y - currentViewport.boxHeight / 2f
                                            val maxPx = (currentViewport.boxWidth * (next - 1f)) / 2f
                                            val maxPy = (currentViewport.boxHeight * (next - 1f)) / 2f
                                            panX = ((panX - cx) * factor + cx + panChange.x).coerceIn(-maxPx, maxPx)
                                            panY = ((panY - cy) * factor + cy + panChange.y).coerceIn(-maxPy, maxPy)
                                        }
                                    } else if (scale > 1.02f) {
                                        val pan = event.calculatePan()
                                        val maxPx = (currentViewport.boxWidth * (scale - 1f)) / 2f
                                        val maxPy = (currentViewport.boxHeight * (scale - 1f)) / 2f
                                        panX = (panX + pan.x).coerceIn(-maxPx, maxPx)
                                        panY = (panY + pan.y).coerceIn(-maxPy, maxPy)
                                    }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }

                                CanvasGestureMode.SINGLE_FINGER_PAN -> {
                                    if (scale > 1.02f) {
                                        val pan = event.calculatePan()
                                        val maxPx = (currentViewport.boxWidth * (scale - 1f)) / 2f
                                        val maxPy = (currentViewport.boxHeight * (scale - 1f)) / 2f
                                        panX = (panX + pan.x).coerceIn(-maxPx, maxPx)
                                        panY = (panY + pan.y).coerceIn(-maxPy, maxPy)
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    }
                                }

                                CanvasGestureMode.PENDING -> {
                                    val activeChange = event.changes.firstOrNull { it.pressed }
                                    if (activeChange != null) {
                                        lastSinglePos = activeChange.position
                                        val dist = (activeChange.position - downPos).getDistance()
                                        if (dist > viewConfiguration.touchSlop) {
                                            if (scale > 1.02f) {
                                                mode = CanvasGestureMode.SINGLE_FINGER_PAN
                                                val pan = event.calculatePan()
                                                val maxPx = (currentViewport.boxWidth * (scale - 1f)) / 2f
                                                val maxPy = (currentViewport.boxHeight * (scale - 1f)) / 2f
                                                panX = (panX + pan.x).coerceIn(-maxPx, maxPx)
                                                panY = (panY + pan.y).coerceIn(-maxPy, maxPy)
                                                activeChange.consume()
                                            } else {
                                                // Finger swiped while unzoomed without long press
                                                break
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
        ) {
            // Transformed Image + Material 3 Expressive Selection Highlight Overlay
            // Unselected word bounding boxes are intentionally NEVER painted (kept 100% transparent).
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = panX
                        translationY = panY
                    }
            ) {
                if (imageBitmap != null) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = "OCR image for text selection",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val sel = activeSelection ?: return@Canvas
                    val padX = (viewport.imgDisplayWidth * 0.004f).coerceIn(2f, 6f)
                    val padY = (viewport.imgDisplayHeight * 0.0025f).coerceIn(1.5f, 4f)
                    val corner = 9f / scale.coerceAtLeast(1f)
                    val strokeW = (2.2f / scale.coerceAtLeast(1f)).coerceAtLeast(0.8f)

                    sel.mergedRects.forEach { r ->
                        val x = (viewport.imgOffsetX + r.left * viewport.imgDisplayWidth - padX)
                            .coerceAtLeast(viewport.imgOffsetX)
                        val y = (viewport.imgOffsetY + r.top * viewport.imgDisplayHeight - padY)
                            .coerceAtLeast(viewport.imgOffsetY)
                        val maxR = viewport.imgOffsetX + viewport.imgDisplayWidth
                        val maxB = viewport.imgOffsetY + viewport.imgDisplayHeight
                        val right = (viewport.imgOffsetX + r.right * viewport.imgDisplayWidth + padX).coerceAtMost(maxR)
                        val bottom = (viewport.imgOffsetY + r.bottom * viewport.imgDisplayHeight + padY).coerceAtMost(maxB)
                        val w = (right - x).coerceAtLeast(6f)
                        val h = (bottom - y).coerceAtLeast(6f)

                        drawRoundRect(
                            color = primaryColor.copy(alpha = 0.28f),
                            topLeft = Offset(x, y),
                            size = Size(w, h),
                            cornerRadius = CornerRadius(corner, corner)
                        )
                        drawRoundRect(
                            color = primaryColor.copy(alpha = 0.88f),
                            topLeft = Offset(x, y),
                            size = Size(w, h),
                            cornerRadius = CornerRadius(corner, corner),
                            style = Stroke(width = strokeW)
                        )
                    }
                }
            }

            // Crisp unscaled 48dp accessible selection handles anchored in screen coordinates
            if (activeSelection != null) {
                val touchSizePx = with(density) { 48.dp.toPx() }
                val startScreen = OcrSelectionGeometry.normalizedToScreen(
                    normX = activeSelection.startHandleRect.left,
                    normY = activeSelection.startHandleRect.bottom,
                    viewport = viewport,
                    scale = scale,
                    panX = panX,
                    panY = panY
                )
                val endScreen = OcrSelectionGeometry.normalizedToScreen(
                    normX = activeSelection.endHandleRect.right,
                    normY = activeSelection.endHandleRect.bottom,
                    viewport = viewport,
                    scale = scale,
                    panX = panX,
                    panY = panY
                )

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (startScreen.x - touchSizePx / 2f).roundToInt(),
                                (startScreen.y - 6.dp.toPx()).roundToInt()
                            )
                        }
                        .size(48.dp)
                        .semantics { contentDescription = "Selection start handle" }
                        .testTag("ocr_sel_start_handle")
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 10.dp, bottomStart = 10.dp, bottomEnd = 10.dp))
                            .background(primaryColor)
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (endScreen.x - touchSizePx / 2f).roundToInt(),
                                (endScreen.y - 6.dp.toPx()).roundToInt()
                            )
                        }
                        .size(48.dp)
                        .semantics { contentDescription = "Selection end handle" }
                        .testTag("ocr_sel_end_handle")
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 2.dp, bottomStart = 10.dp, bottomEnd = 10.dp))
                            .background(primaryColor)
                    )
                }
            }
        }

        // Zoom badge + 1-tap reset when zoomed in
        AnimatedVisibility(
            visible = scale > 1.05f,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
        ) {
            Surface(
                onClick = {
                    scale = 1f
                    panX = 0f
                    panY = 0f
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.testTag("ocr_zoom_reset")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ZoomOutMap,
                        contentDescription = "Reset zoom",
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = String.format(Locale.US, "%.1fx", scale),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Helper hint pill when no selection is active
        if (activeSelection == null && normalizedWords.isNotEmpty() && !showCopiedPill) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(10.dp)
            ) {
                Text(
                    text = "Tap or long-press text to select · Pinch to zoom",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Immediate visual confirmation after copying selected OCR text
        AnimatedVisibility(
            visible = showCopiedPill,
            enter = fadeIn() + scaleIn(initialScale = 0.92f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier.testTag("ocr_copied_feedback_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Copied selected text",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        // Offline Contextual Floating Selection Action Menu positioned away from active selection
        AnimatedVisibility(
            visible = activeSelection != null,
            enter = fadeIn() + scaleIn(
                initialScale = 0.94f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)
            ),
            exit = fadeOut() + scaleOut(targetScale = 0.94f),
            modifier = Modifier
                .align(
                    if (activeSelection != null) {
                        val avgNormY = activeSelection.mergedRects.map { (it.top + it.bottom) / 2f }.average().toFloat()
                        val avgScreen = OcrSelectionGeometry.normalizedToScreen(
                            normX = 0.5f,
                            normY = avgNormY,
                            viewport = viewport,
                            scale = scale,
                            panX = panX,
                            panY = panY
                        )
                        if (avgScreen.y < viewport.boxHeight * 0.45f) Alignment.BottomCenter else Alignment.TopCenter
                    } else {
                        Alignment.BottomCenter
                    }
                )
                .padding(10.dp)
        ) {
            val sel = activeSelection
            if (sel != null) {
                OcrImageSelectionToolbar(
                    selectedText = sel.selectedText,
                    onCopy = {
                        copiedFeedbackCount++
                        onCopySelection(sel.selectedText)
                    },
                    onShare = { onShareSelection(sel.selectedText) },
                    onSelectAll = onSelectAllWords,
                    onClear = onClearSelection
                )
            }
        }
    }
}

@Composable
fun OcrImageSelectionToolbar(
    selectedText: String,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dockStyle = rememberFloatingDockStyle()
    var justCopied by remember(selectedText) { mutableStateOf(false) }

    LaunchedEffect(justCopied) {
        if (justCopied) {
            delay(1500)
            justCopied = false
        }
    }

    val wordCount = remember(selectedText) {
        selectedText.split(Regex("\\s+")).count { it.isNotBlank() }
    }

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
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$wordCount word(s) selected",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                )
                IconButton(
                    onClick = onClear,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("ocr_sel_close")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Clear selection",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectionActionChip(
                    icon = if (justCopied) Icons.Filled.Check else Icons.Outlined.ContentCopy,
                    label = if (justCopied) "Copied" else "Copy",
                    description = "Copy Selected Text",
                    testTag = "ocr_sel_copy",
                    onClick = {
                        justCopied = true
                        onCopy()
                    }
                )
                SelectionActionChip(
                    icon = Icons.Outlined.Share,
                    label = "Share",
                    description = "Share Selected Text",
                    testTag = "ocr_sel_share",
                    onClick = onShare
                )
                SelectionActionChip(
                    icon = Icons.Outlined.SelectAll,
                    label = "Select All",
                    description = "Select All",
                    testTag = "ocr_sel_select_all",
                    onClick = onSelectAll
                )
                SelectionActionChip(
                    icon = Icons.Outlined.Clear,
                    label = "Clear",
                    description = "Clear Selection",
                    testTag = "ocr_sel_clear",
                    onClick = onClear
                )
            }
        }
    }
}

@Composable
private fun SelectionActionChip(
    icon: ImageVector,
    label: String,
    description: String,
    testTag: String,
    onClick: () -> Unit
) {
    FilledTonalButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .semantics { contentDescription = description }
            .testTag(testTag)
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
