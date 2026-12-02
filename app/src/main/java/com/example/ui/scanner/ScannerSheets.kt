package com.example.ui.scanner

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.db.ScannedDocumentEntity
import com.example.data.preferences.OcrLanguage
import com.example.data.scanner.PdfCompressionResult
import com.example.data.scanner.PdfCreationOptions
import com.example.data.scanner.PdfMarginOption
import com.example.data.scanner.PdfOrientationOption
import com.example.data.scanner.PdfPageSizeOption
import com.example.data.scanner.PdfQualityPreset
import com.example.util.Formatters
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfCreationOptionsSheet(
    options: PdfCreationOptions,
    onUpdateOptions: (PdfCreationOptions) -> Unit,
    onDismiss: () -> Unit,
    onExportNow: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var customWText by remember(options.customWidthMm) { mutableStateOf(options.customWidthMm.roundToInt().toString()) }
    var customHText by remember(options.customHeightMm) { mutableStateOf(options.customHeightMm.roundToInt().toString()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "PDF Creation Options",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )

            // Page Size
            Text("Page Size", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PdfPageSizeOption.entries.forEach { size ->
                    FilterChip(
                        selected = options.pageSize == size,
                        onClick = { onUpdateOptions(options.copy(pageSize = size)) },
                        label = { Text(size.label) },
                        modifier = Modifier.testTag("pdf_opt_size_${size.name.lowercase()}")
                    )
                }
            }

            if (options.pageSize == PdfPageSizeOption.CUSTOM) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = customWText,
                        onValueChange = { raw ->
                            customWText = raw
                            raw.toFloatOrNull()?.let { w ->
                                onUpdateOptions(options.copy(customWidthMm = w.coerceIn(50f, 600f)))
                            }
                        },
                        label = { Text("Width (mm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = customHText,
                        onValueChange = { raw ->
                            customHText = raw
                            raw.toFloatOrNull()?.let { h ->
                                onUpdateOptions(options.copy(customHeightMm = h.coerceIn(50f, 900f)))
                            }
                        },
                        label = { Text("Height (mm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Orientation
            Text("Orientation", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PdfOrientationOption.entries.forEach { orient ->
                    FilterChip(
                        selected = options.orientation == orient,
                        onClick = { onUpdateOptions(options.copy(orientation = orient)) },
                        label = { Text(orient.label) },
                        modifier = Modifier.testTag("pdf_opt_orient_${orient.name.lowercase()}")
                    )
                }
            }

            // Margins
            Text("Page Margins", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PdfMarginOption.entries.forEach { margin ->
                    FilterChip(
                        selected = options.margins == margin,
                        onClick = { onUpdateOptions(options.copy(margins = margin)) },
                        label = { Text(margin.label) },
                        modifier = Modifier.testTag("pdf_opt_margin_${margin.name.lowercase()}")
                    )
                }
            }
            if (options.margins == PdfMarginOption.CUSTOM) {
                Column {
                    Text(
                        text = "Custom margin: ${options.customMarginPts.roundToInt()} pt",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = options.customMarginPts,
                        onValueChange = { onUpdateOptions(options.copy(customMarginPts = it)) },
                        valueRange = 0f..72f
                    )
                }
            }

            // Image Quality & Compression
            Text("Image Quality & File Size", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PdfQualityPreset.entries.forEach { preset ->
                    val selected = options.quality == preset
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onUpdateOptions(options.copy(quality = preset)) }
                            .testTag("pdf_opt_quality_${preset.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { onUpdateOptions(options.copy(quality = preset)) }
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(preset.label, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    preset.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            // Searchable OCR layer
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Searchable PDF (OCR Text Layer)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Embeds an invisible text layer so you can search and select words inside EdgeDoc.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = options.includeOcrTextLayer,
                    onCheckedChange = { onUpdateOptions(options.copy(includeOcrTextLayer = it)) },
                    modifier = Modifier.testTag("pdf_opt_searchable_switch")
                )
            }

            if (options.includeOcrTextLayer) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OcrLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = options.ocrLanguage == lang,
                            onClick = { onUpdateOptions(options.copy(ocrLanguage = lang)) },
                            label = { Text(lang.displayName) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onExportNow,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("pdf_opt_create_pdf_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Filled.PictureAsPdf, null)
                Spacer(Modifier.width(8.dp))
                Text("Create PDF", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun ScannerOcrResultDialog(
    initialText: String,
    sourceLabel: String,
    isSearchableLayerEnabled: Boolean,
    onCopy: (String) -> Unit,
    onSaveToNotes: (String) -> Unit,
    onEnableSearchablePdf: () -> Unit,
    onDismiss: () -> Unit
) {
    var editableText by remember(initialText) { mutableStateOf(initialText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.TextFields, contentDescription = null) },
        title = { Text("Recognized Text · $sourceLabel") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = editableText,
                    onValueChange = { editableText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 280.dp)
                        .testTag("scanner_ocr_text_field"),
                    textStyle = MaterialTheme.typography.bodySmall
                )
                if (!isSearchableLayerEnabled) {
                    OutlinedButton(
                        onClick = onEnableSearchablePdf,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scanner_ocr_enable_searchable")
                    ) {
                        Text("Make Exported PDF Searchable")
                    }
                } else {
                    Text(
                        text = "Searchable OCR text layer is enabled for PDF export.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSaveToNotes(editableText) },
                modifier = Modifier.testTag("scanner_ocr_save_notes")
            ) {
                Icon(Icons.Filled.NoteAdd, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save Note")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = { onCopy(editableText) },
                    modifier = Modifier.testTag("scanner_ocr_copy")
                ) {
                    Icon(Icons.Filled.ContentCopy, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy")
                }
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        }
    )
}

@Composable
fun ScannerExportedPdfDialog(
    doc: ScannedDocumentEntity,
    onOpenInViewer: () -> Unit,
    onShare: () -> Unit,
    onSaveToFolder: () -> Unit,
    onCompress: () -> Unit,
    onRename: (String) -> Unit,
    onStartNewScan: () -> Unit,
    onDismiss: () -> Unit
) {
    var editingName by remember(doc.id, doc.displayName) { mutableStateOf(false) }
    var draftName by remember(doc.displayName) { mutableStateOf(doc.displayName.removeSuffix(".pdf")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp)
            )
        },
        title = { Text("PDF Ready") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (editingName) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = draftName,
                            onValueChange = { draftName = it },
                            singleLine = true,
                            label = { Text("PDF name") },
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = {
                            onRename(draftName)
                            editingName = false
                        }) { Text("Save") }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = doc.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${doc.pageCount} page(s) · ${Formatters.formatBytes(doc.sizeBytes)}" +
                                    if (doc.hasOcrTextLayer) " · Searchable OCR" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onShare,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("scanner_export_share")
                    ) {
                        Icon(Icons.Filled.Share, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Share")
                    }
                    OutlinedButton(
                        onClick = onSaveToFolder,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("scanner_export_save_folder")
                    ) {
                        Icon(Icons.Filled.SaveAlt, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save As")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onCompress,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("scanner_export_compress")
                    ) {
                        Icon(Icons.Filled.Compress, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Compress")
                    }
                    OutlinedButton(
                        onClick = { editingName = !editingName },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                    ) {
                        Text("Rename")
                    }
                }

                OutlinedButton(
                    onClick = onStartNewScan,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("scanner_export_new_scan")
                ) {
                    Icon(Icons.Filled.RestartAlt, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start New Scan")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onOpenInViewer,
                modifier = Modifier.testTag("scanner_export_open_viewer")
            ) {
                Icon(Icons.Filled.PictureAsPdf, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open in PDF Viewer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

@Composable
fun CompressionPresetDialog(
    title: String,
    onSelectPreset: (PdfQualityPreset) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Compress, contentDescription = null) },
        title = { Text("Compress PDF") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Creates an optimized copy of \"$title\" without altering your original file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PdfQualityPreset.entries.forEach { preset ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectPreset(preset) }
                            .testTag("compress_preset_${preset.name.lowercase()}")
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(preset.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                preset.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CompressionResultDialog(
    result: PdfCompressionResult,
    onOpenPdf: () -> Unit,
    onShare: () -> Unit,
    onSaveToFolder: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Compress, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Compression Complete") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(result.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Original: ${Formatters.formatBytes(result.originalBytes)} → Compressed: ${Formatters.formatBytes(result.compressedBytes)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        val savedText = if (result.savedPercent > 0) {
                            "Reduced by ${result.savedPercent}%"
                        } else {
                            "Already compact (${result.pageCount} pages)"
                        }
                        Text(
                            text = savedText,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                        Text("Share")
                    }
                    OutlinedButton(onClick = onSaveToFolder, modifier = Modifier.weight(1f)) {
                        Text("Save As")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onOpenPdf, modifier = Modifier.testTag("compress_result_open")) {
                Text("Open PDF")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
