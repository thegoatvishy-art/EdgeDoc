package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PdfDocumentEntity::class,
        NoteEntity::class,
        OcrHistoryEntity::class,
        PdfHighlightEntity::class,
        PdfNoteEntity::class,
        SavedSignatureEntity::class,
        PdfPlacedSignatureEntity::class,
        OnlinePdfCacheEntity::class,
        ScannedDocumentEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class EdgeDocDatabase : RoomDatabase() {
    abstract fun pdfDao(): PdfDao
    abstract fun noteDao(): NoteDao
    abstract fun ocrHistoryDao(): OcrHistoryDao
    abstract fun pdfHighlightDao(): PdfHighlightDao
    abstract fun pdfNoteDao(): PdfNoteDao
    abstract fun savedSignatureDao(): SavedSignatureDao
    abstract fun pdfPlacedSignatureDao(): PdfPlacedSignatureDao
    abstract fun onlinePdfCacheDao(): OnlinePdfCacheDao
    abstract fun scannedDocumentDao(): ScannedDocumentDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pdf_documents ADD COLUMN isEncrypted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE ocr_history ADD COLUMN imageUri TEXT")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pdf_highlights` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `documentUri` TEXT NOT NULL,
                        `pageIndex` INTEGER NOT NULL,
                        `selectedText` TEXT NOT NULL,
                        `colorKey` TEXT NOT NULL,
                        `rectsJson` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pdf_highlights_documentUri` ON `pdf_highlights` (`documentUri`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pdf_notes` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `documentUri` TEXT NOT NULL,
                        `pageIndex` INTEGER NOT NULL,
                        `anchorText` TEXT NOT NULL,
                        `normX` REAL NOT NULL,
                        `normY` REAL NOT NULL,
                        `title` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pdf_notes_documentUri` ON `pdf_notes` (`documentUri`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_signatures` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `label` TEXT NOT NULL,
                        `strokesJson` TEXT NOT NULL,
                        `strokeColorArgb` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pdf_placed_signatures` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `documentUri` TEXT NOT NULL,
                        `pageIndex` INTEGER NOT NULL,
                        `signatureId` INTEGER,
                        `strokesJson` TEXT NOT NULL,
                        `strokeColorArgb` INTEGER NOT NULL,
                        `normX` REAL NOT NULL,
                        `normY` REAL NOT NULL,
                        `normWidth` REAL NOT NULL,
                        `normHeight` REAL NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pdf_placed_signatures_documentUri` ON `pdf_placed_signatures` (`documentUri`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `online_pdf_cache` (
                        `url` TEXT NOT NULL PRIMARY KEY,
                        `localFileUri` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `etag` TEXT,
                        `lastModifiedHeader` TEXT,
                        `downloadedAt` INTEGER NOT NULL,
                        `lastAccessedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `scanned_documents` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `pdfUri` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `pageCount` INTEGER NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `hasOcrTextLayer` INTEGER NOT NULL DEFAULT 0,
                        `ocrTextSummary` TEXT NOT NULL DEFAULT '',
                        `thumbnailPath` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `richSpansJson` TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `extraNotesJson` TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `fontFamily` TEXT NOT NULL DEFAULT 'PLUS_JAKARTA'")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `fontSizeSp` INTEGER NOT NULL DEFAULT 16")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `textAlignment` TEXT NOT NULL DEFAULT 'START'")
            }
        }

        fun create(context: Context): EdgeDocDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                EdgeDocDatabase::class.java,
                "edgedoc.db"
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .build()
        }
    }
}
