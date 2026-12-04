package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R

enum class SettingsDestination {
    APPEARANCE,
    PDF,
    OCR,
    NOTES,
    ABOUT,
    DEVELOPER_PROFILE,
    BUY_ME_A_COFFEE
}

private data class SettingsSearchEntry(
    val id: String,
    val destination: SettingsDestination,
    val categoryGroup: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val keywords: List<String>
)

private val SettingsSearchIndex: List<SettingsSearchEntry> = listOf(
    // Primary Categories
    SettingsSearchEntry(
        id = "cat_appearance",
        destination = SettingsDestination.APPEARANCE,
        categoryGroup = "UI & Appearance",
        title = "Appearance",
        subtitle = "Themes, colors, interface customization and app icons",
        icon = Icons.Outlined.Palette,
        keywords = listOf("ui", "appearance", "theme", "colors", "interface", "icons")
    ),
    SettingsSearchEntry(
        id = "cat_pdf",
        destination = SettingsDestination.PDF,
        categoryGroup = "Documents",
        title = "PDF Settings",
        subtitle = "PDF viewer, reading and page preferences",
        icon = Icons.Outlined.PictureAsPdf,
        keywords = listOf("pdf", "reader", "viewer", "document", "reading", "page")
    ),
    SettingsSearchEntry(
        id = "cat_ocr",
        destination = SettingsDestination.OCR,
        categoryGroup = "Documents",
        title = "OCR Settings",
        subtitle = "Text extraction preferences",
        icon = Icons.Outlined.DocumentScanner,
        keywords = listOf("ocr", "text", "extractor", "scan", "recognition")
    ),
    SettingsSearchEntry(
        id = "cat_notes",
        destination = SettingsDestination.NOTES,
        categoryGroup = "Documents",
        title = "Notes Settings",
        subtitle = "Notes editor and saving preferences",
        icon = Icons.Outlined.EditNote,
        keywords = listOf("notes", "editor", "saving", "writing", "markdown")
    ),
    SettingsSearchEntry(
        id = "cat_about",
        destination = SettingsDestination.ABOUT,
        categoryGroup = "About & Developer",
        title = "About EdgeDoc",
        subtitle = "App version, information and credits",
        icon = Icons.Outlined.Info,
        keywords = listOf("about", "edgedoc", "version", "credits", "licenses", "privacy")
    ),
    SettingsSearchEntry(
        id = "about_updates",
        destination = SettingsDestination.ABOUT,
        categoryGroup = "About & Developer · Updates",
        title = "Check for Updates",
        subtitle = "Check GitHub Releases for new EdgeDoc versions",
        icon = Icons.Outlined.Info,
        keywords = listOf("update", "updates", "github", "release", "apk", "download", "version")
    ),
    SettingsSearchEntry(
        id = "cat_developer",
        destination = SettingsDestination.DEVELOPER_PROFILE,
        categoryGroup = "About & Developer",
        title = "Developer Profile",
        subtitle = "Profile, Instagram and GitHub",
        icon = Icons.Outlined.Person,
        keywords = listOf("developer", "profile", "vishay", "instagram", "github", "author", "credit")
    ),
    SettingsSearchEntry(
        id = "cat_coffee",
        destination = SettingsDestination.BUY_ME_A_COFFEE,
        categoryGroup = "About & Developer",
        title = "Buy Me a Coffee",
        subtitle = "Support EdgeDoc development",
        icon = Icons.Outlined.LocalCafe,
        keywords = listOf("buy", "coffee", "support", "donate", "sponsor", "edgedoc")
    ),

    // Granular Settings inside Appearance
    SettingsSearchEntry(
        id = "app_theme_mode",
        destination = SettingsDestination.APPEARANCE,
        categoryGroup = "UI & Appearance · Appearance",
        title = "Theme",
        subtitle = "Light, Dark and pure-black AMOLED modes",
        icon = Icons.Outlined.Palette,
        keywords = listOf("light", "dark", "amoled", "black", "oled", "night", "mode", "theme")
    ),
    SettingsSearchEntry(
        id = "app_dynamic_color",
        destination = SettingsDestination.APPEARANCE,
        categoryGroup = "UI & Appearance · Appearance",
        title = "Material You Dynamic Color",
        subtitle = "Wallpaper-based Monet palette on Android 12+",
        icon = Icons.Outlined.Palette,
        keywords = listOf("monet", "material you", "dynamic", "wallpaper", "color")
    ),
    SettingsSearchEntry(
        id = "app_accent_color",
        destination = SettingsDestination.APPEARANCE,
        categoryGroup = "UI & Appearance · Appearance",
        title = "Accent & Custom Color",
        subtitle = "Indigo, Teal, Rose, Amber presets or custom color picker",
        icon = Icons.Outlined.Palette,
        keywords = listOf("accent", "custom", "color", "preset", "indigo", "teal", "rose", "amber")
    ),
    SettingsSearchEntry(
        id = "app_icon_variant",
        destination = SettingsDestination.APPEARANCE,
        categoryGroup = "UI & Appearance · Appearance",
        title = "App Icon",
        subtitle = "Fluent Glass, Soft Glass and Frosted Glass launcher icons",
        icon = Icons.Outlined.Palette,
        keywords = listOf("app icon", "launcher", "fluent glass", "soft glass", "frosted glass")
    ),
    SettingsSearchEntry(
        id = "app_interface_motion",
        destination = SettingsDestination.APPEARANCE,
        categoryGroup = "UI & Appearance · Appearance",
        title = "Interface Density, Motion & Haptics",
        subtitle = "UI spacing density, spring animations, reduce motion and dock haptics",
        icon = Icons.Outlined.Palette,
        keywords = listOf("density", "compact", "comfortable", "animation", "fluid", "motion", "haptic", "dock", "swipe")
    ),

    // Granular Settings inside PDF Settings
    SettingsSearchEntry(
        id = "pdf_scroll",
        destination = SettingsDestination.PDF,
        categoryGroup = "Documents · PDF Settings",
        title = "PDF Page Scrolling & Transitions",
        subtitle = "Vertical continuous, vertical paged or horizontal paged",
        icon = Icons.Outlined.PictureAsPdf,
        keywords = listOf("scroll", "vertical", "horizontal", "continuous", "paged", "transition")
    ),
    SettingsSearchEntry(
        id = "pdf_zoom_fit",
        destination = SettingsDestination.PDF,
        categoryGroup = "Documents · PDF Settings",
        title = "Default Zoom, Fit Mode & Spacing",
        subtitle = "Fit width or page, default zoom level and page gap",
        icon = Icons.Outlined.PictureAsPdf,
        keywords = listOf("zoom", "fit", "width", "page", "spacing", "gap")
    ),
    SettingsSearchEntry(
        id = "pdf_background_night",
        destination = SettingsDestination.PDF,
        categoryGroup = "Documents · PDF Settings",
        title = "Page Background & Default Night Mode",
        subtitle = "White, sepia, gray, charcoal canvas and automatic inversion",
        icon = Icons.Outlined.PictureAsPdf,
        keywords = listOf("background", "sepia", "charcoal", "night mode", "invert", "canvas")
    ),
    SettingsSearchEntry(
        id = "pdf_annotations_pos",
        destination = SettingsDestination.PDF,
        categoryGroup = "Documents · PDF Settings",
        title = "Highlights, Note Markers & Reading Position",
        subtitle = "Restore last read page, highlight color, markers and toolbar reset",
        icon = Icons.Outlined.PictureAsPdf,
        keywords = listOf("highlight", "marker", "position", "restore", "toolbar", "reset", "library", "refresh", "cache")
    ),

    // Granular Settings inside OCR Settings
    SettingsSearchEntry(
        id = "ocr_language",
        destination = SettingsDestination.OCR,
        categoryGroup = "Documents · OCR Settings",
        title = "Default OCR Language",
        subtitle = "Auto Detect, English (Latin / Hinglish) or Hindi (Devanagari)",
        icon = Icons.Outlined.DocumentScanner,
        keywords = listOf("language", "english", "hindi", "hinglish", "devanagari", "latin", "auto")
    ),
    SettingsSearchEntry(
        id = "ocr_word_boxes",
        destination = SettingsDestination.OCR,
        categoryGroup = "Documents · OCR Settings",
        title = "Word Region Detection & Contrast",
        subtitle = "Selectable word boxes, word overlay and contrast enhancement",
        icon = Icons.Outlined.DocumentScanner,
        keywords = listOf("word", "box", "overlay", "contrast", "selection", "image")
    ),
    SettingsSearchEntry(
        id = "ocr_models_history",
        destination = SettingsDestination.OCR,
        categoryGroup = "Documents · OCR Settings",
        title = "OCR Model Manager & History",
        subtitle = "Download offline script models, check updates or clear OCR history",
        icon = Icons.Outlined.DocumentScanner,
        keywords = listOf("model", "manager", "download", "update", "history", "clear")
    ),

    // Granular Settings inside Notes Settings
    SettingsSearchEntry(
        id = "notes_sort",
        destination = SettingsDestination.NOTES,
        categoryGroup = "Documents · Notes Settings",
        title = "Notes Sort Order",
        subtitle = "Sort by recently updated or alphabetically",
        icon = Icons.Outlined.EditNote,
        keywords = listOf("sort", "alphabetical", "recent", "order")
    ),
    SettingsSearchEntry(
        id = "notes_typography",
        destination = SettingsDestination.NOTES,
        categoryGroup = "Documents · Notes Settings",
        title = "Default Font Family & Size",
        subtitle = "Plus Jakarta Sans, Lora Serif or JetBrains Mono (12sp–28sp)",
        icon = Icons.Outlined.EditNote,
        keywords = listOf("font", "size", "typography", "jakarta", "lora", "mono")
    ),
    SettingsSearchEntry(
        id = "notes_autosave_spell",
        destination = SettingsDestination.NOTES,
        categoryGroup = "Documents · Notes Settings",
        title = "Auto-save & Spell Check",
        subtitle = "Automatic saving and keyboard spell check suggestions",
        icon = Icons.Outlined.EditNote,
        keywords = listOf("autosave", "auto-save", "save", "spell", "check", "autocorrect")
    )
)

