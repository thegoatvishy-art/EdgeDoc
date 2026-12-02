package com.example.ui.notes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatAlignJustify
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.rememberFloatingDockStyle
import com.example.util.Formatters

@Composable
fun NoteRichFormattingBar(
    typingStyle: ActiveTypingStyle,
    fontFamilyOption: NoteFontFamilyOption,
    fontSizeSp: Int,
    textAlignOption: NoteTextAlignOption,
    extraNoteCount: Int,
    onToggleBold: () -> Unit,
    onToggleItalic: () -> Unit,
    onToggleUnderline: () -> Unit,
    onToggleStrikethrough: () -> Unit,
    onToggleBullets: () -> Unit,
    onToggleNumbered: () -> Unit,
    onCycleAlignment: () -> Unit,
    onDecreaseFontSize: () -> Unit,
    onIncreaseFontSize: () -> Unit,
    onSelectFontFamily: (NoteFontFamilyOption) -> Unit,
    onSelectTextColor: (Long?) -> Unit,
    onSelectHighlightColor: (Long?) -> Unit,
    onOpenExtraNotes: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showFontMenu by remember { mutableStateOf(false) }
    var showTextColorMenu by remember { mutableStateOf(false) }
    var showHighlightMenu by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FormatToggleButton(
                    icon = Icons.Filled.FormatBold,
                    contentDescription = "Bold",
                    active = typingStyle.bold,
                    testTag = "note_bold_button",
                    onClick = onToggleBold
                )
                FormatToggleButton(
                    icon = Icons.Filled.FormatItalic,
                    contentDescription = "Italic",
                    active = typingStyle.italic,
                    testTag = "note_italic_button",
                    onClick = onToggleItalic
                )
                FormatToggleButton(
                    icon = Icons.Filled.FormatUnderlined,
                    contentDescription = "Underline",
                    active = typingStyle.underline,
                    testTag = "note_underline_button",
                    onClick = onToggleUnderline
                )
                FormatToggleButton(
                    icon = Icons.Filled.FormatStrikethrough,
                    contentDescription = "Strikethrough",
                    active = typingStyle.strikethrough,
                    testTag = "note_strike_button",
                    onClick = onToggleStrikethrough
                )

                Box {
                    FormatToggleButton(
                        icon = Icons.Filled.FormatColorText,
                        contentDescription = "Text color",
                        active = typingStyle.colorArgb != null,
                        tintOverride = typingStyle.colorArgb?.let { Color(it) },
                        testTag = "note_text_color_button",
                        onClick = { showTextColorMenu = true }
                    )
                    NoteColorDropdownMenu(
                        expanded = showTextColorMenu,
                        title = "Text Color",
                        options = NoteColorPresets.textColors,
                        selectedArgb = typingStyle.colorArgb,
                        testTagPrefix = "note_text_color_opt",
                        onSelect = {
                            showTextColorMenu = false
                            onSelectTextColor(it)
                        },
                        onDismiss = { showTextColorMenu = false }
                    )
                }

                Box {
                    FormatToggleButton(
                        icon = Icons.Filled.FormatColorFill,
                        contentDescription = "Highlight color",
                        active = typingStyle.highlightArgb != null,
                        tintOverride = typingStyle.highlightArgb?.let { Color(it).copy(alpha = 1f) },
                        testTag = "note_highlight_color_button",
                        onClick = { showHighlightMenu = true }
                    )
                    NoteColorDropdownMenu(
                        expanded = showHighlightMenu,
                        title = "Highlight",
                        options = NoteColorPresets.highlightColors,
                        selectedArgb = typingStyle.highlightArgb,
                        testTagPrefix = "note_highlight_opt",
                        onSelect = {
                            showHighlightMenu = false
                            onSelectHighlightColor(it)
                        },
                        onDismiss = { showHighlightMenu = false }
                    )
                }

                FormatToggleButton(
                    icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                    contentDescription = "Bullet list",
                    active = false,
                    testTag = "note_bullet_list_button",
                    onClick = onToggleBullets
                )
                FormatToggleButton(
                    icon = Icons.Filled.FormatListNumbered,
                    contentDescription = "Numbered list",
                    active = false,
                    testTag = "note_numbered_list_button",
                    onClick = onToggleNumbered
                )

                val alignIcon = when (textAlignOption) {
                    NoteTextAlignOption.START -> Icons.AutoMirrored.Filled.FormatAlignLeft
                    NoteTextAlignOption.CENTER -> Icons.Filled.FormatAlignCenter
                    NoteTextAlignOption.END -> Icons.AutoMirrored.Filled.FormatAlignRight
                    NoteTextAlignOption.JUSTIFY -> Icons.Filled.FormatAlignJustify
                }
                FormatToggleButton(
                    icon = alignIcon,
                    contentDescription = "Alignment: ${textAlignOption.label}",
                    active = textAlignOption != NoteTextAlignOption.START,
                    testTag = "note_align_button",
                    onClick = onCycleAlignment
                )

                // Font Size stepper
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = onDecreaseFontSize,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.testTag("note_font_size_dec")
                        ) {
                            Text("A-")
                        }
                        Text(
                            text = "${fontSizeSp}",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                        TextButton(
                            onClick = onIncreaseFontSize,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.testTag("note_font_size_inc")
                        ) {
                            Text("A+")
                        }
                    }
                }

                // Font Family selector
                Box {
                    FilterChip(
                        selected = fontFamilyOption != NoteFontFamilyOption.PLUS_JAKARTA,
                        onClick = { showFontMenu = true },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.TextFields,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(fontFamilyOption.label) },
                        modifier = Modifier.testTag("note_font_family_button")
                    )
                    DropdownMenu(
                        expanded = showFontMenu,
                        onDismissRequest = { showFontMenu = false },
                        shape = RoundedCornerShape(18.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        NoteFontFamilyOption.entries.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = option.label,
                                        fontFamily = option.fontFamily,
                                        fontWeight = if (option == fontFamilyOption) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    showFontMenu = false
                                    onSelectFontFamily(option)
                                },
                                modifier = Modifier.testTag("note_font_opt_${option.key.lowercase()}")
                            )
                        }
                    }
                }

                if (extraNoteCount > 0) {
                    FilterChip(
                        selected = true,
                        onClick = onOpenExtraNotes,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.StickyNote2,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        label = { Text("Notes ($extraNoteCount)") },
                        modifier = Modifier.testTag("note_extra_notes_chip")
                    )
                }
            }
        }
    }
}

