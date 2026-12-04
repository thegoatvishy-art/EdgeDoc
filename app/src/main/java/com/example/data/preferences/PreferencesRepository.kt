package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

enum class ThemeMode {
    LIGHT,
    DARK,
    AMOLED
}

enum class AccentPalette(val label: String) {
    MONET_DYNAMIC("Wallpaper Monet"),
    INDIGO("Editorial Indigo"),
    TEAL("Forest Teal"),
    ROSE("Terracotta Rose"),
    AMBER("Warm Amber"),
    CUSTOM("Custom")
}

enum class UiDensity(val label: String) {
    COMFORTABLE("Comfortable"),
    COMPACT("Compact")
}

enum class OcrLanguage(val code: String, val displayName: String) {
    AUTO("auto", "Auto Detect"),
    ENGLISH_LATIN("eng", "English / Latin (incl. Hinglish)"),
    HINDI_DEVANAGARI("hin", "Hindi / Devanagari")
}

enum class PdfSortOption(val label: String) {
    DATE_MODIFIED("Date Modified"),
    NAME("Name"),
    SIZE("Size")
}

enum class NotesSortOption(val label: String) {
    RECENTLY_UPDATED("Recently Updated"),
    ALPHABETICAL("Alphabetical")
}

enum class PdfScrollOrientation(val label: String) {
    VERTICAL_CONTINUOUS("Vertical Continuous"),
    VERTICAL_PAGED("Vertical Paged"),
    HORIZONTAL_PAGED("Horizontal Paged")
}

enum class PdfDefaultFitMode(val label: String) {
    FIT_WIDTH("Fit Width"),
    FIT_PAGE("Fit Page")
}

enum class PdfPageBackground(val label: String) {
    PAPER_WHITE("White"),
    WARM_SEPIA("Warm Sepia"),
    SOFT_GRAY("Soft Gray"),
    DARK_CHARCOAL("Charcoal")
}

