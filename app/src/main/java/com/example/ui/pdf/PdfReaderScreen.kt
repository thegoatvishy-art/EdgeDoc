package com.example.ui.pdf

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FormatColorText
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.db.PdfNoteEntity
import com.example.data.pdf.PdfHighlightItem
import com.example.data.pdf.PdfLinkAnnotationItem
import com.example.data.pdf.PdfLinkTarget
import com.example.data.pdf.PdfPlacedSignatureItem
import com.example.data.pdf.PdfSelectableWord
import com.example.data.pdf.PdfTextSelection
import com.example.data.pdf.PdfWordHighlight
import com.example.data.pdf.TranslationLanguage
import com.example.data.preferences.PdfPageBackground
import com.example.data.preferences.PdfScrollOrientation
import com.example.ui.components.performDockTickHaptic
import com.example.ui.components.rememberFloatingDockStyle
import com.example.ui.theme.EdgeDocMotion
import com.example.ui.theme.LocalReduceMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private val NightModeColorFilter = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -1f, 0f, 0f, 0f, 245f,
            0f, -1f, 0f, 0f, 245f,
            0f, 0f, -1f, 0f, 245f,
            0f, 0f, 0f, 1f, 0f
        )
    )
)

@Composable
fun PdfReaderScreen(
    viewModel: PdfReaderViewModel,
    hapticsEnabled: Boolean = true,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        when (val state = uiState) {
            is PdfReaderUiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Opening document…",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            is PdfReaderUiState.PasswordRequired -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    com.example.ui.components.PdfPasswordDialog(
                        documentTitle = state.title,
                        errorMessage = state.errorMessage,
                        isValidating = state.isValidating,
                        onOpenPdf = { password -> viewModel.submitPassword(password) },
                        onCancel = onBack
                    )
                }
            }

            is PdfReaderUiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.pdf_reader_error_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                TextButton(onClick = onBack) {
                                    Text(stringResource(R.string.cd_back))
                                }
                                Button(onClick = { viewModel.openDocument() }) {
                                    Text(stringResource(R.string.action_retry))
                                }
                            }
                        }
                    }
                }
            }

            is PdfReaderUiState.Ready -> {
                PdfReaderContent(
                    state = state,
                    viewModel = viewModel,
                    hapticsEnabled = hapticsEnabled,
                    onBack = onBack
                )
            }
        }
    }
}

