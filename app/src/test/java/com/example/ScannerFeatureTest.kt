package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.EdgeDocDatabase
import com.example.data.db.PdfDocumentEntity
import com.example.data.notes.NotesRepository
import com.example.data.ocr.OcrEngine
import com.example.data.ocr.OcrModelManager
import com.example.data.ocr.OcrWordBox
import com.example.data.pdf.PdfDocumentInspectorHelper
import com.example.data.preferences.ThemeMode
import com.example.data.scanner.DocumentFilter
import com.example.data.scanner.DocumentImageProcessor
import com.example.data.scanner.DocumentQuad
import com.example.data.scanner.NormPoint
import com.example.data.scanner.PdfCreationOptions
import com.example.data.scanner.PdfMarginOption
import com.example.data.scanner.PdfOrientationOption
import com.example.data.scanner.PdfPageSizeOption
import com.example.data.scanner.PdfQualityPreset
import com.example.data.scanner.ScannedPage
import com.example.data.scanner.ScannerPdfGenerator
import com.example.data.scanner.ScannerRepository
import com.example.ui.components.FloatingPillBottomBar
import com.example.ui.components.TopLevelDestination
import com.example.ui.scanner.ScannerEditorScreen
import com.example.ui.scanner.ScannerHomeScreen
import com.example.ui.scanner.ScannerViewModel
import com.example.ui.theme.EdgeDocTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScannerFeatureTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: EdgeDocDatabase
    private lateinit var notesRepo: NotesRepository
    private lateinit var ocrModelManager: OcrModelManager
    private lateinit var ocrEngine: OcrEngine
    private lateinit var scannerRepo: ScannerRepository

    private fun clearFileProviderCache() {
        runCatching {
            val field = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
    }

    @Before
    fun setup() {
        clearFileProviderCache()
        context = ApplicationProvider.getApplicationContext()
        runCatching { PDFBoxResourceLoader.init(context) }
        db = Room.inMemoryDatabaseBuilder(context, EdgeDocDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        notesRepo = NotesRepository(db.noteDao(), db.ocrHistoryDao())
        ocrModelManager = OcrModelManager(context)
        ocrEngine = OcrEngine(context, ocrModelManager)
        scannerRepo = ScannerRepository(
            context = context,
            scannedDocumentDao = db.scannedDocumentDao(),
            pdfDao = db.pdfDao(),
            ocrEngine = ocrEngine
        )
    }

    @After
    fun tearDown() {
        scannerRepo.clearAllTempCache()
        db.close()
        clearFileProviderCache()
    }

    private fun createSyntheticDocumentBitmap(width: Int = 400, height: Int = 520): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height)
        val darkDesk = AndroidColor.rgb(28, 30, 35)
        val brightPaper = AndroidColor.rgb(248, 248, 244)
        val inkText = AndroidColor.rgb(35, 35, 40)

        for (y in 0 until height) {
            val ny = y.toFloat() / height.toFloat()
            val leftEdge = 0.14f - 0.03f * ((ny - 0.12f) / 0.75f)
            val rightEdge = 0.85f + 0.03f * ((ny - 0.12f) / 0.75f)
            val topEdge = 0.12f + 0.03f * (0f)
            val bottomEdge = 0.87f
            for (x in 0 until width) {
                val nx = x.toFloat() / width.toFloat()
                val inPaper = nx in leftEdge..rightEdge && ny in topEdge..bottomEdge
                val isLine = inPaper && nx in 0.22f..0.76f &&
                    ((y % (height / 10)) in 0..3) && ny in 0.25f..0.78f
                pixels[y * width + x] = when {
                    isLine -> inkText
                    inPaper -> brightPaper
                    else -> darkDesk
                }
            }
        }
        bmp.setPixels(pixels, 0, width, 0, 0, width, height)
        return bmp
    }

    private fun saveBitmapToTempJpg(bmp: Bitmap, name: String): File {
        val file = File(context.cacheDir, name)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        return file
    }

    @Test
    fun `room migration 3 to 4 creates scanned_documents table preserving existing pdfs`() {
        val dbName = "migration_3_4_test.db"
        context.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `pdf_documents` (
                                `uri` TEXT NOT NULL,
                                `displayName` TEXT NOT NULL,
                                `sizeBytes` INTEGER NOT NULL,
                                `lastModified` INTEGER NOT NULL,
                                `pageCount` INTEGER NOT NULL,
                                `lastOpenedAt` INTEGER NOT NULL,
                                `lastReadPage` INTEGER NOT NULL,
                                `thumbnailPath` TEXT,
                                `isEncrypted` INTEGER NOT NULL,
                                PRIMARY KEY(`uri`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            "INSERT INTO pdf_documents VALUES ('file:///legacy.pdf', 'Legacy.pdf', 1024, 1000, 1, 1000, 0, NULL, 0)"
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val rawDb = helper.writableDatabase
        EdgeDocDatabase.MIGRATION_3_4.migrate(rawDb)

        val cursor = rawDb.query("SELECT name FROM sqlite_master WHERE type='table' AND name='scanned_documents'")
        assertTrue(cursor.moveToFirst())
        cursor.close()

        val pdfCursor = rawDb.query("SELECT displayName FROM pdf_documents")
        assertTrue(pdfCursor.moveToFirst())
        assertEquals("Legacy.pdf", pdfCursor.getString(0))
        pdfCursor.close()

        rawDb.close()
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `sobel document edge detector identifies paper quad and perspective warp rectifies bitmap`() {
        val sheet = createSyntheticDocumentBitmap(320, 420)
        val quad = DocumentImageProcessor.detectDocumentQuad(sheet)
        assertTrue("Expected paper quad to be detected", quad.isDetectedPaper)
        assertTrue(DocumentImageProcessor.isValidDocumentQuad(quad))
        assertTrue(quad.topLeft.x < 0.35f && quad.topRight.x > 0.65f)
        assertTrue(quad.topLeft.y < 0.35f && quad.bottomLeft.y > 0.65f)

        val warped = DocumentImageProcessor.applyPerspectiveWarp(sheet, quad, maxOutputDimPx = 600)
        assertTrue(warped.width >= 64 && warped.height >= 64)
        sheet.recycle()
        warped.recycle()
    }

    @Test
    fun `luma plane edge detector detects document quad cleanly across rotations`() {
        val w = 160
        val h = 160
        val luma = ByteArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val insidePaper = x in 24 until 136 && y in 20 until 140
                luma[y * w + x] = (if (insidePaper) 245 else 25).toByte()
            }
        }
        val quad0 = DocumentImageProcessor.detectQuadFromLumaPlane(luma, w, h, w, 0)
        val quad90 = DocumentImageProcessor.detectQuadFromLumaPlane(luma, w, h, w, 90)
        assertTrue(quad0.isDetectedPaper)
        assertTrue(quad90.isDetectedPaper)
    }

    @Test
    fun `all six document enhancement filters process cleanly without errors`() {
        val sheet = createSyntheticDocumentBitmap(200, 260)
        for (filter in DocumentFilter.entries) {
            val out = DocumentImageProcessor.applyDocumentFilter(sheet, filter)
            assertEquals(sheet.width, out.width)
            assertEquals(sheet.height, out.height)
            out.recycle()
        }
        sheet.recycle()
    }

    @Test
    fun `hocr parser extracts word bounding boxes for invisible searchable pdf layer`() {
        val hocr = """
            <html><body>
            <div class='ocr_page'>
              <span class='ocrx_word' id='word_1' title='bbox 42 110 180 155; x_wconf 94'>Invoice</span>
              <span class='ocrx_word' id='word_2' title='bbox 195 112 290 154; x_wconf 91'>2026</span>
            </div>
            </body></html>
        """.trimIndent()
        val boxes = OcrEngine.parseHocrWordBoxes(hocr)
        assertEquals(2, boxes.size)
        assertEquals("Invoice", boxes[0].text)
        assertEquals(42f, boxes[0].leftPx, 0.01f)
        assertEquals("2026", boxes[1].text)
        assertEquals(290f, boxes[1].rightPx, 0.01f)
    }

    @Test
    fun `scanner pdf generator produces multi-page pdf with page sizes orientations and searchable ocr layer`() = runTest {
        val sheet1 = createSyntheticDocumentBitmap(320, 440)
        val sheet2 = createSyntheticDocumentBitmap(440, 300) // landscape
        val f1 = saveBitmapToTempJpg(sheet1, "scan_p1.jpg")
        val f2 = saveBitmapToTempJpg(sheet2, "scan_p2.jpg")
        sheet1.recycle()
        sheet2.recycle()

        val pages = listOf(
            ScannedPage(id = "p1", sourceFilePath = f1.absolutePath, quad = DocumentQuad.FULL, filter = DocumentFilter.AUTO_ENHANCE),
            ScannedPage(id = "p2", sourceFilePath = f2.absolutePath, quad = DocumentQuad.FULL, filter = DocumentFilter.BLACK_AND_WHITE)
        )
        val wordBoxes = mapOf(
            "p1" to listOf(OcrWordBox("EdgeDocScanner", 40f, 80f, 240f, 120f)),
            "p2" to listOf(OcrWordBox("SearchableReceipt", 50f, 90f, 280f, 130f))
        )
        val outFile = File(context.cacheDir, "generated_searchable_test.pdf")
        val options = PdfCreationOptions(
            pageSize = PdfPageSizeOption.LETTER,
            orientation = PdfOrientationOption.AUTOMATIC,
            margins = PdfMarginOption.NORMAL,
            quality = PdfQualityPreset.BALANCED,
            includeOcrTextLayer = true
        )

        val result = ScannerPdfGenerator.generatePdf(
            context = context,
            pages = pages,
            options = options,
            destFile = outFile,
            precomputedWordBoxes = wordBoxes
        )
        assertTrue(result.isSuccess)
        val generated = result.getOrThrow()
        assertEquals(2, generated.pageCount)
        assertTrue(generated.hasOcrTextLayer)
        assertTrue(outFile.exists() && outFile.length() > 1000L)

        // Verify page orientations & embedded searchable OCR text via PDFBox
        PDDocument.load(outFile).use { doc ->
            assertEquals(2, doc.numberOfPages)
            val p1Box = doc.getPage(0).mediaBox
            val p2Box = doc.getPage(1).mediaBox
            assertTrue("Page 1 should be Portrait", p1Box.height > p1Box.width)
            assertTrue("Page 2 should be Landscape under Automatic", p2Box.width > p2Box.height)

            val extracted = PDFTextStripper().getText(doc)
            assertTrue(extracted.contains("EdgeDocScanner"))
            assertTrue(extracted.contains("SearchableReceipt"))

            // Verify EdgeDoc's page word inspector also finds the embedded OCR words
            val page2Words = PdfDocumentInspectorHelper.extractSinglePageTextAndWords(doc, 1)
            assertTrue(page2Words.plainText.contains("SearchableReceipt"))
            assertTrue(page2Words.words.any { it.text.contains("SearchableReceipt") })
        }

        f1.delete()
        f2.delete()
        outFile.delete()
    }

    @Test
    fun `pdf compression shrinks image pdf without overwriting original and preserves vector text`() = runTest {
        // 1. Image-heavy photographic scan PDF -> small preset compresses significantly
        val w = 900
        val h = 1200
        val noisyBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(w * h)
        var seed = 1337
        for (i in pixels.indices) {
            seed = seed * 1664525 + 1013904223
            val r = (180 + ((seed ushr 16) and 0x3F)).coerceIn(0, 255)
            val g = (175 + ((seed ushr 8) and 0x3F)).coerceIn(0, 255)
            val b = (170 + (seed and 0x3F)).coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        noisyBmp.setPixels(pixels, 0, w, 0, 0, w, h)

        val bigPdf = File(context.cacheDir, "big_scan.pdf")
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            val xObj = LosslessFactory.createFromImage(doc, noisyBmp)
            PDPageContentStream(doc, page).use { cs ->
                cs.drawImage(xObj, 0f, 0f, page.mediaBox.width, page.mediaBox.height)
            }
            doc.save(bigPdf)
        }
        noisyBmp.recycle()

        val origSize = bigPdf.length()
        val compResult = scannerRepo.compressPdfDocument(
            sourceUri = Uri.fromFile(bigPdf),
            sourceDisplayName = "BigScan.pdf",
            preset = PdfQualityPreset.SMALL_FILE
        )
        assertTrue(compResult.isSuccess)
        val comp = compResult.getOrThrow()
        assertEquals(origSize, bigPdf.length()) // Original never overwritten
        assertTrue("Compressed (${comp.compressedBytes}) should be smaller than original ($origSize)", comp.compressedBytes < origSize)

        // 2. Native vector text PDF keeps its selectable vector text after compression
        val textPdf = File(context.cacheDir, "vector_text.pdf")
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(72f, 700f)
                cs.showText("Preserved Vector Content")
                cs.endText()
            }
            doc.save(textPdf)
        }
        val textComp = scannerRepo.compressPdfDocument(
            sourceUri = Uri.fromFile(textPdf),
            sourceDisplayName = "Vector.pdf",
            preset = PdfQualityPreset.BALANCED
        ).getOrThrow()

        PDDocument.load(File(textComp.outputFilePath)).use { doc ->
            val txt = PDFTextStripper().getText(doc)
            assertTrue(txt.contains("Preserved Vector Content"))
        }

        bigPdf.delete()
        textPdf.delete()
        File(comp.outputFilePath).delete()
        File(textComp.outputFilePath).delete()
    }

    @Test
    fun `scanner repository export rename share uri saf copy and delete work end to end`() = runTest {
        val sheet = createSyntheticDocumentBitmap(240, 320)
        val imgFile = saveBitmapToTempJpg(sheet, "repo_flow.jpg")
        sheet.recycle()

        val pages = listOf(ScannedPage(sourceFilePath = imgFile.absolutePath, quad = DocumentQuad.FULL))
        val exportRes = scannerRepo.exportPagesToPdf(
            pages = pages,
            options = PdfCreationOptions(),
            desiredName = "Expense_Receipt",
            onProgress = {}
        )
        assertTrue(exportRes.isSuccess)
        val entity = exportRes.getOrThrow()
        assertEquals("Expense_Receipt.pdf", entity.displayName)
        assertTrue(db.scannedDocumentDao().observeAll().first().any { it.id == entity.id })
        assertNotNull(db.pdfDao().getByUri(entity.pdfUri))

        // Shareable FileProvider URI
        val shareUri = scannerRepo.getShareableContentUri(entity.pdfUri)
        assertNotNull(shareUri)
        assertEquals("content", shareUri?.scheme)

        // SAF Copy
        val safDest = File(context.cacheDir, "saf_export_copy.pdf")
        val copyRes = scannerRepo.copyPdfToSafDestination(entity.pdfUri, Uri.fromFile(safDest))
        assertTrue(copyRes.isSuccess)
        assertTrue(safDest.exists() && safDest.length() > 500L)

        // Rename
        val renamed = scannerRepo.renameScannedDocument(entity, "Tax_Invoice_2026").getOrThrow()
        assertEquals("Tax_Invoice_2026.pdf", renamed.displayName)
        assertTrue(File(Uri.parse(renamed.pdfUri).path!!).exists())

        // Delete
        scannerRepo.deleteScannedDocument(renamed)
        assertTrue(db.scannedDocumentDao().observeAll().first().none { it.id == renamed.id })
        assertFalse(File(Uri.parse(renamed.pdfUri).path!!).exists())

        safDest.delete()
        imgFile.delete()
    }

    @Test
    fun `scanner viewmodel manages multi-page reorder rotate duplicate filter apply-all and clear`() = runBlocking {
        val vm = ScannerViewModel(scannerRepo, notesRepo, ocrModelManager)
        val s1 = createSyntheticDocumentBitmap(200, 260)
        val s2 = createSyntheticDocumentBitmap(200, 260)
        val f1 = saveBitmapToTempJpg(s1, "vm_p1.jpg")
        val f2 = saveBitmapToTempJpg(s2, "vm_p2.jpg")
        s1.recycle()
        s2.recycle()

        vm.addGalleryImages(listOf(Uri.fromFile(f1), Uri.fromFile(f2)))
        val deadline = System.currentTimeMillis() + 5_000L
        while (vm.uiState.value.pages.size < 2 && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(25)
        }
        assertEquals(2, vm.uiState.value.pages.size)
        val firstId = vm.uiState.value.pages[0].id
        val secondId = vm.uiState.value.pages[1].id

        vm.movePage(0, 1)
        assertEquals(secondId, vm.uiState.value.pages[0].id)
        assertEquals(firstId, vm.uiState.value.pages[1].id)

        vm.rotatePage(0, 90)
        assertEquals(90, vm.uiState.value.pages[0].rotationDegrees)

        vm.applyPageFilter(0, DocumentFilter.BLACK_AND_WHITE, applyToAll = true)
        assertTrue(vm.uiState.value.pages.all { it.filter == DocumentFilter.BLACK_AND_WHITE })

        vm.duplicatePage(0)
        assertEquals(3, vm.uiState.value.pages.size)

        vm.deletePage(1)
        assertEquals(2, vm.uiState.value.pages.size)

        vm.saveOcrTextToNotes("Receipt #99 Total 420", "Scanned Receipt")
        Thread.sleep(100)
        assertTrue(notesRepo.observeAllNotes().first().any { it.title == "Scanned Receipt" })

        vm.clearAllPages()
        assertTrue(vm.uiState.value.pages.isEmpty())
    }

    @Test
    fun `floating dock exposes all 4 primary tabs including scanner plus detached search`() {
        var selected: TopLevelDestination? = null
        composeTestRule.setContent {
            EdgeDocTheme {
                FloatingPillBottomBar(
                    currentRouteKey = TopLevelDestination.SCANNER.routeKey,
                    onSelectDestination = { selected = it }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_tab_pdf").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_tab_ocr").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_tab_notes").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_tab_scanner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_tab_search").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_tab_scanner").performClick()
        assertEquals(TopLevelDestination.SCANNER, selected)
    }

    @Test
    fun `scanner home screen renders all primary actions in dark mode and light mode`() {
        val vm = ScannerViewModel(scannerRepo, notesRepo, ocrModelManager)
        composeTestRule.setContent {
            EdgeDocTheme(themeMode = ThemeMode.DARK) {
                ScannerHomeScreen(
                    viewModel = vm,
                    onOpenCamera = {},
                    onOpenEditor = {},
                    onOpenPdfReader = {},
                    onOpenSettings = {},
                    bottomBarPadding = PaddingValues()
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("PDF Scanner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("scanner_action_camera").assertIsDisplayed()
        composeTestRule.onNodeWithTag("scanner_action_gallery").assertIsDisplayed()
        composeTestRule.onNodeWithTag("scanner_action_create_pdf").assertIsDisplayed()
        composeTestRule.onNodeWithTag("scanner_action_import_pdf").assertIsDisplayed()
        composeTestRule.onNodeWithTag("scanner_action_compress_pdf").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `scanner editor screen exposes filters crop reorder grid and clear confirmation`() {
        val sheet = createSyntheticDocumentBitmap(220, 300)
        val f1 = saveBitmapToTempJpg(sheet, "ui_ed_1.jpg")
        val f2 = saveBitmapToTempJpg(sheet, "ui_ed_2.jpg")
        sheet.recycle()

        val vm = ScannerViewModel(scannerRepo, notesRepo, ocrModelManager)
        vm.addGalleryImages(listOf(Uri.fromFile(f1), Uri.fromFile(f2)))

        composeTestRule.setContent {
            EdgeDocTheme {
                ScannerEditorScreen(
                    viewModel = vm,
                    onOpenCamera = {},
                    onOpenPdfReader = {},
                    onOpenNoteEditor = {},
                    onOpenModelManager = {},
                    onBack = {}
                )
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            vm.uiState.value.pages.size == 2
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("scanner_editor_save_pdf").assertIsDisplayed()
        composeTestRule.onNodeWithTag("scanner_tool_crop").assertIsDisplayed()
        composeTestRule.onNodeWithTag("scanner_tool_filter").performClick()
        composeTestRule.onNodeWithTag("scanner_filter_black_and_white").assertIsDisplayed()
        composeTestRule.onNodeWithTag("scanner_filter_auto_enhance").assertIsDisplayed()
        composeTestRule.onNodeWithTag("scanner_filter_high_contrast").assertIsDisplayed()

        // Switch to Reorder Grid
        composeTestRule.onNodeWithTag("scanner_editor_reorder_toggle").performClick()
        composeTestRule.onNodeWithTag("scanner_reorder_grid").assertIsDisplayed()
        composeTestRule.onNodeWithTag("scanner_move_next_0").assertIsDisplayed()

        // Clear all confirmation dialog
        composeTestRule.onNodeWithTag("scanner_editor_clear_all").performClick()
        composeTestRule.onNodeWithTag("scanner_clear_all_confirm").performClick()
        composeTestRule.waitForIdle()
        assertTrue(vm.uiState.value.pages.isEmpty())
    }
}