@Composable
fun SettingsScreen(
    onOpenDestination: (SettingsDestination) -> Unit,
    onBack: () -> Unit
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val normalizedQuery = searchQuery.trim().lowercase()

    BackHandler(enabled = normalizedQuery.isNotEmpty()) {
        searchQuery = ""
    }

    val searchResults = remember(normalizedQuery) {
        if (normalizedQuery.isBlank()) {
            emptyList()
        } else {
            val tokens = normalizedQuery.split(" ").filter { it.isNotBlank() }
            SettingsSearchIndex.filter { entry ->
                tokens.all { token ->
                    entry.title.lowercase().contains(token) ||
                        entry.subtitle.lowercase().contains(token) ||
                        entry.categoryGroup.lowercase().contains(token) ||
                        entry.keywords.any { it.contains(token) }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            PreferencesTopBar(
                title = stringResource(R.string.preferences_title),
                onBack = onBack,
                backButtonTestTag = "settings_back_button"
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
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .testTag("settings_lazy_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                // Full-width pill search bar directly under Preferences header
                item(key = "settings_search_bar") {
                    TextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                text = "Search settings...",
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.testTag("settings_search_clear")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Clear,
                                        contentDescription = "Clear search",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(999.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_search_input")
                    )
                }

                if (normalizedQuery.isNotEmpty()) {
                    if (searchResults.isEmpty()) {
                        item(key = "settings_search_empty") {
                            Surface(
                                shape = RoundedCornerShape(28.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_search_empty_state")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.SearchOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Text(
                                        text = "No results found",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "No settings match \"$searchQuery\".",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    TextButton(
                                        onClick = { searchQuery = "" },
                                        modifier = Modifier.testTag("settings_search_reset_button")
                                    ) {
                                        Text("Clear search")
                                    }
                                }
                            }
                        }
                    } else {
                        val groupedResults = searchResults.groupBy { it.categoryGroup }
                        groupedResults.entries.forEach { (groupLabel, entries) ->
                            item(key = "search_group_$groupLabel") {
                                PreferencesGroup(
                                    title = groupLabel,
                                    testTagName = "settings_search_group_$groupLabel"
                                ) {
                                    entries.forEachIndexed { idx, entry ->
                                        if (idx > 0) {
                                            PreferencesDivider()
                                        }
                                        PreferencesRow(
                                            icon = entry.icon,
                                            title = entry.title,
                                            subtitle = entry.subtitle,
                                            onClick = { onOpenDestination(entry.destination) },
                                            testTagName = "settings_search_result_${entry.id}"
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // 1. UI & Appearance
                    item(key = "group_ui_appearance") {
                        PreferencesGroup(
                            title = "UI & Appearance",
                            testTagName = "settings_group_ui_appearance"
                        ) {
                            PreferencesRow(
                                icon = Icons.Outlined.Palette,
                                title = "Appearance",
                                subtitle = "Themes, colors, interface customization and app icons",
                                onClick = { onOpenDestination(SettingsDestination.APPEARANCE) },
                                testTagName = "settings_row_appearance"
                            )
                        }
                    }

                    // 2. Documents
                    item(key = "group_documents") {
                        PreferencesGroup(
                            title = "Documents",
                            testTagName = "settings_group_documents"
                        ) {
                            PreferencesRow(
                                icon = Icons.Outlined.PictureAsPdf,
                                title = "PDF Settings",
                                subtitle = "PDF viewer, reading and page preferences",
                                onClick = { onOpenDestination(SettingsDestination.PDF) },
                                testTagName = "settings_row_pdf"
                            )
                            PreferencesDivider()
                            PreferencesRow(
                                icon = Icons.Outlined.DocumentScanner,
                                title = "OCR Settings",
                                subtitle = "Text extraction preferences",
                                onClick = { onOpenDestination(SettingsDestination.OCR) },
                                testTagName = "settings_row_ocr"
                            )
                            PreferencesDivider()
                            PreferencesRow(
                                icon = Icons.Outlined.EditNote,
                                title = "Notes Settings",
                                subtitle = "Notes editor and saving preferences",
                                onClick = { onOpenDestination(SettingsDestination.NOTES) },
                                testTagName = "settings_row_notes"
                            )
                        }
                    }

                    // 3. About & Developer
                    item(key = "group_about_developer") {
                        PreferencesGroup(
                            title = "About & Developer",
                            testTagName = "settings_group_about_developer"
                        ) {
                            PreferencesRow(
                                icon = Icons.Outlined.Info,
                                title = "About EdgeDoc",
                                subtitle = "App version, information and credits",
                                onClick = { onOpenDestination(SettingsDestination.ABOUT) },
                                testTagName = "settings_row_about"
                            )
                            PreferencesDivider()
                            PreferencesRow(
                                icon = Icons.Outlined.Person,
                                title = "Developer Profile",
                                subtitle = "Profile, Instagram and GitHub",
                                onClick = { onOpenDestination(SettingsDestination.DEVELOPER_PROFILE) },
                                testTagName = "settings_row_developer"
                            )
                            PreferencesDivider()
                            PreferencesRow(
                                icon = Icons.Outlined.LocalCafe,
                                title = "Buy Me a Coffee",
                                subtitle = "Support EdgeDoc development",
                                onClick = { onOpenDestination(SettingsDestination.BUY_ME_A_COFFEE) },
                                testTagName = "settings_row_coffee"
                            )
                        }
                    }
                }
            }
        }
    }
}
