package com.example.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.db.NoteEntity
import com.example.data.db.OcrHistoryEntity
import com.example.data.db.PdfDocumentEntity
import com.example.data.notes.NotesRepository
import com.example.data.pdf.OpenPdfResult
import com.example.data.pdf.PdfRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SearchCategoryFilter(val label: String) {
    ALL("All"),
    PDFS("PDFs"),
    NOTES("Notes"),
    OCR("OCR")
}

data class UnifiedSearchUiState(
    val query: String = "",
    val filter: SearchCategoryFilter = SearchCategoryFilter.ALL,
    val pdfResults: List<PdfDocumentEntity> = emptyList(),
    val noteResults: List<NoteEntity> = emptyList(),
    val ocrResults: List<OcrHistoryEntity> = emptyList(),
    val pendingPasswordDoc: PdfDocumentEntity? = null,
    val passwordError: String? = null,
    val isValidatingPassword: Boolean = false,
    val statusMessage: String? = null
) {
    val totalCount: Int get() = pdfResults.size + noteResults.size + ocrResults.size
}

class SearchViewModel(
    private val pdfRepository: PdfRepository,
    private val notesRepository: NotesRepository
) : ViewModel() {

    private data class PasswordPromptState(
        val doc: PdfDocumentEntity? = null,
        val error: String? = null,
        val isValidating: Boolean = false
    )

    private val queryFlow = MutableStateFlow("")
    private val filterFlow = MutableStateFlow(SearchCategoryFilter.ALL)
    private val passwordPrompt = MutableStateFlow(PasswordPromptState())
    private val statusMessage = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<UnifiedSearchUiState> = queryFlow
        .flatMapLatest { rawQuery ->
            val q = rawQuery.trim()
            if (q.isEmpty()) {
                flowOf(Triple(emptyList<PdfDocumentEntity>(), emptyList<NoteEntity>(), emptyList<OcrHistoryEntity>()))
            } else {
                combine(
                    pdfRepository.searchPdfs(q),
                    notesRepository.searchNotes(q),
                    notesRepository.searchOcrHistory(q)
                ) { pdfs, notes, ocr ->
                    Triple(pdfs, notes, ocr)
                }
            }
        }
        .combine(filterFlow) { triple, filter -> triple to filter }
        .combine(passwordPrompt) { (triple, filter), prompt -> Triple(triple, filter, prompt) }
        .combine(statusMessage) { (triple, filter, prompt), msg ->
            val (pdfs, notes, ocr) = triple
            UnifiedSearchUiState(
                query = queryFlow.value,
                filter = filter,
                pdfResults = if (filter == SearchCategoryFilter.ALL || filter == SearchCategoryFilter.PDFS) pdfs else emptyList(),
                noteResults = if (filter == SearchCategoryFilter.ALL || filter == SearchCategoryFilter.NOTES) notes else emptyList(),
                ocrResults = if (filter == SearchCategoryFilter.ALL || filter == SearchCategoryFilter.OCR) ocr else emptyList(),
                pendingPasswordDoc = prompt.doc,
                passwordError = prompt.error,
                isValidatingPassword = prompt.isValidating,
                statusMessage = msg
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UnifiedSearchUiState()
        )

    fun updateQuery(query: String) {
        queryFlow.value = query
    }

    fun setFilter(filter: SearchCategoryFilter) {
        filterFlow.value = filter
    }

    fun onPdfResultClicked(doc: PdfDocumentEntity, onOpenPdf: (String) -> Unit) {
        if (doc.isEncrypted) {
            passwordPrompt.value = PasswordPromptState(doc = doc)
        } else {
            onOpenPdf(doc.uri)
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
                    statusMessage.value = result.message
                }
            }
        }
    }

    fun dismissPasswordDialog() {
        passwordPrompt.value = PasswordPromptState()
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    class Factory(
        private val pdfRepository: PdfRepository,
        private val notesRepository: NotesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SearchViewModel(pdfRepository, notesRepository) as T
        }
    }
}
