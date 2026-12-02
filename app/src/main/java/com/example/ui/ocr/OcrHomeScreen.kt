package com.example.ui.ocr

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.ocr.ModelInstallStatus
import com.example.ui.components.EdgeDocEmptyState
import com.example.ui.components.EdgeDocTopBar
import com.example.ui.pdf.PdfTranslateDialog
import com.example.util.Formatters
import kotlinx.coroutines.launch
import java.net.URLEncoder

@Composable
fun OcrHomeScreen(
    viewModel: OcrViewModel,
    onOpenCamera: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenModelManager: () -> Unit,
    onOpenNoteEditor: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    bottomBarPadding: PaddingValues
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showCameraPermissionDenied by remember { mutableStateOf(false) }

    val textFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var pendingTextFocus by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.isInteractiveImageMode, pendingTextFocus) {
        if (!uiState.isInteractiveImageMode && pendingTextFocus) {
            pendingTextFocus = false
            runCatching {
                textFocusRequester.requestFocus()
                keyboardController?.show()
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val label = resolveFileName(context, uri) ?: "Gallery Image"
            viewModel.processImage(uri, label)
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val label = resolveFileName(context, uri) ?: "Image File"
            viewModel.processImage(uri, label)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showCameraPermissionDenied = false
            onOpenCamera()
        } else {
            showCameraPermissionDenied = true
        }
    }

    LaunchedEffect(uiState.statusBanner) {
        val banner = uiState.statusBanner
        if (banner != null) {
            snackbarHostState.showSnackbar(banner)
            viewModel.clearBanner()
        }
    }

    Scaffold(
        topBar = {
            EdgeDocTopBar(
                title = stringResource(R.string.ocr_title),
                onOpenSettings = onOpenSettings,
                actions = {
                    IconButton(
                        onClick = onOpenHistory,
                        modifier = Modifier.testTag("ocr_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = stringResource(R.string.ocr_history_title)
                        )
                    }
                    IconButton(
                        onClick = onOpenModelManager,
                        modifier = Modifier.testTag("ocr_models_shortcut")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = stringResource(R.string.ocr_open_model_manager)
                        )
                    }
                }
            )
        },
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = bottomBarPadding.calculateBottomPadding())
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = bottomBarPadding.calculateBottomPadding() + 8.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Compact Top Source Actions: Pick Image, Browse File, Capture Camera
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactSourceTile(
                        icon = Icons.Outlined.PhotoLibrary,
                        label = stringResource(R.string.ocr_pick_storage),
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ocr_pick_gallery_button")
                    )
                    CompactSourceTile(
                        icon = Icons.Outlined.FolderOpen,
                        label = stringResource(R.string.ocr_pick_files),
                        onClick = { filePickerLauncher.launch(arrayOf("image/*")) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ocr_pick_file_button")
                    )
                    CompactSourceTile(
                        icon = Icons.Outlined.CameraAlt,
                        label = stringResource(R.string.ocr_capture_camera),
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                onOpenCamera()
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ocr_camera_button")
                    )
                }

                if (showCameraPermissionDenied) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Camera permission required for capture.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { showCameraPermissionDenied = false }) {
                                Text("Dismiss")
                            }
                            Button(onClick = {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                                context.startActivity(intent)
                            }) {
                                Text("Settings")
                            }
                        }
                    }
                }

                // Processing Progress
                if (uiState.isProcessing) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 1.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = uiState.progressLabel.ifBlank { "Processing on device…" },
                                style = MaterialTheme.typography.titleSmall
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }

                // Missing Model Card
                uiState.missingModel?.let { missingSpec ->
                    val modelState = uiState.modelsState[missingSpec.id]
                    val isDownloading = modelState?.status == ModelInstallStatus.DOWNLOADING ||
                        modelState?.status == ModelInstallStatus.VERIFYING
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "${missingSpec.displayName} Needed",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = uiState.missingModelMessage ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Download size: ${Formatters.formatBytes(missingSpec.approximateSizeBytes)} · Runs offline",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (isDownloading && modelState != null) {
                                Spacer(modifier = Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { modelState.downloadProgress },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { viewModel.downloadMissingModel(missingSpec) },
                                        modifier = Modifier.testTag("ocr_download_missing_model")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.size(6.dp))
                                        Text(stringResource(R.string.ocr_download_model_action))
                                    }
                                    OutlinedButton(onClick = onOpenModelManager) {
                                        Text(stringResource(R.string.ocr_open_model_manager))
                                    }
                                }
                                if (modelState?.status == ModelInstallStatus.INSTALLED) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Button(onClick = { viewModel.retryOcr() }) {
                                        Text("Model Ready · Run OCR Now")
                                    }
                                }
                            }
                        }
                    }
                }

                // Error or Empty Result Banner
                val alertMsg = uiState.errorMessage ?: uiState.emptyMessage
                if (alertMsg != null && !uiState.isProcessing) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = alertMsg,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            if (uiState.selectedImageUri != null) {
                                TextButton(onClick = { viewModel.retryOcr() }) {
                                    Text(stringResource(R.string.ocr_retry))
                                }
                            }
                        }
                    }
                }

                // Main Extracted Text Workspace (expands to occupy most available screen height)
                if (uiState.extractedText.isNotEmpty() || uiState.selectedImageUri != null) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 1.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                        ) {
                            // Compact metadata & retry header
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = uiState.sourceLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val metaLine = buildString {
                                        if (uiState.detectedScript != null) {
                                            append("${uiState.detectedScript} script")
                                            uiState.confidence?.let { append(" · $it% conf.") }
                                        } else {
                                            append("Language: ${uiState.activeLanguagePreference.displayName}")
                                        }
                                    }
                                    Text(
                                        text = metaLine,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { viewModel.toggleContrastEnhancement() },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Tune,
                                            contentDescription = "Toggle contrast enhancement",
                                            tint = if (uiState.enhanceContrast) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    if (uiState.selectedImageUri != null) {
                                        IconButton(
                                            onClick = { viewModel.retryOcr() },
                                            modifier = Modifier
                                                .size(36.dp)
                                                .testTag("ocr_retry_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Refresh,
                                                contentDescription = stringResource(R.string.ocr_retry),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            if (uiState.selectedImageUri != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FilterChip(
                                        selected = uiState.isInteractiveImageMode,
                                        onClick = { viewModel.setInteractiveImageMode(true) },
                                        label = { Text("Image Select") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.ImageSearch,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        modifier = Modifier.testTag("ocr_mode_image_chip")
                                    )
                                    FilterChip(
                                        selected = !uiState.isInteractiveImageMode,
                                        onClick = { viewModel.setInteractiveImageMode(false) },
                                        label = { Text("Text Editor") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.Edit,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        modifier = Modifier.testTag("ocr_mode_text_chip")
                                    )
                                }
                            }

                            val showInteractiveCanvas = uiState.selectedImageUri != null &&
                                uiState.isInteractiveImageMode &&
                                uiState.displayBitmap != null

                            if (showInteractiveCanvas) {
                                OcrInteractiveImageCanvas(
                                    bitmap = uiState.displayBitmap,
                                    normalizedWords = uiState.normalizedWords,
                                    activeSelection = uiState.activeSelection,
                                    showWordBoxes = uiState.showWordOverlay,
                                    hapticsEnabled = true,
                                    onLongPressWordAt = viewModel::startWordSelectionAt,
                                    onDragStartHandle = viewModel::updateSelectionStartHandle,
                                    onDragEndHandle = viewModel::updateSelectionEndHandle,
                                    onClearSelection = viewModel::clearImageSelection,
                                    onCopySelection = { selected ->
                                        copyToClipboard(context, selected)
                                        viewModel.clearImageSelection()
                                        viewModel.showStatusBanner("Selection copied")
                                    },
                                    onShareSelection = { selected ->
                                        shareText(context, selected)
                                        viewModel.clearImageSelection()
                                    },
                                    onSearchOnlineSelection = { selected ->
                                        val encoded = URLEncoder.encode(selected.take(200), "UTF-8")
                                        openBrowserUrl(context, "https://www.google.com/search?q=$encoded")
                                        viewModel.clearImageSelection()
                                    },
                                    onTranslateSelection = { selected ->
                                        viewModel.openTranslateForText(selected)
                                    },
                                    onSelectAllWords = viewModel::selectAllDetectedWords,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                )
                            } else {
                                // Large, scrollable, editable extracted text field
                                OutlinedTextField(
                                    value = uiState.extractedText,
                                    onValueChange = viewModel::updateExtractedText,
                                    placeholder = {
                                        Text("Extracted text will appear here…")
                                    },
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 15.sp,
                                        lineHeight = 23.sp
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .focusRequester(textFocusRequester)
                                        .testTag("ocr_result_text_field")
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Compact Action Toolbar below the text area (never covering text)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        if (uiState.isInteractiveImageMode) {
                                            pendingTextFocus = true
                                            viewModel.setInteractiveImageMode(false)
                                        } else {
                                            textFocusRequester.requestFocus()
                                            keyboardController?.show()
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("ocr_edit_button")
                                ) {
                                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("Edit Text")
                                }

                                OutlinedButton(
                                    onClick = { copyToClipboard(context, uiState.extractedText) },
                                    enabled = uiState.extractedText.isNotBlank(),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("ocr_copy_button")
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(stringResource(R.string.ocr_copy_all))
                                }

                                OutlinedButton(
                                    onClick = { shareText(context, uiState.extractedText) },
                                    enabled = uiState.extractedText.isNotBlank(),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("ocr_share_button")
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(stringResource(R.string.ocr_share_text))
                                }

                                Button(
                                    onClick = { viewModel.saveToNotes(onOpenNoteEditor) },
                                    enabled = uiState.extractedText.isNotBlank(),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("ocr_save_notes_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(stringResource(R.string.ocr_save_note))
                                }
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        EdgeDocEmptyState(
                            icon = Icons.Outlined.DocumentScanner,
                            title = "Extract Text Offline",
                            subtitle = "Pick a photo, browse an image file, or capture a document with the camera. Successful extractions are saved automatically to History."
                        )
                    }
                }
            }
        }

        if (uiState.translationState.isOpen) {
            val ts = uiState.translationState
            PdfTranslateDialog(
                sourceText = ts.sourceText,
                sourceLanguage = ts.sourceLanguage,
                targetLanguage = ts.targetLanguage,
                isTranslating = ts.isTranslating,
                outcome = ts.outcome,
                onSourceLanguageChange = viewModel::setTranslationSourceLanguage,
                onTargetLanguageChange = viewModel::setTranslationTargetLanguage,
                onRetryTranslate = viewModel::performTranslation,
                onCopyTranslation = { translated ->
                    copyToClipboard(context, translated)
                    viewModel.dismissTranslateDialog()
                    scope.launch { snackbarHostState.showSnackbar("Translation copied") }
                },
                onOpenInBrowserTranslate = { text, target ->
                    val encoded = URLEncoder.encode(text.take(400), "UTF-8")
                    openBrowserUrl(context, "https://translate.google.com/?sl=auto&tl=${target.code}&text=$encoded&op=translate")
                },
                onDismiss = viewModel::dismissTranslateDialog
            )
        }
    }
}

@Composable
private fun CompactSourceTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun resolveFileName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("EdgeDoc OCR", text))
}

private fun shareText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share extracted text"))
}

private fun openBrowserUrl(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        context.startActivity(Intent.createChooser(intent, "Open link"))
    }
}
