package com.example.ui.pdf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.db.PdfNoteEntity
import com.example.data.pdf.PdfSelectableWord
import com.example.ui.theme.jellyPressScale
import kotlin.math.abs
import kotlin.math.roundToInt

data class PlacedNoteMarker(
    val note: PdfNoteEntity,
    val displayNormX: Float,
    val displayNormY: Float
)

/**
 * Computes non-overlapping page margin / whitespace positions for PDF notes
 * while keeping original [PdfNoteEntity.normX] / [PdfNoteEntity.normY] untouched.
 */
object PdfMarginNotePlacer {
    fun computeMarkerPositions(
        notes: List<PdfNoteEntity>,
        pageWords: List<PdfSelectableWord>,
        markerNormWidth: Float = 0.048f,
        markerNormHeight: Float = 0.048f
    ): List<PlacedNoteMarker> {
        if (notes.isEmpty()) return emptyList()

        val placed = mutableListOf<PlacedNoteMarker>()
        val sortedNotes = notes.sortedBy { it.normY }

        for (note in sortedNotes) {
            val preferLeft = note.normX < 0.45f
            val candidateXs = if (preferLeft) {
                listOf(0.022f, 0.942f, 0.068f, 0.895f)
            } else {
                listOf(0.942f, 0.022f, 0.895f, 0.068f)
            }

            var bestX = candidateXs.first()
            var bestY = note.normY.coerceIn(0.03f, 0.94f)
            var foundClearSpot = false

            val yOffsets = listOf(0f, 0.055f, -0.055f, 0.11f, -0.11f, 0.165f, -0.165f)
            outer@ for (x in candidateXs) {
                for (dy in yOffsets) {
                    val tryY = (note.normY + dy).coerceIn(0.03f, 0.94f)
                    val overlapsWord = pageWords.any { word ->
                        rectsOverlap(
                            l1 = x - markerNormWidth * 0.45f,
                            t1 = tryY - markerNormHeight * 0.45f,
                            r1 = x + markerNormWidth * 0.45f,
                            b1 = tryY + markerNormHeight * 0.45f,
                            l2 = word.rect.left,
                            t2 = word.rect.top,
                            r2 = word.rect.right,
                            b2 = word.rect.bottom
                        )
                    }
                    val overlapsMarker = placed.any { other ->
                        abs(other.displayNormX - x) < markerNormWidth * 1.1f &&
                            abs(other.displayNormY - tryY) < markerNormHeight * 1.15f
                    }
                    if (!overlapsWord && !overlapsMarker) {
                        bestX = x
                        bestY = tryY
                        foundClearSpot = true
                        break@outer
                    }
                }
            }

            if (!foundClearSpot) {
                bestX = if (preferLeft) 0.022f else 0.942f
                var tryY = note.normY.coerceIn(0.03f, 0.94f)
                while (placed.any {
                        abs(it.displayNormX - bestX) < markerNormWidth &&
                            abs(it.displayNormY - tryY) < markerNormHeight * 1.1f
                    } && tryY < 0.93f
                ) {
                    tryY += 0.055f
                }
                bestY = tryY.coerceIn(0.03f, 0.94f)
            }

            placed += PlacedNoteMarker(
                note = note,
                displayNormX = bestX,
                displayNormY = bestY
            )
        }
        return placed
    }

    private fun rectsOverlap(
        l1: Float, t1: Float, r1: Float, b1: Float,
        l2: Float, t2: Float, r2: Float, b2: Float
    ): Boolean {
        return l1 < r2 && r1 > l2 && t1 < b2 && b1 > t2
    }
}

@Composable
fun PdfMarginNoteMarkersOverlay(
    markers: List<PlacedNoteMarker>,
    pageW: Float,
    pageH: Float,
    markerSizePx: Float,
    selectedNoteId: Long?,
    onMarkerClick: (PdfNoteEntity) -> Unit
) {
    markers.forEach { marker ->
        val note = marker.note
        val isSelected = note.id == selectedNoteId
        val interactionSource = remember(note.id) { MutableInteractionSource() }
        val offsetX = ((marker.displayNormX * pageW) - markerSizePx / 2f)
            .roundToInt()
            .coerceIn(2, (pageW - markerSizePx - 2f).roundToInt().coerceAtLeast(2))
        val offsetY = ((marker.displayNormY * pageH) - markerSizePx / 2f)
            .roundToInt()
            .coerceIn(2, (pageH - markerSizePx - 2f).roundToInt().coerceAtLeast(2))

        Surface(
            shape = CircleShape,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.92f)
            },
            shadowElevation = if (isSelected) 6.dp else 2.dp,
            border = BorderStroke(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)
                }
            ),
            modifier = Modifier
                .offset { IntOffset(offsetX, offsetY) }
                .size(22.dp)
                .jellyPressScale(interactionSource)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    onClick = { onMarkerClick(note) }
                )
                .testTag("pdf_page_note_pin_${note.id}")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.StickyNote2,
                    contentDescription = "View margin note",
                    tint = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    },
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

/**
 * Compact preview popup anchored away from the original PDF anchor text
 * so the underlying document text remains legible.
 */
@Composable
fun PdfNoteAnchoredPreviewCard(
    note: PdfNoteEntity,
    onOpenFull: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .testTag("pdf_note_preview_card"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 8.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.StickyNote2,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = note.title.ifBlank { "Page ${note.pageIndex + 1} Note" },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("pdf_note_preview_close")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss note preview",
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (note.anchorText.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "“${note.anchorText}”",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Text(
                text = note.content.ifBlank { "No note details." },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onOpenFull,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pdf_note_preview_open")
                ) {
                    Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Open")
                }
                OutlinedButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pdf_note_preview_edit")
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Edit")
                }
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("pdf_note_preview_delete")
                ) {
                    Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = "Delete note",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
