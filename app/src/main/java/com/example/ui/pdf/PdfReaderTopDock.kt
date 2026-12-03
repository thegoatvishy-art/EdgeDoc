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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FormatColorText
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.preferences.PdfTopDockAction
import com.example.ui.components.performDockTickHaptic
import com.example.ui.components.rememberFloatingDockStyle
import com.example.ui.theme.jellyPressScale
import kotlin.math.roundToInt

@Composable
fun PdfReaderTopDock(
    state: PdfReaderUiState.Ready,
    liveScale: Float,
    hapticsEnabled: Boolean,
    onBack: () -> Unit,
    onExecuteAction: (PdfTopDockAction) -> Unit,
    onOpenCustomizeToolbar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dockStyle = rememberFloatingDockStyle()
    val view = LocalView.current
    var showMoreMenu by remember { mutableStateOf(false) }

    val pinnedActions = remember(state.pinnedTopActions) {
        state.pinnedTopActions.mapNotNull { PdfTopDockAction.fromId(it) }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .testTag("pdf_top_pill_dock"),
            shape = CircleShape,
            color = dockStyle.pillBackground,
            tonalElevation = 4.dp,
            shadowElevation = 10.dp,
            border = BorderStroke(1.dp, dockStyle.pillBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                TopDockIconPillButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                    onClick = {
                        performDockTickHaptic(view, hapticsEnabled)
                        onBack()
                    },
                    testTag = "pdf_reader_back"
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                ) {
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("pdf_top_dock_title")
                    )
                    val fitLabel = if (state.fitMode == PdfFitMode.FIT_WIDTH) "Fit Width" else "Fit Page"
                    Text(
                        text = "$fitLabel · ${(liveScale * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                pinnedActions.forEach { action ->
                    val enabled = when (action) {
                        PdfTopDockAction.ZOOM_OUT -> liveScale > 1.02f
                        PdfTopDockAction.ZOOM_IN -> liveScale < 4.95f
                        PdfTopDockAction.RELOAD -> !state.isReloading
                        else -> true
                    }
                    val active = when (action) {
                        PdfTopDockAction.TEXT_MODE -> state.isTextMode
                        PdfTopDockAction.NIGHT_MODE -> state.nightMode
                        PdfTopDockAction.FIT_MODE -> state.fitMode == PdfFitMode.FIT_PAGE
                        else -> false
                    }
                    val icon = iconForTopAction(action, state)
                    val tag = testTagForTopAction(action)
                    TopDockIconPillButton(
                        icon = icon,
                        contentDescription = action.label,
                        enabled = enabled,
                        isHighlighted = active,
                        tint = when {
                            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                            active -> dockStyle.activeIcon
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        onClick = {
                            performDockTickHaptic(view, hapticsEnabled)
                            onExecuteAction(action)
                        },
                        testTag = tag
                    )
                }

                Box {
                    TopDockIconPillButton(
                        icon = Icons.Outlined.MoreVert,
                        contentDescription = "PDF tools menu",
                        tint = MaterialTheme.colorScheme.onSurface,
                        onClick = {
                            performDockTickHaptic(view, hapticsEnabled)
                            showMoreMenu = true
                        },
                        testTag = "pdf_more_tools_button"
                    )

                    PdfRedesignedThreeDotMenu(
                        expanded = showMoreMenu,
                        state = state,
                        onDismiss = { showMoreMenu = false },
                        onExecuteAction = { action ->
                            showMoreMenu = false
                            onExecuteAction(action)
                        },
                        onOpenCustomizeToolbar = {
                            showMoreMenu = false
                            onOpenCustomizeToolbar()
                        }
                    )
                }
            }
        }

        if (state.isReloading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .padding(top = 4.dp)
                    .height(2.dp)
                    .clip(CircleShape)
            )
        }
    }
}

