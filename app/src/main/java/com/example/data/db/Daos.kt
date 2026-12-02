package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PdfDao {
    @Query("SELECT * FROM pdf_documents ORDER BY lastModified DESC")
    fun observeAll(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE lastOpenedAt > 0 ORDER BY lastOpenedAt DESC LIMIT 8")
    fun observeRecent(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE uri = :uri LIMIT 1")
    suspend fun getByUri(uri: String): PdfDocumentEntity?

    @Query("SELECT * FROM pdf_documents")
    suspend fun getAllSnapshot(): List<PdfDocumentEntity>

    @Query("SELECT * FROM pdf_documents WHERE displayName LIKE '%' || :query || '%' ORDER BY lastModified DESC")
    fun searchByName(query: String): Flow<List<PdfDocumentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pdf: PdfDocumentEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(pdf: PdfDocumentEntity)

    @Query("UPDATE pdf_documents SET lastOpenedAt = :openedAt, pageCount = CASE WHEN :pageCount > 0 THEN :pageCount ELSE pageCount END WHERE uri = :uri")
    suspend fun markOpened(uri: String, openedAt: Long, pageCount: Int)

    @Query("UPDATE pdf_documents SET lastReadPage = :page WHERE uri = :uri")
    suspend fun updateReadingPosition(uri: String, page: Int)

    @Query("UPDATE pdf_documents SET isEncrypted = :encrypted WHERE uri = :uri")
    suspend fun updateEncrypted(uri: String, encrypted: Boolean)

    @Query("UPDATE pdf_documents SET thumbnailPath = :thumbnailPath, pageCount = CASE WHEN :pageCount > 0 THEN :pageCount ELSE pageCount END, isEncrypted = :isEncrypted WHERE uri = :uri")
    suspend fun updateMetadata(uri: String, thumbnailPath: String?, pageCount: Int, isEncrypted: Boolean)

    @Query("DELETE FROM pdf_documents WHERE uri = :uri")
    suspend fun deleteByUri(uri: String)
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY isPinned DESC, updatedAt DESC")
    fun observeAllByUpdated(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): NoteEntity?

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<NoteEntity?>

    @Query("SELECT * FROM notes WHERE title LIKE '%' || :query || '%' OR content LIKE '%' || :query || '%' ORDER BY isPinned DESC, updatedAt DESC")
    fun searchNotes(query: String): Flow<List<NoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: NoteEntity): Long

    @Update
    suspend fun update(note: NoteEntity)

    @Query("UPDATE notes SET isPinned = :pinned, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean, updatedAt: Long)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface OcrHistoryDao {
    @Query("SELECT * FROM ocr_history ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<OcrHistoryEntity>>

    @Query("SELECT * FROM ocr_history WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): OcrHistoryEntity?

    @Query("SELECT * FROM ocr_history WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<OcrHistoryEntity?>

    @Query("SELECT * FROM ocr_history WHERE extractedText LIKE '%' || :query || '%' OR sourceLabel LIKE '%' || :query || '%' ORDER BY createdAt DESC")
    fun searchHistory(query: String): Flow<List<OcrHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: OcrHistoryEntity): Long

    @Query("DELETE FROM ocr_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM ocr_history")
    suspend fun clearAll()
}

@Dao
interface PdfHighlightDao {
    @Query("SELECT * FROM pdf_highlights WHERE documentUri = :documentUri ORDER BY pageIndex ASC, createdAt ASC")
    fun observeByDocument(documentUri: String): Flow<List<PdfHighlightEntity>>

    @Query("SELECT * FROM pdf_highlights WHERE documentUri = :documentUri ORDER BY pageIndex ASC, createdAt ASC")
    suspend fun getByDocumentSnapshot(documentUri: String): List<PdfHighlightEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PdfHighlightEntity): Long

    @Query("UPDATE pdf_highlights SET colorKey = :colorKey, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateColor(id: Long, colorKey: String, updatedAt: Long)

    @Query("DELETE FROM pdf_highlights WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface PdfNoteDao {
    @Query("SELECT * FROM pdf_notes WHERE documentUri = :documentUri ORDER BY pageIndex ASC, updatedAt DESC")
    fun observeByDocument(documentUri: String): Flow<List<PdfNoteEntity>>

    @Query("SELECT * FROM pdf_notes WHERE documentUri = :documentUri ORDER BY pageIndex ASC, updatedAt DESC")
    suspend fun getByDocumentSnapshot(documentUri: String): List<PdfNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PdfNoteEntity): Long

    @Query("DELETE FROM pdf_notes WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface SavedSignatureDao {
    @Query("SELECT * FROM saved_signatures ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SavedSignatureEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SavedSignatureEntity): Long

    @Query("DELETE FROM saved_signatures WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface PdfPlacedSignatureDao {
    @Query("SELECT * FROM pdf_placed_signatures WHERE documentUri = :documentUri ORDER BY pageIndex ASC, createdAt ASC")
    fun observeByDocument(documentUri: String): Flow<List<PdfPlacedSignatureEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PdfPlacedSignatureEntity): Long

    @Query("DELETE FROM pdf_placed_signatures WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface OnlinePdfCacheDao {
    @Query("SELECT * FROM online_pdf_cache ORDER BY lastAccessedAt DESC")
    fun observeAll(): Flow<List<OnlinePdfCacheEntity>>

    @Query("SELECT * FROM online_pdf_cache WHERE url = :url LIMIT 1")
    suspend fun getByUrl(url: String): OnlinePdfCacheEntity?

    @Query("SELECT * FROM online_pdf_cache WHERE localFileUri = :localUri LIMIT 1")
    suspend fun getByLocalUri(localUri: String): OnlinePdfCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: OnlinePdfCacheEntity)

    @Query("UPDATE online_pdf_cache SET lastAccessedAt = :accessedAt WHERE url = :url")
    suspend fun markAccessed(url: String, accessedAt: Long)

    @Query("DELETE FROM online_pdf_cache WHERE url = :url")
    suspend fun deleteByUrl(url: String)
}

@Dao
interface ScannedDocumentDao {
    @Query("SELECT * FROM scanned_documents ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ScannedDocumentEntity>>

    @Query("SELECT * FROM scanned_documents WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ScannedDocumentEntity?

    @Query("SELECT * FROM scanned_documents WHERE pdfUri = :pdfUri LIMIT 1")
    suspend fun getByPdfUri(pdfUri: String): ScannedDocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ScannedDocumentEntity): Long

    @Query("UPDATE scanned_documents SET displayName = :newName, pdfUri = :newUri, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateNameAndUri(id: Long, newName: String, newUri: String, updatedAt: Long)

    @Query("DELETE FROM scanned_documents WHERE id = :id")
    suspend fun deleteById(id: Long)
}

