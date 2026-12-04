package com.example.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.notes.NotesRepository
import com.example.data.ocr.OcrModelManager
import com.example.data.ocr.OcrModelSpec
import com.example.data.ocr.OcrModelState
import com.example.data.pdf.PdfRepository
import com.example.data.preferences.AccentPalette
import com.example.data.preferences.AppIconManager
import com.example.data.preferences.AppIconVariant
import com.example.data.preferences.NotesSortOption
import com.example.data.preferences.OcrLanguage
import com.example.data.preferences.PdfDefaultFitMode
import com.example.data.preferences.PdfPageBackground
import com.example.data.preferences.PdfScrollOrientation
import com.example.data.preferences.PreferencesRepository
import com.example.data.preferences.ThemeMode
import com.example.data.preferences.UiDensity
import com.example.data.preferences.UserPreferences
import com.example.data.scanner.ScannerRepository
import com.example.data.update.AppUpdateManager
import com.example.data.update.AppUpdateState
import com.example.util.Formatters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val models: Map<String, OcrModelState> = emptyMap(),
    val totalModelStorageBytes: Long = 0L,
    val isCheckingUpdates: Boolean = false,
    val appUpdateState: AppUpdateState = AppUpdateState.Idle(),
    val isRefreshingPdfs: Boolean = false,
    val statusMessage: String? = null
)

class SettingsViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val ocrModelManager: OcrModelManager,
    private val pdfRepository: PdfRepository,
    private val notesRepository: NotesRepository,
    private val scannerRepository: ScannerRepository? = null,
    private val appUpdateManager: AppUpdateManager? = null,
    private val appIconManager: AppIconManager? = null
) : ViewModel() {

    private val isCheckingUpdates = MutableStateFlow(false)
    private val isRefreshingPdfs = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val updateStateFlow = appUpdateManager?.state ?: MutableStateFlow<AppUpdateState>(AppUpdateState.Idle())

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.userPreferences,
        ocrModelManager.modelsState,
        isCheckingUpdates,
        isRefreshingPdfs,
        statusMessage,
        updateStateFlow
    ) { values ->
        val prefs = values[0] as UserPreferences
        @Suppress("UNCHECKED_CAST")
        val models = values[1] as Map<String, OcrModelState>
        val checking = values[2] as Boolean
        val refreshing = values[3] as Boolean
        val msg = values[4] as String?
        val appUpdate = values[5] as AppUpdateState

        SettingsUiState(
            preferences = prefs,
            models = models,
            totalModelStorageBytes = models.values.sumOf { it.storageBytes },
            isCheckingUpdates = checking,
            appUpdateState = appUpdate,
            isRefreshingPdfs = refreshing,
            statusMessage = msg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    // --- 1. Appearance ---
    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setDynamicColor(enabled) }
    }

    fun setAccentPalette(palette: AccentPalette) {
        viewModelScope.launch { preferencesRepository.setAccentPalette(palette) }
    }

    fun setCustomAccentColor(argb: Long) {
        viewModelScope.launch { preferencesRepository.setCustomAccentColor(argb) }
    }

    fun setUiDensity(density: UiDensity) {
        viewModelScope.launch { preferencesRepository.setUiDensity(density) }
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAnimationsEnabled(enabled) }
    }

    fun setReducedMotion(reduced: Boolean) {
        viewModelScope.launch { preferencesRepository.setReducedMotion(reduced) }
    }

    fun setDockSwipeHaptics(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setDockSwipeHaptics(enabled) }
    }

    fun setAppIconVariant(variant: AppIconVariant) {
        viewModelScope.launch {
            preferencesRepository.setAppIconVariant(variant)
            val applied = appIconManager?.applyIconVariant(variant) ?: true
            statusMessage.value = if (applied) {
                "Launcher icon updated to ${variant.title}."
            } else {
                "Saved ${variant.title} icon selection."
            }
        }
    }

    // --- 2. PDF Reader Settings ---
    fun setPdfScrollOrientation(orientation: PdfScrollOrientation) {
        viewModelScope.launch { preferencesRepository.setPdfScrollOrientation(orientation) }
    }

    fun setPdfPageSpacingDp(spacingDp: Int) {
        viewModelScope.launch { preferencesRepository.setPdfPageSpacingDp(spacingDp) }
    }

    fun setPdfDefaultZoom(zoom: Float) {
        viewModelScope.launch { preferencesRepository.setPdfDefaultZoom(zoom) }
    }

    fun setPdfDefaultFitMode(mode: PdfDefaultFitMode) {
        viewModelScope.launch { preferencesRepository.setPdfDefaultFitMode(mode) }
    }

    fun setPdfPageBackground(bg: PdfPageBackground) {
        viewModelScope.launch { preferencesRepository.setPdfPageBackground(bg) }
    }

    fun setPdfDefaultNightMode(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setPdfDefaultNightMode(enabled) }
    }

    fun setPdfSmoothPageTransitions(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setPdfSmoothPageTransitions(enabled) }
    }

    fun setPdfDefaultHighlightColor(colorKey: String) {
        viewModelScope.launch { preferencesRepository.setPdfDefaultHighlightColor(colorKey) }
    }

    fun setPdfShowNoteMarkers(visible: Boolean) {
        viewModelScope.launch { preferencesRepository.setPdfShowNoteMarkers(visible) }
    }

    fun setPdfRememberReadingPosition(remember: Boolean) {
        viewModelScope.launch { preferencesRepository.setPdfRememberReadingPosition(remember) }
    }

    fun resetPdfTopDockDefaults() {
        viewModelScope.launch {
            preferencesRepository.resetPdfTopDockPinnedActions()
            statusMessage.value = "PDF toolbar shortcuts restored to defaults."
        }
    }

    // --- 3. OCR / Text Extractor Settings ---
    fun setDefaultOcrLanguage(language: OcrLanguage) {
        viewModelScope.launch { preferencesRepository.setDefaultOcrLanguage(language) }
    }

    fun setOcrAutoDetectWordBoxes(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setOcrAutoDetectWordBoxes(enabled) }
    }

    fun setOcrHighlightWordOverlay(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setOcrHighlightWordOverlay(enabled) }
    }

    fun setOcrEnhanceContrastDefault(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setOcrEnhanceContrastDefault(enabled) }
    }

    fun downloadModel(spec: OcrModelSpec) {
        ocrModelManager.downloadModel(spec)
    }

    fun cancelDownload(spec: OcrModelSpec) {
        ocrModelManager.cancelDownload(spec)
    }

    fun deleteModel(spec: OcrModelSpec) {
        viewModelScope.launch {
            ocrModelManager.deleteModel(spec)
                .onSuccess { statusMessage.value = "${spec.displayName} deleted." }
                .onFailure { err -> statusMessage.value = err.message ?: "Unable to delete model." }
        }
    }

    // --- 4. Notes Settings ---
    fun setNotesSortOption(option: NotesSortOption) {
        viewModelScope.launch { preferencesRepository.setNotesSortOption(option) }
    }

    fun setNotesDefaultFontFamily(familyKey: String) {
        viewModelScope.launch { preferencesRepository.setNotesDefaultFontFamily(familyKey) }
    }

    fun setNotesDefaultFontSizeSp(sizeSp: Int) {
        viewModelScope.launch { preferencesRepository.setNotesDefaultFontSizeSp(sizeSp) }
    }

    fun setNotesDefaultTextColorArgb(argb: Long) {
        viewModelScope.launch { preferencesRepository.setNotesDefaultTextColorArgb(argb) }
    }

    fun setNotesDefaultHighlightHex(hex: String) {
        viewModelScope.launch { preferencesRepository.setNotesDefaultHighlightHex(hex) }
    }

    fun setNotesAutoSave(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setNotesAutoSave(enabled) }
    }

    fun setNotesEnableSpellCheck(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setNotesEnableSpellCheck(enabled) }
    }

    // --- 5. Updates ---
    fun checkForAppUpdates() {
        val mgr = appUpdateManager
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            preferencesRepository.setLastUpdateCheckAtMillis(now)
            if (mgr == null) {
                statusMessage.value = "No external update feed configured in this offline build."
                return@launch
            }
            val prefs = preferencesRepository.userPreferences.first()
            val result = mgr.checkForAppUpdate(
                manual = true,
                skippedVersionCode = prefs.skippedUpdateVersionCode,
                skippedReleaseKey = prefs.skippedUpdateReleaseKey
            )
            statusMessage.value = when (result) {
                is AppUpdateState.NotConfigured -> result.detail
                is AppUpdateState.UpToDate -> "EdgeDoc v${result.currentVersionName} is up to date."
                is AppUpdateState.UpdateAvailable -> "Update v${result.manifest.versionName} is available."
                is AppUpdateState.ReadyToInstall -> "EdgeDoc v${result.manifest.versionName} is ready to install."
                is AppUpdateState.Error -> result.message
                else -> null
            }
        }
    }

    fun downloadAppUpdate() {
        val mgr = appUpdateManager ?: return
        val available = (uiState.value.appUpdateState as? AppUpdateState.UpdateAvailable) ?: return
        mgr.startBackgroundDownload(available.manifest)
    }

    fun checkForModelUpdates() {
        if (isCheckingUpdates.value) return
        viewModelScope.launch {
            isCheckingUpdates.value = true
            ocrModelManager.checkForUpdates()
                .onSuccess { count ->
                    statusMessage.value = if (count > 0) {
                        "$count model update(s) available."
                    } else {
                        "All installed models are up to date."
                    }
                }
                .onFailure {
                    statusMessage.value = "Could not check for updates. Verify your internet connection."
                }
            isCheckingUpdates.value = false
        }
    }

    fun refreshPdfLibrary() {
        if (isRefreshingPdfs.value) return
        viewModelScope.launch {
            isRefreshingPdfs.value = true
            runCatching { pdfRepository.scanAccessiblePdfs() }
                .onSuccess { count ->
                    statusMessage.value = "Library refreshed ($count accessible MediaStore PDFs)."
                }
                .onFailure { err ->
                    statusMessage.value = "Refresh failed: ${err.message}"
                }
            isRefreshingPdfs.value = false
        }
    }

    fun clearTemporaryCache() {
        viewModelScope.launch {
            val freed = pdfRepository.clearTemporaryCache()
            scannerRepository?.clearAllTempCache()
            statusMessage.value = "Cleared temporary cache (${Formatters.formatBytes(freed)} freed)."
        }
    }

    fun clearOcrHistory() {
        viewModelScope.launch {
            notesRepository.clearOcrHistory()
            statusMessage.value = "OCR history cleared."
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    class Factory(
        private val preferencesRepository: PreferencesRepository,
        private val ocrModelManager: OcrModelManager,
        private val pdfRepository: PdfRepository,
        private val notesRepository: NotesRepository,
        private val scannerRepository: ScannerRepository? = null,
        private val appUpdateManager: AppUpdateManager? = null,
        private val appIconManager: AppIconManager? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(
                preferencesRepository,
                ocrModelManager,
                pdfRepository,
                notesRepository,
                scannerRepository,
                appUpdateManager,
                appIconManager
            ) as T
        }
    }
}
