package com.example.ui.pdf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.pdf.HighlightColorOption
import com.example.data.pdf.TranslationLanguage
import com.example.data.pdf.TranslationOutcome

/**
 * Floating 2-row contextual PDF text-selection toolbar:
 * Upper row: 6 circular highlight color swatches (Yellow, Orange, Green, Blue, Pink, Purple)
 * Lower row: 6 circular action buttons in order:
 * Copy | Share | Search Online | Add Note | Translate | Close
 */
@Composable
fun PdfTextSelectionToolbar(
    selectedColorKey: String,
    onHighlightColorClick: (HighlightColorOption) -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onSearchOnline: () -> Unit,
    onAddNote: () -> Unit,
    onTranslate: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .widthIn(max = 360.dp)
            .testTag("pdf_selection_toolbar"),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 8.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Upper row: 6 highlight color dots
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HighlightColorOption.entries.forEach { option ->
                    val isDefault = option.key.equals(selectedColorKey, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { onHighlightColorClick(option) }
                            .testTag("pdf_highlight_color_${option.key.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(option.swatchColor)
                                .border(
                                    width = if (isDefault) 2.5.dp else 1.dp,
                                    color = if (isDefault) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        Color.Black.copy(alpha = 0.16f)
                                    },
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isDefault) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = option.label,
                                    tint = Color(0xFF1F2937),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )

            // Lower row: Copy | Share | Search Online | Add Note | Translate | Close
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectionToolbarActionButton(
                    icon = Icons.Outlined.ContentCopy,
                    label = "Copy",
                    testTag = "pdf_sel_copy",
                    onClick = onCopy
                )
                SelectionToolbarActionButton(
                    icon = Icons.Outlined.Share,
                    label = "Share",
                    testTag = "pdf_sel_share",
                    onClick = onShare
                )
                SelectionToolbarActionButton(
                    icon = Icons.Outlined.Public,
                    label = "Search Online",
                    testTag = "pdf_sel_search_online",
                    onClick = onSearchOnline
                )
                SelectionToolbarActionButton(
                    icon = Icons.Outlined.NoteAdd,
                    label = "Add Note",
                    testTag = "pdf_sel_add_note",
                    onClick = onAddNote
                )
                SelectionToolbarActionButton(
                    icon = Icons.Outlined.Translate,
                    label = "Translate",
                    testTag = "pdf_sel_translate",
                    onClick = onTranslate
                )
                SelectionToolbarActionButton(
                    icon = Icons.Filled.Close,
                    label = "Close",
                    testTag = "pdf_sel_close",
                    isDestructiveOrDismiss = true,
                    onClick = onClose
                )
            }
        }
    }
}

@Composable
private fun SelectionToolbarActionButton(
    icon: ImageVector,
    label: String,
    testTag: String,
    isDestructiveOrDismiss: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = CircleShape,
        color = if (isDestructiveOrDismiss) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isDestructiveOrDismiss) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                },
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun PdfTranslateDialog(
    sourceText: String,
    sourceLanguage: TranslationLanguage,
    targetLanguage: TranslationLanguage,
    isTranslating: Boolean,
    outcome: TranslationOutcome?,
    onSourceLanguageChange: (TranslationLanguage) -> Unit,
    onTargetLanguageChange: (TranslationLanguage) -> Unit,
    onRetryTranslate: () -> Unit,
    onCopyTranslation: (String) -> Unit,
    onOpenInBrowserTranslate: (String, TranslationLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    var showSourceMenu by remember { mutableStateOf(false) }
    var showTargetMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Translate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text("Translate Selection")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = sourceText,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { showSourceMenu = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = sourceLanguage.displayName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DropdownMenu(
                            expanded = showSourceMenu,
                            onDismissRequest = { showSourceMenu = false }
                        ) {
                            TranslationLanguage.entries.forEach { lang ->
                                DropdownMenuItem(
                                    text = { Text(lang.displayName) },
                                    onClick = {
                                        showSourceMenu = false
                                        onSourceLanguageChange(lang)
                                    }
                                )
                            }
                        }
                    }

                    Text("→", style = MaterialTheme.typography.titleMedium)

                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { showTargetMenu = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = targetLanguage.displayName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DropdownMenu(
                            expanded = showTargetMenu,
                            onDismissRequest = { showTargetMenu = false }
                        ) {
                            TranslationLanguage.entries.forEach { lang ->
                                DropdownMenuItem(
                                    text = { Text(lang.displayName) },
                                    onClick = {
                                        showTargetMenu = false
                                        onTargetLanguageChange(lang)
                                    }
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when {
                            isTranslating -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text("Translating…", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            outcome is TranslationOutcome.Success -> {
                                Text(
                                    text = outcome.translatedText,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    modifier = Modifier.testTag("pdf_translated_text")
                                )
                                Text(
                                    text = "via ${outcome.providerLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            outcome is TranslationOutcome.Error -> {
                                Text(
                                    text = outcome.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = onRetryTranslate) {
                                        Text(stringResource(R.string.action_retry))
                                    }
                                    if (outcome.canFallbackToBrowser) {
                                        TextButton(
                                            onClick = {
                                                onOpenInBrowserTranslate(sourceText, targetLanguage)
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.OpenInBrowser,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.size(4.dp))
                                            Text("Open in Browser")
                                        }
                                    }
                                }
                            }
                            else -> {
                                Text(
                                    text = "Tap Translate to fetch translation.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val translated = (outcome as? TranslationOutcome.Success)?.translatedText
            if (translated != null) {
                Button(onClick = { onCopyTranslation(translated) }) {
                    Text("Copy")
                }
            } else {
                Button(onClick = onRetryTranslate, enabled = !isTranslating) {
                    Text("Translate")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