@Composable
private fun TopDockIconPillButton(
    icon: ImageVector,
    contentDescription: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    testTag: String,
    enabled: Boolean = true,
    isHighlighted: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        shape = CircleShape,
        color = if (isHighlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            androidx.compose.ui.graphics.Color.Transparent
        },
        modifier = Modifier
            .size(44.dp)
            .minimumInteractiveComponentSize()
            .jellyPressScale(interactionSource, enabled = enabled)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                enabled = enabled,
                onClick = onClick
            )
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
fun PdfRedesignedThreeDotMenu(
    expanded: Boolean,
    state: PdfReaderUiState.Ready,
    onDismiss: () -> Unit,
    onExecuteAction: (PdfTopDockAction) -> Unit,
    onOpenCustomizeToolbar: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier
            .widthIn(min = 236.dp, max = 280.dp)
            .testTag("pdf_three_dot_menu")
    ) {
        MenuSectionLabel("Reading & Views")
        RedesignedMenuItem(
            title = "Table of Contents",
            icon = Icons.AutoMirrored.Outlined.ListAlt,
            testTag = "pdf_menu_toc",
            onClick = { onExecuteAction(PdfTopDockAction.TOC) }
        )
        RedesignedMenuItem(
            title = if (state.isTextMode) "Exit Text Mode" else "Text Mode",
            icon = Icons.Outlined.Article,
            isSelected = state.isTextMode,
            testTag = "pdf_menu_text_mode",
            onClick = { onExecuteAction(PdfTopDockAction.TEXT_MODE) }
        )
        RedesignedMenuItem(
            title = "Page Text & OCR",
            icon = Icons.Outlined.FormatColorText,
            testTag = "pdf_menu_page_text",
            onClick = { onExecuteAction(PdfTopDockAction.PAGE_TEXT) }
        )
        RedesignedMenuItem(
            title = if (state.fitMode == PdfFitMode.FIT_WIDTH) "Switch to Fit Page" else "Switch to Fit Width",
            icon = Icons.Filled.FitScreen,
            isSelected = state.fitMode == PdfFitMode.FIT_PAGE,
            testTag = "pdf_fit_mode_button",
            onClick = { onExecuteAction(PdfTopDockAction.FIT_MODE) }
        )
        RedesignedMenuItem(
            title = if (state.nightMode) "Disable Night Mode" else "Enable Night Mode",
            icon = if (state.nightMode) Icons.Filled.LightMode else Icons.Filled.DarkMode,
            isSelected = state.nightMode,
            testTag = "pdf_night_mode_button",
            onClick = { onExecuteAction(PdfTopDockAction.NIGHT_MODE) }
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp, horizontal = 12.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
        MenuSectionLabel("Annotations & Sign")
        RedesignedMenuItem(
            title = "My Highlights",
            badgeText = state.highlights.size.toString(),
            icon = Icons.Outlined.FormatColorText,
            testTag = "pdf_menu_highlights",
            onClick = { onExecuteAction(PdfTopDockAction.HIGHLIGHTS) }
        )
        RedesignedMenuItem(
            title = "My Notes",
            badgeText = state.documentNotes.size.toString(),
            icon = Icons.Outlined.EditNote,
            testTag = "pdf_menu_notes",
            onClick = { onExecuteAction(PdfTopDockAction.NOTES) }
        )
        RedesignedMenuItem(
            title = "Add Signature",
            icon = Icons.Outlined.Draw,
            testTag = "pdf_menu_signature",
            onClick = { onExecuteAction(PdfTopDockAction.SIGNATURE) }
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp, horizontal = 12.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
        MenuSectionLabel("Document & Toolbar")
        RedesignedMenuItem(
            title = "File Properties",
            icon = Icons.Outlined.Info,
            testTag = "pdf_menu_properties",
            onClick = { onExecuteAction(PdfTopDockAction.PROPERTIES) }
        )
        RedesignedMenuItem(
            title = "Reload PDF",
            icon = Icons.Outlined.Refresh,
            enabled = !state.isReloading,
            testTag = "pdf_menu_reload",
            onClick = { onExecuteAction(PdfTopDockAction.RELOAD) }
        )
        RedesignedMenuItem(
            title = "Customize Toolbar",
            icon = Icons.Outlined.Tune,
            testTag = "pdf_menu_customize_toolbar",
            onClick = onOpenCustomizeToolbar
        )
    }
}

@Composable
private fun MenuSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
    )
}