@Composable
private fun FormatToggleButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit,
    tintOverride: Color? = null
) {
    Surface(
        shape = CircleShape,
        color = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tintOverride ?: if (active) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun NoteColorDropdownMenu(
    expanded: Boolean,
    title: String,
    options: List<NoteColorOption>,
    selectedArgb: Long?,
    testTagPrefix: String,
    onSelect: (Long?) -> Unit,
    onDismiss: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(18.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
        )
        options.forEach { opt ->
            DropdownMenuItem(
                text = { Text(opt.label) },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(
                                opt.argb?.let { Color(it).copy(alpha = 1f) }
                                    ?: MaterialTheme.colorScheme.surfaceVariant
                            )
                            .border(
                                width = if (selectedArgb == opt.argb) 2.dp else 1.dp,
                                color = if (selectedArgb == opt.argb) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                                shape = CircleShape
                            )
                    )
                },
                onClick = { onSelect(opt.argb) },
                modifier = Modifier.testTag("${testTagPrefix}_${opt.label.lowercase().replace(" ", "_")}")
            )
        }
    }
}

@Composable
fun NoteTextSelectionFloatingToolbar(
    onHighlightQuick: (Long) -> Unit,
    onToggleBold: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onAddExtraNote: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dockStyle = rememberFloatingDockStyle()
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("note_sel_toolbar"),
        shape = RoundedCornerShape(20.dp),
        color = dockStyle.pillBackground,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, dockStyle.pillBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NoteColorPresets.highlightColors.drop(1).take(3).forEach { swatch ->
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(swatch.argb!!).copy(alpha = 0.85f))
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        .clickable { onHighlightQuick(swatch.argb) }
                        .testTag("note_sel_hl_${swatch.label.lowercase()}")
                )
            }
            FilledTonalButton(
                onClick = onToggleBold,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.testTag("note_sel_bold")
            ) {
                Icon(Icons.Filled.FormatBold, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Bold", style = MaterialTheme.typography.labelMedium)
            }
            FilledTonalButton(
                onClick = onAddExtraNote,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.testTag("note_sel_add_extra_note")
            ) {
                Icon(Icons.Filled.AddComment, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Extra Note", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = onCopy,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.testTag("note_sel_copy")
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Copy", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = onShare,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.testTag("note_sel_share")
            ) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Share", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
fun NoteExtraNoteEditorDialog(
    initialAnnotation: NoteRangeAnnotation?,
    anchorText: String,
    onSave: (String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var comment by remember(initialAnnotation?.id, anchorText) {
        mutableStateOf(initialAnnotation?.comment ?: "")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialAnnotation == null) "Add Extra Note" else "Edit Extra Note") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "“$anchorText”",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    label = { Text("Attached comment / note") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_extra_comment_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(comment.trim()) },
                enabled = comment.isNotBlank(),
                modifier = Modifier.testTag("note_extra_save_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("note_extra_delete_button")
                    ) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteExtraNotesSheet(
    extraNotes: List<NoteRangeAnnotation>,
    onSelectRange: (NoteRangeAnnotation) -> Unit,
    onEdit: (NoteRangeAnnotation) -> Unit,
    onDelete: (NoteRangeAnnotation) -> Unit,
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
                .testTag("note_extra_notes_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Attached Range Notes (${extraNotes.size})",
                style = MaterialTheme.typography.titleMedium
            )
            if (extraNotes.isEmpty()) {
                Text(
                    text = "Select text in your note and choose Extra Note to attach comments without modifying the body.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(extraNotes, key = { it.id }) { ann ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectRange(ann) }
                                .testTag("note_extra_item_${ann.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "“${ann.anchorText}”",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onEdit(ann) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Edit extra note", modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = { onDelete(ann) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.DeleteOutline,
                                            contentDescription = "Delete extra note",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = ann.comment,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = Formatters.formatDate(ann.updatedAt),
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