@Composable
private fun PdfReaderContent(
    state: PdfReaderUiState.Ready,
    viewModel: PdfReaderViewModel,
    hapticsEnabled: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        viewModel.showStatusMessage("Copied to clipboard.")
    }

    fun sharePlainText(text: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(intent, "Share text"))
        }.onFailure {
            viewModel.showStatusMessage("No app available to share text.")
        }
    }

    fun openExternalUrl(url: String) {
        val safeUrl = com.example.data.pdf.PdfDocumentInspectorHelper.sanitizeExternalLinkUri(url)
        if (safeUrl == null) {
            viewModel.showStatusMessage("Unsupported or invalid link.")
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl))
            context.startActivity(Intent.createChooser(intent, "Open link"))
        }.onFailure {
            viewModel.showStatusMessage("No app found to open this link.")
        }
    }

    BackHandler(
        enabled = state.activeSelection != null ||
            state.draftSignature != null ||
            state.activeSheet != null ||
            state.isSearchPanelOpen ||
            state.isTextMode
    ) {
        when {
            state.activeSelection != null -> viewModel.clearSelection()
            state.draftSignature != null -> viewModel.cancelDraftSignature()
            state.activeSheet != null -> viewModel.dismissToolsSheet()
            state.isSearchPanelOpen -> viewModel.closeSearchPanel()
            state.isTextMode -> viewModel.toggleTextMode()
        }
    }

    if (state.isTextMode) {
        Box(modifier = Modifier.fillMaxSize()) {
            PdfTextModeView(
                title = state.title,
                pageCount = state.pageCount,
                initialPage = state.currentPage,
                fontSizeSp = state.textModeFontSizeSp,
                nightMode = state.nightMode,
                pageBackground = state.pageBackground,
                onFontSizeChange = viewModel::updateTextModeFontSize,
                onCurrentPageChanged = viewModel::onCurrentPageChanged,
                onLoadPageText = viewModel::getPageTextForTextMode,
                onCopyPageText = { copyToClipboard("PDF Page Text", it) },
                onExitTextMode = viewModel::toggleTextMode,
                onBack = onBack
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(16.dp)
            )
        }
        return
    }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.initialScrollPage)
    val hPagerState = rememberPagerState(
        initialPage = state.initialScrollPage.coerceIn(0, (state.pageCount - 1).coerceAtLeast(0)),
        pageCount = { state.pageCount.coerceAtLeast(1) }
    )
    val vPagerState = rememberPagerState(
        initialPage = state.initialScrollPage.coerceIn(0, (state.pageCount - 1).coerceAtLeast(0)),
        pageCount = { state.pageCount.coerceAtLeast(1) }
    )

    var controlsVisible by remember { mutableStateOf(true) }
    var showGoToPageDialog by remember { mutableStateOf(false) }
    val reduceMotion = LocalReduceMotion.current

    var liveScale by remember { mutableFloatStateOf(state.zoomScale) }
    var settledZoom by remember { mutableFloatStateOf(state.zoomScale) }
    var isPinching by remember { mutableStateOf(false) }
    var panOffsetX by remember { mutableFloatStateOf(0f) }
    var panOffsetY by remember { mutableFloatStateOf(0f) }
    var zoomAnimJob by remember { mutableStateOf<Job?>(null) }

    val latestSearchOpen by rememberUpdatedState(state.isSearchPanelOpen)

    val continuousVisiblePage by remember { derivedStateOf { listState.firstVisibleItemIndex } }

    LaunchedEffect(state.scrollOrientation, continuousVisiblePage) {
        if (state.scrollOrientation == PdfScrollOrientation.VERTICAL_CONTINUOUS) {
            viewModel.onCurrentPageChanged(continuousVisiblePage)
        }
    }

    LaunchedEffect(state.scrollOrientation, hPagerState) {
        if (state.scrollOrientation == PdfScrollOrientation.HORIZONTAL_PAGED) {
            snapshotFlow { hPagerState.currentPage }
                .distinctUntilChanged()
                .collect { page -> viewModel.onCurrentPageChanged(page) }
        }
    }

    LaunchedEffect(state.scrollOrientation, vPagerState) {
        if (state.scrollOrientation == PdfScrollOrientation.VERTICAL_PAGED) {
            snapshotFlow { vPagerState.currentPage }
                .distinctUntilChanged()
                .collect { page -> viewModel.onCurrentPageChanged(page) }
        }
    }

    // Keep pagers synced when orientation preference changes
    LaunchedEffect(state.scrollOrientation) {
        val target = state.currentPage.coerceIn(0, (state.pageCount - 1).coerceAtLeast(0))
        when (state.scrollOrientation) {
            PdfScrollOrientation.VERTICAL_CONTINUOUS -> listState.scrollToItem(target)
            PdfScrollOrientation.HORIZONTAL_PAGED -> hPagerState.scrollToPage(target)
            PdfScrollOrientation.VERTICAL_PAGED -> vPagerState.scrollToPage(target)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.pageJumpEvents.collectLatest { targetPage ->
            val clamped = targetPage.coerceIn(0, (state.pageCount - 1).coerceAtLeast(0))
            when (state.scrollOrientation) {
                PdfScrollOrientation.VERTICAL_CONTINUOUS -> {
                    val dist = abs(listState.firstVisibleItemIndex - clamped)
                    if (state.smoothTransitions && dist <= 6) {
                        listState.animateScrollToItem(clamped)
                    } else {
                        listState.scrollToItem(clamped)
                    }
                }
                PdfScrollOrientation.HORIZONTAL_PAGED -> {
                    if (state.smoothTransitions && abs(hPagerState.currentPage - clamped) <= 4) {
                        hPagerState.animateScrollToPage(clamped)
                    } else {
                        hPagerState.scrollToPage(clamped)
                    }
                }
                PdfScrollOrientation.VERTICAL_PAGED -> {
                    if (state.smoothTransitions && abs(vPagerState.currentPage - clamped) <= 4) {
                        vPagerState.animateScrollToPage(clamped)
                    } else {
                        vPagerState.scrollToPage(clamped)
                    }
                }
            }
        }
    }

    fun animateZoomTo(targetScale: Float, syncViewModel: Boolean = true) {
        val clamped = targetScale.coerceIn(1f, 5f)
        zoomAnimJob?.cancel()
        zoomAnimJob = scope.launch {
            val anim = Animatable(liveScale)
            anim.animateTo(
                targetValue = clamped,
                animationSpec = spring(
                    dampingRatio = 0.88f,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) {
                liveScale = value
                if (value <= 1.01f) {
                    panOffsetX = 0f
                    panOffsetY = 0f
                }
            }
            settledZoom = clamped
            if (syncViewModel) {
                viewModel.setZoomScale(clamped)
            }
        }
    }

    LaunchedEffect(state.zoomScale) {
        if (!isPinching && abs(state.zoomScale - liveScale) > 0.02f) {
            animateZoomTo(state.zoomScale, syncViewModel = false)
        } else {
            settledZoom = state.zoomScale
        }
    }

    val backgroundColor = when {
        state.nightMode -> Color(0xFF0B0E14)
        state.pageBackground == PdfPageBackground.DARK_CHARCOAL -> Color(0xFF1A1D24)
        state.pageBackground == PdfPageBackground.WARM_SEPIA -> Color(0xFFE7DEC9)
        state.pageBackground == PdfPageBackground.SOFT_GRAY -> Color(0xFFDDE1E7)
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }

    val pageSurfaceTint = when {
        state.nightMode -> Color(0xFF141820)
        state.pageBackground == PdfPageBackground.WARM_SEPIA -> Color(0xFFFAF3E3)
        state.pageBackground == PdfPageBackground.SOFT_GRAY -> Color(0xFFF3F4F6)
        state.pageBackground == PdfPageBackground.DARK_CHARCOAL -> Color(0xFF232730)
        else -> Color.White
    }

    val searchHighlightsByPage = remember(state.searchMatches) {
        state.searchMatches.flatMap { it.highlights }.groupBy { it.pageIndex }
    }
    val activeSearchHighlights = remember(state.searchMatches, state.activeMatchIndex) {
        state.searchMatches.getOrNull(state.activeMatchIndex)?.highlights.orEmpty()
    }
    val userHighlightsByPage = remember(state.highlights) {
        state.highlights.groupBy { it.pageIndex }
    }
    val notesByPage = remember(state.documentNotes) {
        state.documentNotes.groupBy { it.pageIndex }
    }
    val signaturesByPage = remember(state.placedSignatures) {
        state.placedSignatures.groupBy { it.pageIndex }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor)
            .clipToBounds()
    ) {
        val density = LocalDensity.current
        val viewportWidthPxF = with(density) { maxWidth.toPx() }.coerceAtLeast(360f)
        val viewportHeightPxF = with(density) { maxHeight.toPx() }.coerceAtLeast(480f)
        val viewportWidthPx = viewportWidthPxF.roundToInt()
        val viewportHeight = maxHeight

        val renderTargetWidthPx = remember(viewportWidthPx, settledZoom) {
            val multiplier = when {
                settledZoom > 2.4f -> 2.1f
                settledZoom > 1.5f -> 1.6f
                else -> 1.2f
            }
            (viewportWidthPx * multiplier).roundToInt().coerceIn(480, 2200)
        }

        val viewerScrollEnabled = liveScale <= 1.02f && !isPinching && state.draftSignature == null

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(viewportWidthPxF, viewportHeightPxF, state.draftSignature) {
                    if (state.draftSignature != null) return@pointerInput
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial
                        )
                        val touchSlop = viewConfiguration.touchSlop
                        var multiTouchUsed = false
                        var isPanningZoomed = false
                        var downPos = firstDown.position
                        var movedPastSlop = false

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount == 0) {
                                if (multiTouchUsed) {
                                    isPinching = false
                                    if (liveScale < 1.03f) {
                                        animateZoomTo(1f, syncViewModel = true)
                                    } else {
                                        settledZoom = liveScale
                                        viewModel.setZoomScale(liveScale)
                                    }
                                } else if (isPanningZoomed) {
                                    settledZoom = liveScale
                                }
                                break
                            }

                            if (pressedCount >= 2) {
                                multiTouchUsed = true
                                isPinching = true
                                zoomAnimJob?.cancel()

                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)

                                val current = liveScale
                                val nextScale = (current * zoomChange).coerceIn(1f, 5f)
                                val factor = if (current > 0f) nextScale / current else 1f
                                liveScale = nextScale

                                if (nextScale <= 1.01f) {
                                    panOffsetX = 0f
                                    panOffsetY = 0f
                                } else {
                                    val cx = centroid.x - viewportWidthPxF / 2f
                                    val cy = centroid.y - viewportHeightPxF / 2f
                                    val maxPanX = (viewportWidthPxF * (nextScale - 1f)) / 2f
                                    val maxPanY = (viewportHeightPxF * (nextScale - 1f)) / 2f
                                    panOffsetX = ((panOffsetX - cx) * factor + cx + panChange.x)
                                        .coerceIn(-maxPanX, maxPanX)
                                    panOffsetY = ((panOffsetY - cy) * factor + cy + panChange.y)
                                        .coerceIn(-maxPanY, maxPanY)
                                }

                                event.changes.forEach { change ->
                                    if (change.positionChanged()) change.consume()
                                }
                            } else if (!multiTouchUsed && liveScale > 1.02f) {
                                val change = event.changes.firstOrNull { it.pressed } ?: continue
                                val pan = event.calculatePan()
                                if (!movedPastSlop) {
                                    val dist = hypot(
                                        change.position.x - downPos.x,
                                        change.position.y - downPos.y
                                    )
                                    if (dist > touchSlop) {
                                        movedPastSlop = true
                                        isPanningZoomed = true
                                    }
                                }
                                if (movedPastSlop) {
                                    val maxPanX = (viewportWidthPxF * (liveScale - 1f)) / 2f
                                    val maxPanY = (viewportHeightPxF * (liveScale - 1f)) / 2f
                                    panOffsetX = (panOffsetX + pan.x).coerceIn(-maxPanX, maxPanX)
                                    panOffsetY = (panOffsetY + pan.y).coerceIn(-maxPanY, maxPanY)
                                    if (change.positionChanged()) change.consume()
                                }
                            } else if (multiTouchUsed) {
                                val change = event.changes.firstOrNull { it.pressed }
                                if (change != null && liveScale > 1.02f) {
                                    val pan = event.calculatePan()
                                    val maxPanX = (viewportWidthPxF * (liveScale - 1f)) / 2f
                                    val maxPanY = (viewportHeightPxF * (liveScale - 1f)) / 2f
                                    panOffsetX = (panOffsetX + pan.x).coerceIn(-maxPanX, maxPanX)
                                    panOffsetY = (panOffsetY + pan.y).coerceIn(-maxPanY, maxPanY)
                                    if (change.positionChanged()) change.consume()
                                }
                            } else {
                                val change = event.changes.firstOrNull { it.pressed }
                                if (change != null && !change.previousPressed) {
                                    downPos = change.position
                                }
                            }
                        }
                    }
                }
        ) {
            val zoomLayerModifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = liveScale
                    scaleY = liveScale
                    translationX = panOffsetX
                    translationY = panOffsetY
                }

            val pageRenderer: @Composable (Int) -> Unit = { pageIndex ->
                PdfPageItem(
                    pageIndex = pageIndex,
                    reloadRevision = state.reloadRevision,
                    fitMode = state.fitMode,
                    viewportHeightDp = viewportHeight,
                    renderTargetWidthPx = renderTargetWidthPx,
                    nightMode = state.nightMode,
                    pageSurfaceColor = pageSurfaceTint,
                    searchHighlights = searchHighlightsByPage[pageIndex].orEmpty(),
                    activeSearchHighlights = activeSearchHighlights.filter { it.pageIndex == pageIndex },
                    userHighlights = userHighlightsByPage[pageIndex].orEmpty(),
                    activeSelection = state.activeSelection?.takeIf { it.pageIndex == pageIndex },
                    pageNotes = if (state.showNoteMarkers) notesByPage[pageIndex].orEmpty() else emptyList(),
                    placedSignatures = signaturesByPage[pageIndex].orEmpty(),
                    draftSignature = state.draftSignature?.takeIf { it.pageIndex == pageIndex },
                    viewModel = viewModel,
                    onBackgroundTap = {
                        if (state.activeSelection != null) {
                            viewModel.clearSelection()
                        } else if (state.activePreviewNote != null) {
                            viewModel.dismissNotePreview()
                        } else if (!latestSearchOpen) {
                            controlsVisible = !controlsVisible
                        }
                    },
                    onDoubleTap = {
                        val nextZoom = if (liveScale > 1.2f) 1f else 2.4f
                        animateZoomTo(nextZoom, syncViewModel = true)
                    },
                    onLinkClicked = { link ->
                        when (val target = link.target) {
                            is PdfLinkTarget.InternalPage -> {
                                viewModel.jumpToPage(target.pageIndex)
                                viewModel.showStatusMessage("Jumped to Page ${target.pageIndex + 1}")
                            }
                            is PdfLinkTarget.ExternalUri -> openExternalUrl(target.uri)
                        }
                    },
                    selectedNoteId = state.activePreviewNote?.id,
                    onNoteMarkerClicked = { note -> viewModel.previewNoteMarker(note) }
                )
            }

            when (state.scrollOrientation) {
                PdfScrollOrientation.VERTICAL_CONTINUOUS -> {
                    LazyColumn(
                        state = listState,
                        userScrollEnabled = viewerScrollEnabled,
                        contentPadding = PaddingValues(top = 84.dp, bottom = 116.dp, start = 8.dp, end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(state.pageSpacingDp.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = zoomLayerModifier.testTag("pdf_vertical_list")
                    ) {
                        items(
                            count = state.pageCount,
                            key = { index -> "${state.uri}_${state.reloadRevision}_$index" }
                        ) { pageIndex ->
                            pageRenderer(pageIndex)
                        }
                    }
                }

                PdfScrollOrientation.HORIZONTAL_PAGED -> {
                    HorizontalPager(
                        state = hPagerState,
                        userScrollEnabled = viewerScrollEnabled,
                        beyondViewportPageCount = 1,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 84.dp),
                        pageSpacing = state.pageSpacingDp.dp,
                        modifier = zoomLayerModifier.testTag("pdf_horizontal_pager")
                    ) { pageIndex ->
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            pageRenderer(pageIndex)
                        }
                    }
                }

                PdfScrollOrientation.VERTICAL_PAGED -> {
                    VerticalPager(
                        state = vPagerState,
                        userScrollEnabled = viewerScrollEnabled,
                        beyondViewportPageCount = 1,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 84.dp),
                        pageSpacing = state.pageSpacingDp.dp,
                        modifier = zoomLayerModifier.testTag("pdf_vertical_pager")
                    ) { pageIndex ->
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            pageRenderer(pageIndex)
                        }
                    }
                }
            }
        }

        // Floating Monet-Themed Top Overlay Dock
        AnimatedVisibility(
            visible = (controlsVisible || state.isSearchPanelOpen || state.isReloading) && state.draftSignature == null,
            enter = fadeIn(EdgeDocMotion.panelSpring(reduceMotion)) +
                slideInVertically(EdgeDocMotion.panelSpring(reduceMotion)) { -it / 2 },
            exit = fadeOut(EdgeDocMotion.panelSpring(reduceMotion)) +
                slideOutVertically(EdgeDocMotion.panelSpring(reduceMotion)) { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            PdfReaderTopDock(
                state = state,
                liveScale = liveScale,
                hapticsEnabled = hapticsEnabled,
                onBack = onBack,
                onExecuteAction = viewModel::executeTopDockAction,
                onOpenCustomizeToolbar = viewModel::openCustomizeToolbar,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        // Contextual 2-row Text Selection Toolbar (positioned smartly away from selection center)
        val activeSel = state.activeSelection
        if (activeSel != null) {
            val avgTopNorm = activeSel.mergedRects.map { it.top }.average().toFloat()
            val toolbarAlign = if (avgTopNorm < 0.45f) Alignment.BottomCenter else Alignment.TopCenter
            val toolbarPad = if (toolbarAlign == Alignment.BottomCenter) {
                Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 96.dp, start = 12.dp, end = 12.dp)
            } else {
                Modifier
                    .statusBarsPadding()
                    .padding(top = 74.dp, start = 12.dp, end = 12.dp)
            }

            Box(
                modifier = Modifier
                    .align(toolbarAlign)
                    .then(toolbarPad)
            ) {
                PdfTextSelectionToolbar(
                    selectedColorKey = state.defaultHighlightColor,
                    onHighlightColorClick = { color ->
                        performDockTickHaptic(view, hapticsEnabled)
                        viewModel.highlightActiveSelection(color)
                    },
                    onCopy = {
                        copyToClipboard("PDF Selection", activeSel.selectedText)
                        viewModel.clearSelection()
                    },
                    onShare = {
                        sharePlainText(activeSel.selectedText)
                        viewModel.clearSelection()
                    },
                    onSearchOnline = {
                        val q = URLEncoder.encode(activeSel.selectedText.take(200), "UTF-8")
                        openExternalUrl("https://www.google.com/search?q=$q")
                        viewModel.clearSelection()
                    },
                    onAddNote = viewModel::openAddNoteFromSelection,
                    onTranslate = viewModel::openTranslateForSelection,
                    onClose = viewModel::clearSelection
                )
            }
        }

        // Anchored PDF Margin Note Preview Card (away from underlying text)
        val previewNote = state.activePreviewNote
        if (previewNote != null && state.activeSelection == null && state.draftSignature == null) {
            val previewAlign = if (previewNote.normY < 0.45f) Alignment.BottomCenter else Alignment.TopCenter
            val previewPad = if (previewAlign == Alignment.BottomCenter) {
                Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 104.dp, start = 16.dp, end = 16.dp)
            } else {
                Modifier
                    .statusBarsPadding()
                    .padding(top = 80.dp, start = 16.dp, end = 16.dp)
            }
            Box(
                modifier = Modifier
                    .align(previewAlign)
                    .then(previewPad)
            ) {
                PdfNoteAnchoredPreviewCard(
                    note = previewNote,
                    onOpenFull = {
                        viewModel.dismissNotePreview()
                        viewModel.openEditNote(previewNote)
                    },
                    onEdit = {
                        viewModel.dismissNotePreview()
                        viewModel.openEditNote(previewNote)
                    },
                    onDelete = {
                        viewModel.dismissNotePreview()
                        viewModel.deleteDocumentNote(previewNote.id)
                    },
                    onDismiss = viewModel::dismissNotePreview
                )
            }
        }

        // Bottom Monet-Themed Floating Dock + Word Search Bar + Snackbar
        AnimatedVisibility(
            visible = (controlsVisible || state.isSearchPanelOpen) && state.draftSignature == null,
            enter = fadeIn(EdgeDocMotion.panelSpring(reduceMotion)) +
                slideInVertically(EdgeDocMotion.panelSpring(reduceMotion)) { it / 2 },
            exit = fadeOut(EdgeDocMotion.panelSpring(reduceMotion)) +
                slideOutVertically(EdgeDocMotion.panelSpring(reduceMotion)) { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SnackbarHost(hostState = snackbarHostState)

                AnimatedVisibility(visible = state.isSearchPanelOpen) {
                    PdfWordSearchBar(
                        state = state,
                        onQueryChange = viewModel::updateSearchQuery,
                        onSubmitSearch = viewModel::submitWordSearch,
                        onPreviousMatch = viewModel::previousSearchMatch,
                        onNextMatch = viewModel::nextSearchMatch,
                        onClose = viewModel::closeSearchPanel
                    )
                }

                PdfFloatingDock(
                    currentPage = state.currentPage,
                    pageCount = state.pageCount,
                    isSearchActive = state.isSearchPanelOpen,
                    hapticsEnabled = hapticsEnabled,
                    onPageUp = viewModel::pageUp,
                    onOpenGoToPage = { showGoToPageDialog = true },
                    onPageDown = viewModel::pageDown,
                    onToggleSearch = viewModel::toggleSearchPanel
                )
            }
        }
    }

    if (state.isCustomizeToolbarOpen) {
        PdfCustomizeToolbarSheet(
            pinnedActionIds = state.pinnedTopActions,
            onTogglePin = viewModel::toggleToolbarActionPin,
            onMoveUp = { idx -> viewModel.moveToolbarAction(idx, idx - 1) },
            onMoveDown = { idx -> viewModel.moveToolbarAction(idx, idx + 1) },
            onRestoreDefaults = viewModel::restoreDefaultToolbarActions,
            onDismiss = viewModel::dismissCustomizeToolbar
        )
    }

    if (showGoToPageDialog) {
        PdfGoToPageDialog(
            currentPage = state.currentPage,
            pageCount = state.pageCount,
            onDismiss = { showGoToPageDialog = false },
            onGoToPage = { targetIndex ->
                showGoToPageDialog = false
                viewModel.jumpToPage(targetIndex)
            }
        )
    }

    when (state.activeSheet) {
        PdfToolsSheetType.TOC -> PdfTocModalSheet(
            outline = state.outlineNodes,
            isLoading = state.isLoadingOutline,
            currentPage = state.currentPage,
            onSelectPage = viewModel::jumpToPage,
            onDismiss = viewModel::dismissToolsSheet
        )
        PdfToolsSheetType.PAGE_TEXT -> PdfPageTextModalSheet(
            pageIndex = state.currentPage,
            content = state.activePageText,
            isLoading = state.isLoadingPageText,
            onRunOcrFallback = { viewModel.loadPageText(state.currentPage, allowOcrFallback = true) },
            onCopyAll = { copyToClipboard("Page ${state.currentPage + 1}", it) },
            onShareText = ::sharePlainText,
            onDismiss = viewModel::dismissToolsSheet
        )
        PdfToolsSheetType.HIGHLIGHTS -> PdfHighlightsModalSheet(
            highlights = state.highlights,
            onJumpToHighlight = viewModel::jumpToPage,
            onChangeHighlightColor = viewModel::changeHighlightColor,
            onDeleteHighlight = viewModel::deleteHighlight,
            onDismiss = viewModel::dismissToolsSheet
        )
        PdfToolsSheetType.NOTES -> PdfNotesModalSheet(
            notes = state.documentNotes,
            onAddNewNoteOnCurrentPage = viewModel::openAddNoteOnCurrentPage,
            onEditNote = viewModel::openEditNote,
            onDeleteNote = viewModel::deleteDocumentNote,
            onJumpToNotePage = viewModel::jumpToPage,
            onDismiss = viewModel::dismissToolsSheet
        )
        PdfToolsSheetType.PROPERTIES -> PdfFilePropertiesModalSheet(
            properties = state.fileProperties,
            isLoading = state.isLoadingProperties,
            onDismiss = viewModel::dismissToolsSheet
        )
        PdfToolsSheetType.SIGNATURES -> PdfSignaturePadModalSheet(
            savedSignatures = state.savedSignatures,
            placedSignatures = state.placedSignatures,
            onPlaceNewSignature = viewModel::startPlacingNewSignature,
            onReuseSavedSignature = viewModel::startPlacingSavedSignature,
            onDeleteSavedSignature = viewModel::deleteSavedSignature,
            onDeletePlacedSignature = viewModel::deletePlacedSignature,
            onExportSignedPdf = viewModel::exportSignedPdfCopy,
            onDismiss = viewModel::dismissToolsSheet
        )
        null -> Unit
    }

    if (state.noteEditorState.isOpen) {
        val ne = state.noteEditorState
        PdfNoteEditorDialog(
            initialNote = ne.existingNote,
            pageIndex = ne.pageIndex,
            anchorText = ne.anchorText,
            onSave = viewModel::saveNoteFromDialog,
            onDelete = ne.existingNote?.let { existing ->
                { viewModel.deleteDocumentNote(existing.id) }
            },
            onDismiss = viewModel::dismissNoteEditorDialog
        )
    }

    if (state.translationState.isOpen) {
        val ts = state.translationState
        PdfTranslateDialog(
            sourceText = ts.sourceText,
            sourceLanguage = ts.sourceLanguage,
            targetLanguage = ts.targetLanguage,
            isTranslating = ts.isTranslating,
            outcome = ts.outcome,
            onSourceLanguageChange = viewModel::setTranslationSourceLanguage,
            onTargetLanguageChange = viewModel::setTranslationTargetLanguage,
            onRetryTranslate = viewModel::performTranslation,
            onCopyTranslation = {
                copyToClipboard("Translation", it)
                viewModel.dismissTranslateDialog()
            },
            onOpenInBrowserTranslate = { text, target ->
                val encoded = URLEncoder.encode(text.take(400), "UTF-8")
                openExternalUrl("https://translate.google.com/?sl=auto&tl=${target.code}&text=$encoded&op=translate")
            },
            onDismiss = viewModel::dismissTranslateDialog
        )
    }
}

