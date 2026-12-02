package com.example.ui.scanner

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.scanner.DocumentFilter
import com.example.data.scanner.DocumentImageProcessor
import com.example.data.scanner.DocumentQuad
import com.example.data.scanner.NormPoint
import com.example.data.scanner.ScannedPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun ScannerPagePreviewStage(
    page: ScannedPage,
    modifier: Modifier = Modifier
) {
    var compareOriginal by remember { mutableStateOf(false) }

    val previewBitmap by produceState<Bitmap?>(
        initialValue = null,
        page.id,
        page.sourceFilePath,
        page.quad,
        page.rotationDegrees,
        page.filter,
        page.revision,
        compareOriginal
    ) {
        value = withContext(Dispatchers.IO) {
            DocumentImageProcessor.renderProcessedPageBitmap(
                page = page,
                maxDimensionPx = 1280,
                overrideFilter = if (compareOriginal) DocumentFilter.ORIGINAL else page.filter,
                applyCrop = true
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
        contentAlignment = Alignment.Center
    ) {
        val bmp = previewBitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Processed scanned page preview",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp)
            )
        }

        // Hold-to-compare Original vs Enhanced button
        Surface(
            shape = CircleShape,
            color = if (compareOriginal) {
                MaterialTheme.colorScheme.tertiaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
            },
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
                .minimumInteractiveComponentSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            compareOriginal = true
                            tryAwaitRelease()
                            compareOriginal = false
                        }
                    )
                }
                .testTag("scanner_compare_original_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Compare,
                    contentDescription = "Hold to compare original",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (compareOriginal) "Original" else "Hold: Original",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun ScannerCropPerspectivePanel(
    page: ScannedPage,
    onQuadChange: (DocumentQuad) -> Unit,
    onAutoDetect: () -> Unit,
    onFullPage: () -> Unit,
    onRotate: () -> Unit,
    onDoneCrop: () -> Unit,
    modifier: Modifier = Modifier
) {
    var workingQuad by remember(page.id, page.quad) { mutableStateOf(page.quad) }
    var activeHandleIndex by remember { mutableIntStateOf(-1) }

    val rawBitmap by produceState<Bitmap?>(
        initialValue = null,
        page.id,
        page.sourceFilePath
    ) {
        value = withContext(Dispatchers.IO) {
            DocumentImageProcessor.decodeSampledBitmapFromFile(page.sourceFilePath, 1100)
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val activeColor = MaterialTheme.colorScheme.tertiary
    val density = LocalDensity.current

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .padding(12.dp)
        ) {
            val bmp = rawBitmap
            if (bmp != null && !bmp.isRecycled) {
                val imageBmp: ImageBitmap = remember(bmp) { bmp.asImageBitmap() }
                val containerW = constraints.maxWidth.toFloat()
                val containerH = constraints.maxHeight.toFloat()
                val scale = min(containerW / bmp.width.toFloat(), containerH / bmp.height.toFloat())
                val drawW = bmp.width * scale
                val drawH = bmp.height * scale
                val offsetX = (containerW - drawW) / 2f
                val offsetY = (containerH - drawH) / 2f
                val imageRect = Rect(offsetX, offsetY, offsetX + drawW, offsetY + drawH)
                val touchRadiusPx = with(density) { 42.dp.toPx() }

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("scanner_crop_canvas")
                        .pointerInput(page.id, imageRect) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val corners = listOf(
                                        Offset(imageRect.left + workingQuad.topLeft.x * imageRect.width, imageRect.top + workingQuad.topLeft.y * imageRect.height),
                                        Offset(imageRect.left + workingQuad.topRight.x * imageRect.width, imageRect.top + workingQuad.topRight.y * imageRect.height),
                                        Offset(imageRect.left + workingQuad.bottomRight.x * imageRect.width, imageRect.top + workingQuad.bottomRight.y * imageRect.height),
                                        Offset(imageRect.left + workingQuad.bottomLeft.x * imageRect.width, imageRect.top + workingQuad.bottomLeft.y * imageRect.height)
                                    )
                                    var bestIdx = -1
                                    var bestDist = touchRadiusPx
                                    corners.forEachIndexed { idx, pt ->
                                        val d = hypot(pt.x - start.x, pt.y - start.y)
                                        if (d < bestDist) {
                                            bestDist = d
                                            bestIdx = idx
                                        }
                                    }
                                    activeHandleIndex = bestIdx
                                },
                                onDrag = { change, dragAmount ->
                                    val idx = activeHandleIndex
                                    if (idx in 0..3) {
                                        change.consume()
                                        val dx = dragAmount.x / imageRect.width.coerceAtLeast(1f)
                                        val dy = dragAmount.y / imageRect.height.coerceAtLeast(1f)
                                        fun movePt(p: NormPoint) = NormPoint(
                                            x = (p.x + dx).coerceIn(0f, 1f),
                                            y = (p.y + dy).coerceIn(0f, 1f)
                                        )
                                        workingQuad = when (idx) {
                                            0 -> workingQuad.copy(topLeft = movePt(workingQuad.topLeft), isDetectedPaper = true)
                                            1 -> workingQuad.copy(topRight = movePt(workingQuad.topRight), isDetectedPaper = true)
                                            2 -> workingQuad.copy(bottomRight = movePt(workingQuad.bottomRight), isDetectedPaper = true)
                                            else -> workingQuad.copy(bottomLeft = movePt(workingQuad.bottomLeft), isDetectedPaper = true)
                                        }
                                    }
                                },
                                onDragEnd = {
                                    activeHandleIndex = -1
                                    onQuadChange(workingQuad)
                                },
                                onDragCancel = {
                                    activeHandleIndex = -1
                                }
                            )
                        }
                ) {
                    drawImage(
                        image = imageBmp,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(bmp.width, bmp.height),
                        dstOffset = IntOffset(offsetX.roundToInt(), offsetY.roundToInt()),
                        dstSize = IntSize(drawW.roundToInt(), drawH.roundToInt())
                    )

                    val pts = listOf(
                        Offset(imageRect.left + workingQuad.topLeft.x * imageRect.width, imageRect.top + workingQuad.topLeft.y * imageRect.height),
                        Offset(imageRect.left + workingQuad.topRight.x * imageRect.width, imageRect.top + workingQuad.topRight.y * imageRect.height),
                        Offset(imageRect.left + workingQuad.bottomRight.x * imageRect.width, imageRect.top + workingQuad.bottomRight.y * imageRect.height),
                        Offset(imageRect.left + workingQuad.bottomLeft.x * imageRect.width, imageRect.top + workingQuad.bottomLeft.y * imageRect.height)
                    )

                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        lineTo(pts[1].x, pts[1].y)
                        lineTo(pts[2].x, pts[2].y)
                        lineTo(pts[3].x, pts[3].y)
                        close()
                    }
                    drawPath(path = path, color = primaryColor.copy(alpha = 0.14f))
                    drawPath(path = path, color = primaryColor, style = Stroke(width = 2.5.dp.toPx()))

                    pts.forEachIndexed { idx, corner ->
                        val isActive = idx == activeHandleIndex
                        val c = if (isActive) activeColor else primaryColor
                        drawCircle(color = Color.White, radius = if (isActive) 13.dp.toPx() else 10.dp.toPx(), center = corner)
                        drawCircle(color = c, radius = if (isActive) 9.dp.toPx() else 7.dp.toPx(), center = corner)
                    }

                    // Magnifier loupe while dragging a corner handle
                    if (activeHandleIndex in 0..3) {
                        val normCorner = workingQuad.asList()[activeHandleIndex]
                        val loupeSize = 96.dp.toPx()
                        val loupeMargin = 12.dp.toPx()
                        val srcCropSize = (min(bmp.width, bmp.height) * 0.18f).roundToInt().coerceAtLeast(36)
                        val cx = (normCorner.x * bmp.width).roundToInt().coerceIn(srcCropSize / 2, (bmp.width - srcCropSize / 2).coerceAtLeast(srcCropSize / 2))
                        val cy = (normCorner.y * bmp.height).roundToInt().coerceIn(srcCropSize / 2, (bmp.height - srcCropSize / 2).coerceAtLeast(srcCropSize / 2))
                        val srcLeft = (cx - srcCropSize / 2).coerceIn(0, (bmp.width - srcCropSize).coerceAtLeast(0))
                        val srcTop = (cy - srcCropSize / 2).coerceIn(0, (bmp.height - srcCropSize).coerceAtLeast(0))
                        val dstX = if (normCorner.x < 0.5f) size.width - loupeSize - loupeMargin else loupeMargin
                        val dstY = loupeMargin

                        drawCircle(
                            color = Color.White,
                            radius = loupeSize / 2f + 3.dp.toPx(),
                            center = Offset(dstX + loupeSize / 2f, dstY + loupeSize / 2f)
                        )
                        drawImage(
                            image = imageBmp,
                            srcOffset = IntOffset(srcLeft, srcTop),
                            srcSize = IntSize(
                                srcCropSize.coerceAtMost(bmp.width - srcLeft),
                                srcCropSize.coerceAtMost(bmp.height - srcTop)
                            ),
                            dstOffset = IntOffset(dstX.roundToInt(), dstY.roundToInt()),
                            dstSize = IntSize(loupeSize.roundToInt(), loupeSize.roundToInt())
                        )
                        val loupeCenter = Offset(dstX + loupeSize / 2f, dstY + loupeSize / 2f)
                        drawLine(
                            color = activeColor,
                            start = Offset(loupeCenter.x - 10.dp.toPx(), loupeCenter.y),
                            end = Offset(loupeCenter.x + 10.dp.toPx(), loupeCenter.y),
                            strokeWidth = 2.dp.toPx()
                        )
                        drawLine(
                            color = activeColor,
                            start = Offset(loupeCenter.x, loupeCenter.y - 10.dp.toPx()),
                            end = Offset(loupeCenter.x, loupeCenter.y + 10.dp.toPx()),
                            strokeWidth = 2.dp.toPx()
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onAutoDetect,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("scanner_crop_auto")
            ) {
                Icon(Icons.Filled.AutoFixHigh, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Auto")
            }
            OutlinedButton(
                onClick = onFullPage,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("scanner_crop_full")
            ) {
                Icon(Icons.Filled.CropFree, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Full")
            }
            OutlinedButton(
                onClick = onRotate,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("scanner_crop_rotate")
            ) {
                Icon(Icons.Filled.RotateRight, null, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = {
                    onQuadChange(workingQuad)
                    onDoneCrop()
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("scanner_crop_done")
            ) {
                Icon(Icons.Filled.Check, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Apply")
            }
        }
    }
}

@Composable
fun ScannerFilterStrip(
    selectedFilter: DocumentFilter,
    onSelectFilter: (DocumentFilter) -> Unit,
    onApplyToAll: () -> Unit,
    pageCount: Int,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(DocumentFilter.entries) { filter ->
                FilterChip(
                    selected = filter == selectedFilter,
                    onClick = { onSelectFilter(filter) },
                    label = { Text(filter.label) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("scanner_filter_${filter.name.lowercase()}")
                )
            }
        }
        if (pageCount > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onApplyToAll,
                    modifier = Modifier.testTag("scanner_filter_apply_all")
                ) {
                    Icon(Icons.Filled.DoneAll, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Apply ${selectedFilter.label} to all $pageCount pages")
                }
            }
        }
    }
}
