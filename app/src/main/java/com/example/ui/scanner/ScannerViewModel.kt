package com.example.ui.scanner

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.db.NoteEntity
import com.example.data.db.ScannedDocumentEntity
import com.example.data.notes.NotesRepository
import com.example.data.ocr.OcrModelManager
import com.example.data.ocr.OcrOutcome
import com.example.data.preferences.OcrLanguage
import com.example.data.preferences.PreferencesRepository
import com.example.data.preferences.UserPreferences
import com.example.data.scanner.DocumentFilter
import com.example.data.scanner.DocumentImageProcessor
import com.example.data.scanner.DocumentQuad
import com.example.data.scanner.PdfCompressionResult
import com.example.data.scanner.PdfCreationOptions
import com.example.data.scanner.PdfGenerationProgress
import com.example.data.scanner.PdfQualityPreset
import com.example.data.scanner.ScannedPage
import com.example.data.scanner.ScannerRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class ScannerUiState(
    val recentScannedDocs: List<ScannedDocumentEntity> = emptyList(),
    val pages: List<ScannedPage> = emptyList(),
    val selectedPageIndex: Int = 0,
    val documentTitle: String = "",
    val pdfOptions: PdfCreationOptions = PdfCreationOptions(),
    val isBusy: Boolean = false,
    val progress: PdfGenerationProgress? = null,
    val exportedDocument: ScannedDocumentEntity? = null,
    val compressionResult: PdfCompressionResult? = null,
    val ocrResultText: String? = null,
    val ocrSourceLabel: String = "",
    val ocrMissingModelLanguage: OcrLanguage? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val defaultOcrLanguage: OcrLanguage = OcrLanguage.AUTO
) {
    val selectedPage: ScannedPage?
        get() = pages.getOrNull(selectedPageIndex)
}