@Composable
private fun PdfPageItem(
    pageIndex: Int,
    reloadRevision: Int,
    fitMode: PdfFitMode,
    viewportHeightDp: androidx.compose.ui.unit.Dp,
    renderTargetWidthPx: Int,
    nightMode: Boolean,
    pageSurfaceColor: Color,
    searchHighlights: List<PdfWordHighlight>,
    activeSearchHighlights: List<PdfWordHighlight>,
    userHighlights: List<PdfHighlightItem>,
    activeSelection: PdfTextSelection?,
    pageNotes: List<PdfNoteEntity>,
    placedSignatures: List<PdfPlacedSignatureItem>,
    draftSignature: DraftSignatureState?,
    viewModel: PdfReaderViewModel,
    onBackgroundTap: () -> Unit,
    onDoubleTap: () -> Unit,
    onLinkClicked: (PdfLinkAnnotationItem) -> Unit,
    selectedNoteId: Long? = null,
    onNoteMarkerClicked: (PdfNoteEntity) -> Unit
) {
    val aspectRatio by produceState(initialValue = 0.707f, key1 = pageIndex, key2 = reloadRevision) {
        value = viewModel.getPageAspectRatio(pageIndex)
    }
    val pageLinks by produceState<List<PdfLinkAnnotationItem>>(
        initialValue = emptyList(),
        key1 = pageIndex,
        key2 = reloadRevision
    ) {
        value = viewModel.getPageLinks(pageIndex)
    }
    val pageWords by produceState<List<PdfSelectableWord>>(
        initialValue = emptyList(),
        key1 = pageIndex,
        key2 = reloadRevision,
        key3 = pageNotes.isNotEmpty()
    ) {
        value = if (pageNotes.isNotEmpty()) {
            viewModel.getPageWordsForPlacement(pageIndex)
        } else {
            emptyList()
        }
    }
    val placedNoteMarkers = remember(pageNotes, pageWords) {
        PdfMarginNotePlacer.computeMarkerPositions(pageNotes, pageWords)
    }

    var bitmap by remember(pageIndex, reloadRevision) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(pageIndex, renderTargetWidthPx, reloadRevision) {
        val rendered = viewModel.renderPage(pageIndex, renderTargetWidthPx)
        if (rendered != null && !rendered.isRecycled) {
            bitmap = rendered
        }
    }

    val pageModifier = if (fitMode == PdfFitMode.FIT_PAGE) {
        Modifier
            .height((viewportHeightDp - 48.dp).coerceAtLeast(280.dp))
            .aspectRatio(aspectRatio, matchHeightConstraintsFirst = true)
    } else {
        Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
    }

    val activeHighlightColor = MaterialTheme.colorScheme.primary
    val linkStrokeColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    val latestLinks by rememberUpdatedState(pageLinks)
    val latestPlacedMarkers by rememberUpdatedState(placedNoteMarkers)

    Surface(
        modifier = pageModifier,
        shape = RoundedCornerShape(4.dp),
        color = pageSurfaceColor,
        shadowElevation = 2.dp
    ) {
        val currentBmp = bitmap
        if (currentBmp != null && !currentBmp.isRecycled) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(pageIndex, reloadRevision, draftSignature) {
                        if (draftSignature != null) return@pointerInput
                        detectTapGestures(
                            onTap = { tapOffset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val normX = (tapOffset.x / w).coerceIn(0f, 1f)
                                val normY = (tapOffset.y / h).coerceIn(0f, 1f)

                                val hitMarker = latestPlacedMarkers.firstOrNull { marker ->
                                    abs(marker.displayNormX - normX) < 0.055f &&
                                        abs(marker.displayNormY - normY) < 0.045f
                                }
                                if (hitMarker != null) {
                                    onNoteMarkerClicked(hitMarker.note)
                                    return@detectTapGestures
                                }

                                val hitLink = latestLinks.firstOrNull { link ->
                                    normX in (link.rect.left - 0.01f)..(link.rect.right + 0.01f) &&
                                        normY in (link.rect.top - 0.01f)..(link.rect.bottom + 0.01f)
                                }
                                if (hitLink != null) {
                                    onLinkClicked(hitLink)
                                } else {
                                    onBackgroundTap()
                                }
                            },
                            onDoubleTap = { onDoubleTap() },
                            onLongPress = { offset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                viewModel.startWordSelectionAt(
                                    pageIndex = pageIndex,
                                    normX = (offset.x / w).coerceIn(0f, 1f),
                                    normY = (offset.y / h).coerceIn(0f, 1f)
                                )
                            }
                        )
                    }
            ) {
                val density = LocalDensity.current
                val pageW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                val pageH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

                Image(
                    bitmap = currentBmp.asImageBitmap(),
                    contentDescription = "Page ${pageIndex + 1}",
                    contentScale = ContentScale.Fit,
                    colorFilter = if (nightMode) NightModeColorFilter else null,
                    modifier = Modifier.fillMaxSize()
                )

                // Render links, search highlights, persistent user highlights, and active selection
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Subtle dotted underline / box for interactive PDF links
                    pageLinks.forEach { link ->
                        val x = link.rect.left * size.width
                        val y = link.rect.bottom * size.height
                        val right = link.rect.right * size.width
                        drawLine(
                            color = linkStrokeColor,
                            start = Offset(x, y),
                            end = Offset(right, y),
                            strokeWidth = 2f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))
                        )
                    }

                    // Persistent User Highlights
                    userHighlights.forEach { hl ->
                        hl.rects.forEach { r ->
                            val x = r.left * size.width
                            val y = r.top * size.height
                            val w = ((r.right - r.left) * size.width).coerceAtLeast(6f)
                            val h = ((r.bottom - r.top) * size.height).coerceAtLeast(6f)
                            drawRect(
                                color = hl.color.overlayColor,
                                topLeft = Offset(x, y),
                                size = Size(w, h)
                            )
                        }
                    }

                    // Word Search Matches
                    searchHighlights.forEach { box ->
                        val x = box.leftNorm * size.width
                        val y = box.topNorm * size.height
                        val w = ((box.rightNorm - box.leftNorm) * size.width).coerceAtLeast(6f)
                        val h = ((box.bottomNorm - box.topNorm) * size.height).coerceAtLeast(6f)
                        drawRect(
                            color = Color(0x55FACC15),
                            topLeft = Offset(x, y),
                            size = Size(w, h)
                        )
                    }
                    activeSearchHighlights.forEach { box ->
                        val x = box.leftNorm * size.width
                        val y = box.topNorm * size.height
                        val w = ((box.rightNorm - box.leftNorm) * size.width).coerceAtLeast(8f)
                        val h = ((box.bottomNorm - box.topNorm) * size.height).coerceAtLeast(8f)
                        drawRect(
                            color = activeHighlightColor.copy(alpha = 0.35f),
                            topLeft = Offset(x, y),
                            size = Size(w, h)
                        )
                        drawRect(
                            color = activeHighlightColor,
                            topLeft = Offset(x, y),
                            size = Size(w, h),
                            style = Stroke(width = 2.5f)
                        )
                    }

                    // Active Text Selection
                    activeSelection?.mergedRects?.forEach { r ->
                        val x = r.left * size.width
                        val y = r.top * size.height
                        val w = ((r.right - r.left) * size.width).coerceAtLeast(8f)
                        val h = ((r.bottom - r.top) * size.height).coerceAtLeast(8f)
                        drawRect(
                            color = activeHighlightColor.copy(alpha = 0.32f),
                            topLeft = Offset(x, y),
                            size = Size(w, h)
                        )
                    }
                }

                // Placed persistent signatures
                placedSignatures.forEach { sig ->
                    val sigW = with(density) { (sig.normWidth * pageW).toDp() }
                    val sigH = with(density) { (sig.normHeight * pageH).toDp() }
                    SignatureStrokesPreview(
                        strokes = sig.strokes,
                        colorArgb = sig.strokeColorArgb,
                        modifier = Modifier
                            .offset {
                                IntOffset((sig.normX * pageW).roundToInt(), (sig.normY * pageH).roundToInt())
                            }
                            .size(sigW, sigH)
                    )
                }

                // Subtle margin note pins (non-overlapping with PDF text)
                if (placedNoteMarkers.isNotEmpty()) {
                    val markerSizePx = with(density) { 22.dp.toPx() }
                    PdfMarginNoteMarkersOverlay(
                        markers = placedNoteMarkers,
                        pageW = pageW,
                        pageH = pageH,
                        markerSizePx = markerSizePx,
                        selectedNoteId = selectedNoteId,
                        onMarkerClick = onNoteMarkerClicked
                    )
                }

                // Draggable Start & End Text Selection Handles
                if (activeSelection != null) {
                    val handleRadiusPx = with(density) { 12.dp.toPx() }
                    var startDragX by remember(activeSelection.startHandlePos) {
                        mutableFloatStateOf(activeSelection.startHandlePos.left * pageW)
                    }
                    var startDragY by remember(activeSelection.startHandlePos) {
                        mutableFloatStateOf(activeSelection.startHandlePos.bottom * pageH)
                    }
                    var endDragX by remember(activeSelection.endHandlePos) {
                        mutableFloatStateOf(activeSelection.endHandlePos.right * pageW)
                    }
                    var endDragY by remember(activeSelection.endHandlePos) {
                        mutableFloatStateOf(activeSelection.endHandlePos.bottom * pageH)
                    }

                    // Start Handle
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (activeSelection.startHandlePos.left * pageW - handleRadiusPx).roundToInt(),
                                    (activeSelection.startHandlePos.bottom * pageH).roundToInt()
                                )
                            }
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(activeHighlightColor)
                            .pointerInput(pageIndex, pageW, pageH) {
                                detectDragGestures(
                                    onDragStart = {
                                        startDragX = activeSelection.startHandlePos.left * pageW
                                        startDragY = activeSelection.startHandlePos.bottom * pageH
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        startDragX = (startDragX + dragAmount.x).coerceIn(0f, pageW)
                                        startDragY = (startDragY + dragAmount.y).coerceIn(0f, pageH)
                                        viewModel.updateSelectionStartHandle(
                                            pageIndex = pageIndex,
                                            normX = startDragX / pageW,
                                            normY = startDragY / pageH
                                        )
                                    }
                                )
                            }
                            .testTag("pdf_selection_start_handle")
                    )

                    // End Handle
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (activeSelection.endHandlePos.right * pageW - handleRadiusPx).roundToInt(),
                                    (activeSelection.endHandlePos.bottom * pageH).roundToInt()
                                )
                            }
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(activeHighlightColor)
                            .pointerInput(pageIndex, pageW, pageH) {
                                detectDragGestures(
                                    onDragStart = {
                                        endDragX = activeSelection.endHandlePos.right * pageW
                                        endDragY = activeSelection.endHandlePos.bottom * pageH
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        endDragX = (endDragX + dragAmount.x).coerceIn(0f, pageW)
                                        endDragY = (endDragY + dragAmount.y).coerceIn(0f, pageH)
                                        viewModel.updateSelectionEndHandle(
                                            pageIndex = pageIndex,
                                            normX = endDragX / pageW,
                                            normY = endDragY / pageH
                                        )
                                    }
                                )
                            }
                            .testTag("pdf_selection_end_handle")
                    )
                }

                // Active Draft Signature Overlay (move & resize before Apply)
                if (draftSignature != null) {
                    PdfSignatureDraftOverlay(
                        strokes = draftSignature.strokes,
                        colorArgb = draftSignature.strokeColorArgb,
                        onApply = { nx, ny, nw, nh ->
                            viewModel.applyDraftSignature(nx, ny, nw, nh)
                        },
                        onCancel = viewModel::cancelDraftSignature
                    )
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
            }
        }
    }
}