enum class PdfTopDockAction(
    val id: String,
    val label: String,
    val shortLabel: String
) {
    ZOOM_OUT("ZOOM_OUT", "Zoom Out", "Zoom -"),
    ZOOM_IN("ZOOM_IN", "Zoom In", "Zoom +"),
    TOC("TOC", "Table of Contents", "TOC"),
    TEXT_MODE("TEXT_MODE", "Text Mode", "Text"),
    NIGHT_MODE("NIGHT_MODE", "Night Mode", "Night"),
    FIT_MODE("FIT_MODE", "Fit Width / Page", "Fit"),
    PAGE_TEXT("PAGE_TEXT", "Page Text & OCR", "Extract"),
    HIGHLIGHTS("HIGHLIGHTS", "Highlights", "Highlights"),
    NOTES("NOTES", "Page Notes", "Notes"),
    SIGNATURE("SIGNATURE", "Add Signature", "Sign"),
    PROPERTIES("PROPERTIES", "File Properties", "Info"),
    RELOAD("RELOAD", "Reload PDF", "Reload");

    companion object {
        val DEFAULT_PINNED_IDS: List<String> = listOf(ZOOM_OUT.id, ZOOM_IN.id, TOC.id)
        const val MAX_PINNED_ACTIONS = 5

        fun fromId(id: String): PdfTopDockAction? = entries.firstOrNull { it.id == id }

        fun sanitizePinnedIds(rawIds: List<String>): List<String> {
            val seen = LinkedHashSet<String>()
            for (raw in rawIds) {
                val trimmed = raw.trim()
                if (fromId(trimmed) != null) {
                    seen.add(trimmed)
                    if (seen.size >= MAX_PINNED_ACTIONS) break
                }
            }
            return seen.toList()
        }

        fun serializeIds(ids: List<String>): String = sanitizePinnedIds(ids).joinToString(",")

        fun parseIds(raw: String?): List<String> {
            if (raw == null) return DEFAULT_PINNED_IDS
            if (raw.isBlank()) return emptyList()
            return sanitizePinnedIds(raw.split(","))
        }
    }
}

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val dynamicColor: Boolean = true,
    val accentPalette: AccentPalette = AccentPalette.MONET_DYNAMIC,
    val customAccentColorArgb: Long = 0xFF4CAF50L,
    val uiDensity: UiDensity = UiDensity.COMFORTABLE,
    val animationsEnabled: Boolean = true,
    val reducedMotion: Boolean = false,
    val dockSwipeHaptics: Boolean = true,
    val defaultOcrLanguage: OcrLanguage = OcrLanguage.AUTO,
    val ocrAutoDetectWordBoxes: Boolean = true,
    val ocrHighlightWordOverlay: Boolean = false,
    val ocrEnhanceContrastDefault: Boolean = true,
    val pdfSortOption: PdfSortOption = PdfSortOption.DATE_MODIFIED,
    val notesSortOption: NotesSortOption = NotesSortOption.RECENTLY_UPDATED,
    val notesDefaultFontFamily: String = "PLUS_JAKARTA",
    val notesDefaultFontSizeSp: Int = 16,
    val notesDefaultTextColorArgb: Long = 0L,
    val notesDefaultHighlightHex: String = "#FDE047",
    val notesAutoSave: Boolean = true,
    val notesEnableSpellCheck: Boolean = true,
    // PDF Reader Settings
    val pdfScrollOrientation: PdfScrollOrientation = PdfScrollOrientation.VERTICAL_CONTINUOUS,
    val pdfPageSpacingDp: Int = 12,
    val pdfDefaultZoom: Float = 1.0f,
    val pdfDefaultFitMode: PdfDefaultFitMode = PdfDefaultFitMode.FIT_WIDTH,
    val pdfPageBackground: PdfPageBackground = PdfPageBackground.PAPER_WHITE,
    val pdfDefaultNightMode: Boolean = false,
    val pdfSmoothPageTransitions: Boolean = true,
    val pdfDefaultHighlightColor: String = "YELLOW",
    val pdfShowNoteMarkers: Boolean = true,
    val pdfRememberReadingPosition: Boolean = true,
    val pdfTextModeFontSizeSp: Int = 17,
    val pdfTopDockPinnedActions: List<String> = PdfTopDockAction.DEFAULT_PINNED_IDS,
    val lastUpdateCheckAtMillis: Long = 0L,
    val skippedUpdateVersionCode: Long = 0L,
    val skippedUpdateReleaseKey: String = "",
    val appIconVariant: AppIconVariant = AppIconVariant.DEFAULT
)

