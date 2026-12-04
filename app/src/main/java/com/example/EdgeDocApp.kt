package com.example

import android.app.Application
import android.content.Context
import com.example.data.db.EdgeDocDatabase
import com.example.data.notes.NotesRepository
import com.example.data.ocr.OcrEngine
import com.example.data.ocr.OcrModelManager
import com.example.data.pdf.PdfAnnotationsRepository
import com.example.data.pdf.PdfNetworkRepository
import com.example.data.pdf.PdfPageCache
import com.example.data.pdf.PdfRepository
import com.example.data.preferences.PreferencesRepository
import com.example.data.scanner.ScannerRepository
import com.example.data.update.AppUpdateManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: EdgeDocDatabase by lazy { EdgeDocDatabase.create(appContext) }
    val preferencesRepository: PreferencesRepository by lazy { PreferencesRepository(appContext) }
    val ocrModelManager: OcrModelManager by lazy { OcrModelManager(appContext) }
    val ocrEngine: OcrEngine by lazy { OcrEngine(appContext, ocrModelManager) }
    val pdfPageCache: PdfPageCache by lazy { PdfPageCache() }
    val pdfRepository: PdfRepository by lazy {
        PdfRepository(appContext, database.pdfDao(), pdfPageCache, ocrEngine)
    }
    val pdfAnnotationsRepository: PdfAnnotationsRepository by lazy {
        PdfAnnotationsRepository(
            context = appContext,
            highlightDao = database.pdfHighlightDao(),
            noteDao = database.pdfNoteDao(),
            savedSignatureDao = database.savedSignatureDao(),
            placedSignatureDao = database.pdfPlacedSignatureDao()
        )
    }
    val pdfNetworkRepository: PdfNetworkRepository by lazy {
        PdfNetworkRepository(
            context = appContext,
            pdfDao = database.pdfDao(),
            onlinePdfCacheDao = database.onlinePdfCacheDao(),
            pdfRepository = pdfRepository
        )
    }
    val notesRepository: NotesRepository by lazy {
        NotesRepository(database.noteDao(), database.ocrHistoryDao())
    }
    val scannerRepository: ScannerRepository by lazy {
        ScannerRepository(
            context = appContext,
            scannedDocumentDao = database.scannedDocumentDao(),
            pdfDao = database.pdfDao(),
            ocrEngine = ocrEngine
        )
    }
    val appUpdateManager: AppUpdateManager by lazy {
        AppUpdateManager(
            context = appContext,
            cacheDir = appContext.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL
        )
    }
    val appIconManager: com.example.data.preferences.AppIconManager by lazy {
        com.example.data.preferences.AppIconManager(appContext)
    }
}

class EdgeDocApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        runCatching { PDFBoxResourceLoader.init(applicationContext) }
        container = AppContainer(this)
        // Reconcile persisted launcher alias cleanly on startup if needed
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching {
                val saved = container.preferencesRepository.userPreferences.first().appIconVariant
                container.appIconManager.syncIfNeeded(saved)
            }
        }
    }
}
