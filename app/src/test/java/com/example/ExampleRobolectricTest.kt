package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.EdgeDocDatabase
import com.example.data.db.NoteEntity
import com.example.data.db.PdfDocumentEntity
import com.example.data.notes.NotesRepository
import com.example.data.ocr.ModelInstallStatus
import com.example.data.ocr.OcrModelManager
import com.example.data.ocr.OcrModelSpec
import com.example.data.pdf.OpenPdfResult
import com.example.data.pdf.PdfPageCache
import com.example.data.pdf.PdfRepository
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import com.example.data.ocr.OcrEngine
import com.example.data.preferences.PreferencesRepository
import com.example.ui.components.FloatingPillBottomBar
import com.example.ui.components.PdfPasswordDialog
import com.example.ui.components.TopLevelDestination
import com.example.ui.components.rememberFloatingDockStyle
import com.example.ui.ocr.OcrHistoryScreen
import com.example.ui.ocr.OcrHomeScreen
import com.example.ui.ocr.OcrViewModel
import com.example.ui.pdf.PdfReaderScreen
import com.example.ui.pdf.PdfReaderUiState
import com.example.ui.pdf.PdfReaderViewModel
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import com.example.ui.theme.EdgeDocTheme
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.flow.first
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: EdgeDocDatabase
    private lateinit var notesRepo: NotesRepository
    private lateinit var pdfRepo: PdfRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, EdgeDocDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        notesRepo = NotesRepository(db.noteDao(), db.ocrHistoryDao())
        pdfRepo = PdfRepository(context, db.pdfDao(), PdfPageCache())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `app_name matches EdgeDoc`() {
        assertEquals("EdgeDoc", context.getString(R.string.app_name))
    }

    @Test
    fun `notes CRUD search and pin ordering works`() = runTest {
        val id1 = notesRepo.saveNote(
            NoteEntity(title = "Meeting Notes", content = "Discuss **Q4** roadmap", isPinned = false)
        )
        val id2 = notesRepo.saveNote(
            NoteEntity(title = "Grocery List", content = "- [ ] Milk\n- [x] Bread", isPinned = true, isChecklistMode = true)
        )

        val all = notesRepo.observeAllNotes().first()
        assertEquals(2, all.size)
        assertEquals(id2, all.first().id)

        val searchHits = notesRepo.searchNotes("roadmap").first()
        assertEquals(1, searchHits.size)
        assertEquals(id1, searchHits.first().id)

        notesRepo.deleteNote(id1)
        assertEquals(1, notesRepo.observeAllNotes().first().size)
    }

    @Test
    fun `ocr history saves imageUri newest first and supports delete and clear`() = runTest {
        val firstId = notesRepo.saveOcrRecord(
            text = "First extraction",
            languageCode = "eng",
            detectedScript = "Latin",
            sourceLabel = "Page1.png",
            imageUri = "content://media/1"
        )
        val secondId = notesRepo.saveOcrRecord(
            text = "Namaste India invoice #402",
            languageCode = "eng",
            detectedScript = "Latin",
            sourceLabel = "Receipt.jpg",
            imageUri = "content://media/2"
        )
        assertNotNull(notesRepo.getOcrRecord(secondId))

        val list = notesRepo.observeOcrHistory().first()
        assertEquals(2, list.size)
        assertEquals("content://media/2", list.first().imageUri)

        val matches = notesRepo.searchOcrHistory("invoice").first()
        assertEquals(1, matches.size)

        notesRepo.deleteOcrRecord(firstId)
        assertEquals(1, notesRepo.observeOcrHistory().first().size)

        notesRepo.clearOcrHistory()
        assertTrue(notesRepo.observeOcrHistory().first().isEmpty())
    }

    @Test
    fun `pdf dao persists encryption flag reading position and search`() = runTest {
        val uri = "content://com.example.docs/sample.pdf"
        db.pdfDao().upsert(
            PdfDocumentEntity(
                uri = uri,
                displayName = "Architecture_Guide.pdf",
                sizeBytes = 204800L,
                lastModified = 1_700_000_000_000L,
                pageCount = 24,
                isEncrypted = true
            )
        )
        db.pdfDao().markOpened(uri, 1_700_000_100_000L, 24)
        db.pdfDao().updateReadingPosition(uri, 7)

        val loaded = db.pdfDao().getByUri(uri)
        assertNotNull(loaded)
        assertEquals(7, loaded?.lastReadPage)
        assertTrue(loaded?.isEncrypted == true)

        val searched = db.pdfDao().searchByName("Architecture").first()
        assertEquals(1, searched.size)
    }

    @Test
    fun `encrypted pdf is detected rejected on wrong password and unlocked on correct password`() = runTest {
        val tempPdf = File(context.cacheDir, "test_encrypted.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage())
            doc.addPage(PDPage())
            val policy = StandardProtectionPolicy("owner123", "secret42", AccessPermission())
            policy.encryptionKeyLength = 128
            doc.protect(policy)
            doc.save(tempPdf)
        }

        val uri = Uri.fromFile(tempPdf)
        val registered = pdfRepo.registerPickedPdf(uri)
        assertTrue(registered.isSuccess)
        assertTrue(registered.getOrThrow().isEncrypted)

        // Opening without password must require password
        val noPass = pdfRepo.openReaderSession(uri.toString(), null)
        assertTrue(noPass is OpenPdfResult.PasswordRequired)

        // Wrong password must fail safely and wipe password array
        val wrongChars = "wrongpass".toCharArray()
        val wrongRes = pdfRepo.validateAndStageUnlock(uri.toString(), wrongChars)
        assertTrue(wrongRes is OpenPdfResult.PasswordRequired)
        assertTrue(wrongChars.all { it == '\u0000' })

        // Correct password must unlock and render page count
        val rightChars = "secret42".toCharArray()
        val okRes = pdfRepo.validateAndStageUnlock(uri.toString(), rightChars)
        assertTrue(okRes is OpenPdfResult.Opened)
        assertTrue(rightChars.all { it == '\u0000' })

        // Consuming staged session returns the unlocked 2-page session
        val handoff = pdfRepo.openReaderSession(uri.toString(), null)
        assertTrue(handoff is OpenPdfResult.Opened)
        val session = (handoff as OpenPdfResult.Opened).session
        assertEquals(2, session.pageCount)
        session.close()
        tempPdf.delete()
    }

    @Test
    fun `normal unencrypted pdf is not marked as encrypted`() = runTest {
        val tempPdf = File(context.cacheDir, "test_normal.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage())
            doc.save(tempPdf)
        }

        val uri = Uri.fromFile(tempPdf)
        val inspected = pdfRepo.inspectPdf(uri)
        assertFalse(inspected.isEncrypted)
        tempPdf.delete()
    }

    @Test
    fun `password dialog renders required controls and forwards submitted password`() {
        var submitted = ""
        composeTestRule.setContent {
            EdgeDocTheme {
                PdfPasswordDialog(
                    documentTitle = "Confidential.pdf",
                    errorMessage = "Incorrect password. Please try again.",
                    isValidating = false,
                    onOpenPdf = { submitted = it },
                    onCancel = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Password Protected PDF").assertIsDisplayed()
        composeTestRule.onNodeWithText("This PDF is password protected. Enter the password to open it.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_password_error").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_password_visibility_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_password_input").performTextInput("secret42")
        composeTestRule.onNodeWithTag("pdf_password_open_button").performClick()
        assertEquals("secret42", submitted)
    }

    @Test
    fun `ocr model manager initializes cleanly without pretending models are installed`() = runTest {
        val manager = OcrModelManager(context)
        assertFalse(manager.isModelUsable(OcrModelSpec.LATIN))
        assertFalse(manager.isModelUsable(OcrModelSpec.DEVANAGARI))
        val states = manager.modelsState.value
        assertEquals(ModelInstallStatus.NOT_INSTALLED, states["eng"]?.status)
        assertEquals(ModelInstallStatus.NOT_INSTALLED, states["hin"]?.status)
    }

    @Test
    fun `ocr model manager blocks deletion while model is actively in use`() = runTest {
        val manager = OcrModelManager(context)
        manager.acquireModelUse("eng")
        val deleteResult = manager.deleteModel(OcrModelSpec.LATIN)
        assertTrue(deleteResult.isFailure)
        manager.releaseModelUse("eng")
    }

    @Test
    fun `ocr home screen hides language chips and exposes dedicated history button and expanded text workspace`() {
        val modelManager = OcrModelManager(context)
        val ocrViewModel = OcrViewModel(
            ocrEngine = OcrEngine(context, modelManager),
            modelManager = modelManager,
            notesRepository = notesRepo,
            preferencesRepository = PreferencesRepository(context)
        )
        ocrViewModel.updateExtractedText("Line 1\nLine 2\nSample OCR document content")

        var historyClicked = false
        composeTestRule.setContent {
            EdgeDocTheme {
                OcrHomeScreen(
                    viewModel = ocrViewModel,
                    onOpenCamera = {},
                    onOpenHistory = { historyClicked = true },
                    onOpenModelManager = {},
                    onOpenNoteEditor = {},
                    onOpenSettings = {},
                    bottomBarPadding = PaddingValues()
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("ocr_history_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("Auto").assertDoesNotExist()
        composeTestRule.onNodeWithText("English / Hinglish").assertDoesNotExist()
        composeTestRule.onNodeWithText("Save History").assertDoesNotExist()
        composeTestRule.onNodeWithTag("ocr_result_text_field").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ocr_edit_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ocr_copy_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ocr_share_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ocr_save_notes_button").assertIsDisplayed()

        composeTestRule.onNodeWithTag("ocr_history_button").performClick()
        assertTrue(historyClicked)
    }

    @Test
    fun `ocr history screen renders saved items and clear all confirmation`() = runTest {
        val recordId = notesRepo.saveOcrRecord(
            text = "Saved invoice total Rs 450",
            languageCode = "eng",
            detectedScript = "Latin",
            sourceLabel = "Receipt_450.png",
            imageUri = null
        )
        val modelManager = OcrModelManager(context)
        val ocrViewModel = OcrViewModel(
            ocrEngine = OcrEngine(context, modelManager),
            modelManager = modelManager,
            notesRepository = notesRepo,
            preferencesRepository = PreferencesRepository(context)
        )

        composeTestRule.setContent {
            EdgeDocTheme {
                OcrHistoryScreen(
                    viewModel = ocrViewModel,
                    onOpenRecordDetail = {},
                    onBack = {}
                )
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("ocr_history_card_$recordId"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Receipt_450.png").assertIsDisplayed()
        composeTestRule.onNodeWithText("English / Latin").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ocr_clear_all_history_button").performClick()
        composeTestRule.onNodeWithText("Clear All OCR History?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ocr_clear_all_confirm").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("No OCR History"))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `floating pill bottom bar renders 3-icon capsule and detached search button`() {
        var selected: TopLevelDestination? = null
        composeTestRule.setContent {
            EdgeDocTheme {
                FloatingPillBottomBar(
                    currentRouteKey = TopLevelDestination.OCR.routeKey,
                    onSelectDestination = { selected = it }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_tab_pdf").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_tab_ocr").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_tab_notes").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_tab_search").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_tab_notes").performClick()
        assertEquals(TopLevelDestination.NOTES, selected)

        composeTestRule.onNodeWithTag("nav_tab_search").performClick()
        assertEquals(TopLevelDestination.SEARCH, selected)
    }

    @Test
    fun `pdf session searches words across pages and returns normalized highlight boxes`() = runTest {
        val tempPdf = File(context.cacheDir, "searchable_test.pdf")
        PDDocument().use { doc ->
            val p1 = PDPage()
            doc.addPage(p1)
            PDPageContentStream(doc, p1).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(72f, 700f)
                cs.showText("Welcome to EdgeDoc reader")
                cs.endText()
            }

            val p2 = PDPage()
            doc.addPage(p2)
            PDPageContentStream(doc, p2).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(72f, 700f)
                cs.showText("Encrypted Quantum invoice reference")
                cs.endText()
            }

            val policy = StandardProtectionPolicy("owner", "pass99", AccessPermission())
            policy.encryptionKeyLength = 128
            doc.protect(policy)
            doc.save(tempPdf)
        }

        val uri = Uri.fromFile(tempPdf)
        val openResult = pdfRepo.openReaderSession(uri.toString(), "pass99".toCharArray())
        assertTrue(openResult is OpenPdfResult.Opened)
        val session = (openResult as OpenPdfResult.Opened).session

        val matches = session.searchWord("quantum")
        assertEquals(1, matches.size)
        assertEquals(1, matches.first().pageIndex)
        assertTrue(matches.first().highlights.isNotEmpty())
        val box = matches.first().highlights.first()
        assertTrue(box.leftNorm in 0f..1f && box.rightNorm > box.leftNorm)
        assertTrue(box.topNorm in 0f..1f && box.bottomNorm > box.topNorm)

        val rendered = session.renderPage(0, 480)
        assertNotNull(rendered)
        session.close()
        tempPdf.delete()
    }

    @Test
    fun `pdf reader dock exposes page up down go to page and word search controls`() {
        val tempPdf = File(context.cacheDir, "reader_dock_test.pdf")
        PDDocument().use { doc ->
            val p1 = PDPage()
            doc.addPage(p1)
            PDPageContentStream(doc, p1).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(72f, 700f)
                cs.showText("Page one alpha")
                cs.endText()
            }
            val p2 = PDPage()
            doc.addPage(p2)
            PDPageContentStream(doc, p2).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(72f, 700f)
                cs.showText("Page two omega targetword")
                cs.endText()
            }
            val policy = StandardProtectionPolicy("owner", "dock123", AccessPermission())
            policy.encryptionKeyLength = 128
            doc.protect(policy)
            doc.save(tempPdf)
        }

        val uri = Uri.fromFile(tempPdf)
        kotlinx.coroutines.runBlocking {
            pdfRepo.validateAndStageUnlock(uri.toString(), "dock123".toCharArray())
        }
        val readerVm = PdfReaderViewModel(uri.toString(), pdfRepo)

        composeTestRule.setContent {
            EdgeDocTheme {
                PdfReaderScreen(
                    viewModel = readerVm,
                    onBack = {}
                )
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            readerVm.uiState.value is PdfReaderUiState.Ready
        }
        composeTestRule.onNodeWithTag("pdf_page_up").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_goto_page").assertIsDisplayed()
        composeTestRule.onNodeWithText("1 / 2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_page_down").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_search_button").assertIsDisplayed()

        // Page Down -> Page 2
        composeTestRule.onNodeWithTag("pdf_page_down").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, (readerVm.uiState.value as PdfReaderUiState.Ready).currentPage)

        // Go to Page dialog -> jump back to Page 1
        composeTestRule.onNodeWithTag("pdf_goto_page").performClick()
        composeTestRule.onNodeWithTag("pdf_goto_page_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_goto_page_confirm").performClick()
        composeTestRule.waitForIdle()

        // Word search panel -> search "targetword" -> jumps to page 2 (index 1)
        composeTestRule.onNodeWithTag("pdf_search_button").performClick()
        composeTestRule.onNodeWithTag("pdf_word_search_input").performTextInput("targetword")
        composeTestRule.waitForIdle()
        assertEquals("targetword", (readerVm.uiState.value as PdfReaderUiState.Ready).searchQuery)
        composeTestRule.onNodeWithTag("pdf_word_search_submit").performClick()
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            (readerVm.uiState.value as? PdfReaderUiState.Ready)?.hasSearched == true
        }
        val readyAfterSearch = readerVm.uiState.value as PdfReaderUiState.Ready
        assertEquals(1, readyAfterSearch.searchMatches.size)
        assertEquals(1, readyAfterSearch.searchMatches.first().pageIndex)
        composeTestRule.onNodeWithTag("pdf_search_match_count").assertIsDisplayed()
        composeTestRule.onNodeWithText("1/1").assertIsDisplayed()

        tempPdf.delete()
    }

    @Test
    fun `floating dock adapts to Monet colorScheme and supports swipe scrub switching`() {
        val customPrimary = Color(0xFF2E7D32)
        val customPrimaryContainer = Color(0xFFC8E6C9)
        val customSurfaceHigh = Color(0xFFE8F5E9)
        var capturedSearchBg: Color? = null
        var capturedActivePill: Color? = null
        var capturedPillBg: Color? = null
        val scrubFractions = mutableListOf<Float>()
        var scrubResult: TopLevelDestination? = null

        composeTestRule.setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = customPrimary,
                    primaryContainer = customPrimaryContainer,
                    surfaceContainerHigh = customSurfaceHigh
                )
            ) {
                val style = rememberFloatingDockStyle()
                capturedSearchBg = style.searchCircleBg
                capturedActivePill = style.activeIndicator
                capturedPillBg = style.pillBackground

                FloatingPillBottomBar(
                    currentRouteKey = TopLevelDestination.NOTES.routeKey,
                    hapticsEnabled = true,
                    onScrubProgress = { scrubFractions += it },
                    onScrubFinished = { scrubResult = it },
                    onSelectDestination = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        assertEquals(customPrimary, capturedSearchBg)
        assertEquals(customPrimaryContainer, capturedActivePill)
        assertEquals(customSurfaceHigh, capturedPillBg)

        // Swiping left from Notes across the capsule scrubs back toward OCR / PDF
        composeTestRule.onNodeWithTag("nav_tab_notes").performTouchInput {
            swipeLeft(startX = centerX, endX = centerX - 300f, durationMillis = 250)
        }
        composeTestRule.waitForIdle()
        assertTrue(scrubFractions.isNotEmpty())
        assertTrue(scrubResult == TopLevelDestination.PDF || scrubResult == TopLevelDestination.OCR)
    }

    @Test
    fun `settings screen shows Created by Vikas Meena credit and dock haptics toggle`() {
        val prefsRepo = PreferencesRepository(context)
        val modelManager = OcrModelManager(context)
        val settingsVm = SettingsViewModel(
            preferencesRepository = prefsRepo,
            ocrModelManager = modelManager,
            pdfRepository = pdfRepo,
            notesRepository = notesRepo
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
        composeTestRule.onNodeWithTag("dock_haptics_switch").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("dock_haptics_switch").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_lazy_list")
            .performScrollToNode(hasTestTag("settings_creator_credit"))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_creator_credit").assertIsDisplayed()
        composeTestRule.onNodeWithText("Created by Vikas Meena").assertIsDisplayed()
    }
}
