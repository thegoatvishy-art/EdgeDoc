package com.example.ui.notes

import androidx.compose.ui.text.TextRange
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.db.NoteEntity
import com.example.data.db.PdfDocumentEntity
import com.example.data.notes.NotesRepository
import com.example.data.pdf.PdfRepository
import com.example.data.preferences.NotesSortOption
import com.example.data.preferences.PreferencesRepository
import com.example.util.ChecklistItem
import com.example.util.ChecklistSerializer
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

data class NotesListUiState(
    val pinnedNotes: List<NoteEntity> = emptyList(),
    val otherNotes: List<NoteEntity> = emptyList(),
    val searchQuery: String = "",
    val sortOption: NotesSortOption = NotesSortOption.RECENTLY_UPDATED
)

class NotesListViewModel(
    private val notesRepository: NotesRepository,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")

    val uiState: StateFlow<NotesListUiState> = combine(
        notesRepository.observeAllNotes(),
        preferencesRepository.userPreferences,
        searchQuery
    ) { notes, prefs, query ->
        val filtered = if (query.isBlank()) {
            notes
        } else {
            notes.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.content.contains(query, ignoreCase = true)
            }
        }

        val sorted = when (prefs.notesSortOption) {
            NotesSortOption.RECENTLY_UPDATED -> filtered.sortedByDescending { it.updatedAt }
            NotesSortOption.ALPHABETICAL -> filtered.sortedBy {
                it.title.ifBlank { it.content }.lowercase()
            }
        }

        NotesListUiState(
            pinnedNotes = sorted.filter { it.isPinned },
            otherNotes = sorted.filterNot { it.isPinned },
            searchQuery = query,
            sortOption = prefs.notesSortOption
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NotesListUiState()
    )

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setSortOption(option: NotesSortOption) {
        viewModelScope.launch {
            preferencesRepository.setNotesSortOption(option)
        }
    }

    fun togglePin(note: NoteEntity) {
        viewModelScope.launch {
            notesRepository.togglePin(note.id, !note.isPinned)
        }
    }

    fun deleteNote(noteId: Long) {
        viewModelScope.launch {
            notesRepository.deleteNote(noteId)
        }
    }

    class Factory(
        private val notesRepository: NotesRepository,
        private val preferencesRepository: PreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return NotesListViewModel(notesRepository, preferencesRepository) as T
        }
    }
}

data class NoteEditorUiState(
    val noteId: Long = 0L,
    val title: String = "",
    val content: String = "",
    val richSpans: List<NoteRichSpan> = emptyList(),
    val extraNotes: List<NoteRangeAnnotation> = emptyList(),
    val fontFamilyKey: String = NoteFontFamilyOption.PLUS_JAKARTA.key,
    val fontSizeSp: Int = 16,
    val textAlignmentKey: String = NoteTextAlignOption.START.key,
    val activeTypingStyle: ActiveTypingStyle = ActiveTypingStyle(),
    val isPinned: Boolean = false,
    val isChecklistMode: Boolean = false,
    val checklistItems: List<ChecklistItem> = listOf(ChecklistItem(0, false, "")),
    val attachedPdfUri: String? = null,
    val attachedPdfName: String? = null,
    val autoSaveEnabled: Boolean = true,
    val spellCheckEnabled: Boolean = true,
    val hasUnsavedChanges: Boolean = false,
    val isLoaded: Boolean = false,
    val lastSavedAt: Long = 0L,
    val availablePdfs: List<PdfDocumentEntity> = emptyList(),
    val statusMessage: String? = null
)

