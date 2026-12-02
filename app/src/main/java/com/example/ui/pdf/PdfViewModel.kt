package com.example.ui.pdf

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.db.OnlinePdfCacheEntity
import com.example.data.db.PdfDocumentEntity
import com.example.data.db.PdfNoteEntity
import com.example.data.pdf.HighlightColorOption
import com.example.data.pdf.OnlineDownloadProgress
import com.example.data.pdf.OpenPdfResult
import com.example.data.pdf.PdfAnnotationsRepository
import com.example.data.pdf.PdfDocumentInspectorHelper
import com.example.data.pdf.PdfFileProperties
import com.example.data.pdf.PdfHighlightItem
import com.example.data.pdf.PdfLinkAnnotationItem
import com.example.data.pdf.PdfNetworkRepository
import com.example.data.pdf.PdfOutlineNode
import com.example.data.pdf.PdfPageTextContent
import com.example.data.pdf.PdfPlacedSignatureItem
import com.example.data.pdf.PdfReaderSession
import com.example.data.pdf.PdfRepository
import com.example.data.pdf.PdfSearchMatch
import com.example.data.pdf.PdfSelectableWord
import com.example.data.pdf.PdfTextSelection
import com.example.data.pdf.SavedSignatureItem
import com.example.data.pdf.SignatureStroke
import com.example.data.pdf.TranslationLanguage
import com.example.data.pdf.TranslationOutcome
import com.example.data.preferences.PdfDefaultFitMode
import com.example.data.preferences.PdfPageBackground
import com.example.data.preferences.PdfScrollOrientation
import com.example.data.preferences.PdfSortOption
import com.example.data.preferences.PdfTopDockAction
import com.example.data.preferences.PreferencesRepository
import com.example.data.preferences.UserPreferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class OnlineDownloadUiState(
    val isDialogOpen: Boolean = false,
    val isDownloading: Boolean = false,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val errorMessage: String? = null
)

data class PdfHomeUiState(
    val allPdfs: List<PdfDocumentEntity> = emptyList(),
    val recentPdfs: List<PdfDocumentEntity> = emptyList(),
    val cachedOnlinePdfs: List<OnlinePdfCacheEntity> = emptyList(),
    val searchQuery: String = "",
    val sortOption: PdfSortOption = PdfSortOption.DATE_MODIFIED,
    val isScanning: Boolean = false,
    val message: String? = null,
    val pendingPasswordDoc: PdfDocumentEntity? = null,
    val passwordError: String? = null,
    val isValidatingPassword: Boolean = false,
    val onlineDownload: OnlineDownloadUiState = OnlineDownloadUiState()
)

