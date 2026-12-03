package com.example.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.FormatLineSpacing
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.preferences.PdfDefaultFitMode
import com.example.data.preferences.PdfPageBackground
import com.example.data.preferences.PdfScrollOrientation
import kotlin.math.abs

@Composable
fun PdfSettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = uiState.preferences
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
            PreferencesTopBar(
                title = "PDF Settings",
                onBack = onBack,
                backButtonTestTag = "pdf_settings_back_button"
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .testTag("pdf_settings_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                item(key = "pdf_scrolling_nav") {
                    PreferencesGroup(
                        title = "Scrolling & Navigation",
                        testTagName = "pdf_settings_scrolling_group"
                    ) {
                        PreferencesChipsSection(
                            title = "Page Scrolling",
                            subtitle = "Choose continuous vertical or paged reading layout",
                            icon = Icons.Outlined.SwapVert
                        ) {
                            PdfScrollOrientation.entries.forEach { orientation ->
                                FilterChip(
                                    selected = prefs.pdfScrollOrientation == orientation,
                                    onClick = { viewModel.setPdfScrollOrientation(orientation) },
                                    label = { Text(orientation.label) },
                                    modifier = Modifier.testTag("pdf_setting_scroll_${orientation.name.lowercase()}")
                                )
                            }
                        }

                        PreferencesDivider()
                        PreferencesSwitchRow(
                            title = "Smooth Page Transitions",
                            subtitle = "Animate jumps from page navigation and search results",
                            checked = prefs.pdfSmoothPageTransitions,
                            onCheckedChange = viewModel::setPdfSmoothPageTransitions,
                            testTagName = "pdf_setting_smooth_transitions_switch",
                            icon = Icons.Outlined.Animation
                        )

                        PreferencesDivider()
                        PreferencesSwitchRow(
                            title = "Restore Reading Position",
                            subtitle = "Reopen PDFs at the last page you read",
                            checked = prefs.pdfRememberReadingPosition,
                            onCheckedChange = viewModel::setPdfRememberReadingPosition,
                            testTagName = "pdf_setting_remember_pos_switch",
                            icon = Icons.Outlined.History
                        )
                    }
                }

                item(key = "pdf_display_zoom") {
                    PreferencesGroup(
                        title = "Display & Zoom",
                        testTagName = "pdf_settings_display_group"
                    ) {
                        PreferencesChipsSection(
                            title = "Default Fit Mode",
                            subtitle = "Initial page scaling when opening a PDF",
                            icon = Icons.Outlined.AspectRatio
                        ) {
                            PdfDefaultFitMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = prefs.pdfDefaultFitMode == mode,
                                    onClick = { viewModel.setPdfDefaultFitMode(mode) },
                                    label = { Text(mode.label) },
                                    modifier = Modifier.testTag("pdf_setting_fit_${mode.name.lowercase()}")
                                )
                            }
                        }

                        PreferencesDivider()
                        PreferencesChipsSection(
                            title = "Default Zoom Level",
                            subtitle = "Starting magnification when opening documents",
                            icon = Icons.Outlined.ZoomIn
                        ) {
                            listOf(1.0f, 1.25f, 1.5f, 2.0f).forEach { zoom ->
                                FilterChip(
                                    selected = abs(prefs.pdfDefaultZoom - zoom) < 0.05f,
                                    onClick = { viewModel.setPdfDefaultZoom(zoom) },
                                    label = { Text("${zoom}x") },
                                    modifier = Modifier.testTag("pdf_setting_zoom_$zoom")
                                )
                            }
                        }

                        PreferencesDivider()
                        PreferencesChipsSection(
                            title = "Page Spacing",
                            subtitle = "Gap between pages in continuous scroll mode",
                            icon = Icons.Outlined.FormatLineSpacing
                        ) {
                            listOf(0, 8, 12, 20).forEach { spacing ->
                                FilterChip(
                                    selected = prefs.pdfPageSpacingDp == spacing,
                                    onClick = { viewModel.setPdfPageSpacingDp(spacing) },
                                    label = { Text("${spacing}dp") },
                                    modifier = Modifier.testTag("pdf_setting_spacing_$spacing")
                                )
                            }
                        }

                        PreferencesDivider()
                        PreferencesChipsSection(
                            title = "Page Background",
                            subtitle = "Reader canvas tint around rendered pages",
                            icon = Icons.Outlined.FormatColorFill
                        ) {
                            PdfPageBackground.entries.forEach { bg ->
                                FilterChip(
                                    selected = prefs.pdfPageBackground == bg,
                                    onClick = { viewModel.setPdfPageBackground(bg) },
                                    label = { Text(bg.label) },
                                    modifier = Modifier.testTag("pdf_setting_bg_${bg.name.lowercase()}")
                                )
                            }
                        }

                        PreferencesDivider()
                        PreferencesSwitchRow(
                            title = "Default PDF Night Mode",
                            subtitle = "Invert document pages automatically when opening PDFs",
                            checked = prefs.pdfDefaultNightMode,
                            onCheckedChange = viewModel::setPdfDefaultNightMode,
                            testTagName = "pdf_setting_night_mode_switch",
                            icon = Icons.Outlined.DarkMode
                        )
                    }
                }

                item(key = "pdf_annotations_library") {
                    PreferencesGroup(
                        title = "Annotations & Library",
                        testTagName = "pdf_settings_library_group"
                    ) {
                        PreferencesChipsSection(
                            title = "Default Highlight Color",
                            subtitle = "Used when highlighting selected PDF text",
                            icon = Icons.Outlined.ColorLens
                        ) {
                            listOf(
                                "YELLOW" to "Yellow",
                                "MINT" to "Mint",
                                "SKY" to "Sky",
                                "ROSE" to "Rose"
                            ).forEach { (key, label) ->
                                FilterChip(
                                    selected = prefs.pdfDefaultHighlightColor == key,
                                    onClick = { viewModel.setPdfDefaultHighlightColor(key) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("pdf_setting_highlight_${key.lowercase()}")
                                )
                            }
                        }

                        PreferencesDivider()
                        PreferencesSwitchRow(
                            title = "Show Note Markers",
                            subtitle = "Display anchored margin pins for page notes",
                            checked = prefs.pdfShowNoteMarkers,
                            onCheckedChange = viewModel::setPdfShowNoteMarkers,
                            testTagName = "pdf_setting_note_markers_switch",
                            icon = Icons.Outlined.BookmarkBorder
                        )

                        PreferencesDivider()
                        PreferencesRow(
                            icon = Icons.Outlined.Restore,
                            title = "Reset Reader Toolbar Shortcuts",
                            subtitle = "Restore default pinned actions in the PDF top dock",
                            onClick = viewModel::resetPdfTopDockDefaults,
                            testTagName = "settings_reset_pdf_toolbar"
                        )

                        PreferencesDivider()
                        PreferencesRow(
                            icon = Icons.Outlined.Refresh,
                            title = "Refresh PDF Library",
                            subtitle = if (uiState.isRefreshingPdfs) {
                                "Scanning accessible PDFs…"
                            } else {
                                "Re-scan device storage for PDF documents"
                            },
                            onClick = viewModel::refreshPdfLibrary,
                            testTagName = "settings_refresh_pdfs"
                        )

                        PreferencesDivider()
                        PreferencesRow(
                            icon = Icons.Outlined.CleaningServices,
                            title = "Clear Temporary Cache",
                            subtitle = "Remove cached PDF thumbnails & temporary captures",
                            onClick = viewModel::clearTemporaryCache,
                            testTagName = "settings_clear_cache"
                        )
                    }
                }
            }
        }
    }
}