@Composable
private fun RedesignedMenuItem(
    title: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit,
    badgeText: String? = null,
    isSelected: Boolean = false,
    enabled: Boolean = true
) {
    DropdownMenuItem(
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (badgeText != null) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp)
            )
        },
        trailingIcon = if (isSelected) {
            {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        } else null,
        enabled = enabled,
        onClick = onClick,
        modifier = Modifier
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .testTag(testTag)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfCustomizeToolbarSheet(
    pinnedActionIds: List<String>,
    onTogglePin: (PdfTopDockAction) -> Unit,
    onMoveUp: (Int) -> Unit,
    onMoveDown: (Int) -> Unit,
    onRestoreDefaults: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val pinnedActions = remember(pinnedActionIds) {
        pinnedActionIds.mapNotNull { PdfTopDockAction.fromId(it) }
    }
    val availableActions = remember(pinnedActionIds) {
        PdfTopDockAction.entries.filter { it.id !in pinnedActionIds }
    }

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
                .testTag("pdf_customize_toolbar_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Customize Top Dock",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Pin up to ${PdfTopDockAction.MAX_PINNED_ACTIONS} shortcuts (${pinnedActions.size}/${PdfTopDockAction.MAX_PINNED_ACTIONS}). Back & 3-dot menu stay fixed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = onRestoreDefaults,
                    modifier = Modifier.testTag("pdf_toolbar_restore_defaults")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Defaults")
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .testTag("pdf_customize_toolbar_list"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (pinnedActions.isNotEmpty()) {
                    item(key = "hdr_pinned") {
                        Text(
                            text = "Pinned on Top Dock",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    itemsIndexed(pinnedActions, key = { _, a -> "pinned_${a.id}" }) { index, action ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = iconForTopAction(action, null),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = action.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onMoveUp(index) },
                                    enabled = index > 0,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("pdf_toolbar_move_up_${action.id.lowercase()}")
                                ) {
                                    Icon(
                                        Icons.Rounded.ArrowUpward,
                                        contentDescription = "Move earlier",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onMoveDown(index) },
                                    enabled = index < pinnedActions.lastIndex,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("pdf_toolbar_move_down_${action.id.lowercase()}")
                                ) {
                                    Icon(
                                        Icons.Rounded.ArrowDownward,
                                        contentDescription = "Move later",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onTogglePin(action) },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("pdf_toolbar_unpin_${action.id.lowercase()}")
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Remove from toolbar",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (availableActions.isNotEmpty()) {
                    item(key = "hdr_avail") {
                        Text(
                            text = "Available Actions",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    itemsIndexed(availableActions, key = { _, a -> "avail_${a.id}" }) { _, action ->
                        val canPin = pinnedActions.size < PdfTopDockAction.MAX_PINNED_ACTIONS
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = canPin) { onTogglePin(action) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("pdf_toolbar_pin_${action.id.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = iconForTopAction(action, null),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = action.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = "Pin to toolbar",
                                    tint = if (canPin) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Done")
            }
        }
    }
}

private fun iconForTopAction(
    action: PdfTopDockAction,
    state: PdfReaderUiState.Ready?
): ImageVector {
    return when (action) {
        PdfTopDockAction.ZOOM_OUT -> Icons.Filled.ZoomOut
        PdfTopDockAction.ZOOM_IN -> Icons.Filled.ZoomIn
        PdfTopDockAction.TOC -> Icons.AutoMirrored.Outlined.ListAlt
        PdfTopDockAction.TEXT_MODE -> Icons.Outlined.Article
        PdfTopDockAction.NIGHT_MODE -> if (state?.nightMode == true) Icons.Filled.LightMode else Icons.Filled.DarkMode
        PdfTopDockAction.FIT_MODE -> Icons.Filled.FitScreen
        PdfTopDockAction.PAGE_TEXT -> Icons.Outlined.FormatColorText
        PdfTopDockAction.HIGHLIGHTS -> Icons.Outlined.FormatColorText
        PdfTopDockAction.NOTES -> Icons.Outlined.EditNote
        PdfTopDockAction.SIGNATURE -> Icons.Outlined.Draw
        PdfTopDockAction.PROPERTIES -> Icons.Outlined.Info
        PdfTopDockAction.RELOAD -> Icons.Outlined.Refresh
    }
}

private fun testTagForTopAction(action: PdfTopDockAction): String {
    return when (action) {
        PdfTopDockAction.ZOOM_OUT -> "pdf_zoom_out"
        PdfTopDockAction.ZOOM_IN -> "pdf_zoom_in"
        PdfTopDockAction.TOC -> "pdf_toc_button"
        PdfTopDockAction.TEXT_MODE -> "pdf_text_mode_button"
        PdfTopDockAction.NIGHT_MODE -> "pdf_top_night_mode"
        PdfTopDockAction.FIT_MODE -> "pdf_top_fit_mode"
        PdfTopDockAction.PAGE_TEXT -> "pdf_top_page_text"
        PdfTopDockAction.HIGHLIGHTS -> "pdf_top_highlights"
        PdfTopDockAction.NOTES -> "pdf_top_notes"
        PdfTopDockAction.SIGNATURE -> "pdf_top_signature"
        PdfTopDockAction.PROPERTIES -> "pdf_top_properties"
        PdfTopDockAction.RELOAD -> "pdf_top_reload"
    }
}
