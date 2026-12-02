package com.example.ui.scanner

import android.graphics.BitmapFactory
import android.util.Log
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.scanner.DocumentImageProcessor
import com.example.data.scanner.DocumentQuad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

@Composable
fun ScannerCameraScreen(
    viewModel: ScannerViewModel,
    onDoneToEditor: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_AUTO) }
    var useFrontCamera by remember { mutableStateOf(false) }
    var hasFrontCamera by remember { mutableStateOf(false) }
    var autoCaptureEnabled by remember { mutableStateOf(true) }
    var isCapturing by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    var liveQuad by remember { mutableStateOf<DocumentQuad?>(null) }
    var stableFrameCount by remember { mutableIntStateOf(0) }
    var lastCaptureMs by remember { mutableLongStateOf(0L) }
    var lastAnalysisMs by remember { mutableLongStateOf(0L) }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addGalleryImages(uris) { imported ->
                if (imported > 0) onDoneToEditor()
            }
        }
    }

    fun triggerCapture() {
        if (isCapturing) return
        isCapturing = true
        lastCaptureMs = System.currentTimeMillis()
        stableFrameCount = 0
        val outFile = viewModel.createWorkspaceCaptureFile()
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
        val snappedQuad = liveQuad
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        imageCapture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    isCapturing = false
                    viewModel.addCameraCaptureFile(outFile, initialQuad = snappedQuad)
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturing = false
                    cameraError = exception.message ?: "Unable to capture photo."
                }
            }
        )
    }

    DisposableEffect(lifecycleOwner, useFrontCamera) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)
        cameraProviderFuture.addListener({
            runCatching {
                val cameraProvider = cameraProviderFuture.get()
                hasFrontCamera = runCatching {
                    cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                }.getOrDefault(false)

                val selector = if (useFrontCamera && hasFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    try {
                        val now = System.currentTimeMillis()
                        if (now - lastAnalysisMs < 140L) {
                            return@setAnalyzer
                        }
                        lastAnalysisMs = now

                        val yPlane = imageProxy.planes.firstOrNull() ?: return@setAnalyzer
                        val buffer = yPlane.buffer
                        val bytes = ByteArray(buffer.remaining())
                        buffer.get(bytes)

                        val detected = DocumentImageProcessor.detectQuadFromLumaPlane(
                            lumaBytes = bytes,
                            srcWidth = imageProxy.width,
                            srcHeight = imageProxy.height,
                            rowStride = yPlane.rowStride,
                            rotationDegrees = imageProxy.imageInfo.rotationDegrees
                        )

                        mainExecutor.execute {
                            if (detected.isDetectedPaper) {
                                val prev = liveQuad
                                val smoothed = DocumentImageProcessor.smoothQuad(prev, detected)
                                val delta = if (prev != null && prev.isDetectedPaper) {
                                    DocumentImageProcessor.maxCornerDelta(prev, smoothed)
                                } else 1f
                                liveQuad = smoothed
                                if (delta < 0.032f) {
                                    stableFrameCount = (stableFrameCount + 1).coerceAtMost(12)
                                } else {
                                    stableFrameCount = 0
                                }
                                if (autoCaptureEnabled &&
                                    !isCapturing &&
                                    stableFrameCount >= 7 &&
                                    System.currentTimeMillis() - lastCaptureMs > 2500L
                                ) {
                                    triggerCapture()
                                }
                            } else {
                                stableFrameCount = 0
                                liveQuad = null
                            }
                        }
                    } catch (t: Throwable) {
                        Log.w("ScannerCamera", "Edge analysis skipped: ${t.message}")
                    } finally {
                        imageProxy.close()
                    }
                }

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    imageCapture,
                    analysis
                )
            }.onFailure { err ->
                Log.e("ScannerCameraScreen", "Camera binding failed", err)
                cameraError = err.message ?: "Unable to initialize camera."
            }
        }, mainExecutor)

        onDispose {
            runCatching { cameraProviderFuture.get().unbindAll() }
        }
    }

    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    LaunchedEffect(flashMode) {
        imageCapture.flashMode = flashMode
    }

    val overlayColor = MaterialTheme.colorScheme.primary
    val lockColor = MaterialTheme.colorScheme.tertiary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // Live document edge detection overlay
        Canvas(modifier = Modifier.fillMaxSize()) {
            val quad = liveQuad ?: return@Canvas
            val activeColor = if (stableFrameCount >= 4) lockColor else overlayColor
            val pts = listOf(
                Offset(quad.topLeft.x * size.width, quad.topLeft.y * size.height),
                Offset(quad.topRight.x * size.width, quad.topRight.y * size.height),
                Offset(quad.bottomRight.x * size.width, quad.bottomRight.y * size.height),
                Offset(quad.bottomLeft.x * size.width, quad.bottomLeft.y * size.height)
            )
            val path = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                lineTo(pts[1].x, pts[1].y)
                lineTo(pts[2].x, pts[2].y)
                lineTo(pts[3].x, pts[3].y)
                close()
            }
            drawPath(path = path, color = activeColor.copy(alpha = 0.16f))
            drawPath(path = path, color = activeColor, style = Stroke(width = 3.dp.toPx()))
            pts.forEach { corner ->
                drawCircle(color = Color.White, radius = 6.dp.toPx(), center = corner)
                drawCircle(color = activeColor, radius = 4.dp.toPx(), center = corner)
            }
        }

        if (cameraError != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer
            ) {
                Text(
                    text = cameraError ?: "",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }

        // Top controls bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("scanner_camera_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = Color.White
                    )
                }

                FilterChip(
                    selected = autoCaptureEnabled,
                    onClick = { autoCaptureEnabled = !autoCaptureEnabled },
                    label = { Text(if (autoCaptureEnabled) "Auto-Capture ON" else "Manual") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color.Black.copy(alpha = 0.55f),
                        labelColor = Color.White,
                        iconColor = Color.White,
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.testTag("scanner_camera_autocapture")
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasFrontCamera) {
                        IconButton(
                            onClick = { useFrontCamera = !useFrontCamera },
                            modifier = Modifier.testTag("scanner_camera_switch")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Cameraswitch,
                                contentDescription = "Switch camera",
                                tint = Color.White
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            flashMode = when (flashMode) {
                                ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                                ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_OFF
                                else -> ImageCapture.FLASH_MODE_AUTO
                            }
                        },
                        modifier = Modifier.testTag("scanner_camera_flash")
                    ) {
                        Icon(
                            imageVector = when (flashMode) {
                                ImageCapture.FLASH_MODE_ON -> Icons.Filled.FlashOn
                                ImageCapture.FLASH_MODE_OFF -> Icons.Filled.FlashOff
                                else -> Icons.Filled.FlashAuto
                            },
                            contentDescription = "Flash mode",
                            tint = Color.White
                        )
                    }
                }
            }

            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.52f)
            ) {
                val hint = when {
                    isCapturing -> "Capturing page…"
                    liveQuad != null && stableFrameCount >= 4 && autoCaptureEnabled -> "Hold steady… capturing"
                    liveQuad != null -> "Document detected"
                    else -> "Align document within frame"
                }
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // Bottom multi-page queue & shutter controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.62f))
                .navigationBarsPadding()
                .padding(top = 10.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (uiState.pages.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(uiState.pages, key = { _, item -> item.id }) { idx, page ->
                        CameraPageThumb(
                            pageIndex = idx,
                            filePath = page.sourceFilePath,
                            onRemove = { viewModel.deletePage(idx) },
                            onClick = {
                                viewModel.selectPage(idx)
                                onDoneToEditor()
                            }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (uiState.pages.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            viewModel.deletePage(uiState.pages.lastIndex)
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("scanner_camera_retake")
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Filled.Replay, contentDescription = "Retake last", tint = Color.White)
                            Text("Retake", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                } else {
                    IconButton(
                        onClick = {
                            galleryPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("scanner_camera_gallery")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddPhotoAlternate,
                            contentDescription = "Import from gallery",
                            tint = Color.White
                        )
                    }
                }

                FloatingActionButton(
                    onClick = { triggerCapture() },
                    shape = CircleShape,
                    containerColor = Color.White,
                    contentColor = Color.Black,
                    modifier = Modifier
                        .size(72.dp)
                        .testTag("scanner_camera_shutter")
                ) {
                    if (isCapturing) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Camera,
                            contentDescription = "Capture page",
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                if (uiState.pages.isNotEmpty()) {
                    Button(
                        onClick = onDoneToEditor,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("scanner_camera_done")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Done (${uiState.pages.size})", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Spacer(modifier = Modifier.width(64.dp))
                }
            }
        }
    }
}

@Composable
private fun CameraPageThumb(
    pageIndex: Int,
    filePath: String,
    onRemove: () -> Unit,
    onClick: () -> Unit
) {
    val thumb by produceState<ImageBitmap?>(initialValue = null, filePath) {
        value = withContext(Dispatchers.IO) {
            val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
            BitmapFactory.decodeFile(filePath, opts)?.asImageBitmap()
        }
    }

    Box(
        modifier = Modifier
            .size(width = 52.dp, height = 68.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.DarkGray)
            .clickable(onClick = onClick)
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb!!,
                contentDescription = "Captured page ${pageIndex + 1}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Surface(
            color = Color.Black.copy(alpha = 0.7f),
            shape = RoundedCornerShape(bottomEnd = 8.dp),
            modifier = Modifier.align(Alignment.TopStart)
        ) {
            Text(
                text = "${pageIndex + 1}",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }
        Surface(
            color = Color.Black.copy(alpha = 0.72f),
            shape = CircleShape,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(2.dp)
                .size(20.dp)
                .clickable(onClick = onRemove)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Remove page ${pageIndex + 1}",
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}