class PdfHomeViewModel(
    private val pdfRepository: PdfRepository,
    private val preferencesRepository: PreferencesRepository,
    private val pdfNetworkRepository: PdfNetworkRepository? = null
) : ViewModel() {

    private data class PasswordPromptState(
        val doc: PdfDocumentEntity? = null,
        val error: String? = null,
        val isValidating: Boolean = false
    )

    private val searchQuery = MutableStateFlow("")
    private val isScanning = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)
    private val passwordPrompt = MutableStateFlow(PasswordPromptState())
    private val onlineDownload = MutableStateFlow(OnlineDownloadUiState())
    private var onlineDownloadJob: Job? = null

    private val cachedOnlineFlow = pdfNetworkRepository?.observeCachedOnlinePdfs()
        ?: flowOf(emptyList())

    val uiState: StateFlow<PdfHomeUiState> = combine(
        pdfRepository.observeAllPdfs(),
        pdfRepository.observeRecentPdfs(),
        cachedOnlineFlow,
        preferencesRepository.userPreferences,
        searchQuery,
        isScanning,
        message,
        passwordPrompt,
        onlineDownload
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val all = values[0] as List<PdfDocumentEntity>
        @Suppress("UNCHECKED_CAST")
        val recent = values[1] as List<PdfDocumentEntity>
        @Suppress("UNCHECKED_CAST")
        val cachedOnline = values[2] as List<OnlinePdfCacheEntity>
        val prefs = values[3] as UserPreferences
        val query = values[4] as String
        val scanning = values[5] as Boolean
        val msg = values[6] as String?
        val prompt = values[7] as PasswordPromptState
        val online = values[8] as OnlineDownloadUiState

        val filtered = if (query.isBlank()) {
            all
        } else {
            all.filter { it.displayName.contains(query, ignoreCase = true) }
        }

        val sorted = when (prefs.pdfSortOption) {
            PdfSortOption.DATE_MODIFIED -> filtered.sortedByDescending { it.lastModified }
            PdfSortOption.NAME -> filtered.sortedBy { it.displayName.lowercase() }
            PdfSortOption.SIZE -> filtered.sortedByDescending { it.sizeBytes }
        }

        PdfHomeUiState(
            allPdfs = sorted,
            recentPdfs = recent,
            cachedOnlinePdfs = cachedOnline,
            searchQuery = query,
            sortOption = prefs.pdfSortOption,
            isScanning = scanning,
            message = msg,
            pendingPasswordDoc = prompt.doc,
            passwordError = prompt.error,
            isValidatingPassword = prompt.isValidating,
            onlineDownload = online
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PdfHomeUiState(isScanning = true)
    )

    init {
        refreshLibrary(showZeroMessage = false)
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setSortOption(option: PdfSortOption) {
        viewModelScope.launch {
            preferencesRepository.setPdfSortOption(option)
        }
    }

    fun refreshLibrary(showZeroMessage: Boolean = true) {
        if (isScanning.value) return
        viewModelScope.launch {
            isScanning.value = true
            try {
                val count = pdfRepository.scanAccessiblePdfs()
                if (showZeroMessage && count == 0 && uiState.value.allPdfs.isEmpty()) {
                    message.value = "No accessible PDFs found on device. Tap Open PDF to pick a file."
                }
            } catch (e: Exception) {
                message.value = "Scan failed: ${e.message ?: "Unknown error"}"
            } finally {
                isScanning.value = false
            }
        }
    }

    fun onPdfClicked(doc: PdfDocumentEntity, onOpenReader: (String) -> Unit) {
        if (doc.isEncrypted) {
            passwordPrompt.value = PasswordPromptState(doc = doc)
        } else {
            onOpenReader(doc.uri)
        }
    }

    fun importPickedPdf(uri: Uri, onImported: (String) -> Unit) {
        viewModelScope.launch {
            pdfRepository.registerPickedPdf(uri)
                .onSuccess { entity ->
                    if (entity.isEncrypted) {
                        passwordPrompt.value = PasswordPromptState(doc = entity)
                    } else {
                        onImported(entity.uri)
                    }
                }
                .onFailure { err ->
                    message.value = err.message ?: "Could not open the selected PDF file."
                }
        }
    }

    fun openOnlinePdfDialog() {
        onlineDownload.value = OnlineDownloadUiState(isDialogOpen = true)
    }

    fun dismissOnlinePdfDialog() {
        if (onlineDownload.value.isDownloading) return
        onlineDownload.value = OnlineDownloadUiState(isDialogOpen = false)
    }

    fun startOnlinePdfDownload(rawUrl: String, onDownloaded: (String) -> Unit) {
        val networkRepo = pdfNetworkRepository ?: return
        if (onlineDownload.value.isDownloading) return

        onlineDownloadJob?.cancel()
        onlineDownloadJob = viewModelScope.launch {
            onlineDownload.update {
                it.copy(
                    isDialogOpen = true,
                    isDownloading = true,
                    bytesDownloaded = 0L,
                    totalBytes = -1L,
                    errorMessage = null
                )
            }
            networkRepo.downloadOnlinePdf(rawUrl).collect { progress ->
                when (progress) {
                    is OnlineDownloadProgress.Downloading -> {
                        onlineDownload.update {
                            it.copy(
                                isDownloading = true,
                                bytesDownloaded = progress.bytesRead,
                                totalBytes = progress.totalBytes
                            )
                        }
                    }
                    is OnlineDownloadProgress.Completed -> {
                        onlineDownload.value = OnlineDownloadUiState(isDialogOpen = false)
                        if (progress.fromCache) {
                            message.value = "Opened cached PDF (${progress.displayName})"
                        }
                        onDownloaded(progress.localUri)
                    }
                    is OnlineDownloadProgress.Error -> {
                        onlineDownload.update {
                            it.copy(
                                isDownloading = false,
                                errorMessage = progress.message
                            )
                        }
                    }
                }
            }
        }
    }

    fun cancelOnlineDownload() {
        onlineDownloadJob?.cancel()
        onlineDownloadJob = null
        onlineDownload.update {
            it.copy(
                isDownloading = false,
                bytesDownloaded = 0L,
                totalBytes = -1L,
                errorMessage = "Download cancelled."
            )
        }
    }

    fun submitPassword(password: String, onUnlocked: (String) -> Unit) {
        val targetDoc = passwordPrompt.value.doc ?: return
        if (passwordPrompt.value.isValidating) return
        if (password.isEmpty()) {
            passwordPrompt.update { it.copy(error = "Please enter the PDF password.") }
            return
        }

        viewModelScope.launch {
            passwordPrompt.update { it.copy(isValidating = true, error = null) }
            val chars = password.toCharArray()
            val result = pdfRepository.validateAndStageUnlock(targetDoc.uri, chars)
            chars.fill('\u0000')

            when (result) {
                is OpenPdfResult.Opened -> {
                    passwordPrompt.value = PasswordPromptState()
                    onUnlocked(targetDoc.uri)
                }
                is OpenPdfResult.PasswordRequired -> {
                    passwordPrompt.update {
                        it.copy(
                            isValidating = false,
                            error = result.errorMessage ?: "Incorrect password. Please try again."
                        )
                    }
                }
                is OpenPdfResult.Failure -> {
                    passwordPrompt.value = PasswordPromptState()
                    message.value = result.message
                }
            }
        }
    }

    fun dismissPasswordDialog() {
        passwordPrompt.value = PasswordPromptState()
    }

    fun clearMessage() {
        message.value = null
    }

    class Factory(
        private val pdfRepository: PdfRepository,
        private val preferencesRepository: PreferencesRepository,
        private val pdfNetworkRepository: PdfNetworkRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PdfHomeViewModel(pdfRepository, preferencesRepository, pdfNetworkRepository) as T
        }
    }
}

enum class PdfFitMode {
    FIT_WIDTH,
    FIT_PAGE
}

data class TranslationUiState(
    val isOpen: Boolean = false,
    val sourceText: String = "",
    val sourceLanguage: TranslationLanguage = TranslationLanguage.ENGLISH,
    val targetLanguage: TranslationLanguage = TranslationLanguage.HINDI,
    val isTranslating: Boolean = false,
    val outcome: TranslationOutcome? = null
)

data class NoteEditorDialogState(
    val isOpen: Boolean = false,
    val existingNote: PdfNoteEntity? = null,
    val pageIndex: Int = 0,
    val anchorText: String = "",
    val normX: Float = 0.5f,
    val normY: Float = 0.25f
)

data class DraftSignatureState(
    val pageIndex: Int,
    val signatureId: Long?,
    val strokes: List<SignatureStroke>,
    val strokeColorArgb: Int
)

sealed interface PdfReaderUiState {
    data object Loading : PdfReaderUiState
    data class PasswordRequired(
        val title: String,
        val errorMessage: String? = null,
        val isValidating: Boolean = false
    ) : PdfReaderUiState

