package com.example.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SortByAlpha
import androidx.compose.material.icons.outlined.Spellcheck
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
import com.example.data.preferences.NotesSortOption

@Composable
fun NotesSettingsScreen(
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
                title = "Notes Settings",
                onBack = onBack,
                backButtonTestTag = "notes_settings_back_button"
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
                    .testTag("notes_settings_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                item(key = "notes_org_group") {
                    PreferencesGroup(
                        title = "Organization",
                        testTagName = "notes_settings_org_group"
                    ) {
                        PreferencesChipsSection(
                            title = "Notes Sort Order",
                            subtitle = "Default ordering for your notes list",
                            icon = Icons.Outlined.SortByAlpha
                        ) {
                            NotesSortOption.entries.forEach { option ->
                                FilterChip(
                                    selected = prefs.notesSortOption == option,
                                    onClick = { viewModel.setNotesSortOption(option) },
                                    label = { Text(option.label) },
                                    modifier = Modifier.testTag("notes_sort_${option.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                item(key = "notes_editor_group") {
                    PreferencesGroup(
                        title = "Editor Defaults",
                        testTagName = "notes_settings_editor_group"
                    ) {
                        PreferencesChipsSection(
                            title = "Default Font Family",
                            subtitle = "Typography used when creating new notes",
                            icon = Icons.Outlined.FontDownload
                        ) {
                            listOf(
                                "PLUS_JAKARTA" to "Plus Jakarta",
                                "LORA" to "Lora Serif",
                                "JETBRAINS_MONO" to "JetBrains Mono"
                            ).forEach { (key, label) ->
                                FilterChip(
                                    selected = prefs.notesDefaultFontFamily == key,
                                    onClick = { viewModel.setNotesDefaultFontFamily(key) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("notes_font_family_${key.lowercase()}")
                                )
                            }
                        }

                        PreferencesDivider()
                        PreferencesChipsSection(
                            title = "Default Font Size",
                            subtitle = "Starting body text size for new notes",
                            icon = Icons.Outlined.FormatSize
                        ) {
                            listOf(14, 16, 18, 20, 22).forEach { sizeSp ->
                                FilterChip(
                                    selected = prefs.notesDefaultFontSizeSp == sizeSp,
                                    onClick = { viewModel.setNotesDefaultFontSizeSp(sizeSp) },
                                    label = { Text("${sizeSp}sp") },
                                    modifier = Modifier.testTag("notes_font_size_$sizeSp")
                                )
                            }
                        }

                        PreferencesDivider()
                        PreferencesSwitchRow(
                            title = "Auto-save Notes",
                            subtitle = "Automatically save note changes and formatting",
                            checked = prefs.notesAutoSave,
                            onCheckedChange = viewModel::setNotesAutoSave,
                            testTagName = "notes_autosave_switch",
                            icon = Icons.Outlined.Save
                        )

                        PreferencesDivider()
                        PreferencesSwitchRow(
                            title = "Spell Check & Autocorrect",
                            subtitle = "Enable keyboard suggestions while writing notes",
                            checked = prefs.notesEnableSpellCheck,
                            onCheckedChange = viewModel::setNotesEnableSpellCheck,
                            testTagName = "notes_spellcheck_switch",
                            icon = Icons.Outlined.Spellcheck
                        )
                    }
                }
            }
        }
    }
}