@Composable
private fun PdfFloatingDock(
    currentPage: Int,
    pageCount: Int,
    isSearchActive: Boolean,
    hapticsEnabled: Boolean,
    onPageUp: () -> Unit,
    onOpenGoToPage: () -> Unit,
    onPageDown: () -> Unit,
    onToggleSearch: () -> Unit
) {
    val dockStyle = rememberFloatingDockStyle()
    val view = LocalView.current
    val canPageUp = currentPage > 0
    val canPageDown = currentPage < pageCount - 1

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            modifier = Modifier.height(64.dp),
            shape = CircleShape,
            color = dockStyle.pillBackground,
            shadowElevation = 10.dp,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, dockStyle.pillBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable(enabled = canPageUp) {
                            performDockTickHaptic(view, hapticsEnabled)
                            onPageUp()
                        }
                        .testTag("pdf_page_up"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = stringResource(R.string.pdf_reader_page_up),
                        tint = if (canPageUp) {
                            dockStyle.inactiveIcon
                        } else {
                            dockStyle.inactiveIcon.copy(alpha = 0.35f)
                        },
                        modifier = Modifier.size(28.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .height(52.dp)
                        .widthIn(min = 84.dp)
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(dockStyle.activeIndicator)
                        .clickable {
                            performDockTickHaptic(view, hapticsEnabled)
                            onOpenGoToPage()
                        }
                        .padding(horizontal = 16.dp)
                        .testTag("pdf_goto_page"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${currentPage + 1} / $pageCount",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = dockStyle.activeIcon,
                        maxLines = 1
                    )
                }

                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable(enabled = canPageDown) {
                            performDockTickHaptic(view, hapticsEnabled)
                            onPageDown()
                        }
                        .testTag("pdf_page_down"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.pdf_reader_page_down),
                        tint = if (canPageDown) {
                            dockStyle.inactiveIcon
                        } else {
                            dockStyle.inactiveIcon.copy(alpha = 0.35f)
                        },
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        Surface(
            modifier = Modifier
                .size(64.dp)
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .clickable {
                    performDockTickHaptic(view, hapticsEnabled)
                    onToggleSearch()
                }
                .testTag("pdf_search_button"),
            shape = CircleShape,
            color = if (isSearchActive) dockStyle.searchCircleActiveBg else dockStyle.searchCircleBg,
            shadowElevation = 10.dp,
            tonalElevation = 0.dp,
            border = if (isSearchActive) BorderStroke(2.5.dp, dockStyle.searchActiveRing) else null
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = stringResource(R.string.pdf_reader_search_cd),
                    tint = if (isSearchActive) dockStyle.searchActiveIcon else dockStyle.searchIcon,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun PdfWordSearchBar(
    state: PdfReaderUiState.Ready,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onPreviousMatch: () -> Unit,
    onNextMatch: () -> Unit,
    onClose: () -> Unit
) {
    val dockStyle = rememberFloatingDockStyle()
    val keyboardController = LocalSoftwareKeyboardController.current
    val activeMatch = state.searchMatches.getOrNull(state.activeMatchIndex)

    Surface(
        modifier = Modifier
            .widthIn(max = 540.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = dockStyle.pillBackground,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, dockStyle.pillBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            text = stringResource(R.string.pdf_reader_search_word_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(dockStyle.activeIcon),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                keyboardController?.hide()
                                onSubmitSearch()
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pdf_word_search_input")
                    )
                }

                if (state.isSearchingText) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    IconButton(
                        onClick = {
                            keyboardController?.hide()
                            onSubmitSearch()
                        },
                        enabled = state.searchQuery.isNotBlank(),
                        modifier = Modifier.testTag("pdf_word_search_submit")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Find word",
                            tint = dockStyle.activeIcon
                        )
                    }
                }

                if (state.hasSearched) {
                    val countLabel = if (state.searchMatches.isEmpty()) {
                        "0"
                    } else {
                        "${state.activeMatchIndex + 1}/${state.searchMatches.size}"
                    }
                    Text(
                        text = countLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (state.searchMatches.isEmpty()) {
                            MaterialTheme.colorScheme.error
                        } else {
                            dockStyle.activeIcon
                        },
                        modifier = Modifier.testTag("pdf_search_match_count")
                    )
                    IconButton(
                        onClick = onPreviousMatch,
                        enabled = state.searchMatches.isNotEmpty(),
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("pdf_search_prev")
                    ) {
                        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match")
                    }
                    IconButton(
                        onClick = onNextMatch,
                        enabled = state.searchMatches.isNotEmpty(),
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("pdf_search_next")
                    ) {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match")
                    }
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("pdf_search_close")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close search")
                }
            }

            if (state.hasSearched) {
                Text(
                    text = if (activeMatch != null) {
                        "Page ${activeMatch.pageIndex + 1}: …${activeMatch.snippet}…"
                    } else {
                        "No matching words found in this PDF."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PdfGoToPageDialog(
    currentPage: Int,
    pageCount: Int,
    onDismiss: () -> Unit,
    onGoToPage: (Int) -> Unit
) {
    var inputText by remember(currentPage) { mutableStateOf((currentPage + 1).toString()) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val parsedNumber = inputText.trim().toIntOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pdf_reader_goto_page_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Enter a page between 1 and $pageCount",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { value ->
                        if (value.all { it.isDigit() }) {
                            inputText = value
                            errorText = null
                        }
                    },
                    label = { Text(stringResource(R.string.pdf_reader_goto_page_hint)) },
                    singleLine = true,
                    isError = errorText != null,
                    supportingText = errorText?.let { err -> { Text(err) } },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Go
                    ),
                    keyboardActions = KeyboardActions(
                        onGo = {
                            val page = inputText.trim().toIntOrNull()
                            if (page == null || page !in 1..pageCount) {
                                errorText = "Enter a valid page (1–$pageCount)"
                            } else {
                                onGoToPage(page - 1)
                            }
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pdf_goto_page_input")
                )
                if (pageCount > 1) {
                    val sliderPage = (parsedNumber ?: (currentPage + 1)).coerceIn(1, pageCount)
                    Slider(
                        value = (sliderPage - 1).toFloat(),
                        onValueChange = { target ->
                            val page = target.roundToInt().coerceIn(0, pageCount - 1) + 1
                            inputText = page.toString()
                            errorText = null
                        },
                        valueRange = 0f..(pageCount - 1).toFloat(),
                        steps = (pageCount - 2).coerceAtLeast(0),
                        modifier = Modifier.testTag("pdf_goto_page_slider")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val page = inputText.trim().toIntOrNull()
                    if (page == null || page !in 1..pageCount) {
                        errorText = "Enter a valid page (1–$pageCount)"
                    } else {
                        onGoToPage(page - 1)
                    }
                },
                modifier = Modifier.testTag("pdf_goto_page_confirm")
            ) {
                Text(stringResource(R.string.pdf_reader_goto_page_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