    data class Ready(
        val uri: String,
        val title: String,
        val pageCount: Int,
        val currentPage: Int,
        val initialScrollPage: Int,
        val zoomScale: Float = 1f,
        val fitMode: PdfFitMode = PdfFitMode.FIT_WIDTH,
        val nightMode: Boolean = false,
        val scrollOrientation: PdfScrollOrientation = PdfScrollOrientation.VERTICAL_CONTINUOUS,
        val pageSpacingDp: Int = 12,
        val pageBackground: PdfPageBackground = PdfPageBackground.PAPER_WHITE,
        val smoothTransitions: Boolean = true,
        val defaultHighlightColor: String = "YELLOW",
        val showNoteMarkers: Boolean = true,
        val isTextMode: Boolean = false,
        val textModeFontSizeSp: Int = 17,
        val isReloading: Boolean = false,
        val reloadRevision: Int = 0,
        val isSearchPanelOpen: Boolean = false,
        val searchQuery: String = "",
        val isSearchingText: Boolean = false,
        val searchMatches: List<PdfSearchMatch> = emptyList(),
        val activeMatchIndex: Int = -1,
        val hasSearched: Boolean = false,
        val activeSelection: PdfTextSelection? = null,
        val activeSheet: PdfToolsSheetType? = null,
        val outlineNodes: List<PdfOutlineNode> = emptyList(),
        val isLoadingOutline: Boolean = false,
        val activePageText: PdfPageTextContent? = null,
        val isLoadingPageText: Boolean = false,
        val fileProperties: PdfFileProperties? = null,
        val isLoadingProperties: Boolean = false,
        val highlights: List<PdfHighlightItem> = emptyList(),
        val documentNotes: List<PdfNoteEntity> = emptyList(),
        val savedSignatures: List<SavedSignatureItem> = emptyList(),
        val placedSignatures: List<PdfPlacedSignatureItem> = emptyList(),
        val draftSignature: DraftSignatureState? = null,
        val translationState: TranslationUiState = TranslationUiState(),
        val noteEditorState: NoteEditorDialogState = NoteEditorDialogState(),
        val activePreviewNote: PdfNoteEntity? = null,
        val pinnedTopActions: List<String> = PdfTopDockAction.DEFAULT_PINNED_IDS,
        val isCustomizeToolbarOpen: Boolean = false,
        val statusMessage: String? = null
    ) : PdfReaderUiState

    data class Error(val message: String) : PdfReaderUiState
}