@OptIn(FlowPreview::class)
class NoteEditorViewModel(
    initialNoteId: Long,
    private val notesRepository: NotesRepository,
    private val pdfRepository: PdfRepository,
    private val preferencesRepository: PreferencesRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(NoteEditorUiState(noteId = initialNoteId))
    val uiState: StateFlow<NoteEditorUiState> = _uiState.asStateFlow()

    private var createdAt: Long = System.currentTimeMillis()
    private var sourceOcrId: Long? = null
    private val saveTrigger = MutableStateFlow(0L)
    private var typingStyleCursorLock: Int? = null

    init {
        viewModelScope.launch {
            pdfRepository.observeAllPdfs().collect { pdfs ->
                _uiState.update { it.copy(availablePdfs = pdfs) }
            }
        }

        viewModelScope.launch {
            val prefs = preferencesRepository?.userPreferences?.first()
            val defaultFontSize = prefs?.notesDefaultFontSizeSp ?: 16
            val defaultFontFamily = prefs?.notesDefaultFontFamily ?: NoteFontFamilyOption.PLUS_JAKARTA.key
            val autoSave = prefs?.notesAutoSave ?: true
            val spellCheck = prefs?.notesEnableSpellCheck ?: true

            if (initialNoteId > 0L) {
                val existing = notesRepository.getNote(initialNoteId)
                if (existing != null) {
                    createdAt = existing.createdAt
                    sourceOcrId = existing.sourceOcrId
                    val (cleanContent, loadedSpans) = migrateLegacyBoldIfNeeded(
                        rawContent = existing.content,
                        rawSpansJson = existing.richSpansJson
                    )
                    val loadedExtraNotes = RichNoteEngine.deserializeExtraNotes(existing.extraNotesJson)
                    _uiState.update {
                        it.copy(
                            noteId = existing.id,
                            title = existing.title,
                            content = cleanContent,
                            richSpans = RichNoteEngine.sanitizeSpans(loadedSpans, cleanContent.length),
                            extraNotes = loadedExtraNotes,
                            fontFamilyKey = existing.fontFamily.ifBlank { defaultFontFamily },
                            fontSizeSp = existing.fontSizeSp.coerceIn(12, 28),
                            textAlignmentKey = existing.textAlignment.ifBlank { NoteTextAlignOption.START.key },
                            isPinned = existing.isPinned,
                            isChecklistMode = existing.isChecklistMode,
                            checklistItems = if (existing.isChecklistMode) {
                                ChecklistSerializer.parse(existing.content)
                            } else {
                                it.checklistItems
                            },
                            attachedPdfUri = existing.attachedPdfUri,
                            attachedPdfName = existing.attachedPdfName,
                            autoSaveEnabled = autoSave,
                            spellCheckEnabled = spellCheck,
                            hasUnsavedChanges = false,
                            isLoaded = true,
                            lastSavedAt = existing.updatedAt
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            fontFamilyKey = defaultFontFamily,
                            fontSizeSp = defaultFontSize,
                            activeTypingStyle = ActiveTypingStyle(
                                colorArgb = prefs?.notesDefaultTextColorArgb?.takeIf { c -> c != 0L }
                            ),
                            autoSaveEnabled = autoSave,
                            spellCheckEnabled = spellCheck,
                            isLoaded = true
                        )
                    }
                }
            } else {
                _uiState.update {
                    it.copy(
                        fontFamilyKey = defaultFontFamily,
                        fontSizeSp = defaultFontSize,
                        activeTypingStyle = ActiveTypingStyle(
                            colorArgb = prefs?.notesDefaultTextColorArgb?.takeIf { c -> c != 0L }
                        ),
                        autoSaveEnabled = autoSave,
                        spellCheckEnabled = spellCheck,
                        isLoaded = true
                    )
                }
            }
        }

        // Observe preference toggles dynamically while editing
        if (preferencesRepository != null) {
            viewModelScope.launch {
                preferencesRepository.userPreferences.collect { prefs ->
                    _uiState.update {
                        it.copy(
                            autoSaveEnabled = prefs.notesAutoSave,
                            spellCheckEnabled = prefs.notesEnableSpellCheck
                        )
                    }
                }
            }
        }

        // Debounced automatic saving when auto-save is enabled
        viewModelScope.launch {
            saveTrigger
                .debounce(350L)
                .collect { triggerTime ->
                    if (triggerTime > 0L && _uiState.value.autoSaveEnabled) {
                        persistCurrentNote()
                    }
                }
        }
    }

    fun updateTitle(title: String) {
        _uiState.update { it.copy(title = title, hasUnsavedChanges = true) }
        scheduleSave()
    }

    fun updateContent(content: String) {
        onContentEdited(newText = content, selectionStart = content.length, selectionEnd = content.length)
    }

    fun onContentEdited(newText: String, selectionStart: Int, selectionEnd: Int) {
        typingStyleCursorLock = null
        _uiState.update { state ->
            val (nextSpans, nextExtras) = RichNoteEngine.reconcileOnTextEdit(
                oldText = state.content,
                newText = newText,
                oldSpans = state.richSpans,
                oldExtraNotes = state.extraNotes,
                typingStyle = state.activeTypingStyle
            )
            state.copy(
                content = newText,
                richSpans = nextSpans,
                extraNotes = nextExtras,
                hasUnsavedChanges = true
            )
        }
        scheduleSave()
    }

    fun onSelectionChanged(selectionStart: Int, selectionEnd: Int) {
        val state = _uiState.value
        val s = min(selectionStart, selectionEnd).coerceIn(0, state.content.length)
        val e = max(selectionStart, selectionEnd).coerceIn(0, state.content.length)
        if (s == e) {
            if (typingStyleCursorLock == s) return
            typingStyleCursorLock = null
            val cursorStyle = RichNoteEngine.styleAtCursor(state.richSpans, s)
            if (cursorStyle != state.activeTypingStyle) {
                _uiState.update { it.copy(activeTypingStyle = cursorStyle) }
            }
        } else {
            typingStyleCursorLock = null
            val selStyle = ActiveTypingStyle(
                bold = RichNoteEngine.isRangeFullyActive(state.richSpans, s, e, RichToggleAttribute.BOLD),
                italic = RichNoteEngine.isRangeFullyActive(state.richSpans, s, e, RichToggleAttribute.ITALIC),
                underline = RichNoteEngine.isRangeFullyActive(state.richSpans, s, e, RichToggleAttribute.UNDERLINE),
                strikethrough = RichNoteEngine.isRangeFullyActive(state.richSpans, s, e, RichToggleAttribute.STRIKETHROUGH),
                colorArgb = state.richSpans.firstOrNull { it.end > s && it.start < e && it.colorArgb != null }?.colorArgb,
                highlightArgb = state.richSpans.firstOrNull { it.end > s && it.start < e && it.highlightArgb != null }?.highlightArgb
            )
            if (selStyle != state.activeTypingStyle) {
                _uiState.update { it.copy(activeTypingStyle = selStyle) }
            }
        }
    }

    fun toggleAttribute(attribute: RichToggleAttribute, selectionStart: Int, selectionEnd: Int) {
        _uiState.update { state ->
            val s = min(selectionStart, selectionEnd).coerceIn(0, state.content.length)
            val e = max(selectionStart, selectionEnd).coerceIn(0, state.content.length)
            if (e > s) {
                typingStyleCursorLock = null
                val updatedSpans = RichNoteEngine.toggleAttributeOnRange(
                    spans = state.richSpans,
                    textLength = state.content.length,
                    rawStart = s,
                    rawEnd = e,
                    attribute = attribute
                )
                val updatedTyping = ActiveTypingStyle(
                    bold = RichNoteEngine.isRangeFullyActive(updatedSpans, s, e, RichToggleAttribute.BOLD),
                    italic = RichNoteEngine.isRangeFullyActive(updatedSpans, s, e, RichToggleAttribute.ITALIC),
                    underline = RichNoteEngine.isRangeFullyActive(updatedSpans, s, e, RichToggleAttribute.UNDERLINE),
                    strikethrough = RichNoteEngine.isRangeFullyActive(updatedSpans, s, e, RichToggleAttribute.STRIKETHROUGH),
                    colorArgb = state.activeTypingStyle.colorArgb,
                    highlightArgb = state.activeTypingStyle.highlightArgb
                )
                state.copy(
                    richSpans = updatedSpans,
                    activeTypingStyle = updatedTyping,
                    hasUnsavedChanges = true
                )
            } else {
                typingStyleCursorLock = s
                val cur = state.activeTypingStyle
                val nextStyle = when (attribute) {
                    RichToggleAttribute.BOLD -> cur.copy(bold = !cur.bold)
                    RichToggleAttribute.ITALIC -> cur.copy(italic = !cur.italic)
                    RichToggleAttribute.UNDERLINE -> cur.copy(underline = !cur.underline)
                    RichToggleAttribute.STRIKETHROUGH -> cur.copy(strikethrough = !cur.strikethrough)
                }
                state.copy(activeTypingStyle = nextStyle)
            }
        }
        scheduleSave()
    }

    fun applyTextColor(colorArgb: Long?, selectionStart: Int, selectionEnd: Int) {
        _uiState.update { state ->
            val s = min(selectionStart, selectionEnd).coerceIn(0, state.content.length)
            val e = max(selectionStart, selectionEnd).coerceIn(0, state.content.length)
            if (e > s) {
                val updatedSpans = RichNoteEngine.applyColorOnRange(
                    spans = state.richSpans,
                    textLength = state.content.length,
                    rawStart = s,
                    rawEnd = e,
                    colorArgb = colorArgb
                )
                state.copy(
                    richSpans = updatedSpans,
                    activeTypingStyle = state.activeTypingStyle.copy(colorArgb = colorArgb),
                    hasUnsavedChanges = true
                )
            } else {
                typingStyleCursorLock = s
                state.copy(activeTypingStyle = state.activeTypingStyle.copy(colorArgb = colorArgb))
            }
        }
        scheduleSave()
    }

    fun applyHighlightColor(highlightArgb: Long?, selectionStart: Int, selectionEnd: Int) {
        _uiState.update { state ->
            val s = min(selectionStart, selectionEnd).coerceIn(0, state.content.length)
            val e = max(selectionStart, selectionEnd).coerceIn(0, state.content.length)
            if (e > s) {
                val updatedSpans = RichNoteEngine.applyHighlightOnRange(
                    spans = state.richSpans,
                    textLength = state.content.length,
                    rawStart = s,
                    rawEnd = e,
                    highlightArgb = highlightArgb
                )
                state.copy(
                    richSpans = updatedSpans,
                    activeTypingStyle = state.activeTypingStyle.copy(highlightArgb = highlightArgb),
                    hasUnsavedChanges = true
                )
            } else {
                typingStyleCursorLock = s
                state.copy(activeTypingStyle = state.activeTypingStyle.copy(highlightArgb = highlightArgb))
            }
        }
        scheduleSave()
    }

    fun toggleBulletList(selectionStart: Int, selectionEnd: Int): TextRange {
        val state = _uiState.value
        val result = RichNoteListHelper.toggleBulletList(
            text = state.content,
            selStart = selectionStart,
            selEnd = selectionEnd,
            spans = state.richSpans,
            extraNotes = state.extraNotes
        )
        _uiState.update {
            it.copy(
                content = result.newText,
                richSpans = result.spans,
                extraNotes = result.extraNotes,
                hasUnsavedChanges = true
            )
        }
        scheduleSave()
        return TextRange(result.newCursor)
    }

    fun toggleNumberedList(selectionStart: Int, selectionEnd: Int): TextRange {
        val state = _uiState.value
        val result = RichNoteListHelper.toggleNumberedList(
            text = state.content,
            selStart = selectionStart,
            selEnd = selectionEnd,
            spans = state.richSpans,
            extraNotes = state.extraNotes
        )
        _uiState.update {
            it.copy(
                content = result.newText,
                richSpans = result.spans,
                extraNotes = result.extraNotes,
                hasUnsavedChanges = true
            )
        }
        scheduleSave()
        return TextRange(result.newCursor)
    }

    fun setFontFamily(option: NoteFontFamilyOption) {
        _uiState.update { it.copy(fontFamilyKey = option.key, hasUnsavedChanges = true) }
        scheduleSave()
    }

    fun adjustFontSize(deltaSp: Int) {
        _uiState.update {
            val next = (it.fontSizeSp + deltaSp).coerceIn(12, 28)
            it.copy(fontSizeSp = next, hasUnsavedChanges = true)
        }
        scheduleSave()
    }

    fun cycleTextAlignment() {
        _uiState.update { state ->
            val current = NoteTextAlignOption.fromKey(state.textAlignmentKey)
            val entries = NoteTextAlignOption.entries
            val next = entries[(entries.indexOf(current) + 1) % entries.size]
            state.copy(textAlignmentKey = next.key, hasUnsavedChanges = true)
        }
        scheduleSave()
    }

    fun addOrUpdateExtraNote(
        id: String?,
        rawStart: Int,
        rawEnd: Int,
        comment: String
    ) {
        val trimmedComment = comment.trim()
        if (trimmedComment.isEmpty()) return
        val state = _uiState.value
        val s = min(rawStart, rawEnd).coerceIn(0, state.content.length)
        val e = max(rawStart, rawEnd).coerceIn(0, state.content.length)
        if (e <= s) return

        val anchor = state.content.substring(s, e)
        val now = System.currentTimeMillis()
        val updated = if (id != null && state.extraNotes.any { it.id == id }) {
            state.extraNotes.map { ann ->
                if (ann.id == id) ann.copy(comment = trimmedComment, updatedAt = now) else ann
            }
        } else {
            state.extraNotes + NoteRangeAnnotation(
                id = UUID.randomUUID().toString(),
                start = s,
                end = e,
                anchorText = anchor,
                comment = trimmedComment,
                createdAt = now,
                updatedAt = now
            )
        }
        _uiState.update {
            it.copy(
                extraNotes = updated.sortedBy { ann -> ann.start },
                hasUnsavedChanges = true,
                statusMessage = "Extra note attached"
            )
        }
        scheduleSave()
    }

    fun deleteExtraNote(id: String) {
        _uiState.update { state ->
            state.copy(
                extraNotes = state.extraNotes.filterNot { it.id == id },
                hasUnsavedChanges = true,
                statusMessage = "Extra note removed"
            )
        }
        scheduleSave()
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun toggleChecklistMode() {
        _uiState.update { state ->
            if (!state.isChecklistMode) {
                val items = ChecklistSerializer.parse(state.content)
                state.copy(
                    isChecklistMode = true,
                    checklistItems = items,
                    content = ChecklistSerializer.serialize(items),
                    hasUnsavedChanges = true
                )
            } else {
                val plain = state.checklistItems.joinToString("\n") { item ->
                    val prefix = if (item.checked) "[x] " else ""
                    "$prefix${item.text}"
                }
                state.copy(
                    isChecklistMode = false,
                    content = plain,
                    richSpans = emptyList(),
                    extraNotes = emptyList(),
                    hasUnsavedChanges = true
                )
            }
        }
        scheduleSave()
    }

    fun updateChecklistItem(index: Int, text: String? = null, checked: Boolean? = null) {
        _uiState.update { state ->
            val mutable = state.checklistItems.toMutableList()
            if (index !in mutable.indices) return@update state
            val old = mutable[index]
            mutable[index] = old.copy(
                text = text ?: old.text,
                checked = checked ?: old.checked
            )
            state.copy(
                checklistItems = mutable,
                content = ChecklistSerializer.serialize(mutable),
                hasUnsavedChanges = true
            )
        }
        scheduleSave()
    }

    fun addChecklistItem() {
        _uiState.update { state ->
            val nextId = (state.checklistItems.maxOfOrNull { it.id } ?: 0) + 1
            val updated = state.checklistItems + ChecklistItem(id = nextId, checked = false, text = "")
            state.copy(
                checklistItems = updated,
                content = ChecklistSerializer.serialize(updated),
                hasUnsavedChanges = true
            )
        }
        scheduleSave()
    }

    fun removeChecklistItem(index: Int) {
        _uiState.update { state ->
            val mutable = state.checklistItems.toMutableList()
            if (mutable.size <= 1) {
                mutable[0] = mutable[0].copy(text = "", checked = false)
            } else if (index in mutable.indices) {
                mutable.removeAt(index)
            }
            state.copy(
                checklistItems = mutable,
                content = ChecklistSerializer.serialize(mutable),
                hasUnsavedChanges = true
            )
        }
        scheduleSave()
    }

    fun togglePin() {
        _uiState.update { it.copy(isPinned = !it.isPinned, hasUnsavedChanges = true) }
        scheduleSave()
    }

    fun attachPdf(uri: String, name: String) {
        _uiState.update { it.copy(attachedPdfUri = uri, attachedPdfName = name, hasUnsavedChanges = true) }
        scheduleSave()
    }

    fun detachPdf() {
        _uiState.update { it.copy(attachedPdfUri = null, attachedPdfName = null, hasUnsavedChanges = true) }
        scheduleSave()
    }

    fun saveImmediately(showConfirmation: Boolean = false) {
        viewModelScope.launch {
            persistCurrentNote(showConfirmation)
        }
    }

    fun deleteNote(onDeleted: () -> Unit) {
        val currentId = _uiState.value.noteId
        viewModelScope.launch {
            if (currentId > 0L) {
                notesRepository.deleteNote(currentId)
            }
            onDeleted()
        }
    }

    private fun scheduleSave() {
        if (_uiState.value.autoSaveEnabled) {
            saveTrigger.value = System.currentTimeMillis()
        }
    }

    private suspend fun persistCurrentNote(showConfirmation: Boolean = false) {
        val state = _uiState.value
        if (!state.isLoaded) return
        val hasMeaningfulData = state.title.isNotBlank() ||
            state.content.isNotBlank() ||
            state.attachedPdfUri != null ||
            state.noteId > 0L
        if (!hasMeaningfulData) return

        val spansJson = RichNoteEngine.serializeSpans(state.richSpans)
        val extraJson = RichNoteEngine.serializeExtraNotes(state.extraNotes)

        val savedId = notesRepository.saveNote(
            NoteEntity(
                id = state.noteId,
                title = state.title.trim(),
                content = state.content,
                isPinned = state.isPinned,
                isChecklistMode = state.isChecklistMode,
                attachedPdfUri = state.attachedPdfUri,
                attachedPdfName = state.attachedPdfName,
                sourceOcrId = sourceOcrId,
                richSpansJson = spansJson,
                extraNotesJson = extraJson,
                fontFamily = state.fontFamilyKey,
                fontSizeSp = state.fontSizeSp,
                textAlignment = state.textAlignmentKey,
                createdAt = createdAt
            )
        )
        _uiState.update {
            it.copy(
                noteId = savedId,
                hasUnsavedChanges = false,
                lastSavedAt = System.currentTimeMillis(),
                statusMessage = if (showConfirmation) "Note saved" else it.statusMessage
            )
        }
    }

    private fun migrateLegacyBoldIfNeeded(
        rawContent: String,
        rawSpansJson: String
    ): Pair<String, List<NoteRichSpan>> {
        val existingSpans = RichNoteEngine.deserializeSpans(rawSpansJson)
        if (existingSpans.isNotEmpty() || !rawContent.contains("**")) {
            return rawContent to existingSpans
        }
        val sb = StringBuilder()
        val migratedSpans = mutableListOf<NoteRichSpan>()
        var idx = 0
        while (idx < rawContent.length) {
            val open = rawContent.indexOf("**", idx)
            if (open == -1) {
                sb.append(rawContent.substring(idx))
                break
            }
            val close = rawContent.indexOf("**", open + 2)
            if (close == -1) {
                sb.append(rawContent.substring(idx))
                break
            }
            if (open > idx) {
                sb.append(rawContent.substring(idx, open))
            }
            val boldStart = sb.length
            sb.append(rawContent.substring(open + 2, close))
            val boldEnd = sb.length
            if (boldEnd > boldStart) {
                migratedSpans += NoteRichSpan(start = boldStart, end = boldEnd, bold = true)
            }
            idx = close + 2
        }
        return sb.toString() to migratedSpans
    }

    class Factory(
        private val noteId: Long,
        private val notesRepository: NotesRepository,
        private val pdfRepository: PdfRepository,
        private val preferencesRepository: PreferencesRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return NoteEditorViewModel(noteId, notesRepository, pdfRepository, preferencesRepository) as T
        }
    }
}
