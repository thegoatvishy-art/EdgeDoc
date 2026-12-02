package com.example.ui.pdf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.pdf.PdfPageTextContent
import com.example.data.preferences.PdfPageBackground

@Composable
fun PdfTextModeView(
    title: String,
    pageCount: Int,
    initialPage: Int,
    fontSizeSp: Int,
    nightMode: Boolean,
    pageBackground: PdfPageBackground,
    onFontSizeChange: (Int) -> Unit,
    onCurrentPageChanged: (Int) -> Unit,
    onLoadPageText: suspend (pageIndex: Int, allowOcr: Boolean) -> PdfPageTextContent,
    onCopyPageText: (String) -> Unit,
    onExitTextMode: () -> Unit,
    onBack: () -> Unit
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0)))
    val visiblePage by remember { derivedStateOf { listState.firstVisibleItemIndex } }

    LaunchedEffect(visiblePage) {
        onCurrentPageChanged(visiblePage)
    }

    val containerBg = when {
        nightMode -> Color(0xFF0E1218)
        pageBackground == PdfPageBackground.WARM_SEPIA -> Color(0xFFF6EFE0)
        pageBackground == PdfPageBackground.SOFT_GRAY -> Color(0xFFECEEF1)
        pageBackground == PdfPageBackground.DARK_CHARCOAL -> Color(0xFF1A1D24)
        else -> MaterialTheme.colorScheme.background
    }
    val textColor = when {
        nightMode || pageBackground == PdfPageBackground.DARK_CHARCOAL -> Color(0xFFE6EAF0)
        pageBackground == PdfPageBackground.WARM_SEPIA -> Color(0xFF3E3022)
        else -> MaterialTheme.colorScheme.onBackground
    }
    val cardBg = when {
        nightMode -> Color(0xFF171C24)
        pageBackground == PdfPageBackground.WARM_SEPIA -> Color(0xFFFDF8EE)
        pageBackground == PdfPageBackground.SOFT_GRAY -> Color(0xFFF7F8FA)
        pageBackground == PdfPageBackground.DARK_CHARCOAL -> Color(0xFF232730)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(containerBg)
            .testTag("pdf_text_mode_container")
    ) {
        // Top reading bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 4.dp,
            shadowElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Text Mode · Page ${visiblePage + 1} / $pageCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = { onFontSizeChange((fontSizeSp - 2).coerceAtLeast(13)) },
                    enabled = fontSizeSp > 13,
                    modifier = Modifier.testTag("pdf_text_mode_font_minus")
                ) {
                    Icon(Icons.Outlined.Remove, contentDescription = "Decrease font size")
                }
                Text(
                    text = "${fontSizeSp}sp",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
                IconButton(
                    onClick = { onFontSizeChange((fontSizeSp + 2).coerceAtMost(26)) },
                    enabled = fontSizeSp < 26,
                    modifier = Modifier.testTag("pdf_text_mode_font_plus")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Increase font size")
                }
                FilledTonalButton(
                    onClick = onExitTextMode,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("pdf_text_mode_exit")
                ) {
                    Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("PDF View", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .widthIn(max = 700.dp)
                    .fillMaxSize()
                    .testTag("pdf_text_mode_list")
            ) {
                items(
                    count = pageCount,
                    key = { idx -> "text_mode_p_$idx" }
                ) { pageIndex ->
                    var ocrRequested by remember(pageIndex) { mutableStateOf(false) }
                    val content by produceState<PdfPageTextContent?>(
                        initialValue = null,
                        key1 = pageIndex,
                        key2 = ocrRequested
                    ) {
                        value = onLoadPageText(pageIndex, ocrRequested)
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Page ${pageIndex + 1}" + if (content?.isOcrFallback == true) " · OCR" else "",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                val copyable = content?.plainText
                                if (!copyable.isNullOrBlank()) {
                                    IconButton(
                                        onClick = { onCopyPageText(copyable) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ContentCopy,
                                            contentDescription = "Copy page text",
                                            modifier = Modifier.size(16.dp),
                                            tint = textColor.copy(alpha = 0.7f)
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                            val loaded = content
                            when {
                                loaded == null -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(80.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                    }
                                }
                                loaded.plainText.isBlank() -> {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = loaded.ocrUnavailableReason ?: "No embedded text on this page.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = textColor.copy(alpha = 0.7f)
                                        )
                                        if (!ocrRequested) {
                                            FilledTonalButton(onClick = { ocrRequested = true }) {
                                                Icon(
                                                    Icons.Outlined.DocumentScanner,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.size(6.dp))
                                                Text("Run OCR on Page")
                                            }
                                        }
                                    }
                                }
                                else -> {
                                    SelectionContainer {
                                        Text(
                                            text = loaded.plainText,
                                            color = textColor,
                                            fontSize = fontSizeSp.sp,
                                            lineHeight = (fontSizeSp * 1.55f).sp,
                                            modifier = Modifier.fillMaxWidth()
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