class ScannerViewModel(
    private val scannerRepository: ScannerRepository,
    private val notesRepository: NotesRepository? = null,
    private val ocrModelManager: OcrModelManager? = null,
    private val preferencesRepository: PreferencesRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ScannerUiState(documentTitle = scannerRepository.createDefaultDocumentName())
    )
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            scannerRepository.observeScannedDocuments().collectLatest { docs ->
                _uiState.update { it.copy(recentScannedDocs = docs) }
            }
        }
        preferencesRepository?.let { repo ->
            viewModelScope.launch {
                repo.userPreferences.collectLatest { prefs: UserPreferences ->
                    _uiState.update {
                        it.copy(
                            defaultOcrLanguage = prefs.defaultOcrLanguage,
                            pdfOptions = it.pdfOptions.copy(ocrLanguage = prefs.defaultOcrLanguage)
                        )
                    }
                }
            }
        }
    }

    fun startNewSession(clearExistingPages: Boolean = true) {
        val currentPages = _uiState.value.pages
        if (clearExistingPages && currentPages.isNotEmpty()) {
            scannerRepository.cleanupWorkspaceFiles(currentPages)
        }
        _uiState.update {
            it.copy(
                pages = if (clearExistingPages) emptyList() else it.pages,
                selectedPageIndex = if (clearExistingPages) 0 else it.selectedPageIndex,
                documentTitle = scannerRepository.createDefaultDocumentName(),
                exportedDocument = null,
                compressionResult = null,
                ocrResultText = null,
                ocrMissingModelLanguage = null,
                errorMessage = null
            )
        }
    }

    fun createWorkspaceCaptureFile(): File = scannerRepository.createWorkspaceFile("cam")

    fun addCameraCaptureFile(
        file: File,
        initialQuad: DocumentQuad? = null,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val page = withContext(Dispatchers.IO) {
                val bmp = DocumentImageProcessor.decodeSampledBitmapFromFile(file.absolutePath, 640)
                val aspect = if (bmp != null && bmp.height > 0) {
                    bmp.width.toFloat() / bmp.height.toFloat()
                } else 0.75f
                val detected = try {
                    when {
                        initialQuad != null && initialQuad.isDetectedPaper -> initialQuad
                        bmp != null -> DocumentImageProcessor.detectDocumentQuad(bmp)
                        else -> DocumentQuad.DEFAULT_INSET
                    }
                } finally {
                    if (bmp != null && !bmp.isRecycled) bmp.recycle()
                }
                ScannedPage(
                    sourceFilePath = file.absolutePath,
                    quad = detected,
                    rotationDegrees = 0,
                    filter = DocumentFilter.AUTO_ENHANCE,
                    aspectRatio = aspect
                )
            }
            _uiState.update { state ->
                val nextPages = state.pages + page
                state.copy(
                    pages = nextPages,
                    selectedPageIndex = nextPages.lastIndex,
                    documentTitle = state.documentTitle.ifBlank { scannerRepository.createDefaultDocumentName() },
                    exportedDocument = null
                )
            }
            onComplete()
        }
    }

    fun addGalleryImages(uris: List<Uri>, onImported: (Int) -> Unit = {}) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    progress = PdfGenerationProgress(0, uris.size, "Importing ${uris.size} image(s)…"),
                    errorMessage = null
                )
            }
            val importedPages = mutableListOf<ScannedPage>()
            var failCount = 0
            uris.forEachIndexed { idx, uri ->
                _uiState.update {
                    it.copy(
                        progress = PdfGenerationProgress(
                            idx + 1,
                            uris.size,
                            "Preparing image ${idx + 1} of ${uris.size}…"
                        )
                    )
                }
                scannerRepository.importImageUriToPage(uri)
                    .onSuccess { importedPages += it }
                    .onFailure { failCount++ }
            }
            _uiState.update { state ->
                val merged = state.pages + importedPages
                val newSel = if (importedPages.isNotEmpty() && state.pages.isEmpty()) {
                    0
                } else if (importedPages.isNotEmpty()) {
                    merged.lastIndex
                } else {
                    state.selectedPageIndex
                }
                state.copy(
                    pages = merged,
                    selectedPageIndex = newSel.coerceIn(0, (merged.lastIndex).coerceAtLeast(0)),
                    documentTitle = state.documentTitle.ifBlank { scannerRepository.createDefaultDocumentName() },
                    isBusy = false,
                    progress = null,
                    exportedDocument = null,
                    statusMessage = when {
                        importedPages.isNotEmpty() && failCount > 0 ->
                            "Imported ${importedPages.size} image(s); $failCount could not be read."
                        importedPages.isNotEmpty() ->
                            "Added ${importedPages.size} page(s)."
                        else -> null
                    },
                    errorMessage = if (importedPages.isEmpty()) {
                        "Unable to import the selected image(s)."
                    } else null
                )
            }
            onImported(importedPages.size)
        }
    }

    fun importExistingPdf(uri: Uri, onImported: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val displayName = scannerRepository.resolveDisplayName(uri)
            _uiState.update {
                it.copy(
                    isBusy = true,
                    progress = PdfGenerationProgress(1, 1, "Importing pages from $displayName…"),
                    errorMessage = null
                )
            }
            scannerRepository.importExistingPdfPages(uri)
                .onSuccess { pdfPages ->
                    _uiState.update { state ->
                        val merged = state.pages + pdfPages
                        val suggestedTitle = if (state.pages.isEmpty()) {
                            "${displayName.removeSuffix(".pdf")}_scan.pdf"
                        } else state.documentTitle
                        state.copy(
                            pages = merged,
                            selectedPageIndex = if (state.pages.isEmpty()) 0 else merged.lastIndex,
                            documentTitle = suggestedTitle,
                            isBusy = false,
                            progress = null,
                            exportedDocument = null,
                            statusMessage = "Imported ${pdfPages.size} page(s) from $displayName"
                        )
                    }
                    onImported(pdfPages.size)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            progress = null,
                            errorMessage = err.message ?: "Unable to import PDF pages."
                        )
                    }
                }
        }
    }

    fun selectPage(index: Int) {
        _uiState.update { state ->
            if (index in state.pages.indices) {
                state.copy(selectedPageIndex = index)
            } else state
        }
    }

    fun updatePageQuad(index: Int, quad: DocumentQuad) {
        _uiState.update { state ->
            val target = state.pages.getOrNull(index) ?: return@update state
            val updated = state.pages.toMutableList()
            updated[index] = target.copy(quad = quad, revision = target.revision + 1)
            state.copy(pages = updated)
        }
    }

    fun autoDetectPageQuad(index: Int) {
        val page = _uiState.value.pages.getOrNull(index) ?: return
        viewModelScope.launch {
            val detected = withContext(Dispatchers.IO) {
                val bmp = DocumentImageProcessor.decodeSampledBitmapFromFile(page.sourceFilePath, 420)
                    ?: return@withContext DocumentQuad.DEFAULT_INSET
                try {
                    DocumentImageProcessor.detectDocumentQuad(bmp)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
            updatePageQuad(index, detected)
            _uiState.update {
                it.copy(
                    statusMessage = if (detected.isDetectedPaper) {
                        "Document edges auto-detected."
                    } else {
                        "Applied default page margins. Drag corners to adjust."
                    }
                )
            }
        }
    }

    fun resetPageQuadFull(index: Int) {
        updatePageQuad(index, DocumentQuad.FULL)
    }

    fun rotatePage(index: Int, deltaDegrees: Int = 90) {
        _uiState.update { state ->
            val target = state.pages.getOrNull(index) ?: return@update state
            val nextRot = ((target.rotationDegrees + deltaDegrees) % 360 + 360) % 360
            val updated = state.pages.toMutableList()
            updated[index] = target.copy(rotationDegrees = nextRot, revision = target.revision + 1)
            state.copy(pages = updated)
        }
    }

    fun applyPageFilter(index: Int, filter: DocumentFilter, applyToAll: Boolean = false) {
        _uiState.update { state ->
            val updated = if (applyToAll) {
                state.pages.map { it.copy(filter = filter, revision = it.revision + 1) }
            } else {
                val target = state.pages.getOrNull(index) ?: return@update state
                state.pages.toMutableList().apply {
                    this[index] = target.copy(filter = filter, revision = target.revision + 1)
                }
            }
            state.copy(
                pages = updated,
                statusMessage = if (applyToAll) "Applied ${filter.label} to all pages." else null
            )
        }
    }

    fun movePage(fromIndex: Int, toIndex: Int) {
        _uiState.update { state ->
            if (fromIndex !in state.pages.indices || toIndex !in state.pages.indices || fromIndex == toIndex) {
                return@update state
            }
            val list = state.pages.toMutableList()
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            val newSelected = when (state.selectedPageIndex) {
                fromIndex -> toIndex
                in (minOf(fromIndex, toIndex)..maxOf(fromIndex, toIndex)) -> {
                    if (fromIndex < toIndex) state.selectedPageIndex - 1 else state.selectedPageIndex + 1
                }
                else -> state.selectedPageIndex
            }.coerceIn(0, list.lastIndex)
            state.copy(pages = list, selectedPageIndex = newSelected)
        }
    }

    fun duplicatePage(index: Int) {
        _uiState.update { state ->
            val target = state.pages.getOrNull(index) ?: return@update state
            val copy = target.copy(id = UUID.randomUUID().toString(), revision = target.revision + 1)
            val updated = state.pages.toMutableList().apply { add(index + 1, copy) }
            state.copy(
                pages = updated,
                selectedPageIndex = index + 1,
                statusMessage = "Duplicated page ${index + 1}."
            )
        }
    }

    fun deletePage(index: Int) {
        _uiState.update { state ->
            val target = state.pages.getOrNull(index) ?: return@update state
            val updated = state.pages.toMutableList().apply { removeAt(index) }
            val stillReferenced = updated.any { it.sourceFilePath == target.sourceFilePath }
            if (!stillReferenced) {
                runCatching { File(target.sourceFilePath).delete() }
            }
            val nextIndex = if (updated.isEmpty()) 0 else index.coerceIn(0, updated.lastIndex)
            state.copy(
                pages = updated,
                selectedPageIndex = nextIndex,
                statusMessage = "Removed page ${index + 1}."
            )
        }
    }

    fun clearAllPages() {
        val toClean = _uiState.value.pages
        scannerRepository.cleanupWorkspaceFiles(toClean)
        _uiState.update {
            it.copy(
                pages = emptyList(),
                selectedPageIndex = 0,
                exportedDocument = null,
                ocrResultText = null,
                statusMessage = "Cleared all scanned pages."
            )
        }
    }

    fun updateDocumentTitle(title: String) {
        _uiState.update { it.copy(documentTitle = title) }
    }

    fun updatePdfOptions(options: PdfCreationOptions) {
        _uiState.update { it.copy(pdfOptions = options) }
    }

    fun recognizeSelectedPageOcr(language: OcrLanguage = _uiState.value.pdfOptions.ocrLanguage) {
        val state = _uiState.value
        val idx = state.selectedPageIndex
        val page = state.pages.getOrNull(idx) ?: return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    progress = PdfGenerationProgress(1, 1, "Recognizing text on Page ${idx + 1}…"),
                    ocrMissingModelLanguage = null,
                    errorMessage = null
                )
            }
            when (val outcome = scannerRepository.recognizePageText(page, language)) {
                is OcrOutcome.Success -> {
                    _uiState.update { cur ->
                        val updated = cur.pages.toMutableList()
                        if (idx in updated.indices) {
                            updated[idx] = updated[idx].copy(recognizedText = outcome.text)
                        }
                        cur.copy(
                            pages = updated,
                            isBusy = false,
                            progress = null,
                            ocrResultText = outcome.text,
                            ocrSourceLabel = "Page ${idx + 1} (${outcome.detectedScript})"
                        )
                    }
                }
                is OcrOutcome.EmptyResult -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            progress = null,
                            statusMessage = "No readable text found on Page ${idx + 1}. Try B&W or Auto Enhance filter."
                        )
                    }
                }
                is OcrOutcome.MissingModel -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            progress = null,
                            ocrMissingModelLanguage = language,
                            errorMessage = "Offline OCR model (${outcome.requiredModel.displayName}) not downloaded yet."
                        )
                    }
                }
                is OcrOutcome.Error -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            progress = null,
                            errorMessage = outcome.message
                        )
                    }
                }
            }
        }
    }

    fun recognizeAllPagesOcr(language: OcrLanguage = _uiState.value.pdfOptions.ocrLanguage) {
        val pagesSnapshot = _uiState.value.pages
        if (pagesSnapshot.isEmpty()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    progress = PdfGenerationProgress(0, pagesSnapshot.size, "Starting OCR…"),
                    ocrMissingModelLanguage = null,
                    errorMessage = null
                )
            }
            val collected = StringBuilder()
            val updatedPages = pagesSnapshot.toMutableList()
            var missingOutcome: OcrOutcome.MissingModel? = null
            var errorOutcome: String? = null

            for (i in pagesSnapshot.indices) {
                _uiState.update {
                    it.copy(
                        progress = PdfGenerationProgress(
                            i + 1,
                            pagesSnapshot.size,
                            "Scanning text on Page ${i + 1} of ${pagesSnapshot.size}…"
                        )
                    )
                }
                when (val outcome = scannerRepository.recognizePageText(pagesSnapshot[i], language)) {
                    is OcrOutcome.Success -> {
                        updatedPages[i] = updatedPages[i].copy(recognizedText = outcome.text)
                        if (collected.isNotEmpty()) collected.append("\n\n--- Page ${i + 1} ---\n")
                        collected.append(outcome.text)
                    }
                    is OcrOutcome.MissingModel -> {
                        missingOutcome = outcome
                        break
                    }
                    is OcrOutcome.Error -> {
                        errorOutcome = outcome.message
                        break
                    }
                    is OcrOutcome.EmptyResult -> Unit
                }
            }

            _uiState.update { cur ->
                when {
                    missingOutcome != null -> cur.copy(
                        isBusy = false,
                        progress = null,
                        ocrMissingModelLanguage = language,
                        errorMessage = "Install the offline OCR model in Settings → Model Manager to recognize text."
                    )
                    errorOutcome != null -> cur.copy(
                        isBusy = false,
                        progress = null,
                        errorMessage = errorOutcome
                    )
                    collected.isBlank() -> cur.copy(
                        pages = updatedPages,
                        isBusy = false,
                        progress = null,
                        statusMessage = "No readable text detected across scanned pages."
                    )
                    else -> cur.copy(
                        pages = updatedPages,
                        isBusy = false,
                        progress = null,
                        ocrResultText = collected.toString().trim(),
                        ocrSourceLabel = "${pagesSnapshot.size} Scanned Pages"
                    )
                }
            }
        }
    }

    fun saveOcrTextToNotes(text: String, title: String, onSaved: (Long) -> Unit = {}) {
        val repo = notesRepository ?: return
        if (text.isBlank()) return
        viewModelScope.launch {
            val noteId = repo.saveNote(
                NoteEntity(
                    title = title.ifBlank { "Scanned Document Text" },
                    content = text
                )
            )
            _uiState.update { it.copy(statusMessage = "Saved recognized text to Notes.") }
            onSaved(noteId)
        }
    }

    fun dismissOcrResult() {
        _uiState.update { it.copy(ocrResultText = null, ocrMissingModelLanguage = null) }
    }

    fun exportPdf(customTitle: String? = null) {
        val state = _uiState.value
        if (state.pages.isEmpty() || state.isBusy) return
        val desiredName = (customTitle ?: state.documentTitle)
            .ifBlank { scannerRepository.createDefaultDocumentName() }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    progress = PdfGenerationProgress(0, state.pages.size, "Preparing document…"),
                    errorMessage = null
                )
            }
            scannerRepository.exportPagesToPdf(
                pages = state.pages,
                options = state.pdfOptions,
                desiredName = desiredName,
                onProgress = { prog ->
                    _uiState.update { cur -> cur.copy(progress = prog) }
                }
            ).onSuccess { savedEntity ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        progress = null,
                        documentTitle = savedEntity.displayName,
                        exportedDocument = savedEntity,
                        statusMessage = "PDF created: ${savedEntity.displayName}"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        progress = null,
                        errorMessage = err.message ?: "Failed to generate PDF."
                    )
                }
            }
        }
    }

    fun compressExistingPdf(
        sourceUri: Uri,
        sourceDisplayName: String? = null,
        preset: PdfQualityPreset
    ) {
        viewModelScope.launch {
            val name = sourceDisplayName ?: scannerRepository.resolveDisplayName(sourceUri)
            _uiState.update {
                it.copy(
                    isBusy = true,
                    progress = PdfGenerationProgress(0, 1, "Compressing $name…"),
                    errorMessage = null
                )
            }
            scannerRepository.compressPdfDocument(
                sourceUri = sourceUri,
                sourceDisplayName = name,
                preset = preset,
                onProgress = { prog ->
                    _uiState.update { cur -> cur.copy(progress = prog) }
                }
            ).onSuccess { result ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        progress = null,
                        compressionResult = result,
                        statusMessage = "Compressed copy saved: ${result.displayName}"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        progress = null,
                        errorMessage = err.message ?: "Compression failed."
                    )
                }
            }
        }
    }

    fun compressDocumentEntity(entity: ScannedDocumentEntity, preset: PdfQualityPreset) {
        compressExistingPdf(Uri.parse(entity.pdfUri), entity.displayName, preset)
    }

    fun renameDocument(entity: ScannedDocumentEntity, newName: String) {
        viewModelScope.launch {
            scannerRepository.renameScannedDocument(entity, newName)
                .onSuccess { updated ->
                    _uiState.update { state ->
                        val nextExported = if (state.exportedDocument?.id == updated.id) updated else state.exportedDocument
                        state.copy(
                            exportedDocument = nextExported,
                            documentTitle = if (nextExported != null) updated.displayName else state.documentTitle,
                            statusMessage = "Renamed to ${updated.displayName}"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(errorMessage = err.message ?: "Unable to rename document.")
                    }
                }
        }
    }

    fun deleteDocument(entity: ScannedDocumentEntity) {
        viewModelScope.launch {
            scannerRepository.deleteScannedDocument(entity)
            _uiState.update { state ->
                state.copy(
                    exportedDocument = if (state.exportedDocument?.id == entity.id) null else state.exportedDocument,
                    statusMessage = "Deleted ${entity.displayName}"
                )
            }
        }
    }

    fun copyPdfToSafDestination(sourcePdfUri: String, destContentUri: Uri) {
        viewModelScope.launch {
            scannerRepository.copyPdfToSafDestination(sourcePdfUri, destContentUri)
                .onSuccess {
                    _uiState.update { it.copy(statusMessage = "Saved PDF to selected folder.") }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(errorMessage = err.message ?: "Failed to save PDF to folder.")
                    }
                }
        }
    }

    fun getShareableUri(pdfUri: String): Uri? = scannerRepository.getShareableContentUri(pdfUri)

    fun dismissExportResult() {
        _uiState.update { it.copy(exportedDocument = null) }
    }

    fun dismissCompressionResult() {
        _uiState.update { it.copy(compressionResult = null) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun clearErrorMessage() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun availableOcrModelCount(): Int {
        return ocrModelManager?.modelsState?.value?.values?.count {
            it.status == com.example.data.ocr.ModelInstallStatus.INSTALLED
        } ?: 0
    }

    class Factory(
        private val scannerRepository: ScannerRepository,
        private val notesRepository: NotesRepository,
        private val ocrModelManager: OcrModelManager,
        private val preferencesRepository: PreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ScannerViewModel(
                scannerRepository = scannerRepository,
                notesRepository = notesRepository,
                ocrModelManager = ocrModelManager,
                preferencesRepository = preferencesRepository
            ) as T
        }
    }
}
