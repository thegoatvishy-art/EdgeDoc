package com.example.ui.pdf

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FormatColorText
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.PdfNoteEntity
import com.example.data.pdf.HighlightColorOption
import com.example.data.pdf.PdfFileProperties
import com.example.data.pdf.PdfHighlightItem
import com.example.data.pdf.PdfOutlineNode
import com.example.data.pdf.PdfPageTextContent
import com.example.data.pdf.PdfPlacedSignatureItem
import com.example.data.pdf.SavedSignatureItem
import com.example.data.pdf.SignaturePoint
import com.example.data.pdf.SignatureStroke
import com.example.util.Formatters
import kotlin.math.roundToInt

enum class PdfToolsSheetType {
    TOC,
    PAGE_TEXT,
    HIGHLIGHTS,
    NOTES,
    PROPERTIES,
    SIGNATURES
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfTocModalSheet(
    outline: List<PdfOutlineNode>,
    isLoading: Boolean,
    currentPage: Int,
    onSelectPage: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val expandedState = remember { mutableStateMapOf<String, Boolean>() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .testTag("pdf_toc_sheet")
        ) {
            SheetHeader(
                icon = Icons.AutoMirrored.Outlined.ListAlt,
                title = "Table of Contents",
                subtitle = if (outline.isNotEmpty()) "${outline.size} top-level sections" else "Bookmarks & outlines",
                onDismiss = onDismiss
            )
            Spacer(modifier = Modifier.height(12.dp))

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                outline.isEmpty() -> {
                    SheetEmptyPlaceholder(
                        icon = Icons.Outlined.BookmarkBorder,
                        title = "No table of contents",
                        subtitle = "This PDF does not contain an embedded outline or chapter bookmarks.",
                        testTag = "pdf_toc_empty"
                    )
                }
                else -> {
                    val flatNodes = remember(outline, expandedState.toMap()) {
                        flattenOutline(outline, expandedState)
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(400.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(flatNodes, key = { it.node.id }) { flat ->
                            val node = flat.node
                            val isActive = node.pageIndex != null && node.pageIndex == currentPage
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = (node.level * 16).dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(enabled = node.pageIndex != null) {
                                        node.pageIndex?.let { target ->
                                            onSelectPage(target)
                                            onDismiss()
                                        }
                                    }
                                    .testTag("pdf_toc_item_${node.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (node.children.isNotEmpty()) {
                                        IconButton(
                                            onClick = {
                                                val current = expandedState[node.id] ?: false
                                                expandedState[node.id] = !current
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (flat.isExpanded) {
                                                    Icons.Rounded.KeyboardArrowDown
                                                } else {
                                                    Icons.Rounded.KeyboardArrowRight
                                                },
                                                contentDescription = "Expand section"
                                            )
                                        }
                                    } else {
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }

                                    Text(
                                        text = node.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (node.level == 0 || isActive) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        color = if (isActive) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )

                                    if (node.pageIndex != null) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "p. ${node.pageIndex + 1}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isActive) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class FlatOutlineEntry(
    val node: PdfOutlineNode,
    val isExpanded: Boolean
)

private fun flattenOutline(
    nodes: List<PdfOutlineNode>,
    expandedMap: Map<String, Boolean>
): List<FlatOutlineEntry> {
    val out = mutableListOf<FlatOutlineEntry>()
    fun append(list: List<PdfOutlineNode>) {
        for (item in list) {
            val expanded = expandedMap[item.id] ?: false
            out += FlatOutlineEntry(item, expanded)
            if (expanded && item.children.isNotEmpty()) {
                append(item.children)
            }
        }
    }
    append(nodes)
    return out
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfPageTextModalSheet(
    pageIndex: Int,
    content: PdfPageTextContent?,
    isLoading: Boolean,
    onRunOcrFallback: () -> Unit,
    onCopyAll: (String) -> Unit,
    onShareText: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .testTag("pdf_page_text_sheet")
        ) {
            SheetHeader(
                icon = Icons.Outlined.FormatColorText,
                title = "Page ${pageIndex + 1} Text",
                subtitle = when {
                    content?.isOcrFallback == true -> "Extracted via offline OCR"
                    else -> "Selectable text from current page"
                },
                onDismiss = onDismiss
            )
            Spacer(modifier = Modifier.height(12.dp))

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("Extracting page text…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                content == null || content.plainText.isBlank() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SheetEmptyPlaceholder(
                            icon = Icons.Outlined.DocumentScanner,
                            title = "No embedded text on Page ${pageIndex + 1}",
                            subtitle = content?.ocrUnavailableReason
                                ?: "This page appears to be a scanned image or blank page.",
                            testTag = "pdf_page_text_empty"
                        )
                        FilledTonalButton(
                            onClick = onRunOcrFallback,
                            modifier = Modifier.testTag("pdf_page_text_run_ocr")
                        ) {
                            Icon(Icons.Outlined.DocumentScanner, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Extract via Offline OCR")
                        }
                    }
                }
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { onCopyAll(content.plainText) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pdf_page_text_copy_all")
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy All")
                        }
                        OutlinedButton(
                            onClick = { onShareText(content.plainText) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pdf_page_text_share")
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share")
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                    ) {
                        SelectionContainer {
                            Text(
                                text = content.plainText,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    lineHeight = MaterialTheme.typography.bodyMedium.lineHeight * 1.15f
                                ),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(14.dp)
                                    .testTag("pdf_page_text_body")
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfHighlightsModalSheet(
    highlights: List<PdfHighlightItem>,
    onJumpToHighlight: (Int) -> Unit,
    onChangeHighlightColor: (Long, HighlightColorOption) -> Unit,
    onDeleteHighlight: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var editingColorId by remember { mutableStateOf<Long?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .testTag("pdf_highlights_sheet")
        ) {
            SheetHeader(
                icon = Icons.Outlined.FormatColorText,
                title = "My Highlights",
                subtitle = "${highlights.size} highlight${if (highlights.size == 1) "" else "s"} in this PDF",
                onDismiss = onDismiss
            )
            Spacer(modifier = Modifier.height(12.dp))

            if (highlights.isEmpty()) {
                SheetEmptyPlaceholder(
                    icon = Icons.Outlined.FormatColorText,
                    title = "No highlights yet",
                    subtitle = "Long-press text inside the PDF and pick one of the 6 highlight colors.",
                    testTag = "pdf_highlights_empty"
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(highlights, key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    onJumpToHighlight(item.pageIndex)
                                    onDismiss()
                                }
                                .testTag("pdf_highlight_item_${item.id}")
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(item.color.swatchColor)
                                            .clickable {
                                                editingColorId = if (editingColorId == item.id) null else item.id
                                            }
                                    )
                                    Text(
                                        text = "Page ${item.pageIndex + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.weight(1f))
                                    IconButton(
                                        onClick = {
                                            editingColorId = if (editingColorId == item.id) null else item.id
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Edit,
                                            contentDescription = "Change highlight color",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteHighlight(item.id) },
                                        modifier = Modifier
                                            .size(32.dp)
                                            .testTag("pdf_delete_highlight_${item.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Delete highlight",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = item.selectedText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (editingColorId == item.id) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        HighlightColorOption.entries.forEach { option ->
                                            Box(
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .background(option.swatchColor)
                                                    .border(
                                                        width = if (option == item.color) 2.dp else 1.dp,
                                                        color = if (option == item.color) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                                        shape = CircleShape
                                                    )
                                                    .clickable {
                                                        onChangeHighlightColor(item.id, option)
                                                        editingColorId = null
                                                    }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfNotesModalSheet(
    notes: List<PdfNoteEntity>,
    onAddNewNoteOnCurrentPage: () -> Unit,
    onEditNote: (PdfNoteEntity) -> Unit,
    onDeleteNote: (Long) -> Unit,
    onJumpToNotePage: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .testTag("pdf_notes_sheet")
        ) {
            SheetHeader(
                icon = Icons.Outlined.EditNote,
                title = "My Notes",
                subtitle = "${notes.size} note${if (notes.size == 1) "" else "s"} linked to this PDF",
                onDismiss = onDismiss
            )
            Spacer(modifier = Modifier.height(10.dp))

            FilledTonalButton(
                onClick = {
                    onDismiss()
                    onAddNewNoteOnCurrentPage()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pdf_notes_add_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Add Note on Current Page")
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (notes.isEmpty()) {
                SheetEmptyPlaceholder(
                    icon = Icons.Outlined.EditNote,
                    title = "No document notes yet",
                    subtitle = "Select text and choose Add Note, or create a note tied to the current page.",
                    testTag = "pdf_notes_empty"
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(notes, key = { it.id }) { note ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    onJumpToNotePage(note.pageIndex)
                                    onDismiss()
                                }
                                .testTag("pdf_note_item_${note.id}")
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "Page ${note.pageIndex + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = note.title.ifBlank { "Page Note" },
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onEditNote(note) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Edit,
                                            contentDescription = "Edit PDF note",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteNote(note.id) },
                                        modifier = Modifier
                                            .size(32.dp)
                                            .testTag("pdf_delete_note_${note.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Delete PDF note",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                if (note.anchorText.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "“${note.anchorText}”",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (note.content.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = note.content,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = Formatters.formatDateTime(note.updatedAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PdfNoteEditorDialog(
    initialNote: PdfNoteEntity?,
    pageIndex: Int,
    anchorText: String,
    onSave: (title: String, content: String) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var title by remember(initialNote) { mutableStateOf(initialNote?.title.orEmpty()) }
    var content by remember(initialNote) { mutableStateOf(initialNote?.content.orEmpty()) }
    var contentError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initialNote == null) "Add Note · Page ${pageIndex + 1}" else "Edit Note · Page ${pageIndex + 1}")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val displayAnchor = (initialNote?.anchorText ?: anchorText).trim()
                if (displayAnchor.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Selected: “$displayAnchor”",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Note Title (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pdf_note_title_input")
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = {
                        content = it
                        contentError = null
                    },
                    label = { Text("Write note…") },
                    minLines = 3,
                    maxLines = 6,
                    isError = contentError != null,
                    supportingText = contentError?.let { err -> { Text(err) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pdf_note_content_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (content.trim().isEmpty()) {
                        contentError = "Please enter note text."
                    } else {
                        onSave(title, content)
                    }
                },
                modifier = Modifier.testTag("pdf_note_save_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(
                            text = stringResource(R.string.action_delete),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfFilePropertiesModalSheet(
    properties: PdfFileProperties?,
    isLoading: Boolean,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .testTag("pdf_properties_sheet")
        ) {
            SheetHeader(
                icon = Icons.Outlined.Info,
                title = "File Properties",
                subtitle = properties?.fileName ?: "Document metadata",
                onDismiss = onDismiss
            )
            Spacer(modifier = Modifier.height(12.dp))

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                properties == null -> {
                    SheetEmptyPlaceholder(
                        icon = Icons.Outlined.Description,
                        title = "Metadata unavailable",
                        subtitle = "Unable to read document properties for this PDF.",
                        testTag = "pdf_properties_empty"
                    )
                }
                else -> {
                    val rows = buildList {
                        add("File Name" to properties.fileName)
                        add("File Size" to properties.fileSizeFormatted)
                        add("Format" to properties.format)
                        add("Page Count" to "${properties.pageCount} pages")
                        properties.pdfVersion?.let { add("PDF Version" to it) }
                        add("Encryption" to if (properties.isEncrypted) "Password Protected" else "Not Encrypted")
                        properties.pageDimensions?.let { add("Page Dimensions" to it) }
                        properties.title?.let { add("Title" to it) }
                        properties.author?.let { add("Author" to it) }
                        properties.subject?.let { add("Subject" to it) }
                        properties.keywords?.let { add("Keywords" to it) }
                        properties.creator?.let { add("Creator" to it) }
                        properties.producer?.let { add("Producer" to it) }
                        properties.creationDate?.let { add("Created" to it) }
                        properties.modificationDate?.let { add("Modified" to it) }
                        add("Location" to properties.location)
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(380.dp)
                    ) {
                        LazyColumn(
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(rows) { (label, value) ->
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = value,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfSignaturePadModalSheet(
    savedSignatures: List<SavedSignatureItem>,
    placedSignatures: List<PdfPlacedSignatureItem>,
    onPlaceNewSignature: (strokes: List<SignatureStroke>, colorArgb: Int, saveForReuse: Boolean, label: String) -> Unit,
    onReuseSavedSignature: (SavedSignatureItem) -> Unit,
    onDeleteSavedSignature: (Long) -> Unit,
    onDeletePlacedSignature: (Long) -> Unit,
    onExportSignedPdf: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val completedStrokes = remember { mutableStateListOf<SignatureStroke>() }
    var activePoints by remember { mutableStateOf<List<SignaturePoint>>(emptyList()) }
    var selectedColorArgb by remember { mutableStateOf(AndroidColor.BLACK) }
    var saveForReuse by remember { mutableStateOf(true) }
    var signatureLabel by remember { mutableStateOf("My Signature") }
    var padSizePx by remember { mutableStateOf(androidx.compose.ui.geometry.Size(1f, 1f)) }

    val inkColors = remember {
        listOf(
            "Black" to AndroidColor.BLACK,
            "Navy" to AndroidColor.rgb(21, 58, 128),
            "Blue" to AndroidColor.rgb(25, 118, 210)
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp)
                .testTag("pdf_signature_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SheetHeader(
                icon = Icons.Outlined.Draw,
                title = "Add Signature",
                subtitle = "Draw below or reuse a saved signature",
                onDismiss = onDismiss
            )

            // Signature drawing canvas
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.White,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp)
                    .testTag("pdf_signature_canvas")
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        padSizePx = androidx.compose.ui.geometry.Size(w, h)
                                        activePoints = listOf(
                                            SignaturePoint(
                                                (offset.x / w).coerceIn(0f, 1f),
                                                (offset.y / h).coerceIn(0f, 1f)
                                            )
                                        )
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val w = padSizePx.width.coerceAtLeast(1f)
                                        val h = padSizePx.height.coerceAtLeast(1f)
                                        val pt = SignaturePoint(
                                            (change.position.x / w).coerceIn(0f, 1f),
                                            (change.position.y / h).coerceIn(0f, 1f)
                                        )
                                        activePoints = activePoints + pt
                                    },
                                    onDragEnd = {
                                        if (activePoints.isNotEmpty()) {
                                            completedStrokes += SignatureStroke(activePoints)
                                            activePoints = emptyList()
                                        }
                                    },
                                    onDragCancel = {
                                        activePoints = emptyList()
                                    }
                                )
                            }
                    ) {
                        val w = size.width
                        val h = size.height
                        val inkColor = Color(selectedColorArgb)
                        val strokeStyle = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)

                        // Signature baseline guide
                        drawLine(
                            color = Color(0xFFE2E8F0),
                            start = Offset(24f, h * 0.78f),
                            end = Offset(w - 24f, h * 0.78f),
                            strokeWidth = 2f
                        )

                        fun drawPoly(points: List<SignaturePoint>) {
                            if (points.size == 1) {
                                drawCircle(inkColor, radius = 3f, center = Offset(points[0].x * w, points[0].y * h))
                                return
                            }
                            val path = Path().apply {
                                moveTo(points.first().x * w, points.first().y * h)
                                for (i in 1 until points.size) {
                                    lineTo(points[i].x * w, points[i].y * h)
                                }
                            }
                            drawPath(path, color = inkColor, style = strokeStyle)
                        }

                        completedStrokes.forEach { drawPoly(it.points) }
                        if (activePoints.isNotEmpty()) drawPoly(activePoints)
                    }

                    if (completedStrokes.isEmpty() && activePoints.isEmpty()) {
                        Text(
                            text = "Sign here with finger or stylus",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8),
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }
            }

            // Ink color + Undo / Clear controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    inkColors.forEach { (label, argb) ->
                        val selected = selectedColorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.LightGray,
                                    shape = CircleShape
                                )
                                .clickable { selectedColorArgb = argb }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            if (completedStrokes.isNotEmpty()) {
                                completedStrokes.removeAt(completedStrokes.lastIndex)
                            }
                        },
                        enabled = completedStrokes.isNotEmpty(),
                        modifier = Modifier.testTag("pdf_signature_undo")
                    ) {
                        Icon(Icons.Outlined.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Undo")
                    }
                    TextButton(
                        onClick = { completedStrokes.clear() },
                        enabled = completedStrokes.isNotEmpty(),
                        modifier = Modifier.testTag("pdf_signature_clear")
                    ) {
                        Text("Clear")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = signatureLabel,
                    onValueChange = { signatureLabel = it },
                    label = { Text("Signature Name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        onPlaceNewSignature(
                            completedStrokes.toList(),
                            selectedColorArgb,
                            saveForReuse,
                            signatureLabel
                        )
                    },
                    enabled = completedStrokes.isNotEmpty(),
                    modifier = Modifier.testTag("pdf_signature_place_button")
                ) {
                    Text("Place on Page")
                }
            }

            if (savedSignatures.isNotEmpty()) {
                Text(
                    text = "Saved Signatures (tap to place)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    savedSignatures.forEach { sig ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .size(width = 132.dp, height = 74.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onReuseSavedSignature(sig) }
                                .testTag("pdf_saved_sig_${sig.id}")
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                SignatureStrokesPreview(
                                    strokes = sig.strokes,
                                    colorArgb = sig.strokeColorArgb,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(10.dp)
                                )
                                IconButton(
                                    onClick = { onDeleteSavedSignature(sig.id) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Delete saved signature",
                                        tint = Color.Gray,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Text(
                                    text = sig.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF475569),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (placedSignatures.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${placedSignatures.size} signature(s) placed",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FilledTonalButton(
                        onClick = onExportSignedPdf,
                        modifier = Modifier.testTag("pdf_export_signed_button")
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export Signed PDF")
                    }
                }
                placedSignatures.forEach { placed ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Signature on Page ${placed.pageIndex + 1}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        TextButton(onClick = { onDeletePlacedSignature(placed.id) }) {
                            Text("Remove", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SignatureStrokesPreview(
    strokes: List<SignatureStroke>,
    colorArgb: Int,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val color = Color(colorArgb)
        val stroke = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        for (s in strokes) {
            if (s.points.isEmpty()) continue
            if (s.points.size == 1) {
                drawCircle(color, radius = 2.5f, center = Offset(s.points[0].x * w, s.points[0].y * h))
                continue
            }
            val path = Path().apply {
                moveTo(s.points.first().x * w, s.points.first().y * h)
                for (i in 1 until s.points.size) {
                    lineTo(s.points[i].x * w, s.points[i].y * h)
                }
            }
            drawPath(path, color = color, style = stroke)
        }
    }
}

/**
 * Interactive signature placement overlay on a PDF page: supports drag to move, drag corner to resize,
 * and Apply / Cancel controls.
 */
@Composable
fun PdfSignatureDraftOverlay(
    strokes: List<SignatureStroke>,
    colorArgb: Int,
    initialNormX: Float = 0.25f,
    initialNormY: Float = 0.55f,
    initialNormW: Float = 0.42f,
    initialNormH: Float = 0.16f,
    onApply: (normX: Float, normY: Float, normW: Float, normH: Float) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var normX by remember { mutableFloatStateOf(initialNormX) }
    var normY by remember { mutableFloatStateOf(initialNormY) }
    var normW by remember { mutableFloatStateOf(initialNormW) }
    var normH by remember { mutableFloatStateOf(initialNormH) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val pageW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val pageH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val boxW = with(density) { (normW * pageW).toDp() }
        val boxH = with(density) { (normH * pageH).toDp() }

        Box(
            modifier = Modifier
                .offset {
                    IntOffset((normX * pageW).roundToInt(), (normY * pageH).roundToInt())
                }
                .size(boxW, boxH)
                .background(
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                    RoundedCornerShape(10.dp)
                )
                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                .pointerInput(pageW, pageH) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        normX = (normX + dragAmount.x / pageW).coerceIn(0.02f, (0.98f - normW).coerceAtLeast(0.02f))
                        normY = (normY + dragAmount.y / pageH).coerceIn(0.02f, (0.98f - normH).coerceAtLeast(0.02f))
                    }
                }
                .testTag("pdf_signature_draft_box")
        ) {
            SignatureStrokesPreview(
                strokes = strokes,
                colorArgb = colorArgb,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp)
            )

            // Bottom-right resize handle
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .pointerInput(pageW, pageH) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            normW = (normW + dragAmount.x / pageW).coerceIn(0.15f, (0.98f - normX))
                            normH = (normH + dragAmount.y / pageH).coerceIn(0.07f, (0.98f - normY))
                        }
                    }
            )
        }

        // Floating Apply / Cancel bar at bottom center of page
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(12.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 8.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("pdf_signature_draft_cancel")
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = { onApply(normX, normY, normW, normH) },
                    modifier = Modifier.testTag("pdf_signature_draft_apply")
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Apply")
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onDismiss) {
            Icon(Icons.Filled.Close, contentDescription = "Close")
        }
    }
}

@Composable
private fun SheetEmptyPlaceholder(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    testTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp, horizontal = 16.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            modifier = Modifier.size(40.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
