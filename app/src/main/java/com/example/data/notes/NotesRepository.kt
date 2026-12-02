package com.example.data.notes

import com.example.data.db.NoteDao
import com.example.data.db.NoteEntity
import com.example.data.db.OcrHistoryDao
import com.example.data.db.OcrHistoryEntity
import kotlinx.coroutines.flow.Flow

class NotesRepository(
    private val noteDao: NoteDao,
    private val ocrHistoryDao: OcrHistoryDao
) {
    fun observeAllNotes(): Flow<List<NoteEntity>> = noteDao.observeAllByUpdated()

    fun observeNote(id: Long): Flow<NoteEntity?> = noteDao.observeById(id)

    suspend fun getNote(id: Long): NoteEntity? = noteDao.getById(id)

    fun searchNotes(query: String): Flow<List<NoteEntity>> = noteDao.searchNotes(query)

    suspend fun saveNote(note: NoteEntity): Long {
        val now = System.currentTimeMillis()
        return if (note.id == 0L) {
            noteDao.insert(note.copy(createdAt = now, updatedAt = now))
        } else {
            noteDao.update(note.copy(updatedAt = now))
            note.id
        }
    }

    suspend fun togglePin(noteId: Long, pinned: Boolean) {
        noteDao.setPinned(noteId, pinned, System.currentTimeMillis())
    }

    suspend fun deleteNote(noteId: Long) {
        noteDao.deleteById(noteId)
    }

    // OCR History operations
    fun observeOcrHistory(): Flow<List<OcrHistoryEntity>> = ocrHistoryDao.observeAll()

    fun observeOcrRecord(id: Long): Flow<OcrHistoryEntity?> = ocrHistoryDao.observeById(id)

    fun searchOcrHistory(query: String): Flow<List<OcrHistoryEntity>> = ocrHistoryDao.searchHistory(query)

    suspend fun getOcrRecord(id: Long): OcrHistoryEntity? = ocrHistoryDao.getById(id)

    suspend fun saveOcrRecord(
        text: String,
        languageCode: String,
        detectedScript: String,
        sourceLabel: String,
        imageUri: String? = null
    ): Long {
        return ocrHistoryDao.insert(
            OcrHistoryEntity(
                extractedText = text,
                languageCode = languageCode,
                detectedScript = detectedScript,
                sourceLabel = sourceLabel,
                imageUri = imageUri,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteOcrRecord(id: Long) = ocrHistoryDao.deleteById(id)

    suspend fun clearOcrHistory() = ocrHistoryDao.clearAll()
}
