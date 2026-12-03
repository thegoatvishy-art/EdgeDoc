package com.example.ui.ocr

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.db.NoteEntity
import com.example.data.db.OcrHistoryEntity
import com.example.data.notes.NotesRepository
import com.example.data.ocr.OcrEngine
import com.example.data.ocr.OcrModelManager
import com.example.data.ocr.OcrModelSpec
import com.example.data.ocr.OcrModelState
import com.example.data.ocr.OcrOutcome
import com.example.data.ocr.OcrWordBox
import com.example.data.pdf.PdfNetworkRepository
import com.example.data.pdf.TranslationLanguage
import com.example.data.pdf.TranslationOutcome
import com.example.data.preferences.OcrLanguage
import com.example.data.preferences.PreferencesRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class OcrTranslationUiState(
    val isOpen: Boolean = false,
    val sourceText: String = "",
    val sourceLanguage: TranslationLanguage = TranslationLanguage.ENGLISH,
    val targetLanguage: TranslationLanguage = TranslationLanguage.HINDI,
    val isTranslating: Boolean = false,
    val outcome: TranslationOutcome? = null
)

data class OcrUiState(
    val activeLanguagePreference: OcrLanguage = OcrLanguage.AUTO,
    val selectedImageUri: Uri? = null,
    val sourceLabel: String = "Image",
    val enhanceContrast: Boolean = true,
    val isProcessing: Boolean = false,
    val progressLabel: String = "",
    val extractedText: String = "",
    val detectedScript: String? = null,
    val confidence: Int? = null,
    val displayBitmap: Bitmap? = null,
    val normalizedWords: List<OcrNormalizedWord> = emptyList(),
    val activeSelection: OcrImageTextSelection? = null,
    val isInteractiveImageMode: Boolean = false,
    val showWordOverlay: Boolean = true,
    val translationState: OcrTranslationUiState = OcrTranslationUiState(),
    val missingModel: OcrModelSpec? = null,
    val missingModelMessage: String? = null,
    val emptyMessage: String? = null,
    val errorMessage: String? = null,
    val statusBanner: String? = null,
    val history: List<OcrHistoryEntity> = emptyList(),
    val modelsState: Map<String, OcrModelState> = emptyMap()
)

