package com.example.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.EdgeDocEmptyState
import com.example.ui.components.EdgeDocSearchBar
import com.example.ui.components.EdgeDocTopBar
import com.example.ui.components.PdfPasswordDialog
import com.example.ui.theme.jellyPressScale
import com.example.util.Formatters

@Composable
fun UnifiedSearchScreen(
    viewModel: SearchViewModel,
    onOpenPdf: (String) -> Unit,
    onOpenNote: (Long) -> Unit,
    onOpenOcrRecord: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    bottomBarPadding: PaddingValues
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    Scaffold(
        topBar = {
            EdgeDocTopBar(
                title = stringResource(R.string.search_title),
                onOpenSettings = onOpenSettings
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
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
            ) {
                EdgeDocSearchBar(
                    query = uiState.query,
                    onQueryChange = viewModel::updateQuery,
                    placeholder = stringResource(R.string.search_hint),
                    testTagName = "unified_search_input",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SearchCategoryFilter.entries.forEach { cat ->
                        FilterChip(
                            selected = uiState.filter == cat,
                            onClick = { viewModel.setFilter(cat) },
                            label = { Text(cat.label) },
                            modifier = Modifier.testTag("search_filter_${cat.name.lowercase()}")
                        )
                    }
                }

                when {
                    uiState.query.isBlank() -> {
                        EdgeDocEmptyState(
                            icon = Icons.Outlined.Search,
                            title = "Search Everything Offline",
                            subtitle = stringResource(R.string.search_empty_prompt),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    uiState.totalCount == 0 -> {
                        EdgeDocEmptyState(
                            icon = Icons.Outlined.Search,
                            title = stringResource(R.string.search_no_results),
                            subtitle = "Try a different keyword or switch category filters.",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    else -> {
                        LazyColumn(
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = bottomBarPadding.calculateBottomPadding() + 24.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (uiState.pdfResults.isNotEmpty()) {
                                item(key = "hdr_pdf") {
                                    SearchGroupHeader("PDF Documents", uiState.pdfResults.size)
                                }
                                items(uiState.pdfResults, key = { "pdf_${it.uri}" }) { pdf ->
                                    SearchResultRow(
                                        icon = Icons.Outlined.PictureAsPdf,
                                        title = pdf.displayName,
                                        subtitle = if (pdf.isEncrypted) {
                                            "Locked · ${Formatters.formatBytes(pdf.sizeBytes)}"
                                        } else {
                                            "${Formatters.formatBytes(pdf.sizeBytes)} · ${Formatters.formatDate(pdf.lastModified)}"
                                        },
                                        isLocked = pdf.isEncrypted,
                                        onClick = { viewModel.onPdfResultClicked(pdf, onOpenPdf) }
                                    )
                                }
                            }

                            if (uiState.noteResults.isNotEmpty()) {
                                item(key = "hdr_notes") {
                                    SearchGroupHeader("Notes", uiState.noteResults.size)
                                }
                                items(uiState.noteResults, key = { "note_${it.id}" }) { note ->
                                    SearchResultRow(
                                        icon = Icons.Outlined.EditNote,
                                        title = note.title.ifBlank { "Untitled Note" },
                                        subtitle = Formatters.stripFormattingForPreview(note.content)
                                            .ifBlank { Formatters.formatDate(note.updatedAt) },
                                        onClick = { onOpenNote(note.id) }
                                    )
                                }
                            }

                            if (uiState.ocrResults.isNotEmpty()) {
                                item(key = "hdr_ocr") {
                                    SearchGroupHeader("OCR History", uiState.ocrResults.size)
                                }
                                items(uiState.ocrResults, key = { "ocr_${it.id}" }) { ocr ->
                                    SearchResultRow(
                                        icon = Icons.Outlined.DocumentScanner,
                                        title = "${ocr.sourceLabel} (${ocr.detectedScript})",
                                        subtitle = ocr.extractedText,
                                        onClick = { onOpenOcrRecord(ocr.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    uiState.pendingPasswordDoc?.let { doc ->
        PdfPasswordDialog(
            documentTitle = doc.displayName,
            errorMessage = uiState.passwordError,
            isValidating = uiState.isValidatingPassword,
            onOpenPdf = { password -> viewModel.submitPassword(password, onOpenPdf) },
            onCancel = { viewModel.dismissPasswordDialog() }
        )
    }
}

@Composable
private fun SearchGroupHeader(title: String, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "$count",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SearchResultRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isLocked: Boolean = false,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .jellyPressScale(interactionSource)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            )
            .testTag("search_result_row"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isLocked) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = stringResource(R.string.pdf_locked_badge),
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
