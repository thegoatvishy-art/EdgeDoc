package com.example.ui.scanner

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.scanner.DocumentImageProcessor
import com.example.data.scanner.ScannedPage
import com.example.ui.components.EdgeDocEmptyState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class EditorSubMode { PREVIEW, CROP, FILTERS, REORDER_GRID }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerEditorScreen(
    viewModel: ScannerViewModel,
    onOpenCamera: () -> Unit,
    onOpenPdfReader: (String) -> Unit,
    onOpenNoteEditor: (Long) -> Unit,
    onOpenModelManager: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var subMode by remember { mutableStateOf(EditorSubMode.PREVIEW) }
    var showOptionsSheet by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showTitleEditDialog by remember { mutableStateOf(false) }
    var showAddMenu by remember { mutableStateOf(false) }
    var showOcrMenu by remember { mutableStateOf(false) }
    var showCompressExportedDialog by remember { mutableStateOf(false) }
    var safSourcePdfUri by remember { mutableStateOf<String?>(null) }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.addGalleryImages(uris)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onOpenCamera()
    }

    val saveToFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        val src = safSourcePdfUri
        safSourcePdfUri = null
        if (destUri != null && src != null) {
            viewModel.copyPdfToSafDestination(src, destUri)
        }
    }

    LaunchedEffect(uiState.statusMessage, uiState.errorMessage) {
        val msg = uiState.errorMessage ?: uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearErrorMessage()
            viewModel.clearStatusMessage()
        }
    }

    BackHandler(enabled = subMode != EditorSubMode.PREVIEW) {
        subMode = EditorSubMode.PREVIEW
    }

    fun launchCameraWithPermission() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) onOpenCamera() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    fun sharePdf(pdfUri: String, title: String) {
        val contentUri = viewModel.getShareableUri(pdfUri) ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share PDF"))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (subMode != EditorSubMode.PREVIEW) {
                                subMode = EditorSubMode.PREVIEW
                            } else {
                                onBack()
                            }
                        },
                        modifier = Modifier.testTag("scanner_editor_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = {
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showTitleEditDialog = true }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = uiState.documentTitle.ifBlank { "New Scan" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (uiState.pages.isNotEmpty()) {
                            Text(
                                text = "Page ${uiState.selectedPageIndex + 1} of ${uiState.pages.size} · Tap to rename",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (uiState.pages.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                subMode = if (subMode == EditorSubMode.REORDER_GRID) {
                                    EditorSubMode.PREVIEW
                                } else {
                                    EditorSubMode.REORDER_GRID
                                }
                            },
                            modifier = Modifier.testTag("scanner_editor_reorder_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.GridView,
                                contentDescription = "Reorder pages"
                            )
                        }
                        IconButton(
                            onClick = { showClearConfirm = true },
                            modifier = Modifier.testTag("scanner_editor_clear_all")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteSweep,
                                contentDescription = "Clear all pages"
                            )
                        }
                        Button(
                            onClick = { viewModel.exportPdf() },
                            enabled = !uiState.isBusy,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("scanner_editor_save_pdf")
                        ) {
                            Icon(Icons.Filled.PictureAsPdf, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save PDF")
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (uiState.pages.isNotEmpty() && subMode != EditorSubMode.CROP) {
                Surface(
                    tonalElevation = 3.dp,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.navigationBarsPadding()) {
                        if (subMode == EditorSubMode.FILTERS && uiState.selectedPage != null) {
                            ScannerFilterStrip(
                                selectedFilter = uiState.selectedPage!!.filter,
                                onSelectFilter = { f ->
                                    viewModel.applyPageFilter(uiState.selectedPageIndex, f, applyToAll = false)
                                },
                                onApplyToAll = {
                                    viewModel.applyPageFilter(uiState.selectedPageIndex, uiState.selectedPage!!.filter, applyToAll = true)
                                },
                                pageCount = uiState.pages.size,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            EditorToolButton(
                                icon = Icons.Filled.Crop,
                                label = "Crop",
                                selected = false,
                                testTag = "scanner_tool_crop",
                                onClick = { subMode = EditorSubMode.CROP }
                            )
                            EditorToolButton(
                                icon = Icons.Filled.AutoFixHigh,
                                label = "Filter",
                                selected = subMode == EditorSubMode.FILTERS,
                                testTag = "scanner_tool_filter",
                                onClick = {
                                    subMode = if (subMode == EditorSubMode.FILTERS) {
                                        EditorSubMode.PREVIEW
                                    } else {
                                        EditorSubMode.FILTERS
                                    }
                                }
                            )
                            EditorToolButton(
                                icon = Icons.Filled.RotateRight,
                                label = "Rotate",
                                selected = false,
                                testTag = "scanner_tool_rotate",
                                onClick = { viewModel.rotatePage(uiState.selectedPageIndex) }
                            )
                            Box {
                                EditorToolButton(
                                    icon = Icons.Filled.TextFields,
                                    label = "OCR",
                                    selected = false,
                                    testTag = "scanner_tool_ocr",
                                    onClick = { showOcrMenu = true }
                                )
                                DropdownMenu(
                                    expanded = showOcrMenu,
                                    onDismissRequest = { showOcrMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Recognize Current Page") },
                                        onClick = {
                                            showOcrMenu = false
                                            viewModel.recognizeSelectedPageOcr()
                                        }
                                    )
                                    if (uiState.pages.size > 1) {
                                        DropdownMenuItem(
                                            text = { Text("Recognize All ${uiState.pages.size} Pages") },
                                            onClick = {
                                                showOcrMenu = false
                                                viewModel.recognizeAllPagesOcr()
                                            }
                                        )
                                    }
                                }
                            }
                            EditorToolButton(
                                icon = Icons.Filled.ContentCopy,
                                label = "Duplicate",
                                selected = false,
                                testTag = "scanner_tool_duplicate",
                                onClick = { viewModel.duplicatePage(uiState.selectedPageIndex) }
                            )
                            EditorToolButton(
                                icon = Icons.Filled.Tune,
                                label = "Options",
                                selected = showOptionsSheet,
                                testTag = "scanner_tool_options",
                                onClick = { showOptionsSheet = true }
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (uiState.isBusy && uiState.progress != null) {
                val prog = uiState.progress!!
                val frac = if (prog.totalPages > 0) {
                    (prog.currentPage.toFloat() / prog.totalPages.toFloat()).coerceIn(0f, 1f)
                } else 0f
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = prog.message,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                }
            }

            if (uiState.ocrMissingModelLanguage != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Offline OCR model needed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(onClick = onOpenModelManager) {
                            Text("Model Manager")
                        }
                    }
                }
            }

            if (uiState.pages.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    EdgeDocEmptyState(
                        icon = Icons.Filled.PhotoCamera,
                        title = "No pages in workspace",
                        subtitle = "Scan documents with your camera or pick photos from your gallery to build a PDF.",
                        actionLabel = "Scan with Camera",
                        onAction = { launchCameraWithPermission() },
                        actionTestTag = "scanner_editor_empty_camera"
                    )
                }
            } else if (subMode == EditorSubMode.REORDER_GRID) {
                PageReorderGrid(
                    pages = uiState.pages,
                    selectedIndex = uiState.selectedPageIndex,
                    onSelectPage = { idx ->
                        viewModel.selectPage(idx)
                        subMode = EditorSubMode.PREVIEW
                    },
                    onMovePage = { from, to -> viewModel.movePage(from, to) },
                    onRotatePage = { idx -> viewModel.rotatePage(idx) },
                    onDuplicatePage = { idx -> viewModel.duplicatePage(idx) },
                    onDeletePage = { idx -> viewModel.deletePage(idx) },
                    onAddCamera = { launchCameraWithPermission() },
                    onAddGallery = {
                        galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                )
            } else {
                val activePage = uiState.selectedPage ?: uiState.pages.first()
                if (subMode != EditorSubMode.CROP) {
                    // Page thumbnail selector strip
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        itemsIndexed(uiState.pages, key = { _, p -> p.id }) { idx, page ->
                            EditorStripThumb(
                                page = page,
                                index = idx,
                                selected = idx == uiState.selectedPageIndex,
                                onClick = { viewModel.selectPage(idx) },
                                onDelete = { viewModel.deletePage(idx) }
                            )
                        }
                        item(key = "add_page_chip") {
                            Box {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier
                                        .size(width = 56.dp, height = 74.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { showAddMenu = true }
                                        .testTag("scanner_editor_add_page")
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Add,
                                            contentDescription = "Add more pages",
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        Text(
                                            text = "Add",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = showAddMenu,
                                    onDismissRequest = { showAddMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Scan with Camera") },
                                        leadingIcon = { Icon(Icons.Filled.PhotoCamera, null) },
                                        onClick = {
                                            showAddMenu = false
                                            launchCameraWithPermission()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Import from Gallery") },
                                        leadingIcon = { Icon(Icons.Filled.AddPhotoAlternate, null) },
                                        onClick = {
                                            showAddMenu = false
                                            galleryPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    if (subMode == EditorSubMode.CROP) {
                        ScannerCropPerspectivePanel(
                            page = activePage,
                            onQuadChange = { quad -> viewModel.updatePageQuad(uiState.selectedPageIndex, quad) },
                            onAutoDetect = { viewModel.autoDetectPageQuad(uiState.selectedPageIndex) },
                            onFullPage = { viewModel.resetPageQuadFull(uiState.selectedPageIndex) },
                            onRotate = { viewModel.rotatePage(uiState.selectedPageIndex) },
                            onDoneCrop = { subMode = EditorSubMode.PREVIEW }
                        )
                    } else {
                        ScannerPagePreviewStage(page = activePage)
                    }
                }
            }
        }
    }

    if (showOptionsSheet) {
        PdfCreationOptionsSheet(
            options = uiState.pdfOptions,
            onUpdateOptions = { viewModel.updatePdfOptions(it) },
            onDismiss = { showOptionsSheet = false },
            onExportNow = {
                showOptionsSheet = false
                viewModel.exportPdf()
            }
        )
    }

    uiState.ocrResultText?.let { text ->
        ScannerOcrResultDialog(
            initialText = text,
            sourceLabel = uiState.ocrSourceLabel,
            isSearchableLayerEnabled = uiState.pdfOptions.includeOcrTextLayer,
            onCopy = { copied ->
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("EdgeDoc OCR", copied))
                viewModel.dismissOcrResult()
            },
            onSaveToNotes = { edited ->
                val title = uiState.documentTitle.removeSuffix(".pdf").ifBlank { "Scanned Note" }
                viewModel.saveOcrTextToNotes(edited, title) { noteId ->
                    viewModel.dismissOcrResult()
                    onOpenNoteEditor(noteId)
                }
            },
            onEnableSearchablePdf = {
                viewModel.updatePdfOptions(uiState.pdfOptions.copy(includeOcrTextLayer = true))
                viewModel.dismissOcrResult()
            },
            onDismiss = { viewModel.dismissOcrResult() }
        )
    }

    uiState.exportedDocument?.let { exported ->
        ScannerExportedPdfDialog(
            doc = exported,
            onOpenInViewer = {
                viewModel.dismissExportResult()
                onOpenPdfReader(exported.pdfUri)
            },
            onShare = { sharePdf(exported.pdfUri, exported.displayName) },
            onSaveToFolder = {
                safSourcePdfUri = exported.pdfUri
                saveToFolderLauncher.launch(exported.displayName)
            },
            onCompress = { showCompressExportedDialog = true },
            onRename = { newName -> viewModel.renameDocument(exported, newName) },
            onStartNewScan = {
                viewModel.startNewSession(clearExistingPages = true)
                onBack()
            },
            onDismiss = { viewModel.dismissExportResult() }
        )
    }

    if (showCompressExportedDialog && uiState.exportedDocument != null) {
        val doc = uiState.exportedDocument!!
        CompressionPresetDialog(
            title = doc.displayName,
            onSelectPreset = { preset ->
                showCompressExportedDialog = false
                viewModel.compressDocumentEntity(doc, preset)
            },
            onDismiss = { showCompressExportedDialog = false }
        )
    }

    uiState.compressionResult?.let { comp ->
        CompressionResultDialog(
            result = comp,
            onOpenPdf = {
                viewModel.dismissCompressionResult()
                onOpenPdfReader(comp.outputUri)
            },
            onShare = { sharePdf(comp.outputUri, comp.displayName) },
            onSaveToFolder = {
                safSourcePdfUri = comp.outputUri
                saveToFolderLauncher.launch(comp.displayName)
            },
            onDismiss = { viewModel.dismissCompressionResult() }
        )
    }

    if (showTitleEditDialog) {
        var draft by remember(uiState.documentTitle) { mutableStateOf(uiState.documentTitle.removeSuffix(".pdf")) }
        AlertDialog(
            onDismissRequest = { showTitleEditDialog = false },
            title = { Text("Document Name") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("PDF file name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateDocumentTitle(draft)
                        showTitleEditDialog = false
                    },
                    enabled = draft.isNotBlank()
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showTitleEditDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear All Pages?") },
            text = { Text("Remove all ${uiState.pages.size} scanned page(s) from the current workspace?") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        viewModel.clearAllPages()
                    },
                    modifier = Modifier.testTag("scanner_clear_all_confirm")
                ) { Text("Clear All") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun EditorToolButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize()
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}

@Composable
private fun EditorStripThumb(
    page: ScannedPage,
    index: Int,
    selected: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val bmp by produceState<Bitmap?>(
        initialValue = null,
        page.id,
        page.quad,
        page.rotationDegrees,
        page.filter,
        page.revision
    ) {
        value = withContext(Dispatchers.IO) {
            DocumentImageProcessor.renderProcessedPageBitmap(page, maxDimensionPx = 220)
        }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (selected) 2.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .size(width = 56.dp, height = 74.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("scanner_thumb_$index")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val img = bmp
            if (img != null && !img.isRecycled) {
                Image(
                    bitmap = img.asImageBitmap(),
                    contentDescription = "Page ${index + 1}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
                shape = RoundedCornerShape(bottomEnd = 8.dp),
                modifier = Modifier.align(Alignment.TopStart)
            ) {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
private fun PageReorderGrid(
    pages: List<ScannedPage>,
    selectedIndex: Int,
    onSelectPage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onRotatePage: (Int) -> Unit,
    onDuplicatePage: (Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onAddCamera: () -> Unit,
    onAddGallery: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Hold & drag or use arrows to reorder",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = onAddCamera) {
                Icon(Icons.Filled.PhotoCamera, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Camera")
            }
            OutlinedButton(onClick = onAddGallery) {
                Icon(Icons.Filled.AddPhotoAlternate, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Gallery")
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("scanner_reorder_grid")
        ) {
            itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
                var dragOffsetX by remember(page.id) { mutableFloatStateOf(0f) }
                var dragOffsetY by remember(page.id) { mutableFloatStateOf(0f) }

                val bmp by produceState<Bitmap?>(
                    initialValue = null,
                    page.id,
                    page.quad,
                    page.rotationDegrees,
                    page.filter,
                    page.revision
                ) {
                    value = withContext(Dispatchers.IO) {
                        DocumentImageProcessor.renderProcessedPageBitmap(page, maxDimensionPx = 320)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        if (idx == selectedIndex) 2.dp else 1.dp,
                        if (idx == selectedIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .graphicsLayer {
                            translationX = dragOffsetX
                            translationY = dragOffsetY
                        }
                        .pointerInput(page.id, idx, pages.size) {
                            detectDragGesturesAfterLongPress(
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffsetX += dragAmount.x
                                    dragOffsetY += dragAmount.y
                                },
                                onDragEnd = {
                                    val targetIdx = when {
                                        dragOffsetX > 120f && idx + 1 < pages.size -> idx + 1
                                        dragOffsetX < -120f && idx - 1 >= 0 -> idx - 1
                                        dragOffsetY > 160f && idx + 2 < pages.size -> idx + 2
                                        dragOffsetY < -160f && idx - 2 >= 0 -> idx - 2
                                        else -> idx
                                    }
                                    dragOffsetX = 0f
                                    dragOffsetY = 0f
                                    if (targetIdx != idx) onMovePage(idx, targetIdx)
                                },
                                onDragCancel = {
                                    dragOffsetX = 0f
                                    dragOffsetY = 0f
                                }
                            )
                        }
                        .clickable { onSelectPage(idx) }
                        .testTag("scanner_grid_card_$idx")
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.75f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                            contentAlignment = Alignment.Center
                        ) {
                            val img = bmp
                            if (img != null && !img.isRecycled) {
                                Image(
                                    bitmap = img.asImageBitmap(),
                                    contentDescription = "Page ${idx + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onMovePage(idx, idx - 1) },
                                enabled = idx > 0,
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("scanner_move_prev_$idx")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Move earlier", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { onMovePage(idx, idx + 1) },
                                enabled = idx < pages.lastIndex,
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("scanner_move_next_$idx")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Move later", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { onRotatePage(idx) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Filled.RotateRight, "Rotate page", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { onDuplicatePage(idx) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Filled.ContentCopy, "Duplicate page", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { onDeletePage(idx) },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("scanner_grid_delete_$idx")
                            ) {
                                Icon(Icons.Filled.Delete, "Delete page", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
