package com.example

import android.content.Context
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.EdgeDocDatabase
import com.example.data.db.PdfDocumentEntity
import com.example.data.notes.NotesRepository
import com.example.data.ocr.OcrModelManager
import com.example.data.pdf.HighlightColorOption
import com.example.data.pdf.NormRect
import com.example.data.pdf.OnlineDownloadProgress
import com.example.data.pdf.PdfAnnotationsRepository
import com.example.data.pdf.PdfDocumentInspectorHelper
import com.example.data.pdf.PdfLinkTarget
import com.example.data.pdf.PdfNetworkRepository
import com.example.data.pdf.PdfPageCache
import com.example.data.pdf.PdfPageTextContent
import com.example.data.pdf.PdfRepository
import com.example.data.pdf.SignaturePoint
import com.example.data.pdf.SignatureStroke
import com.example.data.preferences.PdfPageBackground
import com.example.data.preferences.PdfScrollOrientation
import com.example.data.preferences.PreferencesRepository
import com.example.ui.pdf.PdfReaderScreen
import com.example.ui.pdf.PdfReaderUiState
import com.example.ui.pdf.PdfReaderViewModel
import com.example.ui.pdf.PdfTextModeView
import com.example.ui.pdf.PdfTextSelectionToolbar
import com.example.ui.pdf.PdfToolsSheetType
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import com.example.ui.theme.EdgeDocTheme
import com.sun.net.httpserver.HttpServer
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageXYZDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfAdvancedFeaturesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: EdgeDocDatabase
    private lateinit var pdfRepo: PdfRepository
    private lateinit var annotationsRepo: PdfAnnotationsRepository
    private lateinit var networkRepo: PdfNetworkRepository
    private lateinit var prefsRepo: PreferencesRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, EdgeDocDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        pdfRepo = PdfRepository(context, db.pdfDao(), PdfPageCache())
        annotationsRepo = PdfAnnotationsRepository(
            context = context,
            highlightDao = db.pdfHighlightDao(),
            noteDao = db.pdfNoteDao(),
            savedSignatureDao = db.savedSignatureDao(),
            placedSignatureDao = db.pdfPlacedSignatureDao()
        )
        networkRepo = PdfNetworkRepository(
            context = context,
            pdfDao = db.pdfDao(),
            onlinePdfCacheDao = db.onlinePdfCacheDao(),
            pdfRepository = pdfRepo
        )
        prefsRepo = PreferencesRepository(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun createRichSamplePdf(file: File, includeOutline: Boolean = true): File {
        PDDocument().use { doc ->
            val p1 = PDPage()
            val p2 = PDPage()
            doc.addPage(p1)
            doc.addPage(p2)

            PDPageContentStream(doc, p1).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                cs.newLineAtOffset(72f, 700f)
                cs.showText("Chapter One Introduction")
                cs.newLineAtOffset(0f, -24f)
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.showText("EdgeDoc offline productivity reader paragraph.")
                cs.endText()
            }

            PDPageContentStream(doc, p2).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(72f, 700f)
                cs.showText("Second Page Reference Section")
                cs.endText()
            }

            // Internal GoTo link + External HTTPS link on page 1 + rejected unsafe javascript link
            val internalLink = PDAnnotationLink().apply {
                rectangle = PDRectangle(72f, 650f, 180f, 670f)
                action = PDActionGoTo().apply {
                    destination = PDPageXYZDestination().apply { page = p2 }
                }
            }
            val externalLink = PDAnnotationLink().apply {
                rectangle = PDRectangle(72f, 610f, 250f, 630f)
                action = PDActionURI().apply { uri = "https://edgedoc.example.org/docs" }
            }
            val unsafeLink = PDAnnotationLink().apply {
                rectangle = PDRectangle(72f, 570f, 250f, 590f)
                action = PDActionURI().apply { uri = "javascript:alert(1)" }
            }
            p1.annotations = listOf(internalLink, externalLink, unsafeLink)

            if (includeOutline) {
                val outline = PDDocumentOutline()
                val ch1 = PDOutlineItem().apply {
                    title = "1. Introduction"
                    setDestination(p1)
                }
                val sec1 = PDOutlineItem().apply {
                    title = "1.1 Overview"
                    setDestination(p1)
                }
                val ch2 = PDOutlineItem().apply {
                    title = "2. Reference"
                    setDestination(p2)
                }
                ch1.addLast(sec1)
                outline.addLast(ch1)
                outline.addLast(ch2)
                doc.documentCatalog.documentOutline = outline
            }

            doc.documentInformation.apply {
                title = "EdgeDoc Spec"
                author = "Vikas Meena"
                subject = "Mobile PDF Reader"
                creator = "EdgeDoc Test Suite"
            }

            doc.save(file)
        }
        return file
    }

    @Test
    fun `feature 1 and 5 - extracts real nested TOC outline and file metadata properties cleanly`() {
        val sample = createRichSamplePdf(File(context.cacheDir, "toc_props.pdf"), includeOutline = true)
        val noToc = createRichSamplePdf(File(context.cacheDir, "no_toc.pdf"), includeOutline = false)

        PDDocument.load(sample).use { doc ->
            val outline = PdfDocumentInspectorHelper.extractOutline(doc)
            assertEquals(2, outline.size)
            assertEquals("1. Introduction", outline[0].title)
            assertEquals(0, outline[0].pageIndex)
            assertEquals(1, outline[0].children.size)
            assertEquals("1.1 Overview", outline[0].children[0].title)
            assertEquals("2. Reference", outline[1].title)
            assertEquals(1, outline[1].pageIndex)

            val props = PdfDocumentInspectorHelper.extractFileProperties(
                doc = doc,
                displayName = "toc_props.pdf",
                sizeBytes = sample.length(),
                uriString = Uri.fromFile(sample).toString(),
                isEncrypted = false,
                pageCount = doc.numberOfPages,
                sourceUrl = null
            )
            assertEquals("EdgeDoc Spec", props.title)
            assertEquals("Vikas Meena", props.author)
            assertEquals("Mobile PDF Reader", props.subject)
            assertEquals(2, props.pageCount)
            assertNotNull(props.pageDimensions)
            assertNull(props.keywords) // Blank metadata omitted
        }

        PDDocument.load(noToc).use { doc ->
            val emptyOutline = PdfDocumentInspectorHelper.extractOutline(doc)
            assertTrue(emptyOutline.isEmpty())
        }

        sample.delete()
        noToc.delete()
    }

    @Test
    fun `feature 2 and 10 - extracts single page text words and safe PDF internal & external links`() {
        val sample = createRichSamplePdf(File(context.cacheDir, "links_text.pdf"))
        PDDocument.load(sample).use { doc ->
            val p1Content = PdfDocumentInspectorHelper.extractSinglePageTextAndWords(doc, 0)
            assertTrue(p1Content.plainText.contains("Chapter One Introduction"))
            assertFalse(p1Content.plainText.contains("Second Page Reference Section"))
            assertTrue(p1Content.words.any { it.text == "EdgeDoc" })

            val selection = PdfDocumentInspectorHelper.buildSelectionFromWordIndices(
                words = p1Content.words,
                pageIndex = 0,
                rawStartIdx = 0,
                rawEndIdx = 2
            )
            assertNotNull(selection)
            assertEquals("Chapter One Introduction", selection?.selectedText)

            val links = PdfDocumentInspectorHelper.extractPageLinks(doc, 0)
            // Unsafe javascript: link must be filtered out; internal + external must remain
            assertEquals(2, links.size)
            assertTrue(links.any { it.target == PdfLinkTarget.InternalPage(1) })
            assertTrue(links.any { it.target == PdfLinkTarget.ExternalUri("https://edgedoc.example.org/docs") })
        }
        sample.delete()
    }

    @Test
    fun `feature 3 7 and 8 - highlights notes per-document isolation and PDF signature embedding persist`() = runTest {
        val sample = createRichSamplePdf(File(context.cacheDir, "annotations_test.pdf"))
        val signedOut = File(context.cacheDir, "signed_output.pdf")
        val docAUri = Uri.fromFile(sample).toString()
        val docBUri = "content://other/doc_b.pdf"

        // Highlights with 6-color support
        val hlId = annotationsRepo.addHighlight(
            documentUri = docAUri,
            pageIndex = 0,
            selectedText = "EdgeDoc offline",
            color = HighlightColorOption.PURPLE,
            rects = listOf(NormRect(0.1f, 0.2f, 0.4f, 0.24f))
        )
        var highlightsA = annotationsRepo.observeHighlights(docAUri).first()
        assertEquals(1, highlightsA.size)
        assertEquals(HighlightColorOption.PURPLE, highlightsA.first().color)

        annotationsRepo.updateHighlightColor(hlId, HighlightColorOption.GREEN)
        highlightsA = annotationsRepo.observeHighlights(docAUri).first()
        assertEquals(HighlightColorOption.GREEN, highlightsA.first().color)

        // Document-scoped notes strictly isolated per documentUri
        annotationsRepo.saveDocumentNote(
            documentUri = docAUri,
            pageIndex = 1,
            anchorText = "Reference Section",
            title = "Review",
            content = "Check page 2 reference"
        )
        val notesA = annotationsRepo.observeDocumentNotes(docAUri).first()
        val notesB = annotationsRepo.observeDocumentNotes(docBUri).first()
        assertEquals(1, notesA.size)
        assertTrue(notesB.isEmpty())

        // Reusable signature template + placed signature + visual embed onto PDF
        val strokes = listOf(
            SignatureStroke(listOf(SignaturePoint(0.1f, 0.8f), SignaturePoint(0.9f, 0.2f)))
        )
        val sigId = annotationsRepo.saveSignatureTemplate("Vikas", strokes, AndroidColor.BLACK)
        assertEquals(1, annotationsRepo.observeSavedSignatures().first().size)

        annotationsRepo.placeSignatureOnPage(
            documentUri = docAUri,
            pageIndex = 0,
            signatureId = sigId,
            strokes = strokes,
            strokeColorArgb = AndroidColor.BLACK,
            normX = 0.3f,
            normY = 0.6f,
            normWidth = 0.35f,
            normHeight = 0.14f
        )
        val placed = annotationsRepo.observePlacedSignatures(docAUri).first()
        assertEquals(1, placed.size)

        val embedded = PdfDocumentInspectorHelper.embedSignaturesIntoLocalFile(
            sourceFile = sample,
            destFile = signedOut,
            signaturesByPage = mapOf(
                0 to listOf(strokes to Triple(NormRect(0.3f, 0.6f, 0.65f, 0.74f), AndroidColor.BLACK, 1f))
            )
        )
        assertTrue(embedded)
        assertTrue(signedOut.exists() && signedOut.length() > 0L)
        PDDocument.load(signedOut).use { doc -> assertEquals(2, doc.numberOfPages) }

        sample.delete()
        signedOut.delete()
    }

    @Test
    fun `feature 6 - online PDF validates URL streams download caches locally and rejects non-PDF responses`() = runBlocking {
        assertTrue(networkRepo.validatePdfUrl("ftp://example.com/a.pdf").isFailure)
        assertTrue(networkRepo.validatePdfUrl("not-a-url").isFailure)
        assertTrue(networkRepo.validatePdfUrl("https://example.org/file.pdf").isSuccess)

        val pdfFile = createRichSamplePdf(File(context.cacheDir, "server_sample.pdf"))
        val pdfBytes = pdfFile.readBytes()

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/valid.pdf") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/pdf")
            exchange.sendResponseHeaders(200, pdfBytes.size.toLong())
            exchange.responseBody.use { it.write(pdfBytes) }
        }
        server.createContext("/bad.html") { exchange ->
            val html = "<html><body>Not a PDF</body></html>".toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/html")
            exchange.sendResponseHeaders(200, html.size.toLong())
            exchange.responseBody.use { it.write(html) }
        }
        server.start()

        try {
            val port = server.address.port
            val events1 = networkRepo.downloadOnlinePdf("http://127.0.0.1:$port/valid.pdf").toList()
            val completed = events1.filterIsInstance<OnlineDownloadProgress.Completed>().firstOrNull()
            assertNotNull(completed)
            assertFalse(completed!!.fromCache)

            // Re-opening same URL should resolve from local cache without network
            val eventsCached = networkRepo.downloadOnlinePdf("http://127.0.0.1:$port/valid.pdf").toList()
            val completedCached = eventsCached.filterIsInstance<OnlineDownloadProgress.Completed>().firstOrNull()
            assertTrue(completedCached?.fromCache == true)

            // HTML response must be cleanly rejected
            val badEvents = networkRepo.downloadOnlinePdf("http://127.0.0.1:$port/bad.html").toList()
            assertTrue(badEvents.any { it is OnlineDownloadProgress.Error })
        } finally {
            server.stop(0)
            pdfFile.delete()
        }
    }

    @Test
    fun `feature 4 - text selection contextual toolbar renders 6 colors and 6 ordered actions`() {
        val clicks = mutableListOf<String>()
        var pickedColor: HighlightColorOption? = null

        composeTestRule.setContent {
            EdgeDocTheme {
                PdfTextSelectionToolbar(
                    selectedColorKey = "YELLOW",
                    onHighlightColorClick = { pickedColor = it },
                    onCopy = { clicks += "Copy" },
                    onShare = { clicks += "Share" },
                    onSearchOnline = { clicks += "SearchOnline" },
                    onAddNote = { clicks += "AddNote" },
                    onTranslate = { clicks += "Translate" },
                    onClose = { clicks += "Close" }
                )
            }
        }

        composeTestRule.waitForIdle()
        HighlightColorOption.entries.forEach { color ->
            composeTestRule.onNodeWithTag("pdf_highlight_color_${color.key.lowercase()}").assertIsDisplayed()
        }
        composeTestRule.onNodeWithTag("pdf_highlight_color_blue").performClick()
        assertEquals(HighlightColorOption.BLUE, pickedColor)

        composeTestRule.onNodeWithTag("pdf_sel_copy").performClick()
        composeTestRule.onNodeWithTag("pdf_sel_share").performClick()
        composeTestRule.onNodeWithTag("pdf_sel_search_online").performClick()
        composeTestRule.onNodeWithTag("pdf_sel_add_note").performClick()
        composeTestRule.onNodeWithTag("pdf_sel_translate").performClick()
        composeTestRule.onNodeWithTag("pdf_sel_close").performClick()

        assertEquals(listOf("Copy", "Share", "SearchOnline", "AddNote", "Translate", "Close"), clicks)
    }

    @Test
    fun `feature 9 11 12 and 13 - reload preserves page and annotations, text mode toggles, and settings persist`() = runTest {
        val sample = createRichSamplePdf(File(context.cacheDir, "reload_and_scroll.pdf"))
        val uriStr = Uri.fromFile(sample).toString()

        db.pdfDao().upsert(
            PdfDocumentEntity(
                uri = uriStr,
                displayName = "reload_and_scroll.pdf",
                sizeBytes = sample.length(),
                lastModified = sample.lastModified(),
                pageCount = 2,
                lastReadPage = 1
            )
        )
        annotationsRepo.addHighlight(
            documentUri = uriStr,
            pageIndex = 1,
            selectedText = "Second Page",
            color = HighlightColorOption.ORANGE,
            rects = listOf(NormRect(0.1f, 0.2f, 0.5f, 0.25f))
        )

        val vm = PdfReaderViewModel(
            uriString = uriStr,
            pdfRepository = pdfRepo,
            pdfAnnotationsRepository = annotationsRepo,
            pdfNetworkRepository = networkRepo,
            preferencesRepository = prefsRepo
        )

        composeTestRule.setContent {
            EdgeDocTheme {
                PdfReaderScreen(viewModel = vm, onBack = {})
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            ShadowLooper.idleMainLooper()
            vm.uiState.value is PdfReaderUiState.Ready
        }
        val ready = vm.uiState.value as PdfReaderUiState.Ready
        assertEquals(1, ready.currentPage)
        assertEquals(1, ready.highlights.size)

        // Reload must preserve page index 1 and Room highlight while incrementing reloadRevision
        vm.reloadDocument()
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            ShadowLooper.idleMainLooper()
            (vm.uiState.value as? PdfReaderUiState.Ready)?.reloadRevision == 1
        }
        val reloaded = vm.uiState.value as PdfReaderUiState.Ready
        assertEquals(1, reloaded.currentPage)
        assertEquals(1, reloaded.highlights.size)

        // Switch scroll orientation preference to HORIZONTAL_PAGED and verify horizontal pager renders
        prefsRepo.setPdfScrollOrientation(PdfScrollOrientation.HORIZONTAL_PAGED)
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            (vm.uiState.value as? PdfReaderUiState.Ready)?.scrollOrientation == PdfScrollOrientation.HORIZONTAL_PAGED
        }
        composeTestRule.onNodeWithTag("pdf_horizontal_pager").assertIsDisplayed()

        // Toggle Text Mode and exit back cleanly
        vm.toggleTextMode()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            (vm.uiState.value as? PdfReaderUiState.Ready)?.isTextMode == true
        }
        composeTestRule.onNodeWithTag("pdf_text_mode_container").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_text_mode_exit").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            (vm.uiState.value as? PdfReaderUiState.Ready)?.isTextMode == false
        }

        // Open TOC sheet and verify real chapter item appears
        vm.openToolsSheet(PdfToolsSheetType.TOC)
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("1. Introduction"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("1. Introduction").assertIsDisplayed()

        sample.delete()
    }

    @Test
    fun `feature 9 standalone - text mode displays reflowed text and updates font size`() {
        var fontSize = 17
        var exited = false
        composeTestRule.setContent {
            EdgeDocTheme {
                PdfTextModeView(
                    title = "Spec.pdf",
                    pageCount = 1,
                    initialPage = 0,
                    fontSizeSp = fontSize,
                    nightMode = false,
                    pageBackground = PdfPageBackground.WARM_SEPIA,
                    onFontSizeChange = { fontSize = it },
                    onCurrentPageChanged = {},
                    onLoadPageText = { idx, _ ->
                        PdfPageTextContent(idx, "Clean reflowed paragraph text.", emptyList())
                    },
                    onCopyPageText = {},
                    onExitTextMode = { exited = true },
                    onBack = {}
                )
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("Clean reflowed paragraph text."))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("pdf_text_mode_font_plus").performClick()
        assertEquals(19, fontSize)
        composeTestRule.onNodeWithTag("pdf_text_mode_exit").performClick()
        assertTrue(exited)
    }

    @Test
    fun `feature 11 - settings screen exposes PDF reader settings controls`() {
        val modelManager = OcrModelManager(context)
        val settingsVm = SettingsViewModel(
            preferencesRepository = prefsRepo,
            ocrModelManager = modelManager,
            pdfRepository = pdfRepo,
            notesRepository = NotesRepository(db.noteDao(), db.ocrHistoryDao())
        )

        composeTestRule.setContent {
            EdgeDocTheme {
                SettingsScreen(
                    viewModel = settingsVm,
                    onOpenModelManager = {},
                    onBack = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_lazy_list")
            .performScrollToNode(hasTestTag("pdf_setting_scroll_horizontal_paged"))
        composeTestRule.onNodeWithTag("pdf_setting_scroll_horizontal_paged").performClick()
        composeTestRule.onNodeWithTag("settings_lazy_list")
            .performScrollToNode(hasTestTag("pdf_setting_remember_pos_switch"))
        composeTestRule.onNodeWithTag("pdf_setting_remember_pos_switch")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `room MIGRATION_2_3 upgrades existing v2 database preserving user data and enabling v3 tables`() = runTest {
        val dbName = "edgedoc_migration_v2_test.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val legacyDb = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        legacyDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `pdf_documents` (
                `uri` TEXT NOT NULL PRIMARY KEY,
                `displayName` TEXT NOT NULL,
                `sizeBytes` INTEGER NOT NULL,
                `lastModified` INTEGER NOT NULL,
                `pageCount` INTEGER NOT NULL,
                `lastOpenedAt` INTEGER NOT NULL,
                `lastReadPage` INTEGER NOT NULL,
                `thumbnailPath` TEXT,
                `isEncrypted` INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        legacyDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `notes` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `title` TEXT NOT NULL,
                `content` TEXT NOT NULL,
                `isPinned` INTEGER NOT NULL,
                `isChecklistMode` INTEGER NOT NULL,
                `attachedPdfUri` TEXT,
                `attachedPdfName` TEXT,
                `sourceOcrId` INTEGER,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        legacyDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `ocr_history` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `extractedText` TEXT NOT NULL,
                `languageCode` TEXT NOT NULL,
                `detectedScript` TEXT NOT NULL,
                `sourceLabel` TEXT NOT NULL,
                `imageUri` TEXT,
                `createdAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        legacyDb.execSQL(
            "INSERT INTO `pdf_documents` VALUES ('file:///legacy.pdf', 'legacy.pdf', 1024, 1000, 3, 2000, 2, NULL, 0)"
        )
        legacyDb.execSQL("PRAGMA user_version = 2")
        legacyDb.close()

        val upgradedDb = Room.databaseBuilder(context, EdgeDocDatabase::class.java, dbName)
            .addMigrations(
                EdgeDocDatabase.MIGRATION_1_2,
                EdgeDocDatabase.MIGRATION_2_3,
                EdgeDocDatabase.MIGRATION_3_4,
                EdgeDocDatabase.MIGRATION_4_5
            )
            .allowMainThreadQueries()
            .build()

        val preservedPdf = upgradedDb.pdfDao().getByUri("file:///legacy.pdf")
        assertNotNull(preservedPdf)
        assertEquals(2, preservedPdf?.lastReadPage)
        assertTrue(upgradedDb.pdfHighlightDao().observeByDocument("file:///legacy.pdf").first().isEmpty())
        assertTrue(upgradedDb.pdfNoteDao().observeByDocument("file:///legacy.pdf").first().isEmpty())

        upgradedDb.close()
        dbFile.delete()
    }
}