class OcrViewModel(
    private val ocrEngine: OcrEngine,
    private val modelManager: OcrModelManager,
    private val notesRepository: NotesRepository,
    private val preferencesRepository: PreferencesRepository,
    private val pdfNetworkRepository: PdfNetworkRepository? = null
) : ViewModel() {

    private data class CachedOcrResult(
        val outcome: OcrOutcome.Success,
        val normalizedWords: List<OcrNormalizedWord>
    )

    private data class LocalState(
        val selectedImageUri: Uri? = null,
        val sourceLabel: String = "Image",
        val enhanceContrast: Boolean = true,
        val isProcessing: Boolean = false,
        val progressLabel: String = "",
        val extractedText: String = "",
        val detectedScript: String? = null,
        val confidence: Int? = null,
        val displayBitmap: Bitmap? = null,
        val normalizedWords: List<OcrNormalizedWord> = emptyList(),
        val activeSelection: OcrImageTextSelection? = null,
        val isInteractiveImageMode: Boolean = false,
        val translationState: OcrTranslationUiState = OcrTranslationUiState(),
        val missingModel: OcrModelSpec? = null,
        val missingModelMessage: String? = null,
        val emptyMessage: String? = null,
        val errorMessage: String? = null,
        val statusBanner: String? = null
    )

    private val localState = MutableStateFlow(LocalState())
    private val boxCache = ConcurrentHashMap<String, CachedOcrResult>()
    private var ocrJob: Job? = null
    private var translateJob: Job? = null
    private var lastAutoSavedSignature: String? = null
    private var longPressAnchorIndex: Int? = null

    val uiState: StateFlow<OcrUiState> = combine(
        localState,
        preferencesRepository.userPreferences,
        notesRepository.observeOcrHistory(),
        modelManager.modelsState
    ) { local, prefs, history, models ->
        OcrUiState(
            activeLanguagePreference = prefs.defaultOcrLanguage,
            selectedImageUri = local.selectedImageUri,
            sourceLabel = local.sourceLabel,
            enhanceContrast = local.enhanceContrast,
            isProcessing = local.isProcessing,
            progressLabel = local.progressLabel,
            extractedText = local.extractedText,
            detectedScript = local.detectedScript,
            confidence = local.confidence,
            displayBitmap = local.displayBitmap,
            normalizedWords = local.normalizedWords,
            activeSelection = local.activeSelection,
            isInteractiveImageMode = local.isInteractiveImageMode,
            showWordOverlay = prefs.ocrHighlightWordOverlay,
            translationState = local.translationState,
            missingModel = local.missingModel,
            missingModelMessage = local.missingModelMessage,
            emptyMessage = local.emptyMessage,
            errorMessage = local.errorMessage,
            statusBanner = local.statusBanner,
            history = history,
            modelsState = models
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = OcrUiState()
    )

    fun observeHistoryRecord(recordId: Long): Flow<OcrHistoryEntity?> {
        return notesRepository.observeOcrRecord(recordId)
    }

    fun toggleContrastEnhancement() {
        localState.value = localState.value.copy(enhanceContrast = !localState.value.enhanceContrast)
    }

    fun setInteractiveImageMode(enabled: Boolean) {
        localState.value = localState.value.copy(
            isInteractiveImageMode = enabled,
            activeSelection = if (!enabled) null else localState.value.activeSelection
        )
    }

    fun updateExtractedText(newText: String) {
        localState.value = localState.value.copy(extractedText = newText)
    }

    fun processImage(uri: Uri, sourceLabel: String, forceReprocess: Boolean = false) {
        ocrJob?.cancel()
        val enhance = localState.value.enhanceContrast

        ocrJob = viewModelScope.launch {
            val prefs = preferencesRepository.userPreferences.first()
            val preferredLanguage = prefs.defaultOcrLanguage
            val cacheKey = "${uri}|${preferredLanguage.code}|$enhance"

            localState.value = localState.value.copy(
                selectedImageUri = uri,
                sourceLabel = sourceLabel,
                isProcessing = true,
                progressLabel = "Preparing image…",
                activeSelection = null,
                isInteractiveImageMode = true,
                missingModel = null,
                missingModelMessage = null,
                emptyMessage = null,
                errorMessage = null,
                statusBanner = null
            )

            // Load oriented image bitmap for display & overlay alignment
            val orientedBmp = runCatching { ocrEngine.loadOrientedBitmapForDisplay(uri) }.getOrNull()
            if (orientedBmp != null) {
                val prev = localState.value.displayBitmap
                localState.value = localState.value.copy(displayBitmap = orientedBmp)
                if (prev != null && prev !== orientedBmp && !prev.isRecycled) {
                    prev.recycle()
                }
            }

            if (!forceReprocess) {
                val cached = boxCache[cacheKey]
                if (cached != null) {
                    localState.value = localState.value.copy(
                        isProcessing = false,
                        progressLabel = "",
                        extractedText = cached.outcome.text,
                        detectedScript = cached.outcome.detectedScript,
                        confidence = cached.outcome.confidence,
                        normalizedWords = cached.normalizedWords,
                        emptyMessage = null,
                        errorMessage = null,
                        missingModel = null,
                        missingModelMessage = null
                    )
                    return@launch
                }
            }

            val imageBoxResult = ocrEngine.recognizeImageWithBoxes(
                imageUri = uri,
                language = preferredLanguage,
                enhanceContrast = enhance,
                collectBoxes = prefs.ocrAutoDetectWordBoxes,
                onProgress = { step ->
                    localState.value = localState.value.copy(progressLabel = step)
                }
            )

            when (val outcome = imageBoxResult.outcome) {
                is OcrOutcome.Success -> {
                    val normalizedWords = OcrSelectionGeometry.normalizeWordBoxes(
                        boxes = imageBoxResult.wordBoxes,
                        imageWidth = imageBoxResult.imageWidth,
                        imageHeight = imageBoxResult.imageHeight
                    )
                    boxCache[cacheKey] = CachedOcrResult(outcome, normalizedWords)

                    val signature = "${uri}_${outcome.text}"
                    if (signature != lastAutoSavedSignature && outcome.text.isNotBlank()) {
                        notesRepository.saveOcrRecord(
                            text = outcome.text,
                            languageCode = outcome.languageUsed,
                            detectedScript = outcome.detectedScript,
                            sourceLabel = sourceLabel,
                            imageUri = uri.toString()
                        )
                        lastAutoSavedSignature = signature
                    }

                    localState.value = localState.value.copy(
                        isProcessing = false,
                        progressLabel = "",
                        extractedText = outcome.text,
                        detectedScript = outcome.detectedScript,
                        confidence = outcome.confidence,
                        normalizedWords = normalizedWords,
                        isInteractiveImageMode = orientedBmp != null || normalizedWords.isNotEmpty(),
                        emptyMessage = null,
                        errorMessage = null,
                        missingModel = null,
                        missingModelMessage = null
                    )
                }

                is OcrOutcome.MissingModel -> {
                    localState.value = localState.value.copy(
                        isProcessing = false,
                        progressLabel = "",
                        normalizedWords = emptyList(),
                        missingModel = outcome.requiredModel,
                        missingModelMessage = outcome.message
                    )
                }

                is OcrOutcome.EmptyResult -> {
                    localState.value = localState.value.copy(
                        isProcessing = false,
                        progressLabel = "",
                        extractedText = "",
                        detectedScript = null,
                        confidence = null,
                        normalizedWords = emptyList(),
                        emptyMessage = outcome.message
                    )
                }

                is OcrOutcome.Error -> {
                    localState.value = localState.value.copy(
                        isProcessing = false,
                        progressLabel = "",
                        normalizedWords = emptyList(),
                        errorMessage = outcome.message
                    )
                }
            }
        }
    }

    fun tapWordAt(normX: Float, normY: Float) {
        val words = localState.value.normalizedWords
        if (words.isEmpty()) return
        val hitIdx = OcrSelectionGeometry.findWordIndexAtTap(words, normX, normY)
        if (hitIdx == null) {
            longPressAnchorIndex = null
            if (localState.value.activeSelection != null) {
                localState.value = localState.value.copy(activeSelection = null)
            }
            return
        }
        longPressAnchorIndex = hitIdx
        val sel = OcrSelectionGeometry.buildSelection(words, hitIdx, hitIdx) ?: return
        localState.value = localState.value.copy(activeSelection = sel)
    }

    fun startWordSelectionAt(normX: Float, normY: Float) {
        val words = localState.value.normalizedWords
        if (words.isEmpty()) return
        val hitIdx = OcrSelectionGeometry.findWordIndexAtTap(words, normX, normY)
            ?: OcrSelectionGeometry.findNearestWordIndex(words, normX, normY, maxRadius = 0.12f)
            ?: return
        longPressAnchorIndex = hitIdx
        val sel = OcrSelectionGeometry.buildSelection(words, hitIdx, hitIdx) ?: return
        localState.value = localState.value.copy(activeSelection = sel)
    }

    fun dragSelectionTo(normX: Float, normY: Float) {
        val words = localState.value.normalizedWords
        if (words.isEmpty()) return
        val anchor = longPressAnchorIndex ?: localState.value.activeSelection?.startIndex ?: return
        val hoverIdx = OcrSelectionGeometry.findNearestWordIndex(words, normX, normY, maxRadius = 0.28f) ?: return
        val updated = OcrSelectionGeometry.buildSelection(words, anchor, hoverIdx) ?: return
        localState.value = localState.value.copy(activeSelection = updated)
    }

    fun updateSelectionStartHandle(normX: Float, normY: Float) {
        val current = localState.value.activeSelection ?: return
        val words = localState.value.normalizedWords
        val newStart = OcrSelectionGeometry.findNearestWordIndex(words, normX, normY, maxRadius = 0.28f) ?: return
        val updated = OcrSelectionGeometry.buildSelection(words, newStart, current.endIndex) ?: return
        localState.value = localState.value.copy(activeSelection = updated)
    }

    fun updateSelectionEndHandle(normX: Float, normY: Float) {
        val current = localState.value.activeSelection ?: return
        val words = localState.value.normalizedWords
        val newEnd = OcrSelectionGeometry.findNearestWordIndex(words, normX, normY, maxRadius = 0.28f) ?: return
        val updated = OcrSelectionGeometry.buildSelection(words, current.startIndex, newEnd) ?: return
        localState.value = localState.value.copy(activeSelection = updated)
    }

    fun selectAllDetectedWords() {
        val words = localState.value.normalizedWords
        if (words.isEmpty()) return
        longPressAnchorIndex = 0
        val sel = OcrSelectionGeometry.buildSelection(words, 0, words.lastIndex) ?: return
        localState.value = localState.value.copy(activeSelection = sel)
    }

    fun clearImageSelection() {
        longPressAnchorIndex = null
        localState.value = localState.value.copy(activeSelection = null)
    }

    internal fun setInteractiveWordBoxesForTest(
        imageUri: Uri,
        bitmap: Bitmap?,
        boxes: List<OcrWordBox>,
        imageWidth: Int,
        imageHeight: Int,
        extractedText: String = boxes.joinToString(" ") { it.text }
    ) {
        val normalized = OcrSelectionGeometry.normalizeWordBoxes(boxes, imageWidth, imageHeight)
        localState.value = localState.value.copy(
            selectedImageUri = imageUri,
            displayBitmap = bitmap,
            normalizedWords = normalized,
            extractedText = extractedText,
            isInteractiveImageMode = true
        )
    }

    fun openTranslateForText(rawText: String) {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return
        val currentTs = localState.value.translationState
        localState.value = localState.value.copy(
            activeSelection = null,
            translationState = currentTs.copy(
                isOpen = true,
                sourceText = trimmed,
                isTranslating = pdfNetworkRepository != null,
                outcome = null
            )
        )
        performTranslation()
    }

    fun setTranslationSourceLanguage(lang: TranslationLanguage) {
        localState.value = localState.value.copy(
            translationState = localState.value.translationState.copy(sourceLanguage = lang)
        )
        performTranslation()
    }

    fun setTranslationTargetLanguage(lang: TranslationLanguage) {
        localState.value = localState.value.copy(
            translationState = localState.value.translationState.copy(targetLanguage = lang)
        )
        performTranslation()
    }

    fun performTranslation() {
        val netRepo = pdfNetworkRepository ?: return
        val ts = localState.value.translationState
        if (ts.sourceText.isBlank()) return
        translateJob?.cancel()
        translateJob = viewModelScope.launch {
            localState.value = localState.value.copy(
                translationState = localState.value.translationState.copy(isTranslating = true)
            )
            val outcome = netRepo.translateText(
                text = ts.sourceText,
                sourceLangCode = ts.sourceLanguage.code,
                targetLangCode = ts.targetLanguage.code
            )
            localState.value = localState.value.copy(
                translationState = localState.value.translationState.copy(
                    isTranslating = false,
                    outcome = outcome
                )
            )
        }
    }

    fun dismissTranslateDialog() {
        translateJob?.cancel()
        localState.value = localState.value.copy(
            translationState = localState.value.translationState.copy(isOpen = false, isTranslating = false)
        )
    }

    fun showStatusBanner(msg: String) {
        localState.value = localState.value.copy(statusBanner = msg)
    }

    fun retryOcr() {
        val uri = localState.value.selectedImageUri ?: return
        processImage(uri, localState.value.sourceLabel, forceReprocess = true)
    }

    fun downloadMissingModel(spec: OcrModelSpec) {
        modelManager.downloadModel(spec)
    }

    fun saveToNotes(onNoteCreated: (Long) -> Unit) {
        val state = uiState.value
        val text = state.extractedText.trim()
        if (text.isEmpty()) return
        viewModelScope.launch {
            val title = "OCR · ${state.sourceLabel}".take(60)
            val noteId = notesRepository.saveNote(
                NoteEntity(
                    title = title,
                    content = text
                )
            )
            localState.value = localState.value.copy(statusBanner = "Saved to Notes")
            onNoteCreated(noteId)
        }
    }

    fun saveHistoryRecordToNotes(record: OcrHistoryEntity, onNoteCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val title = "OCR · ${record.sourceLabel}".take(60)
            val noteId = notesRepository.saveNote(
                NoteEntity(
                    title = title,
                    content = record.extractedText,
                    sourceOcrId = record.id
                )
            )
            onNoteCreated(noteId)
        }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch {
            notesRepository.deleteOcrRecord(id)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            notesRepository.clearOcrHistory()
            lastAutoSavedSignature = null
            localState.value = localState.value.copy(statusBanner = "OCR history cleared")
        }
    }

    fun clearWorkspace() {
        ocrJob?.cancel()
        translateJob?.cancel()
        val prevBmp = localState.value.displayBitmap
        localState.value = LocalState()
        if (prevBmp != null && !prevBmp.isRecycled) {
            prevBmp.recycle()
        }
    }

    fun clearBanner() {
        localState.value = localState.value.copy(statusBanner = null)
    }

    override fun onCleared() {
        super.onCleared()
        ocrJob?.cancel()
        translateJob?.cancel()
        val bmp = localState.value.displayBitmap
        if (bmp != null && !bmp.isRecycled) {
            bmp.recycle()
        }
    }

    class Factory(
        private val ocrEngine: OcrEngine,
        private val modelManager: OcrModelManager,
        private val notesRepository: NotesRepository,
        private val preferencesRepository: PreferencesRepository,
        private val pdfNetworkRepository: PdfNetworkRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return OcrViewModel(
                ocrEngine = ocrEngine,
                modelManager = modelManager,
                notesRepository = notesRepository,
                preferencesRepository = preferencesRepository,
                pdfNetworkRepository = pdfNetworkRepository
            ) as T
        }
    }
}
