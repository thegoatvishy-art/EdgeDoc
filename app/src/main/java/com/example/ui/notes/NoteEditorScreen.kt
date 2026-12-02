package com.example.ui.notes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.util.Formatters
import kotlin.math.max
import kotlin.math.min

private data class PendingExtraNoteDialog(
    val existing: NoteRangeAnnotation? = null,
    val start: Int = 0,
    val end: Int = 0,
    val anchorText: String = ""
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
    viewModel: NoteEditorViewModel,
    onOpenAttachedPdf: (String) -> Unit,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showAttachPdfSheet by remember { mutableStateOf(false) }
    var showExtraNotesSheet by remember { mutableStateOf(false) }
    var extraNoteDialog by remember { mutableStateOf<PendingExtraNoteDialog?>(null) }

    var contentFieldValue by remember {
        mutableStateOf(TextFieldValue(text = uiState.content))
    }

    LaunchedEffect(uiState.isLoaded, uiState.content) {
        if (uiState.isLoaded && contentFieldValue.text != uiState.content) {
            contentFieldValue = TextFieldValue(
                text = uiState.content,
                selection = TextRange(uiState.content.length)
            )
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    DisposableEffect(uiState.autoSaveEnabled) {
        onDispose {
            if (uiState.autoSaveEnabled) {
                viewModel.saveImmediately()
            }
        }
    }

    val fontFamilyOption = remember(uiState.fontFamilyKey) {
        NoteFontFamilyOption.fromKey(uiState.fontFamilyKey)
    }
    val textAlignOption = remember(uiState.textAlignmentKey) {
        NoteTextAlignOption.fromKey(uiState.textAlignmentKey)
    }
    val extraAnnotationColor = MaterialTheme.colorScheme.tertiary
    val richVisualTransformation = remember(
        uiState.richSpans,
        uiState.extraNotes,
        extraAnnotationColor
    ) {
        RichNoteEngine.createRichVisualTransformation(
            spans = uiState.richSpans,
            extraNotes = uiState.extraNotes,
            extraAnnotationColor = extraAnnotationColor
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    when {
                        uiState.hasUnsavedChanges && !uiState.autoSaveEnabled -> {
                            Text(
                                text = "Unsaved changes",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        uiState.lastSavedAt > 0L -> {
                            Text(
                                text = "Saved · ${Formatters.formatDate(uiState.lastSavedAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (uiState.autoSaveEnabled) {
                                viewModel.saveImmediately()
                            }
                            onBack()
                        },
                        modifier = Modifier.testTag("note_editor_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.saveImmediately(showConfirmation = true) },
                        modifier = Modifier.testTag("note_save_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Save,
                            contentDescription = "Save note",
                            tint = if (uiState.hasUnsavedChanges) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    IconButton(
                        onClick = { viewModel.togglePin() },
                        modifier = Modifier.testTag("note_pin_button")
                    ) {
                        Icon(
                            imageVector = if (uiState.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = "Pin note",
                            tint = if (uiState.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { viewModel.toggleChecklistMode() },
                        modifier = Modifier.testTag("note_checklist_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckBox,
                            contentDescription = "Toggle checklist",
                            tint = if (uiState.isChecklistMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { showAttachPdfSheet = true },
                        modifier = Modifier.testTag("note_attach_pdf_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AttachFile,
                            contentDescription = stringResource(R.string.note_attach_pdf)
                        )
                    }
                    IconButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.testTag("note_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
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
                    .padding(horizontal = 20.dp)
            ) {
                // Title Field
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    if (uiState.title.isEmpty()) {
                        Text(
                            text = stringResource(R.string.note_title_hint),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                    }
                    BasicTextField(
                        value = uiState.title,
                        onValueChange = viewModel::updateTitle,
                        textStyle = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = fontFamilyOption.fontFamily,
                            color = MaterialTheme.colorScheme.onBackground
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("note_title_input")
                    )
                }

                // Attached PDF Chip
                if (!uiState.attachedPdfUri.isNullOrBlank() && !uiState.attachedPdfName.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .padding(vertical = 4.dp)
                            .clickable {
                                viewModel.saveImmediately()
                                onOpenAttachedPdf(uiState.attachedPdfUri!!)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PictureAsPdf,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = uiState.attachedPdfName!!,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 220.dp)
                            )
                            IconButton(
                                onClick = { viewModel.detachPdf() },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Remove PDF attachment",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                // Rich Formatting Toolbar (when not in checklist mode)
                if (!uiState.isChecklistMode) {
                    val selStart = contentFieldValue.selection.start
                    val selEnd = contentFieldValue.selection.end

                    NoteRichFormattingBar(
                        typingStyle = uiState.activeTypingStyle,
                        fontFamilyOption = fontFamilyOption,
                        fontSizeSp = uiState.fontSizeSp,
                        textAlignOption = textAlignOption,
                        extraNoteCount = uiState.extraNotes.size,
                        onToggleBold = {
                            viewModel.toggleAttribute(RichToggleAttribute.BOLD, selStart, selEnd)
                        },
                        onToggleItalic = {
                            viewModel.toggleAttribute(RichToggleAttribute.ITALIC, selStart, selEnd)
                        },
                        onToggleUnderline = {
                            viewModel.toggleAttribute(RichToggleAttribute.UNDERLINE, selStart, selEnd)
                        },
                        onToggleStrikethrough = {
                            viewModel.toggleAttribute(RichToggleAttribute.STRIKETHROUGH, selStart, selEnd)
                        },
                        onToggleBullets = {
                            val newRange = viewModel.toggleBulletList(selStart, selEnd)
                            contentFieldValue = TextFieldValue(
                                text = viewModel.uiState.value.content,
                                selection = newRange
                            )
                        },
                        onToggleNumbered = {
                            val newRange = viewModel.toggleNumberedList(selStart, selEnd)
                            contentFieldValue = TextFieldValue(
                                text = viewModel.uiState.value.content,
                                selection = newRange
                            )
                        },
                        onCycleAlignment = viewModel::cycleTextAlignment,
                        onDecreaseFontSize = { viewModel.adjustFontSize(-2) },
                        onIncreaseFontSize = { viewModel.adjustFontSize(+2) },
                        onSelectFontFamily = viewModel::setFontFamily,
                        onSelectTextColor = { color ->
                            viewModel.applyTextColor(color, selStart, selEnd)
                        },
                        onSelectHighlightColor = { highlight ->
                            viewModel.applyHighlightColor(highlight, selStart, selEnd)
                        },
                        onOpenExtraNotes = { showExtraNotesSheet = true },
                        modifier = Modifier.padding(vertical = 4.dp)
                    )

                    val hasSelection = !contentFieldValue.selection.collapsed
                    if (hasSelection) {
                        val s = min(selStart, selEnd).coerceIn(0, contentFieldValue.text.length)
                        val e = max(selStart, selEnd).coerceIn(0, contentFieldValue.text.length)
                        val selectedSnippet = contentFieldValue.text.substring(s, e)
                        NoteTextSelectionFloatingToolbar(
                            onHighlightQuick = { argb ->
                                viewModel.applyHighlightColor(argb, s, e)
                            },
                            onToggleBold = {
                                viewModel.toggleAttribute(RichToggleAttribute.BOLD, s, e)
                            },
                            onCopy = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("EdgeDoc Note", selectedSnippet))
                            },
                            onShare = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, selectedSnippet)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share note excerpt"))
                            },
                            onAddExtraNote = {
                                extraNoteDialog = PendingExtraNoteDialog(
                                    existing = null,
                                    start = s,
                                    end = e,
                                    anchorText = selectedSnippet
                                )
                            },
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(10.dp))

                // Body Area
                if (uiState.isChecklistMode) {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        items(
                            count = uiState.checklistItems.size,
                            key = { idx -> "${idx}_${uiState.checklistItems[idx].id}" }
                        ) { index ->
                            val item = uiState.checklistItems[index]
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Checkbox(
                                    checked = item.checked,
                                    onCheckedChange = { checked ->
                                        viewModel.updateChecklistItem(index, checked = checked)
                                    }
                                )
                                BasicTextField(
                                    value = item.text,
                                    onValueChange = { text ->
                                        viewModel.updateChecklistItem(index, text = text)
                                    },
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        fontFamily = fontFamilyOption.fontFamily,
                                        color = if (item.checked) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onBackground
                                        },
                                        textDecoration = if (item.checked) {
                                            TextDecoration.LineThrough
                                        } else {
                                            TextDecoration.None
                                        }
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { viewModel.removeChecklistItem(index) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Remove checklist item",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                        item(key = "add_checklist_item") {
                            TextButton(
                                onClick = { viewModel.addChecklistItem() },
                                modifier = Modifier.testTag("note_add_checklist_item")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("Add item")
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 24.dp)
                    ) {
                        if (contentFieldValue.text.isEmpty()) {
                            Text(
                                text = stringResource(R.string.note_content_hint),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontFamily = fontFamilyOption.fontFamily,
                                    fontSize = uiState.fontSizeSp.sp,
                                    textAlign = textAlignOption.textAlign
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        BasicTextField(
                            value = contentFieldValue,
                            onValueChange = { next ->
                                val prevText = contentFieldValue.text
                                if (next.text != prevText) {
                                    val listContinuation = RichNoteListHelper.continueListOnNewlineIfApplicable(
                                        oldText = prevText,
                                        newText = next.text,
                                        newSelection = next.selection
                                    )
                                    if (listContinuation != null) {
                                        val (autoText, autoSel) = listContinuation
                                        contentFieldValue = TextFieldValue(text = autoText, selection = autoSel)
                                        viewModel.onContentEdited(autoText, autoSel.start, autoSel.end)
                                    } else {
                                        contentFieldValue = next
                                        viewModel.onContentEdited(next.text, next.selection.start, next.selection.end)
                                    }
                                } else {
                                    contentFieldValue = next
                                    viewModel.onSelectionChanged(next.selection.start, next.selection.end)
                                }
                            },
                            visualTransformation = richVisualTransformation,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                autoCorrectEnabled = uiState.spellCheckEnabled
                            ),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = fontFamilyOption.fontFamily,
                                fontSize = uiState.fontSizeSp.sp,
                                lineHeight = (uiState.fontSizeSp * 1.45f).sp,
                                textAlign = textAlignOption.textAlign,
                                color = MaterialTheme.colorScheme.onBackground
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("note_content_input")
                        )
                    }
                }
            }
        }
    }

    extraNoteDialog?.let { pending ->
        NoteExtraNoteEditorDialog(
            initialAnnotation = pending.existing,
            anchorText = pending.anchorText,
            onSave = { commentText ->
                viewModel.addOrUpdateExtraNote(
                    id = pending.existing?.id,
                    rawStart = pending.start,
                    rawEnd = pending.end,
                    comment = commentText
                )
                extraNoteDialog = null
            },
            onDelete = pending.existing?.let { existing ->
                {
                    viewModel.deleteExtraNote(existing.id)
                    extraNoteDialog = null
                }
            },
            onDismiss = { extraNoteDialog = null }
        )
    }

    if (showExtraNotesSheet) {
        NoteExtraNotesSheet(
            extraNotes = uiState.extraNotes,
            onSelectRange = { ann ->
                showExtraNotesSheet = false
                val s = ann.start.coerceIn(0, contentFieldValue.text.length)
                val e = ann.end.coerceIn(0, contentFieldValue.text.length)
                contentFieldValue = contentFieldValue.copy(selection = TextRange(s, e))
                viewModel.onSelectionChanged(s, e)
            },
            onEdit = { ann ->
                showExtraNotesSheet = false
                extraNoteDialog = PendingExtraNoteDialog(
                    existing = ann,
                    start = ann.start,
                    end = ann.end,
                    anchorText = ann.anchorText
                )
            },
            onDelete = { ann -> viewModel.deleteExtraNote(ann.id) },
            onDismiss = { showExtraNotesSheet = false }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.note_delete_confirm_title)) },
            text = { Text(stringResource(R.string.note_delete_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteNote(onBack)
                    }
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showAttachPdfSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachPdfSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Attach PDF Reference",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (uiState.availablePdfs.isEmpty()) {
                    Text(
                        text = "No PDFs in your library yet. Open a PDF from the PDF tab first.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                    ) {
                        items(uiState.availablePdfs, key = { it.uri }) { pdf ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.attachPdf(pdf.uri, pdf.displayName)
                                        showAttachPdfSheet = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.PictureAsPdf,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = pdf.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