class PdfReaderViewModel(
    private val uriString: String,
    private val pdfRepository: PdfRepository,
    private val pdfAnnotationsRepository: PdfAnnotationsRepository? = null,
    private val pdfNetworkRepository: PdfNetworkRepository? = null,
    private val preferencesRepository: PreferencesRepository? = null
) : ViewModel() {

    private var session: PdfReaderSession? = null
    private var searchJob: Job? = null
    private var translateJob: Job? = null
    private var activePasswordChars: CharArray? = null
    private var rememberPosition = true
    private var defaultsApplied = false

    private var latestPrefs: UserPreferences? = null
    private var latestHighlights: List<PdfHighlightItem> = emptyList()
    private var latestDocumentNotes: List<PdfNoteEntity> = emptyList()
    private var latestSavedSignatures: List<SavedSignatureItem> = emptyList()
    private var latestPlacedSignatures: List<PdfPlacedSignatureItem> = emptyList()

    private val pageWordsCache = ConcurrentHashMap<Int, List<PdfSelectableWord>>()
    private val pageLinksCache = ConcurrentHashMap<Int, List<PdfLinkAnnotationItem>>()

    private val _uiState = MutableStateFlow<PdfReaderUiState>(PdfReaderUiState.Loading)
    val uiState: StateFlow<PdfReaderUiState> = _uiState.asStateFlow()

    private val _pageJumpEvents = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val pageJumpEvents: SharedFlow<Int> = _pageJumpEvents.asSharedFlow()

    init {
        observePreferences()
        observeDocumentAnnotations()
        openDocument()
    }

    private fun observePreferences() {
        val repo = preferencesRepository ?: return
        viewModelScope.launch {
            repo.userPreferences.collectLatest { prefs ->
                latestPrefs = prefs
                rememberPosition = prefs.pdfRememberReadingPosition
                _uiState.update { state ->
                    val ready = state as? PdfReaderUiState.Ready ?: return@update state
                    applyPreferencesToReady(ready, prefs)
                }
                if (_uiState.value is PdfReaderUiState.Ready) {
                    defaultsApplied = true
                }
            }
        }
    }

    private fun applyPreferencesToReady(ready: PdfReaderUiState.Ready, prefs: UserPreferences): PdfReaderUiState.Ready {
        return ready.copy(
            scrollOrientation = prefs.pdfScrollOrientation,
            pageSpacingDp = prefs.pdfPageSpacingDp,
            pageBackground = prefs.pdfPageBackground,
            smoothTransitions = prefs.pdfSmoothPageTransitions,
            defaultHighlightColor = prefs.pdfDefaultHighlightColor,
            showNoteMarkers = prefs.pdfShowNoteMarkers,
            textModeFontSizeSp = prefs.pdfTextModeFontSizeSp,
            pinnedTopActions = prefs.pdfTopDockPinnedActions,
            zoomScale = if (!defaultsApplied) prefs.pdfDefaultZoom else ready.zoomScale,
            fitMode = if (!defaultsApplied) {
                if (prefs.pdfDefaultFitMode == PdfDefaultFitMode.FIT_PAGE) PdfFitMode.FIT_PAGE else PdfFitMode.FIT_WIDTH
            } else ready.fitMode,
            nightMode = if (!defaultsApplied) prefs.pdfDefaultNightMode else ready.nightMode
        )
    }

    private fun buildInitialReadyState(
        title: String,
        pageCount: Int,
        startPage: Int
    ): PdfReaderUiState.Ready {
        val base = PdfReaderUiState.Ready(
            uri = uriString,
            title = title,
            pageCount = pageCount,
            currentPage = startPage,
            initialScrollPage = startPage,
            highlights = latestHighlights,
            documentNotes = latestDocumentNotes,
            savedSignatures = latestSavedSignatures,
            placedSignatures = latestPlacedSignatures
        )
        val prefs = latestPrefs ?: return base
        defaultsApplied = true
        return applyPreferencesToReady(base, prefs)
    }

    private fun observeDocumentAnnotations() {
        val repo = pdfAnnotationsRepository ?: return
        viewModelScope.launch {
            repo.observeHighlights(uriString).collectLatest { list ->
                latestHighlights = list
                _uiState.update { state ->
                    (state as? PdfReaderUiState.Ready)?.copy(highlights = list) ?: state
                }
            }
        }
        viewModelScope.launch {
            repo.observeDocumentNotes(uriString).collectLatest { list ->
                latestDocumentNotes = list
                _uiState.update { state ->
                    (state as? PdfReaderUiState.Ready)?.copy(documentNotes = list) ?: state
                }
            }
        }
        viewModelScope.launch {
            repo.observeSavedSignatures().collectLatest { list ->
                latestSavedSignatures = list
                _uiState.update { state ->
                    (state as? PdfReaderUiState.Ready)?.copy(savedSignatures = list) ?: state
                }
            }
        }
        viewModelScope.launch {
            repo.observePlacedSignatures(uriString).collectLatest { list ->
                latestPlacedSignatures = list
                _uiState.update { state ->
                    (state as? PdfReaderUiState.Ready)?.copy(placedSignatures = list) ?: state
                }
            }
        }
    }

    fun openDocument() {
        viewModelScope.launch {
            _uiState.value = PdfReaderUiState.Loading
            session?.closeSafely()
            session = null
            pageWordsCache.clear()
            pageLinksCache.clear()

            val doc = pdfRepository.getPdfByUri(uriString)
            val title = doc?.displayName ?: Uri.parse(uriString).lastPathSegment ?: "Document.pdf"

            when (val result = pdfRepository.openReaderSession(uriString, passwordChars = null)) {
                is OpenPdfResult.Opened -> {
                    val activeSession = result.session
                    session = activeSession
                    val startPage = if (rememberPosition) {
                        (doc?.lastReadPage ?: 0).coerceIn(0, (activeSession.pageCount - 1).coerceAtLeast(0))
                    } else 0
                    _uiState.value = buildInitialReadyState(
                        title = title,
                        pageCount = activeSession.pageCount,
                        startPage = startPage
                    )
                }

                is OpenPdfResult.PasswordRequired -> {
                    _uiState.value = PdfReaderUiState.PasswordRequired(
                        title = title,
                        errorMessage = result.errorMessage
                    )
                }

                is OpenPdfResult.Failure -> {
                    _uiState.value = PdfReaderUiState.Error(result.message)
                }
            }
        }
    }

    fun reloadDocument() {
        val current = _uiState.value as? PdfReaderUiState.Ready ?: return
        if (current.isReloading) return

        viewModelScope.launch {
            _uiState.update { (it as? PdfReaderUiState.Ready)?.copy(isReloading = true) ?: it }
            val savedPage = current.currentPage
            val savedZoom = current.zoomScale
            val savedFit = current.fitMode
            val savedNight = current.nightMode
            val savedTextMode = current.isTextMode

            pdfRepository.evictDocumentCache(uriString)
            val refreshedMeta = pdfRepository.refreshDocumentMetadata(uriString)
            pageWordsCache.clear()
            pageLinksCache.clear()

            session?.closeSafely()
            session = null

            val passCopy = activePasswordChars?.copyOf()
            val result = pdfRepository.openReaderSession(uriString, passCopy)
            passCopy?.fill('\u0000')

            when (result) {
                is OpenPdfResult.Opened -> {
                    val activeSession = result.session
                    session = activeSession
                    val clampedPage = savedPage.coerceIn(0, (activeSession.pageCount - 1).coerceAtLeast(0))
                    _uiState.update { state ->
                        val base = (state as? PdfReaderUiState.Ready) ?: current
                        base.copy(
                            title = refreshedMeta?.displayName ?: base.title,
                            pageCount = activeSession.pageCount,
                            currentPage = clampedPage,
                            initialScrollPage = clampedPage,
                            zoomScale = savedZoom,
                            fitMode = savedFit,
                            nightMode = savedNight,
                            isTextMode = savedTextMode,
                            isReloading = false,
                            reloadRevision = base.reloadRevision + 1,
                            activeSelection = null,
                            activePageText = null,
                            fileProperties = null,
                            statusMessage = "PDF reloaded."
                        )
                    }
                    _pageJumpEvents.tryEmit(clampedPage)
                }

                is OpenPdfResult.PasswordRequired -> {
                    _uiState.value = PdfReaderUiState.PasswordRequired(
                        title = current.title,
                        errorMessage = result.errorMessage
                    )
                }

                is OpenPdfResult.Failure -> {
                    _uiState.update {
                        (it as? PdfReaderUiState.Ready)?.copy(
                            isReloading = false,
                            statusMessage = "Reload failed: ${result.message}"
                        ) ?: PdfReaderUiState.Error(result.message)
                    }
                }
            }
        }
    }

    fun submitPassword(password: String) {
        val current = _uiState.value as? PdfReaderUiState.PasswordRequired ?: return
        if (current.isValidating) return
        if (password.isEmpty()) {
            _uiState.value = current.copy(errorMessage = "Please enter the PDF password.")
            return
        }

        viewModelScope.launch {
            _uiState.value = current.copy(isValidating = true, errorMessage = null)
            val doc = pdfRepository.getPdfByUri(uriString)
            val chars = password.toCharArray()
            activePasswordChars?.fill('\u0000')
            activePasswordChars = chars.copyOf()
            val result = pdfRepository.openReaderSession(uriString, chars)
            chars.fill('\u0000')

            when (result) {
                is OpenPdfResult.Opened -> {
                    val activeSession = result.session
                    session = activeSession
                    val lastPage = if (rememberPosition) {
                        (doc?.lastReadPage ?: 0).coerceIn(0, (activeSession.pageCount - 1).coerceAtLeast(0))
                    } else 0
                    _uiState.value = buildInitialReadyState(
                        title = current.title,
                        pageCount = activeSession.pageCount,
                        startPage = lastPage
                    )
                }

                is OpenPdfResult.PasswordRequired -> {
                    activePasswordChars?.fill('\u0000')
                    activePasswordChars = null
                    _uiState.value = current.copy(
                        isValidating = false,
                        errorMessage = result.errorMessage ?: "Incorrect password. Please try again."
                    )
                }

                is OpenPdfResult.Failure -> {
                    _uiState.value = PdfReaderUiState.Error(result.message)
                }
            }
        }
    }

    suspend fun getPageAspectRatio(pageIndex: Int): Float {
        return session?.getPageAspectRatio(pageIndex) ?: 0.707f
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? {
        return session?.renderPage(pageIndex, targetWidthPx)
    }

    suspend fun getPageLinks(pageIndex: Int): List<PdfLinkAnnotationItem> {
        pageLinksCache[pageIndex]?.let { return it }
        val loaded = session?.getPageLinks(pageIndex).orEmpty()
        pageLinksCache[pageIndex] = loaded
        return loaded
    }

    suspend fun getPageTextForTextMode(pageIndex: Int, allowOcrFallback: Boolean): PdfPageTextContent {
        return session?.getPageTextContent(pageIndex, allowOcrFallback)
            ?: PdfPageTextContent(pageIndex, "", emptyList())
    }

    fun onCurrentPageChanged(pageIndex: Int) {
        val current = _uiState.value as? PdfReaderUiState.Ready ?: return
        val clamped = pageIndex.coerceIn(0, (current.pageCount - 1).coerceAtLeast(0))
        if (current.currentPage != clamped) {
            _uiState.update { state ->
                (state as? PdfReaderUiState.Ready)?.copy(currentPage = clamped) ?: state
            }
            if (rememberPosition) {
                viewModelScope.launch {
                    pdfRepository.updateReadingPosition(uriString, clamped)
                }
            }
        }
    }

    fun setZoomScale(scale: Float) {
        val clamped = scale.coerceIn(1f, 5f)
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(zoomScale = clamped) ?: state
        }
    }

    fun zoomIn() {
        val current = _uiState.value as? PdfReaderUiState.Ready ?: return
        setZoomScale(current.zoomScale + 0.5f)
    }

    fun zoomOut() {
        val current = _uiState.value as? PdfReaderUiState.Ready ?: return
        setZoomScale(current.zoomScale - 0.5f)
    }

    fun toggleFitMode() {
        _uiState.update { state ->
            val ready = state as? PdfReaderUiState.Ready ?: return@update state
            val next = if (ready.fitMode == PdfFitMode.FIT_WIDTH) PdfFitMode.FIT_PAGE else PdfFitMode.FIT_WIDTH
            ready.copy(fitMode = next, zoomScale = 1f)
        }
    }

    fun toggleNightMode() {
        _uiState.update { state ->
            val ready = state as? PdfReaderUiState.Ready ?: return@update state
            ready.copy(nightMode = !ready.nightMode)
        }
    }

    fun toggleTextMode() {
        _uiState.update { state ->
            val ready = state as? PdfReaderUiState.Ready ?: return@update state
            ready.copy(
                isTextMode = !ready.isTextMode,
                activeSelection = null,
                initialScrollPage = ready.currentPage
            )
        }
    }

    fun updateTextModeFontSize(sizeSp: Int) {
        val clamped = sizeSp.coerceIn(13, 26)
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(textModeFontSizeSp = clamped) ?: state
        }
        viewModelScope.launch {
            preferencesRepository?.setPdfTextModeFontSizeSp(clamped)
        }
    }

    fun jumpToPage(pageIndex: Int) {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        if (ready.pageCount <= 0) return
        val target = pageIndex.coerceIn(0, ready.pageCount - 1)
        onCurrentPageChanged(target)
        _pageJumpEvents.tryEmit(target)
    }

    fun pageUp() {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        if (ready.currentPage > 0) jumpToPage(ready.currentPage - 1)
    }

    fun pageDown() {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        if (ready.currentPage < ready.pageCount - 1) jumpToPage(ready.currentPage + 1)
    }

    // --- Tools Sheets (TOC, Page Text, Highlights, Notes, Properties, Signatures) ---

    fun openToolsSheet(type: PdfToolsSheetType) {
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(
                activeSheet = type,
                activeSelection = null
            ) ?: state
        }
        when (type) {
            PdfToolsSheetType.TOC -> loadOutline()
            PdfToolsSheetType.PAGE_TEXT -> {
                val page = (_uiState.value as? PdfReaderUiState.Ready)?.currentPage ?: 0
                loadPageText(page, allowOcrFallback = false)
            }
            PdfToolsSheetType.PROPERTIES -> loadFileProperties()
            else -> Unit
        }
    }

    fun dismissToolsSheet() {
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(activeSheet = null) ?: state
        }
    }

    private fun loadOutline() {
        val current = _uiState.value as? PdfReaderUiState.Ready ?: return
        if (current.outlineNodes.isNotEmpty()) return
        viewModelScope.launch {
            _uiState.update { (it as? PdfReaderUiState.Ready)?.copy(isLoadingOutline = true) ?: it }
            val outline = session?.getOutline().orEmpty()
            _uiState.update { state ->
                (state as? PdfReaderUiState.Ready)?.copy(
                    outlineNodes = outline,
                    isLoadingOutline = false
                ) ?: state
            }
        }
    }

    fun loadPageText(pageIndex: Int, allowOcrFallback: Boolean) {
        viewModelScope.launch {
            _uiState.update { (it as? PdfReaderUiState.Ready)?.copy(isLoadingPageText = true) ?: it }
            val content = session?.getPageTextContent(pageIndex, allowOcrFallback)
            _uiState.update { state ->
                (state as? PdfReaderUiState.Ready)?.copy(
                    activePageText = content,
                    isLoadingPageText = false
                ) ?: state
            }
        }
    }

    private fun loadFileProperties() {
        val current = _uiState.value as? PdfReaderUiState.Ready ?: return
        viewModelScope.launch {
            _uiState.update { (it as? PdfReaderUiState.Ready)?.copy(isLoadingProperties = true) ?: it }
            val docEntity = pdfRepository.getPdfByUri(uriString)
            val onlineCached = pdfNetworkRepository?.getCachedByLocalUri(uriString)
            val props = session?.getFileProperties(
                displayName = docEntity?.displayName ?: current.title,
                sizeBytes = docEntity?.sizeBytes ?: 0L,
                uriString = uriString,
                isEncrypted = docEntity?.isEncrypted ?: (session?.isEncryptedSession == true),
                sourceUrl = onlineCached?.url
            )
            _uiState.update { state ->
                (state as? PdfReaderUiState.Ready)?.copy(
                    fileProperties = props,
                    isLoadingProperties = false
                ) ?: state
            }
        }
    }

    // --- Feature 4: Text Selection + Contextual Toolbar ---

    fun startWordSelectionAt(pageIndex: Int, normX: Float, normY: Float) {
        viewModelScope.launch {
            val words = getWordsForPage(pageIndex)
            if (words.isEmpty()) {
                _uiState.update { state ->
                    (state as? PdfReaderUiState.Ready)?.copy(
                        statusMessage = "No selectable text found at this spot (try Page Text → Offline OCR)."
                    ) ?: state
                }
                return@launch
            }
            val wordIdx = PdfDocumentInspectorHelper.findNearestWordIndex(words, normX, normY) ?: return@launch
            val selection = PdfDocumentInspectorHelper.buildSelectionFromWordIndices(
                words = words,
                pageIndex = pageIndex,
                rawStartIdx = wordIdx,
                rawEndIdx = wordIdx
            )
            _uiState.update { state ->
                (state as? PdfReaderUiState.Ready)?.copy(activeSelection = selection) ?: state
            }
        }
    }

    fun updateSelectionStartHandle(pageIndex: Int, normX: Float, normY: Float) {
        val currentSel = (_uiState.value as? PdfReaderUiState.Ready)?.activeSelection ?: return
        if (currentSel.pageIndex != pageIndex) return
        val words = pageWordsCache[pageIndex] ?: return
        val newStart = PdfDocumentInspectorHelper.findNearestWordIndex(words, normX, normY, maxRadius = 0.25f) ?: return
        val updated = PdfDocumentInspectorHelper.buildSelectionFromWordIndices(
            words = words,
            pageIndex = pageIndex,
            rawStartIdx = newStart,
            rawEndIdx = currentSel.endWordIndex
        ) ?: return
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(activeSelection = updated) ?: state
        }
    }

    fun updateSelectionEndHandle(pageIndex: Int, normX: Float, normY: Float) {
        val currentSel = (_uiState.value as? PdfReaderUiState.Ready)?.activeSelection ?: return
        if (currentSel.pageIndex != pageIndex) return
        val words = pageWordsCache[pageIndex] ?: return
        val newEnd = PdfDocumentInspectorHelper.findNearestWordIndex(words, normX, normY, maxRadius = 0.25f) ?: return
        val updated = PdfDocumentInspectorHelper.buildSelectionFromWordIndices(
            words = words,
            pageIndex = pageIndex,
            rawStartIdx = currentSel.startWordIndex,
            rawEndIdx = newEnd
        ) ?: return
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(activeSelection = updated) ?: state
        }
    }

    fun clearSelection() {
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(activeSelection = null) ?: state
        }
    }

    suspend fun getPageWordsForPlacement(pageIndex: Int): List<PdfSelectableWord> {
        return getWordsForPage(pageIndex)
    }

    private suspend fun getWordsForPage(pageIndex: Int): List<PdfSelectableWord> {
        pageWordsCache[pageIndex]?.let { return it }
        val textContent = session?.getPageTextContent(pageIndex, allowOcrFallback = false) ?: return emptyList()
        pageWordsCache[pageIndex] = textContent.words
        return textContent.words
    }

    // --- Feature 3: Highlights ---

    fun highlightActiveSelection(color: HighlightColorOption) {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        val sel = ready.activeSelection ?: return
        val repo = pdfAnnotationsRepository ?: return
        viewModelScope.launch {
            repo.addHighlight(
                documentUri = uriString,
                pageIndex = sel.pageIndex,
                selectedText = sel.selectedText,
                color = color,
                rects = sel.mergedRects
            )
            preferencesRepository?.setPdfDefaultHighlightColor(color.key)
            _uiState.update { state ->
                (state as? PdfReaderUiState.Ready)?.copy(
                    activeSelection = null,
                    statusMessage = "Highlighted (${color.label})."
                ) ?: state
            }
        }
    }

    fun changeHighlightColor(id: Long, color: HighlightColorOption) {
        val repo = pdfAnnotationsRepository ?: return
        viewModelScope.launch {
            repo.updateHighlightColor(id, color)
        }
    }

    fun deleteHighlight(id: Long) {
        val repo = pdfAnnotationsRepository ?: return
        viewModelScope.launch {
            repo.deleteHighlight(id)
        }
    }

    // --- Feature 4 Translate ---

    fun openTranslateForSelection() {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        val selText = ready.activeSelection?.selectedText?.trim().orEmpty()
        if (selText.isEmpty()) return
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(
                activeSelection = null,
                translationState = TranslationUiState(
                    isOpen = true,
                    sourceText = selText,
                    sourceLanguage = ready.translationState.sourceLanguage,
                    targetLanguage = ready.translationState.targetLanguage,
                    isTranslating = true,
                    outcome = null
                )
            ) ?: state
        }
        performTranslation()
    }

    fun setTranslationSourceLanguage(lang: TranslationLanguage) {
        _uiState.update { state ->
            val ready = state as? PdfReaderUiState.Ready ?: return@update state
            ready.copy(translationState = ready.translationState.copy(sourceLanguage = lang))
        }
        performTranslation()
    }

    fun setTranslationTargetLanguage(lang: TranslationLanguage) {
        _uiState.update { state ->
            val ready = state as? PdfReaderUiState.Ready ?: return@update state
            ready.copy(translationState = ready.translationState.copy(targetLanguage = lang))
        }
        performTranslation()
    }

    fun performTranslation() {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        val ts = ready.translationState
        val netRepo = pdfNetworkRepository ?: return

        translateJob?.cancel()
        translateJob = viewModelScope.launch {
            _uiState.update { state ->
                val r = state as? PdfReaderUiState.Ready ?: return@update state
                r.copy(translationState = r.translationState.copy(isTranslating = true))
            }
            val result = netRepo.translateText(
                text = ts.sourceText,
                sourceLangCode = ts.sourceLanguage.code,
                targetLangCode = ts.targetLanguage.code
            )
            _uiState.update { state ->
                val r = state as? PdfReaderUiState.Ready ?: return@update state
                r.copy(
                    translationState = r.translationState.copy(
                        isTranslating = false,
                        outcome = result
                    )
                )
            }
        }
    }

    fun dismissTranslateDialog() {
        translateJob?.cancel()
        _uiState.update { state ->
            val r = state as? PdfReaderUiState.Ready ?: return@update state
            r.copy(translationState = r.translationState.copy(isOpen = false, isTranslating = false))
        }
    }

    // --- Feature 8: Document-Scoped PDF Notes ---

    fun openAddNoteFromSelection() {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        val sel = ready.activeSelection ?: return
        val firstRect = sel.mergedRects.firstOrNull()
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(
                activeSelection = null,
                noteEditorState = NoteEditorDialogState(
                    isOpen = true,
                    existingNote = null,
                    pageIndex = sel.pageIndex,
                    anchorText = sel.selectedText,
                    normX = firstRect?.right?.coerceIn(0.1f, 0.9f) ?: 0.85f,
                    normY = firstRect?.top?.coerceIn(0.1f, 0.9f) ?: 0.2f
                )
            ) ?: state
        }
    }

    fun openAddNoteOnCurrentPage() {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(
                noteEditorState = NoteEditorDialogState(
                    isOpen = true,
                    existingNote = null,
                    pageIndex = ready.currentPage,
                    anchorText = "",
                    normX = 0.85f,
                    normY = 0.18f
                )
            ) ?: state
        }
    }

    fun openEditNote(note: PdfNoteEntity) {
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(
                noteEditorState = NoteEditorDialogState(
                    isOpen = true,
                    existingNote = note,
                    pageIndex = note.pageIndex,
                    anchorText = note.anchorText,
                    normX = note.normX,
                    normY = note.normY
                )
            ) ?: state
        }
    }

    fun saveNoteFromDialog(title: String, content: String) {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        val editor = ready.noteEditorState
        val repo = pdfAnnotationsRepository ?: return
        viewModelScope.launch {
            repo.saveDocumentNote(
                id = editor.existingNote?.id ?: 0L,
                documentUri = uriString,
                pageIndex = editor.pageIndex,
                anchorText = editor.anchorText,
                normX = editor.normX,
                normY = editor.normY,
                title = title,
                content = content,
                createdAt = editor.existingNote?.createdAt ?: System.currentTimeMillis()
            )
            _uiState.update { state ->
                (state as? PdfReaderUiState.Ready)?.copy(
                    noteEditorState = NoteEditorDialogState(),
                    statusMessage = "Note saved."
                ) ?: state
            }
        }
    }

    fun deleteDocumentNote(id: Long) {
        val repo = pdfAnnotationsRepository ?: return
        viewModelScope.launch {
            repo.deleteDocumentNote(id)
            _uiState.update { state ->
                (state as? PdfReaderUiState.Ready)?.copy(
                    noteEditorState = NoteEditorDialogState(),
                    statusMessage = "Note deleted."
                ) ?: state
            }
        }
    }

    fun previewNoteMarker(note: PdfNoteEntity) {
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(
                activeSelection = null,
                activePreviewNote = note
            ) ?: state
        }
    }

    fun dismissNotePreview() {
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(activePreviewNote = null) ?: state
        }
    }

    fun openCustomizeToolbar() {
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(isCustomizeToolbarOpen = true) ?: state
        }
    }

    fun dismissCustomizeToolbar() {
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(isCustomizeToolbarOpen = false) ?: state
        }
    }

    fun toggleToolbarActionPin(action: PdfTopDockAction) {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        val current = ready.pinnedTopActions.toMutableList()
        if (action.id in current) {
            current.removeAll { it == action.id }
        } else if (current.size < PdfTopDockAction.MAX_PINNED_ACTIONS) {
            current.add(action.id)
        }
        val sanitized = PdfTopDockAction.sanitizePinnedIds(current)
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(pinnedTopActions = sanitized) ?: state
        }
        viewModelScope.launch {
            preferencesRepository?.setPdfTopDockPinnedActions(sanitized)
        }
    }

    fun moveToolbarAction(fromIndex: Int, toIndex: Int) {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        val current = ready.pinnedTopActions.toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val item = current.removeAt(fromIndex)
        current.add(toIndex, item)
        val sanitized = PdfTopDockAction.sanitizePinnedIds(current)
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(pinnedTopActions = sanitized) ?: state
        }
        viewModelScope.launch {
            preferencesRepository?.setPdfTopDockPinnedActions(sanitized)
        }
    }

    fun restoreDefaultToolbarActions() {
        val defaults = PdfTopDockAction.DEFAULT_PINNED_IDS
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(pinnedTopActions = defaults) ?: state
        }
        viewModelScope.launch {
            preferencesRepository?.setPdfTopDockPinnedActions(defaults)
        }
    }

    fun executeTopDockAction(action: PdfTopDockAction) {
        when (action) {
            PdfTopDockAction.ZOOM_OUT -> zoomOut()
            PdfTopDockAction.ZOOM_IN -> zoomIn()
            PdfTopDockAction.TOC -> openToolsSheet(PdfToolsSheetType.TOC)
            PdfTopDockAction.TEXT_MODE -> toggleTextMode()
            PdfTopDockAction.NIGHT_MODE -> toggleNightMode()
            PdfTopDockAction.FIT_MODE -> toggleFitMode()
            PdfTopDockAction.PAGE_TEXT -> openToolsSheet(PdfToolsSheetType.PAGE_TEXT)
            PdfTopDockAction.HIGHLIGHTS -> openToolsSheet(PdfToolsSheetType.HIGHLIGHTS)
            PdfTopDockAction.NOTES -> openToolsSheet(PdfToolsSheetType.NOTES)
            PdfTopDockAction.SIGNATURE -> openToolsSheet(PdfToolsSheetType.SIGNATURES)
            PdfTopDockAction.PROPERTIES -> openToolsSheet(PdfToolsSheetType.PROPERTIES)
            PdfTopDockAction.RELOAD -> reloadDocument()
        }
    }

    fun dismissNoteEditorDialog() {
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(
                noteEditorState = NoteEditorDialogState()
            ) ?: state
        }
    }

    // --- Feature 7: Add Signature ---

    fun startPlacingNewSignature(
        strokes: List<SignatureStroke>,
        colorArgb: Int,
        saveForReuse: Boolean,
        label: String
    ) {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        viewModelScope.launch {
            val savedId = if (saveForReuse && pdfAnnotationsRepository != null) {
                pdfAnnotationsRepository.saveSignatureTemplate(label, strokes, colorArgb)
            } else null

            _uiState.update { state ->
                (state as? PdfReaderUiState.Ready)?.copy(
                    activeSheet = null,
                    draftSignature = DraftSignatureState(
                        pageIndex = ready.currentPage,
                        signatureId = savedId,
                        strokes = strokes,
                        strokeColorArgb = colorArgb
                    )
                ) ?: state
            }
        }
    }

    fun startPlacingSavedSignature(saved: SavedSignatureItem) {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(
                activeSheet = null,
                draftSignature = DraftSignatureState(
                    pageIndex = ready.currentPage,
                    signatureId = saved.id,
                    strokes = saved.strokes,
                    strokeColorArgb = saved.strokeColorArgb
                )
            ) ?: state
        }
    }

    fun applyDraftSignature(normX: Float, normY: Float, normW: Float, normH: Float) {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        val draft = ready.draftSignature ?: return
        val repo = pdfAnnotationsRepository ?: return

        viewModelScope.launch {
            repo.placeSignatureOnPage(
                documentUri = uriString,
                pageIndex = draft.pageIndex,
                signatureId = draft.signatureId,
                strokes = draft.strokes,
                strokeColorArgb = draft.strokeColorArgb,
                normX = normX,
                normY = normY,
                normWidth = normW,
                normHeight = normH
            )
            _uiState.update { state ->
                (state as? PdfReaderUiState.Ready)?.copy(
                    draftSignature = null,
                    statusMessage = "Signature applied to Page ${draft.pageIndex + 1}."
                ) ?: state
            }
        }
    }

    fun cancelDraftSignature() {
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(draftSignature = null) ?: state
        }
    }

    fun deleteSavedSignature(id: Long) {
        val repo = pdfAnnotationsRepository ?: return
        viewModelScope.launch { repo.deleteSignatureTemplate(id) }
    }

    fun deletePlacedSignature(id: Long) {
        val repo = pdfAnnotationsRepository ?: return
        viewModelScope.launch { repo.deletePlacedSignature(id) }
    }

    fun exportSignedPdfCopy() {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        val repo = pdfAnnotationsRepository ?: return
        if (ready.placedSignatures.isEmpty()) return

        viewModelScope.launch {
            val res = repo.exportSignedPdfCopy(
                documentUri = uriString,
                placedSignatures = ready.placedSignatures,
                displayName = ready.title
            )
            res.onSuccess { exportedFile ->
                pdfRepository.registerPickedPdf(Uri.fromFile(exportedFile))
                _uiState.update { state ->
                    (state as? PdfReaderUiState.Ready)?.copy(
                        activeSheet = null,
                        statusMessage = "Signed PDF saved to library: ${exportedFile.name}"
                    ) ?: state
                }
            }.onFailure { err ->
                _uiState.update { state ->
                    (state as? PdfReaderUiState.Ready)?.copy(
                        statusMessage = err.message ?: "Could not export signed PDF copy."
                    ) ?: state
                }
            }
        }
    }

    fun showStatusMessage(msg: String) {
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(statusMessage = msg) ?: state
        }
    }

    fun clearStatusMessage() {
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(statusMessage = null) ?: state
        }
    }

    // --- Existing Word Search ---

    fun toggleSearchPanel() {
        _uiState.update { state ->
            val ready = state as? PdfReaderUiState.Ready ?: return@update state
            val nextOpen = !ready.isSearchPanelOpen
            if (!nextOpen) {
                searchJob?.cancel()
                ready.copy(isSearchPanelOpen = false, isSearchingText = false)
            } else {
                ready.copy(isSearchPanelOpen = true)
            }
        }
    }

    fun closeSearchPanel() {
        searchJob?.cancel()
        _uiState.update { state ->
            val ready = state as? PdfReaderUiState.Ready ?: return@update state
            ready.copy(
                isSearchPanelOpen = false,
                isSearchingText = false,
                searchQuery = "",
                searchMatches = emptyList(),
                activeMatchIndex = -1,
                hasSearched = false
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { state ->
            val ready = state as? PdfReaderUiState.Ready ?: return@update state
            ready.copy(
                searchQuery = query,
                hasSearched = if (query.isBlank()) false else ready.hasSearched,
                searchMatches = if (query.isBlank()) emptyList() else ready.searchMatches,
                activeMatchIndex = if (query.isBlank()) -1 else ready.activeMatchIndex
            )
        }
    }

    fun submitWordSearch() {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        val query = ready.searchQuery.trim()
        if (query.isEmpty()) {
            _uiState.update { state ->
                (state as? PdfReaderUiState.Ready)?.copy(
                    searchMatches = emptyList(),
                    activeMatchIndex = -1,
                    hasSearched = false,
                    isSearchingText = false
                ) ?: state
            }
            return
        }

        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update { state ->
                (state as? PdfReaderUiState.Ready)?.copy(
                    isSearchingText = true,
                    hasSearched = false
                ) ?: state
            }
            val matches = session?.searchWord(query).orEmpty()
            val firstMatchIdx = if (matches.isEmpty()) {
                -1
            } else {
                val fromCurrent = matches.indexOfFirst { it.pageIndex >= ready.currentPage }
                if (fromCurrent >= 0) fromCurrent else 0
            }

            _uiState.update { state ->
                (state as? PdfReaderUiState.Ready)?.copy(
                    isSearchingText = false,
                    searchMatches = matches,
                    activeMatchIndex = firstMatchIdx,
                    hasSearched = true
                ) ?: state
            }

            if (firstMatchIdx >= 0) {
                jumpToPage(matches[firstMatchIdx].pageIndex)
            }
        }
    }

    fun nextSearchMatch() {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        if (ready.searchMatches.isEmpty()) return
        val nextIdx = (ready.activeMatchIndex + 1) % ready.searchMatches.size
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(activeMatchIndex = nextIdx) ?: state
        }
        jumpToPage(ready.searchMatches[nextIdx].pageIndex)
    }

    fun previousSearchMatch() {
        val ready = _uiState.value as? PdfReaderUiState.Ready ?: return
        if (ready.searchMatches.isEmpty()) return
        val prevIdx = if (ready.activeMatchIndex <= 0) ready.searchMatches.lastIndex else ready.activeMatchIndex - 1
        _uiState.update { state ->
            (state as? PdfReaderUiState.Ready)?.copy(activeMatchIndex = prevIdx) ?: state
        }
        jumpToPage(ready.searchMatches[prevIdx].pageIndex)
    }

    override fun onCleared() {
        super.onCleared()
        searchJob?.cancel()
        translateJob?.cancel()
        activePasswordChars?.fill('\u0000')
        activePasswordChars = null
        session?.close()
        session = null
    }

    class Factory(
        private val uriString: String,
        private val pdfRepository: PdfRepository,
        private val pdfAnnotationsRepository: PdfAnnotationsRepository? = null,
        private val pdfNetworkRepository: PdfNetworkRepository? = null,
        private val preferencesRepository: PreferencesRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PdfReaderViewModel(
                uriString = uriString,
                pdfRepository = pdfRepository,
                pdfAnnotationsRepository = pdfAnnotationsRepository,
                pdfNetworkRepository = pdfNetworkRepository,
                preferencesRepository = preferencesRepository
            ) as T
        }
    }
}