private val Context.edgeDocDataStore: DataStore<Preferences> by preferencesDataStore(name = "edgedoc_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val ACCENT_PALETTE = stringPreferencesKey("accent_palette")
        val CUSTOM_ACCENT_COLOR = longPreferencesKey("custom_accent_color")
        val UI_DENSITY = stringPreferencesKey("ui_density")
        val ANIMATIONS_ENABLED = booleanPreferencesKey("animations_enabled")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val DOCK_SWIPE_HAPTICS = booleanPreferencesKey("dock_swipe_haptics")
        val DEFAULT_OCR_LANG = stringPreferencesKey("default_ocr_lang")
        val OCR_AUTO_DETECT_BOXES = booleanPreferencesKey("ocr_auto_detect_boxes")
        val OCR_HIGHLIGHT_OVERLAY = booleanPreferencesKey("ocr_highlight_overlay")
        val OCR_ENHANCE_CONTRAST_DEFAULT = booleanPreferencesKey("ocr_enhance_contrast_default")
        val PDF_SORT = stringPreferencesKey("pdf_sort")
        val NOTES_SORT = stringPreferencesKey("notes_sort")
        val NOTES_DEFAULT_FONT_FAMILY = stringPreferencesKey("notes_default_font_family")
        val NOTES_DEFAULT_FONT_SIZE_SP = intPreferencesKey("notes_default_font_size_sp")
        val NOTES_DEFAULT_TEXT_COLOR = longPreferencesKey("notes_default_text_color")
        val NOTES_DEFAULT_HIGHLIGHT_HEX = stringPreferencesKey("notes_default_highlight_hex")
        val NOTES_AUTO_SAVE = booleanPreferencesKey("notes_auto_save")
        val NOTES_ENABLE_SPELL_CHECK = booleanPreferencesKey("notes_enable_spell_check")
        val PDF_SCROLL_ORIENTATION = stringPreferencesKey("pdf_scroll_orientation")
        val PDF_PAGE_SPACING_DP = intPreferencesKey("pdf_page_spacing_dp")
        val PDF_DEFAULT_ZOOM = floatPreferencesKey("pdf_default_zoom")
        val PDF_DEFAULT_FIT_MODE = stringPreferencesKey("pdf_default_fit_mode")
        val PDF_PAGE_BACKGROUND = stringPreferencesKey("pdf_page_background")
        val PDF_DEFAULT_NIGHT_MODE = booleanPreferencesKey("pdf_default_night_mode")
        val PDF_SMOOTH_TRANSITIONS = booleanPreferencesKey("pdf_smooth_transitions")
        val PDF_DEFAULT_HIGHLIGHT_COLOR = stringPreferencesKey("pdf_default_highlight_color")
        val PDF_SHOW_NOTE_MARKERS = booleanPreferencesKey("pdf_show_note_markers")
        val PDF_REMEMBER_POSITION = booleanPreferencesKey("pdf_remember_position")
        val PDF_TEXT_MODE_FONT_SIZE = intPreferencesKey("pdf_text_mode_font_size")
        val PDF_TOP_DOCK_PINNED = stringPreferencesKey("pdf_top_dock_pinned")
        val LAST_UPDATE_CHECK_AT = longPreferencesKey("last_update_check_at")
        val SKIPPED_UPDATE_VERSION_CODE = longPreferencesKey("skipped_update_version_code")
        val SKIPPED_UPDATE_RELEASE_KEY = stringPreferencesKey("skipped_update_release_key")
        val APP_ICON_VARIANT = stringPreferencesKey("app_icon_variant")
    }

    val userPreferences: Flow<UserPreferences> = context.edgeDocDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            UserPreferences(
                themeMode = prefs[Keys.THEME_MODE]?.let {
                    runCatching { ThemeMode.valueOf(it) }.getOrNull()
                } ?: ThemeMode.LIGHT,
                dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
                accentPalette = prefs[Keys.ACCENT_PALETTE]?.let {
                    runCatching { AccentPalette.valueOf(it) }.getOrNull()
                } ?: AccentPalette.MONET_DYNAMIC,
                customAccentColorArgb = prefs[Keys.CUSTOM_ACCENT_COLOR] ?: 0xFF4CAF50L,
                uiDensity = prefs[Keys.UI_DENSITY]?.let {
                    runCatching { UiDensity.valueOf(it) }.getOrNull()
                } ?: UiDensity.COMFORTABLE,
                animationsEnabled = prefs[Keys.ANIMATIONS_ENABLED] ?: true,
                reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
                dockSwipeHaptics = prefs[Keys.DOCK_SWIPE_HAPTICS] ?: true,
                defaultOcrLanguage = prefs[Keys.DEFAULT_OCR_LANG]?.let { code ->
                    OcrLanguage.entries.firstOrNull { it.code == code }
                } ?: OcrLanguage.AUTO,
                ocrAutoDetectWordBoxes = prefs[Keys.OCR_AUTO_DETECT_BOXES] ?: true,
                ocrHighlightWordOverlay = prefs[Keys.OCR_HIGHLIGHT_OVERLAY] ?: false,
                ocrEnhanceContrastDefault = prefs[Keys.OCR_ENHANCE_CONTRAST_DEFAULT] ?: true,
                pdfSortOption = prefs[Keys.PDF_SORT]?.let {
                    runCatching { PdfSortOption.valueOf(it) }.getOrNull()
                } ?: PdfSortOption.DATE_MODIFIED,
                notesSortOption = prefs[Keys.NOTES_SORT]?.let {
                    runCatching { NotesSortOption.valueOf(it) }.getOrNull()
                } ?: NotesSortOption.RECENTLY_UPDATED,
                notesDefaultFontFamily = prefs[Keys.NOTES_DEFAULT_FONT_FAMILY] ?: "PLUS_JAKARTA",
                notesDefaultFontSizeSp = (prefs[Keys.NOTES_DEFAULT_FONT_SIZE_SP] ?: 16).coerceIn(12, 28),
                notesDefaultTextColorArgb = prefs[Keys.NOTES_DEFAULT_TEXT_COLOR] ?: 0L,
                notesDefaultHighlightHex = prefs[Keys.NOTES_DEFAULT_HIGHLIGHT_HEX] ?: "#FDE047",
                notesAutoSave = prefs[Keys.NOTES_AUTO_SAVE] ?: true,
                notesEnableSpellCheck = prefs[Keys.NOTES_ENABLE_SPELL_CHECK] ?: true,
                pdfScrollOrientation = prefs[Keys.PDF_SCROLL_ORIENTATION]?.let {
                    runCatching { PdfScrollOrientation.valueOf(it) }.getOrNull()
                } ?: PdfScrollOrientation.VERTICAL_CONTINUOUS,
                pdfPageSpacingDp = (prefs[Keys.PDF_PAGE_SPACING_DP] ?: 12).coerceIn(0, 32),
                pdfDefaultZoom = (prefs[Keys.PDF_DEFAULT_ZOOM] ?: 1.0f).coerceIn(1.0f, 3.0f),
                pdfDefaultFitMode = prefs[Keys.PDF_DEFAULT_FIT_MODE]?.let {
                    runCatching { PdfDefaultFitMode.valueOf(it) }.getOrNull()
                } ?: PdfDefaultFitMode.FIT_WIDTH,
                pdfPageBackground = prefs[Keys.PDF_PAGE_BACKGROUND]?.let {
                    runCatching { PdfPageBackground.valueOf(it) }.getOrNull()
                } ?: PdfPageBackground.PAPER_WHITE,
                pdfDefaultNightMode = prefs[Keys.PDF_DEFAULT_NIGHT_MODE] ?: false,
                pdfSmoothPageTransitions = prefs[Keys.PDF_SMOOTH_TRANSITIONS] ?: true,
                pdfDefaultHighlightColor = prefs[Keys.PDF_DEFAULT_HIGHLIGHT_COLOR] ?: "YELLOW",
                pdfShowNoteMarkers = prefs[Keys.PDF_SHOW_NOTE_MARKERS] ?: true,
                pdfRememberReadingPosition = prefs[Keys.PDF_REMEMBER_POSITION] ?: true,
                pdfTextModeFontSizeSp = (prefs[Keys.PDF_TEXT_MODE_FONT_SIZE] ?: 17).coerceIn(13, 26),
                pdfTopDockPinnedActions = PdfTopDockAction.parseIds(prefs[Keys.PDF_TOP_DOCK_PINNED]),
                lastUpdateCheckAtMillis = prefs[Keys.LAST_UPDATE_CHECK_AT] ?: 0L,
                skippedUpdateVersionCode = prefs[Keys.SKIPPED_UPDATE_VERSION_CODE] ?: 0L,
                skippedUpdateReleaseKey = prefs[Keys.SKIPPED_UPDATE_RELEASE_KEY] ?: "",
                appIconVariant = AppIconVariant.fromId(prefs[Keys.APP_ICON_VARIANT])
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.edgeDocDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.edgeDocDataStore.edit {
            it[Keys.DYNAMIC_COLOR] = enabled
            if (enabled) {
                it[Keys.ACCENT_PALETTE] = AccentPalette.MONET_DYNAMIC.name
            } else if (it[Keys.ACCENT_PALETTE] == AccentPalette.MONET_DYNAMIC.name) {
                it[Keys.ACCENT_PALETTE] = AccentPalette.INDIGO.name
            }
        }
    }

    suspend fun setAccentPalette(palette: AccentPalette) {
        context.edgeDocDataStore.edit {
            it[Keys.ACCENT_PALETTE] = palette.name
            it[Keys.DYNAMIC_COLOR] = (palette == AccentPalette.MONET_DYNAMIC)
        }
    }

    suspend fun setCustomAccentColor(argb: Long) {
        context.edgeDocDataStore.edit {
            it[Keys.CUSTOM_ACCENT_COLOR] = argb
            it[Keys.ACCENT_PALETTE] = AccentPalette.CUSTOM.name
            it[Keys.DYNAMIC_COLOR] = false
        }
    }

    suspend fun setUiDensity(density: UiDensity) {
        context.edgeDocDataStore.edit { it[Keys.UI_DENSITY] = density.name }
    }

    suspend fun setAnimationsEnabled(enabled: Boolean) {
        context.edgeDocDataStore.edit { it[Keys.ANIMATIONS_ENABLED] = enabled }
    }

    suspend fun setReducedMotion(reduced: Boolean) {
        context.edgeDocDataStore.edit { it[Keys.REDUCED_MOTION] = reduced }
    }

    suspend fun setDockSwipeHaptics(enabled: Boolean) {
        context.edgeDocDataStore.edit { it[Keys.DOCK_SWIPE_HAPTICS] = enabled }
    }

    suspend fun setDefaultOcrLanguage(language: OcrLanguage) {
        context.edgeDocDataStore.edit { it[Keys.DEFAULT_OCR_LANG] = language.code }
    }

    suspend fun setOcrAutoDetectWordBoxes(enabled: Boolean) {
        context.edgeDocDataStore.edit { it[Keys.OCR_AUTO_DETECT_BOXES] = enabled }
    }

    suspend fun setOcrHighlightWordOverlay(enabled: Boolean) {
        context.edgeDocDataStore.edit { it[Keys.OCR_HIGHLIGHT_OVERLAY] = enabled }
    }

    suspend fun setOcrEnhanceContrastDefault(enabled: Boolean) {
        context.edgeDocDataStore.edit { it[Keys.OCR_ENHANCE_CONTRAST_DEFAULT] = enabled }
    }

    suspend fun setPdfSortOption(option: PdfSortOption) {
        context.edgeDocDataStore.edit { it[Keys.PDF_SORT] = option.name }
    }

    suspend fun setNotesSortOption(option: NotesSortOption) {
        context.edgeDocDataStore.edit { it[Keys.NOTES_SORT] = option.name }
    }

    suspend fun setNotesDefaultFontFamily(familyKey: String) {
        context.edgeDocDataStore.edit { it[Keys.NOTES_DEFAULT_FONT_FAMILY] = familyKey }
    }

    suspend fun setNotesDefaultFontSizeSp(sizeSp: Int) {
        context.edgeDocDataStore.edit { it[Keys.NOTES_DEFAULT_FONT_SIZE_SP] = sizeSp.coerceIn(12, 28) }
    }

    suspend fun setNotesDefaultTextColorArgb(argb: Long) {
        context.edgeDocDataStore.edit { it[Keys.NOTES_DEFAULT_TEXT_COLOR] = argb }
    }

    suspend fun setNotesDefaultHighlightHex(hex: String) {
        context.edgeDocDataStore.edit { it[Keys.NOTES_DEFAULT_HIGHLIGHT_HEX] = hex }
    }

    suspend fun setNotesAutoSave(enabled: Boolean) {
        context.edgeDocDataStore.edit { it[Keys.NOTES_AUTO_SAVE] = enabled }
    }

    suspend fun setNotesEnableSpellCheck(enabled: Boolean) {
        context.edgeDocDataStore.edit { it[Keys.NOTES_ENABLE_SPELL_CHECK] = enabled }
    }

    suspend fun setPdfScrollOrientation(orientation: PdfScrollOrientation) {
        context.edgeDocDataStore.edit { it[Keys.PDF_SCROLL_ORIENTATION] = orientation.name }
    }

    suspend fun setPdfPageSpacingDp(spacingDp: Int) {
        context.edgeDocDataStore.edit { it[Keys.PDF_PAGE_SPACING_DP] = spacingDp.coerceIn(0, 32) }
    }

    suspend fun setPdfDefaultZoom(zoom: Float) {
        context.edgeDocDataStore.edit { it[Keys.PDF_DEFAULT_ZOOM] = zoom.coerceIn(1.0f, 3.0f) }
    }

    suspend fun setPdfDefaultFitMode(mode: PdfDefaultFitMode) {
        context.edgeDocDataStore.edit { it[Keys.PDF_DEFAULT_FIT_MODE] = mode.name }
    }

    suspend fun setPdfPageBackground(background: PdfPageBackground) {
        context.edgeDocDataStore.edit { it[Keys.PDF_PAGE_BACKGROUND] = background.name }
    }

    suspend fun setPdfDefaultNightMode(enabled: Boolean) {
        context.edgeDocDataStore.edit { it[Keys.PDF_DEFAULT_NIGHT_MODE] = enabled }
    }

    suspend fun setPdfSmoothPageTransitions(enabled: Boolean) {
        context.edgeDocDataStore.edit { it[Keys.PDF_SMOOTH_TRANSITIONS] = enabled }
    }

    suspend fun setPdfDefaultHighlightColor(colorKey: String) {
        context.edgeDocDataStore.edit { it[Keys.PDF_DEFAULT_HIGHLIGHT_COLOR] = colorKey }
    }

    suspend fun setPdfShowNoteMarkers(visible: Boolean) {
        context.edgeDocDataStore.edit { it[Keys.PDF_SHOW_NOTE_MARKERS] = visible }
    }

    suspend fun setPdfRememberReadingPosition(remember: Boolean) {
        context.edgeDocDataStore.edit { it[Keys.PDF_REMEMBER_POSITION] = remember }
    }

    suspend fun setPdfTextModeFontSizeSp(sizeSp: Int) {
        context.edgeDocDataStore.edit { it[Keys.PDF_TEXT_MODE_FONT_SIZE] = sizeSp.coerceIn(13, 26) }
    }

    suspend fun setPdfTopDockPinnedActions(actionIds: List<String>) {
        val sanitized = PdfTopDockAction.sanitizePinnedIds(actionIds)
        context.edgeDocDataStore.edit {
            it[Keys.PDF_TOP_DOCK_PINNED] = sanitized.joinToString(",")
        }
    }

    suspend fun resetPdfTopDockPinnedActions() {
        setPdfTopDockPinnedActions(PdfTopDockAction.DEFAULT_PINNED_IDS)
    }

    suspend fun setLastUpdateCheckAtMillis(timestampMillis: Long) {
        context.edgeDocDataStore.edit { it[Keys.LAST_UPDATE_CHECK_AT] = timestampMillis }
    }

    suspend fun setSkippedUpdate(versionCode: Long, releaseKey: String) {
        context.edgeDocDataStore.edit {
            it[Keys.SKIPPED_UPDATE_VERSION_CODE] = versionCode.coerceAtLeast(0L)
            it[Keys.SKIPPED_UPDATE_RELEASE_KEY] = releaseKey.trim()
        }
    }

    suspend fun clearSkippedUpdate() {
        context.edgeDocDataStore.edit {
            it.remove(Keys.SKIPPED_UPDATE_VERSION_CODE)
            it.remove(Keys.SKIPPED_UPDATE_RELEASE_KEY)
        }
    }

    suspend fun setAppIconVariant(variant: AppIconVariant) {
        context.edgeDocDataStore.edit { it[Keys.APP_ICON_VARIANT] = variant.id }
    }
}
