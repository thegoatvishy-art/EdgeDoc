package com.example.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.Highlight
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.ocr.ModelInstallStatus
import com.example.data.preferences.OcrLanguage
import com.example.util.Formatters

@Composable
fun OcrSettingsScreen(
    viewModel: SettingsViewModel,
    onOpenModelManager: () -> Unit,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = uiState.preferences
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
            PreferencesTopBar(
                title = "OCR Settings",
                onBack = onBack,
                backButtonTestTag = "ocr_settings_back_button"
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
                    .testTag("ocr_settings_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                item(key = "ocr_extraction_group") {
                    PreferencesGroup(
                        title = "Text Extraction",
                        testTagName = "ocr_settings_extraction_group"
                    ) {
                        PreferencesChipsSection(
                            title = "Default OCR Language",
                            subtitle = "Preferred script recognition language",
                            icon = Icons.Outlined.Translate
                        ) {
                            OcrLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = prefs.defaultOcrLanguage == lang,
                                    onClick = { viewModel.setDefaultOcrLanguage(lang) },
                                    label = { Text(lang.displayName) },
                                    modifier = Modifier.testTag("default_ocr_${lang.code}")
                                )
                            }
                        }

                        PreferencesDivider()
                        PreferencesSwitchRow(
                            title = "Auto-Detect Word Regions",
                            subtitle = "Capture word bounding boxes for interactive image selection",
                            checked = prefs.ocrAutoDetectWordBoxes,
                            onCheckedChange = viewModel::setOcrAutoDetectWordBoxes,
                            testTagName = "ocr_auto_word_boxes_switch",
                            icon = Icons.Outlined.CenterFocusWeak
                        )

                        PreferencesDivider()
                        PreferencesSwitchRow(
                            title = "Show Word Overlay",
                            subtitle = "Display subtle guides over detected words on the image",
                            checked = prefs.ocrHighlightWordOverlay,
                            onCheckedChange = viewModel::setOcrHighlightWordOverlay,
                            testTagName = "ocr_highlight_overlay_switch",
                            icon = Icons.Outlined.Highlight
                        )

                        PreferencesDivider()
                        PreferencesSwitchRow(
                            title = "Auto Contrast Enhancement",
                            subtitle = "Sharpen document contrast before running recognition",
                            checked = prefs.ocrEnhanceContrastDefault,
                            onCheckedChange = viewModel::setOcrEnhanceContrastDefault,
                            testTagName = "ocr_enhance_contrast_switch",
                            icon = Icons.Outlined.Tune
                        )
                    }
                }

                item(key = "ocr_models_history_group") {
                    PreferencesGroup(
                        title = "Models & History",
                        testTagName = "ocr_settings_models_group"
                    ) {
                        val installedCount = uiState.models.values.count {
                            it.status == ModelInstallStatus.INSTALLED
                        }
                        PreferencesRow(
                            icon = Icons.Outlined.DownloadForOffline,
                            title = stringResource(R.string.model_manager_title),
                            subtitle = "$installedCount of ${uiState.models.size} installed · ${Formatters.formatBytes(uiState.totalModelStorageBytes)}",
                            onClick = onOpenModelManager,
                            testTagName = "open_model_manager_row"
                        )

                        PreferencesDivider()
                        PreferencesRow(
                            icon = Icons.Outlined.SystemUpdateAlt,
                            title = "Check for Model Updates",
                            subtitle = if (uiState.isCheckingUpdates) {
                                "Checking installed language packs…"
                            } else {
                                "Verify offline OCR language models"
                            },
                            onClick = viewModel::checkForModelUpdates,
                            testTagName = "ocr_check_model_updates_row"
                        )

                        PreferencesDivider()
                        PreferencesRow(
                            icon = Icons.Outlined.DeleteSweep,
                            title = stringResource(R.string.ocr_clear_history),
                            subtitle = "Remove saved OCR extraction records",
                            onClick = { showClearHistoryDialog = true },
                            testTagName = "settings_clear_ocr_history"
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
