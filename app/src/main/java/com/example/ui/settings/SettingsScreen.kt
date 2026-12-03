package com.example.ui.settings

import android.os.Build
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.ocr.ModelInstallStatus
import com.example.data.pdf.HighlightColorOption
import com.example.data.preferences.AccentPalette
import com.example.data.preferences.NotesSortOption
import com.example.data.preferences.OcrLanguage
import com.example.data.preferences.PdfDefaultFitMode
import com.example.data.preferences.PdfPageBackground
import com.example.data.preferences.PdfScrollOrientation
import com.example.data.preferences.ThemeMode
import com.example.data.preferences.UiDensity
import com.example.data.update.AppUpdateState
import com.example.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenModelManager: () -> Unit,
    onBack: () -> Unit,
    onOpenAbout: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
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
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .testTag("settings_lazy_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // 1. Appearance
                item(key = "sec_appearance") {
                    SettingsCategoryCard(
                        title = "1. Appearance",
                        icon = Icons.Outlined.Palette,
                        testTagName = "settings_category_appearance"
                    ) {
                        Text(text = "Theme Mode", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                val label = when (mode) {
                                    ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                                    ThemeMode.DARK -> stringResource(R.string.theme_dark)
                                    ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                                }
                                FilterChip(
                                    selected = uiState.preferences.themeMode == mode,
                                    onClick = { viewModel.setThemeMode(mode) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(text = "Accent Palette", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AccentPalette.entries.forEach { palette ->
                                val showPalette = palette != AccentPalette.MONET_DYNAMIC ||
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                                if (showPalette) {
                                    val swatchColor = when (palette) {
                                        AccentPalette.MONET_DYNAMIC -> MaterialTheme.colorScheme.primary
                                        AccentPalette.INDIGO -> Color(0xFF1A4B8C)
                                        AccentPalette.TEAL -> Color(0xFF0F766E)
                                        AccentPalette.ROSE -> Color(0xFFBE123C)
                                        AccentPalette.AMBER -> Color(0xFFB45309)
                                    }
                                    FilterChip(
                                        selected = uiState.preferences.accentPalette == palette,
                                        onClick = { viewModel.setAccentPalette(palette) },
                                        leadingIcon = {
                                            Box(
                                                modifier = Modifier
                                                    .size(12.dp)
                                                    .clip(CircleShape)
                                                    .background(swatchColor)
                                            )
                                        },
                                        label = { Text(palette.label) },
                                        modifier = Modifier.testTag("accent_chip_${palette.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Spacer(modifier = Modifier.height(8.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_dynamic_color),
                                subtitle = stringResource(R.string.settings_dynamic_color_desc),
                                checked = uiState.preferences.dynamicColor,
                                onCheckedChange = viewModel::setDynamicColor,
                                testTagName = "dynamic_color_switch"
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = "UI Density", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            UiDensity.entries.forEach { density ->
                                FilterChip(
                                    selected = uiState.preferences.uiDensity == density,
                                    onClick = { viewModel.setUiDensity(density) },
                                    label = { Text(density.label) },
                                    modifier = Modifier.testTag("density_chip_${density.name.lowercase()}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Fluid Jelly Animations",
                            subtitle = "Subtle spring motion on docks, menus, and buttons",
                            checked = uiState.preferences.animationsEnabled,
                            onCheckedChange = viewModel::setAnimationsEnabled,
                            testTagName = "animations_enabled_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Reduce Motion",
                            subtitle = "Minimize motion transitions throughout the interface",
                            checked = uiState.preferences.reducedMotion,
                            onCheckedChange = viewModel::setReducedMotion,
                            testTagName = "reduced_motion_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_dock_haptics),
                            subtitle = stringResource(R.string.settings_dock_haptics_desc),
                            checked = uiState.preferences.dockSwipeHaptics,
                            onCheckedChange = viewModel::setDockSwipeHaptics,
                            testTagName = "dock_haptics_switch"
                        )
                    }
                }

                // 2. PDF Reader Settings
                item(key = "sec_pdf_reader") {
                    SettingsCategoryCard(
                        title = "2. PDF Reader Settings",
                        icon = Icons.Outlined.PictureAsPdf,
                        testTagName = "settings_category_pdf"
                    ) {
                        Text(text = "Scrolling", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PdfScrollOrientation.entries.forEach { orientation ->
                                FilterChip(
                                    selected = uiState.preferences.pdfScrollOrientation == orientation,
                                    onClick = { viewModel.setPdfScrollOrientation(orientation) },
                                    label = { Text(orientation.label) },
                                    modifier = Modifier.testTag("pdf_setting_scroll_${orientation.name.lowercase()}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(text = "Zoom & Fit", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PdfDefaultFitMode.entries.forEach { fitMode ->
                                FilterChip(
                                    selected = uiState.preferences.pdfDefaultFitMode == fitMode,
                                    onClick = { viewModel.setPdfDefaultFitMode(fitMode) },
                                    label = { Text(fitMode.label) },
                                    modifier = Modifier.testTag("pdf_setting_fit_${fitMode.name.lowercase()}")
                                )
                            }
                            listOf(1.0f to "100%", 1.25f to "125%", 1.5f to "150%").forEach { (zoomVal, label) ->
                                FilterChip(
                                    selected = kotlin.math.abs(uiState.preferences.pdfDefaultZoom - zoomVal) < 0.05f,
                                    onClick = { viewModel.setPdfDefaultZoom(zoomVal) },
                                    label = { Text(label) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(text = "Page Spacing", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(4 to "Compact", 12 to "Standard", 20 to "Wide").forEach { (dpVal, label) ->
                                FilterChip(
                                    selected = uiState.preferences.pdfPageSpacingDp == dpVal,
                                    onClick = { viewModel.setPdfPageSpacingDp(dpVal) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("pdf_setting_spacing_$dpVal")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(text = "Reader Appearance", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PdfPageBackground.entries.forEach { bg ->
                                FilterChip(
                                    selected = uiState.preferences.pdfPageBackground == bg,
                                    onClick = { viewModel.setPdfPageBackground(bg) },
                                    label = { Text(bg.label) },
                                    modifier = Modifier.testTag("pdf_setting_bg_${bg.name.lowercase()}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(text = "Default Highlight Color", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            HighlightColorOption.entries.forEach { option ->
                                val selected = uiState.preferences.pdfDefaultHighlightColor.equals(option.key, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(option.swatchColor)
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .clickable { viewModel.setPdfDefaultHighlightColor(option.key) }
                                        .testTag("pdf_setting_hl_${option.key.lowercase()}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Default Night Mode",
                            subtitle = "Invert PDF page colors automatically when opening documents",
                            checked = uiState.preferences.pdfDefaultNightMode,
                            onCheckedChange = viewModel::setPdfDefaultNightMode,
                            testTagName = "pdf_setting_night_mode_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Smooth Page Navigation",
                            subtitle = "Animate jumps between pages and search matches",
                            checked = uiState.preferences.pdfSmoothPageTransitions,
                            onCheckedChange = viewModel::setPdfSmoothPageTransitions,
                            testTagName = "pdf_setting_smooth_transitions_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Annotation Note Pins",
                            subtitle = "Show non-overlapping margin note pins on PDF pages",
                            checked = uiState.preferences.pdfShowNoteMarkers,
                            onCheckedChange = viewModel::setPdfShowNoteMarkers,
                            testTagName = "pdf_setting_note_markers_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Reading Position Restoration",
                            subtitle = "Reopen each PDF on the last page you were reading",
                            checked = uiState.preferences.pdfRememberReadingPosition,
                            onCheckedChange = viewModel::setPdfRememberReadingPosition,
                            testTagName = "pdf_setting_remember_pos_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsClickableRow(
                            icon = Icons.Outlined.RestartAlt,
                            title = "Reset PDF Top Dock Shortcuts",
                            subtitle = "${uiState.preferences.pdfTopDockPinnedActions.size} pinned actions · Restore default toolbar",
                            onClick = viewModel::resetPdfTopDockDefaults,
                            testTagName = "pdf_setting_reset_toolbar"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsClickableRow(
                            icon = Icons.Outlined.Refresh,
                            title = "Refresh PDF Library",
                            subtitle = if (uiState.isRefreshingPdfs) "Scanning accessible PDFs…" else "Re-scan device MediaStore & verify PDFs",
                            onClick = viewModel::refreshPdfLibrary,
                            testTagName = "settings_refresh_pdfs"
                        )
                    }
                }

                // 3. OCR / Text Extractor Settings
                item(key = "sec_ocr") {
                    SettingsCategoryCard(
                        title = "3. OCR / Text Extractor Settings",
                        icon = Icons.Outlined.DocumentScanner,
                        testTagName = "settings_category_ocr"
                    ) {
                        Text(text = "OCR Language Selection", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OcrLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = uiState.preferences.defaultOcrLanguage == lang,
                                    onClick = { viewModel.setDefaultOcrLanguage(lang) },
                                    label = { Text(lang.displayName) },
                                    modifier = Modifier.testTag("default_ocr_${lang.code}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Interactive Image Text Detection",
                            subtitle = "Automatically compute selectable word boxes when an image opens",
                            checked = uiState.preferences.ocrAutoDetectWordBoxes,
                            onCheckedChange = viewModel::setOcrAutoDetectWordBoxes,
                            testTagName = "ocr_auto_detect_boxes_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Show Selectable Word Overlay",
                            subtitle = "Display subtle guides over detected text regions on images",
                            checked = uiState.preferences.ocrHighlightWordOverlay,
                            onCheckedChange = viewModel::setOcrHighlightWordOverlay,
                            testTagName = "ocr_highlight_overlay_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Contrast Enhancement by Default",
                            subtitle = "Boost readability for low-light document photos",
                            checked = uiState.preferences.ocrEnhanceContrastDefault,
                            onCheckedChange = viewModel::setOcrEnhanceContrastDefault,
                            testTagName = "ocr_enhance_contrast_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        val installedCount = uiState.models.values.count {
                            it.status == ModelInstallStatus.INSTALLED
                        }
                        SettingsClickableRow(
                            icon = Icons.Outlined.DownloadForOffline,
                            title = stringResource(R.string.model_manager_title),
                            subtitle = "$installedCount of ${uiState.models.size} installed · ${Formatters.formatBytes(uiState.totalModelStorageBytes)}",
                            onClick = onOpenModelManager,
                            trailingArrow = true,
                            testTagName = "open_model_manager_row"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsClickableRow(
                            icon = Icons.Outlined.CleaningServices,
                            title = "Clear Temporary Cache",
                            subtitle = "Remove cached PDF thumbnails & temporary camera captures",
                            onClick = viewModel::clearTemporaryCache,
                            testTagName = "settings_clear_cache"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsClickableRow(
                            icon = Icons.Outlined.DeleteSweep,
                            title = stringResource(R.string.ocr_clear_history),
                            subtitle = "Permanently delete saved OCR text history",
                            onClick = { showClearHistoryDialog = true },
                            testTagName = "settings_clear_ocr_history"
                        )
                    }
                }

                // 4. Notes Settings
                item(key = "sec_notes") {
                    SettingsCategoryCard(
                        title = "4. Notes Settings",
                        icon = Icons.Outlined.EditNote,
                        testTagName = "settings_category_notes"
                    ) {
                        Text(text = "Default Font Family", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(6.dp))
                        val fontOptions = listOf(
                            "PLUS_JAKARTA" to "Plus Jakarta",
                            "SERIF" to "Lora Serif",
                            "MONO" to "JetBrains Mono",
                            "SANS_SERIF" to "Sans Serif"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            fontOptions.forEach { (key, label) ->
                                FilterChip(
                                    selected = uiState.preferences.notesDefaultFontFamily == key,
                                    onClick = { viewModel.setNotesDefaultFontFamily(key) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("notes_font_chip_${key.lowercase()}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(text = "Default Font Size", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(14, 16, 18, 20).forEach { sp ->
                                FilterChip(
                                    selected = uiState.preferences.notesDefaultFontSizeSp == sp,
                                    onClick = { viewModel.setNotesDefaultFontSizeSp(sp) },
                                    label = { Text("${sp}sp") },
                                    modifier = Modifier.testTag("notes_size_chip_$sp")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(text = "Default Text Color", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(8.dp))
                        val noteTextColors = listOf(
                            0L to null,
                            0xFF2563EB to Color(0xFF2563EB),
                            0xFF059669 to Color(0xFF059669),
                            0xFFDC2626 to Color(0xFFDC2626),
                            0xFFD97706 to Color(0xFFD97706),
                            0xFF7C3AED to Color(0xFF7C3AED)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            noteTextColors.forEach { (argb, swatch) ->
                                val selected = uiState.preferences.notesDefaultTextColorArgb == argb
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(swatch ?: MaterialTheme.colorScheme.onSurface)
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                            shape = CircleShape
                                        )
                                        .clickable { viewModel.setNotesDefaultTextColorArgb(argb) }
                                        .testTag("notes_text_color_$argb")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(text = "Default Highlight Color", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(8.dp))
                        val noteHighlightColors = listOf(
                            "#FDE047" to Color(0xFFFDE047),
                            "#86EFAC" to Color(0xFF86EFAC),
                            "#93C5FD" to Color(0xFF93C5FD),
                            "#F9A8D4" to Color(0xFFF9A8D4),
                            "#FDBA74" to Color(0xFFFDBA74)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            noteHighlightColors.forEach { (hex, color) ->
                                val selected = uiState.preferences.notesDefaultHighlightHex.equals(hex, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .clickable { viewModel.setNotesDefaultHighlightHex(hex) }
                                        .testTag("notes_hl_swatch_${hex.removePrefix("#").lowercase()}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(text = "Notes Sort Order", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NotesSortOption.entries.forEach { opt ->
                                FilterChip(
                                    selected = uiState.preferences.notesSortOption == opt,
                                    onClick = { viewModel.setNotesSortOption(opt) },
                                    label = { Text(opt.label) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Auto-save Notes",
                            subtitle = "Automatically persist note edits, formatting, and range notes",
                            checked = uiState.preferences.notesAutoSave,
                            onCheckedChange = viewModel::setNotesAutoSave,
                            testTagName = "notes_autosave_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Spell Check & Autocorrect",
                            subtitle = "Highlight spelling suggestions and autocorrect while typing notes",
                            checked = uiState.preferences.notesEnableSpellCheck,
                            onCheckedChange = viewModel::setNotesEnableSpellCheck,
                            testTagName = "notes_spellcheck_switch"
                        )
                    }
                }

                // 5. Updates
                item(key = "sec_updates") {
                    SettingsCategoryCard(
                        title = "5. Updates",
                        icon = Icons.Outlined.SystemUpdate,
                        testTagName = "settings_category_updates"
                    ) {
                        val updateState = uiState.appUpdateState
                        Text(
                            text = "Installed Version: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.testTag("settings_current_version")
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val lastChecked = uiState.preferences.lastUpdateCheckAtMillis
                        Text(
                            text = if (lastChecked > 0L) {
                                "Last checked: ${Formatters.formatDateTime(lastChecked)}"
                            } else {
                                "Offline build · App update feed not configured"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        when (updateState) {
                            is AppUpdateState.Checking -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text("Checking configured update source…", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            is AppUpdateState.NotConfigured -> {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = updateState.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                            is AppUpdateState.UpdateAvailable -> {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Available: v${updateState.manifest.versionName}",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        if (updateState.manifest.releaseNotes.isNotBlank()) {
                                            Text(
                                                text = updateState.manifest.releaseNotes,
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                        Button(onClick = viewModel::downloadAppUpdate) {
                                            Text("Download Update")
                                        }
                                    }
                                }
                            }
                            is AppUpdateState.Downloading -> {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "Downloading v${updateState.manifest.versionName} (${(updateState.progress * 100).toInt()}%)",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    LinearProgressIndicator(
                                        progress = { updateState.progress },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            is AppUpdateState.UpToDate -> {
                                Text(
                                    text = "Up to date (v${updateState.currentVersionName})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            is AppUpdateState.Error -> {
                                Text(
                                    text = updateState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            else -> Unit
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = viewModel::checkForAppUpdates,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_check_app_update")
                            ) {
                                Text("Check App Updates")
                            }
                            OutlinedButton(
                                onClick = viewModel::checkForModelUpdates,
                                enabled = !uiState.isCheckingUpdates,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_check_model_updates")
                            ) {
                                Text(if (uiState.isCheckingUpdates) "Checking…" else "OCR Models")
                            }
                        }
                    }
                }

                // 6. About
                item(key = "sec_about") {
                    SettingsCategoryCard(
                        title = "6. About",
                        icon = Icons.Outlined.Info,
                        testTagName = "settings_category_about"
                    ) {
                        SettingsClickableRow(
                            icon = Icons.Outlined.Person,
                            title = stringResource(R.string.settings_created_by_title),
                            subtitle = stringResource(R.string.settings_created_by_desc),
                            onClick = onOpenAbout,
                            testTagName = "settings_creator_credit"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        SettingsClickableRow(
                            icon = Icons.Outlined.Info,
                            title = "About EdgeDoc & Licenses",
                            subtitle = "App icon, v${BuildConfig.VERSION_NAME}, open-source licenses & privacy info",
                            onClick = onOpenAbout,
                            trailingArrow = true,
                            testTagName = "settings_open_about_screen"
                        )
                    }
                }
            }
        }
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text("Clear OCR History?") },
            text = { Text("All saved OCR extractions in history will be deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearOcrHistory()
                    showClearHistoryDialog = false
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
