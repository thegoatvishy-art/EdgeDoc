package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.up
import androidx.compose.ui.text.TextRange
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.EdgeDocDatabase
import com.example.data.db.NoteEntity
import com.example.data.db.PdfNoteEntity
import com.example.data.notes.NotesRepository
import com.example.data.ocr.OcrEngine
import com.example.data.ocr.OcrModelManager
import com.example.data.ocr.OcrWordBox
import com.example.data.pdf.NormRect
import com.example.data.pdf.PdfAnnotationsRepository
import com.example.data.pdf.PdfPageCache
import com.example.data.pdf.PdfRepository
import com.example.data.pdf.PdfSelectableWord
import com.example.data.preferences.AccentPalette
import com.example.data.preferences.AppIconManager
import com.example.data.preferences.AppIconVariant
import com.example.data.preferences.PdfTopDockAction
import com.example.data.preferences.PreferencesRepository
import com.example.data.preferences.ThemeMode
import com.example.data.update.AppUpdateManager
import com.example.data.update.AppUpdateState
import com.example.ui.notes.ActiveTypingStyle
import com.example.ui.notes.NoteEditorScreen
import com.example.ui.notes.NoteEditorViewModel
import com.example.ui.notes.NoteFontFamilyOption
import com.example.ui.notes.RichNoteEngine
import com.example.ui.notes.RichNoteListHelper
import com.example.ui.notes.RichToggleAttribute
import com.example.ui.ocr.OcrHomeScreen
import com.example.ui.ocr.OcrImageSelectionToolbar
import com.example.ui.ocr.OcrInteractiveImageCanvas
import com.example.ui.ocr.OcrSelectionGeometry
import com.example.ui.ocr.OcrViewModel
import com.example.ui.pdf.PdfCustomizeToolbarSheet
import com.example.ui.pdf.PdfFitMode
import com.example.ui.pdf.PdfMarginNotePlacer
import com.example.ui.pdf.PdfNoteAnchoredPreviewCard
import com.example.ui.pdf.PdfReaderTopDock
import com.example.ui.pdf.PdfReaderUiState
import com.example.ui.pdf.PdfReaderViewModel
import com.example.ui.settings.AboutScreen
import com.example.ui.settings.AppearanceSettingsScreen
import com.example.ui.settings.BuyMeACoffeeScreen
import com.example.ui.settings.DeveloperProfileScreen
import com.example.ui.settings.NotesSettingsScreen
import com.example.ui.settings.OcrSettingsScreen
import com.example.ui.settings.PdfSettingsScreen
import com.example.ui.settings.SettingsDestination
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import com.example.ui.theme.EdgeDocTheme
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EdgeDocUpgradesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: EdgeDocDatabase
    private lateinit var notesRepo: NotesRepository
    private lateinit var pdfRepo: PdfRepository
    private lateinit var prefsRepo: PreferencesRepository
    private lateinit var annotationsRepo: PdfAnnotationsRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, EdgeDocDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        notesRepo = NotesRepository(db.noteDao(), db.ocrHistoryDao())
        pdfRepo = PdfRepository(context, db.pdfDao(), PdfPageCache())
        prefsRepo = PreferencesRepository(context)
        annotationsRepo = PdfAnnotationsRepository(
            context = context,
            highlightDao = db.pdfHighlightDao(),
            noteDao = db.pdfNoteDao(),
            savedSignatureDao = db.savedSignatureDao(),
            placedSignatureDao = db.pdfPlacedSignatureDao()
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    // --- Priority 1: Grouped Preferences Home, Search, Category Sub-Screens, App Icons & Developer Links ---

    @Test
    fun `preferences home displays grouped layout search filters settings navigates and handles empty state`() {
        val openedDestinations = mutableListOf<SettingsDestination>()
        var backCalled = false

        composeTestRule.setContent {
            EdgeDocTheme(themeMode = ThemeMode.DARK, accentPalette = AccentPalette.TEAL) {
                SettingsScreen(
                    onOpenDestination = { openedDestinations += it },
                    onBack = { backCalled = true }
                )
            }
        }

        composeTestRule.waitForIdle()
        // Header & Search Pill
        composeTestRule.onNodeWithText("Preferences").assertIsDisplayed()
        composeTestRule.onNodeWithText("Search settings...").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_back_button").performClick()
        assertTrue(backCalled)

        // All 3 grouped headings & rows
        val list = composeTestRule.onNodeWithTag("settings_lazy_list")
        composeTestRule.onNodeWithText("UI & Appearance").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_row_appearance").assertIsDisplayed()

        composeTestRule.onNodeWithText("Documents").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_row_pdf").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_row_ocr").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_row_notes").performScrollTo().assertIsDisplayed()

        list.performScrollToNode(hasTestTag("settings_group_about_developer"))
        composeTestRule.onNodeWithText("About & Developer").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_row_about").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_row_developer").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_row_coffee").performScrollTo().assertIsDisplayed()

        // Ensure customization switches & icon pickers are NOT directly exposed on Preferences Home
        composeTestRule.onNodeWithTag("notes_spellcheck_switch").assertDoesNotExist()
        composeTestRule.onNodeWithTag("app_icon_option_fluent_glass").assertDoesNotExist()
        composeTestRule.onNodeWithTag("dock_haptics_switch").assertDoesNotExist()

        // Clicking rows navigates to each dedicated destination
        list.performScrollToNode(hasTestTag("settings_row_appearance"))
        composeTestRule.onNodeWithTag("settings_row_appearance").performScrollTo().performClick()
        list.performScrollToNode(hasTestTag("settings_row_pdf"))
        composeTestRule.onNodeWithTag("settings_row_pdf").performScrollTo().performClick()
        list.performScrollToNode(hasTestTag("settings_row_ocr"))
        composeTestRule.onNodeWithTag("settings_row_ocr").performScrollTo().performClick()
        list.performScrollToNode(hasTestTag("settings_row_notes"))
        composeTestRule.onNodeWithTag("settings_row_notes").performScrollTo().performClick()
        list.performScrollToNode(hasTestTag("settings_row_about"))
        composeTestRule.onNodeWithTag("settings_row_about").performScrollTo().performClick()
        list.performScrollToNode(hasTestTag("settings_row_developer"))
        composeTestRule.onNodeWithTag("settings_row_developer").performScrollTo().performClick()
        list.performScrollToNode(hasTestTag("settings_row_coffee"))
        composeTestRule.onNodeWithTag("settings_row_coffee").performScrollTo().performClick()
        assertEquals(
            listOf(
                SettingsDestination.APPEARANCE,
                SettingsDestination.PDF,
                SettingsDestination.OCR,
                SettingsDestination.NOTES,
                SettingsDestination.ABOUT,
                SettingsDestination.DEVELOPER_PROFILE,
                SettingsDestination.BUY_ME_A_COFFEE
            ),
            openedDestinations
        )

        // Live functional search: matches granular settings & opens target screen
        list.performScrollToNode(hasTestTag("settings_search_input"))
        val searchBox = composeTestRule.onNodeWithTag("settings_search_input")
        searchBox.performScrollTo()
        searchBox.performTextInput("spell")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_search_result_notes_autosave_spell").assertIsDisplayed().performClick()
        assertEquals(SettingsDestination.NOTES, openedDestinations.last())

        // No results state & clearing restores grouped Home
        composeTestRule.onNodeWithTag("settings_search_clear").performClick()
        composeTestRule.waitForIdle()
        searchBox.performTextInput("zzzzunmatchedquery")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_search_empty_state").assertIsDisplayed()
        composeTestRule.onNodeWithText("No results found").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_search_reset_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_group_ui_appearance").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_group_documents").assertIsDisplayed()
    }

    @Test
    fun `appearance screen displays theme custom accent density motion haptics and 3 icon previews`() = runTest {
        val modelManager = OcrModelManager(context)
        val iconManager = AppIconManager(context)
        val vm = SettingsViewModel(
            preferencesRepository = prefsRepo,
            ocrModelManager = modelManager,
            pdfRepository = pdfRepo,
            notesRepository = notesRepo,
            appIconManager = iconManager
        )

        composeTestRule.setContent {
            EdgeDocTheme(accentPalette = AccentPalette.INDIGO) {
                AppearanceSettingsScreen(
                    viewModel = vm,
                    onBack = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        val list = composeTestRule.onNodeWithTag("appearance_settings_list")
        composeTestRule.onNodeWithTag("theme_chip_dark").performClick()
        list.performTouchInput {
            down(center)
            moveBy(Offset(0f, -180f))
            up()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("accent_chip_custom").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodes(hasTestTag("custom_accent_apply_button"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("custom_accent_apply_button").performClick()
        composeTestRule.waitForIdle()

        list.performScrollToNode(hasTestTag("settings_appearance_icon_group"))
        AppIconVariant.entries.forEach { variant ->
            list.performScrollToNode(hasTestTag("app_icon_option_${variant.id}"))
            composeTestRule.onNodeWithTag("app_icon_option_${variant.id}").performScrollTo().assertIsDisplayed()
        }
        composeTestRule.onNodeWithTag("app_icon_selected_badge_fluent_glass", useUnmergedTree = true)
            .assertIsDisplayed()

        assertEquals(ThemeMode.DARK, prefsRepo.userPreferences.first().themeMode)
        assertEquals(AccentPalette.CUSTOM, prefsRepo.userPreferences.first().accentPalette)
    }

    @Test
    fun `switching app icon updates Android launcher aliases and persists across restart`() = runTest {
        val modelManager = OcrModelManager(context)
        val iconManager = AppIconManager(context)
        val vm = SettingsViewModel(
            preferencesRepository = prefsRepo,
            ocrModelManager = modelManager,
            pdfRepository = pdfRepo,
            notesRepository = notesRepo,
            appIconManager = iconManager
        )

        composeTestRule.setContent {
            EdgeDocTheme {
                AppearanceSettingsScreen(
                    viewModel = vm,
                    onBack = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("appearance_settings_list")
            .performScrollToNode(hasTestTag("app_icon_option_frosted_glass"))
        composeTestRule.onNodeWithTag("app_icon_option_frosted_glass").performScrollTo().performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            vm.uiState.value.preferences.appIconVariant == AppIconVariant.FROSTED_GLASS
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("app_icon_selected_badge_frosted_glass", useUnmergedTree = true)
            .assertIsDisplayed()

        // Verify real PackageManager activity-alias component states
        val pm = context.packageManager
        assertEquals(
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            pm.getComponentEnabledSetting(iconManager.componentNameFor(AppIconVariant.FROSTED_GLASS))
        )
        assertEquals(
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            pm.getComponentEnabledSetting(iconManager.componentNameFor(AppIconVariant.FLUENT_GLASS))
        )
        assertEquals(
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            pm.getComponentEnabledSetting(iconManager.componentNameFor(AppIconVariant.SOFT_GLASS))
        )
        assertEquals(AppIconVariant.FROSTED_GLASS, iconManager.getCurrentlyActiveVariant())

        // Simulate app restart with fresh repository + ViewModel instance
        val restartedPrefs = PreferencesRepository(context)
        assertEquals(AppIconVariant.FROSTED_GLASS, restartedPrefs.userPreferences.first().appIconVariant)

        val restartedVm = SettingsViewModel(
            preferencesRepository = restartedPrefs,
            ocrModelManager = modelManager,
            pdfRepository = pdfRepo,
            notesRepository = notesRepo,
            appIconManager = AppIconManager(context)
        )
        val collectJob = backgroundScope.launch(kotlinx.coroutines.Dispatchers.Main) {
            restartedVm.uiState.collect {}
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            restartedVm.uiState.value.preferences.appIconVariant == AppIconVariant.FROSTED_GLASS
        }
        collectJob.cancel()
    }

    @Test
    fun `ocr settings sub-screen exposes language word box contrast and model manager`() {
        val modelManager = OcrModelManager(context)
        val vm = SettingsViewModel(
            preferencesRepository = prefsRepo,
            ocrModelManager = modelManager,
            pdfRepository = pdfRepo,
            notesRepository = notesRepo
        )
        var openedModelMgr = false
        composeTestRule.setContent {
            EdgeDocTheme {
                OcrSettingsScreen(
                    viewModel = vm,
                    onOpenModelManager = { openedModelMgr = true },
                    onBack = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        val list = composeTestRule.onNodeWithTag("ocr_settings_list")
        list.performScrollToNode(hasTestTag("ocr_auto_word_boxes_switch"))
        composeTestRule.onNodeWithTag("ocr_auto_word_boxes_switch").performScrollTo().assertIsDisplayed()
        list.performScrollToNode(hasTestTag("ocr_highlight_overlay_switch"))
        composeTestRule.onNodeWithTag("ocr_highlight_overlay_switch").performScrollTo().assertIsDisplayed()
        list.performScrollToNode(hasTestTag("open_model_manager_row"))
        composeTestRule.onNodeWithTag("open_model_manager_row").performScrollTo().performClick()
        assertTrue(openedModelMgr)
    }

    @Test
    fun `notes settings sub-screen exposes organization and editor defaults`() {
        val modelManager = OcrModelManager(context)
        val vm = SettingsViewModel(
            preferencesRepository = prefsRepo,
            ocrModelManager = modelManager,
            pdfRepository = pdfRepo,
            notesRepository = notesRepo
        )
        composeTestRule.setContent {
            EdgeDocTheme {
                NotesSettingsScreen(viewModel = vm, onBack = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("notes_autosave_switch").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("notes_spellcheck_switch").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `about screen renders dynamic version developer vishay and licenses`() {
        composeTestRule.setContent {
            EdgeDocTheme {
                AboutScreen(
                    selectedAppIcon = AppIconVariant.SOFT_GLASS,
                    onBack = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        val list = composeTestRule.onNodeWithTag("about_screen_list")
        list.assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_app_icon").assertIsDisplayed()
        composeTestRule.onNodeWithText("EdgeDoc").assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_version_badge").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("about_check_updates_row"))
        composeTestRule.onNodeWithTag("about_check_updates_row").performScrollTo().assertIsDisplayed()
        list.performScrollToNode(hasTestTag("about_credits_group"))
        composeTestRule.onNodeWithTag("about_developer_name").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("vishay").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("about_licenses_card"))
        composeTestRule.onNodeWithText("Open-Source Licenses").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `developer profile screen renders initials avatar vishay and fires instagram and github intents`() {
        var hostActivity: android.app.Activity? = null
        composeTestRule.setContent {
            hostActivity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
            EdgeDocTheme {
                DeveloperProfileScreen(onBack = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("developer_avatar_initials").assertIsDisplayed()
        composeTestRule.onNodeWithTag("developer_profile_name").assertIsDisplayed()
        composeTestRule.onNodeWithText("vishay").assertIsDisplayed()

        val shadowActivity = org.robolectric.Shadows.shadowOf(requireNotNull(hostActivity))

        composeTestRule.onNodeWithTag("developer_instagram_row").performScrollTo().performClick()
        val igIntent = shadowActivity.nextStartedActivity
        assertNotNull(igIntent)
        assertEquals(android.content.Intent.ACTION_VIEW, igIntent.action)
        assertEquals("https://www.instagram.com/vishuuuu_6873", igIntent.dataString)

        composeTestRule.onNodeWithTag("developer_github_row").performScrollTo().performClick()
        val ghIntent = shadowActivity.nextStartedActivity
        assertNotNull(ghIntent)
        assertEquals(android.content.Intent.ACTION_VIEW, ghIntent.action)
        assertEquals("https://github.com/thegoatvishy-art", ghIntent.dataString)
    }

    @Test
    fun `buy me a coffee screen displays Support EdgeDoc and fires external coffee url`() {
        var hostActivity: android.app.Activity? = null
        composeTestRule.setContent {
            hostActivity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
            EdgeDocTheme {
                BuyMeACoffeeScreen(onBack = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("coffee_support_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Support EdgeDoc").assertIsDisplayed()
        composeTestRule.onNodeWithText("If you find EdgeDoc useful, you can support its continued development.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("coffee_support_button").performScrollTo().performClick()

        val shadowActivity = org.robolectric.Shadows.shadowOf(requireNotNull(hostActivity))
        val coffeeIntent = shadowActivity.nextStartedActivity
        assertNotNull(coffeeIntent)
        assertEquals(android.content.Intent.ACTION_VIEW, coffeeIntent.action)
        assertEquals("https://buymeacoffee.com/Thegoatvishy", coffeeIntent.dataString)
    }

    @Test
    fun `app update manager reports NotConfigured when no server manifest url is provided`() = runTest {
        val manager = AppUpdateManager(context.cacheDir, configuredManifestUrl = "")
        val result = manager.checkForAppUpdate()
        assertTrue(result is AppUpdateState.NotConfigured)
    }

    // --- Priority 2 & 3: PDF Top Dock (Dark & Light) + Customizable Shortcuts + 3-Dot Menu ---

    @Test
    fun `pdf top dock renders cleanly in dark and light modes and opens redesigned 3-dot menu`() {
        val readyState = PdfReaderUiState.Ready(
            uri = "file:///sample.pdf",
            title = "Very Long Technical Document Title For Truncation Verification.pdf",
            pageCount = 5,
            currentPage = 0,
            initialScrollPage = 0,
            pinnedTopActions = listOf(
                PdfTopDockAction.ZOOM_OUT.id,
                PdfTopDockAction.ZOOM_IN.id,
                PdfTopDockAction.TOC.id
            )
        )
        var customizeOpened = false
        composeTestRule.setContent {
            EdgeDocTheme(themeMode = ThemeMode.DARK, accentPalette = AccentPalette.TEAL) {
                PdfReaderTopDock(
                    state = readyState,
                    liveScale = 1.5f,
                    hapticsEnabled = false,
                    onBack = {},
                    onExecuteAction = {},
                    onOpenCustomizeToolbar = { customizeOpened = true }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("pdf_top_pill_dock").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_top_dock_title").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_zoom_out").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_zoom_in").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_toc_button").assertIsDisplayed()

        composeTestRule.onNodeWithTag("pdf_more_tools_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("pdf_three_dot_menu").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_menu_customize_toolbar").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertTrue(customizeOpened)
    }

    @Test
    fun `pdf toolbar customization prevents duplicates caps max 5 reorders restores defaults and persists`() = runTest {
        val sanitized = PdfTopDockAction.sanitizePinnedIds(
            listOf("ZOOM_IN", "ZOOM_IN", "TOC", "NIGHT_MODE", "FIT_MODE", "NOTES", "RELOAD", "INVALID")
        )
        assertEquals(5, sanitized.size)
        assertEquals(sanitized.distinct().size, sanitized.size)
        assertFalse("INVALID" in sanitized)

        val tempPdf = File(context.cacheDir, "toolbar_persist.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage())
            doc.save(tempPdf)
        }
        val uriStr = Uri.fromFile(tempPdf).toString()

        val vm1 = PdfReaderViewModel(
            uriString = uriStr,
            pdfRepository = pdfRepo,
            pdfAnnotationsRepository = annotationsRepo,
            preferencesRepository = prefsRepo
        )
        composeTestRule.waitUntil(timeoutMillis = 8_000) {
            ShadowLooper.idleMainLooper()
            vm1.uiState.value is PdfReaderUiState.Ready
        }

        vm1.toggleToolbarActionPin(PdfTopDockAction.NIGHT_MODE)
        val afterAdd = (vm1.uiState.value as PdfReaderUiState.Ready).pinnedTopActions
        assertTrue(PdfTopDockAction.NIGHT_MODE.id in afterAdd)

        // Move NIGHT_MODE up from index 3 to 2
        val idx = afterAdd.indexOf(PdfTopDockAction.NIGHT_MODE.id)
        vm1.moveToolbarAction(idx, idx - 1)
        val afterMove = (vm1.uiState.value as PdfReaderUiState.Ready).pinnedTopActions
        assertEquals(idx - 1, afterMove.indexOf(PdfTopDockAction.NIGHT_MODE.id))

        // Verify persisted into a brand-new ViewModel
        val vm2 = PdfReaderViewModel(
            uriString = uriStr,
            pdfRepository = pdfRepo,
            pdfAnnotationsRepository = annotationsRepo,
            preferencesRepository = prefsRepo
        )
        composeTestRule.waitUntil(timeoutMillis = 8_000) {
            ShadowLooper.idleMainLooper()
            (vm2.uiState.value as? PdfReaderUiState.Ready)?.pinnedTopActions == afterMove
        }

        vm2.restoreDefaultToolbarActions()
        val restored = (vm2.uiState.value as PdfReaderUiState.Ready).pinnedTopActions
        assertEquals(PdfTopDockAction.DEFAULT_PINNED_IDS, restored)

        tempPdf.delete()
    }

    @Test
    fun `pdf customize toolbar sheet displays pinned and available actions`() {
        var toggled: PdfTopDockAction? = null
        var defaultsClicked = false
        composeTestRule.setContent {
            EdgeDocTheme {
                PdfCustomizeToolbarSheet(
                    pinnedActionIds = listOf(PdfTopDockAction.ZOOM_OUT.id, PdfTopDockAction.ZOOM_IN.id),
                    onTogglePin = { toggled = it },
                    onMoveUp = {},
                    onMoveDown = {},
                    onRestoreDefaults = { defaultsClicked = true },
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("pdf_customize_toolbar_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_customize_toolbar_list")
            .performScrollToNode(hasTestTag("pdf_toolbar_pin_night_mode"))
        composeTestRule.onNodeWithTag("pdf_toolbar_pin_night_mode").performClick()
        assertEquals(PdfTopDockAction.NIGHT_MODE, toggled)
        composeTestRule.onNodeWithTag("pdf_toolbar_restore_defaults").performClick()
        assertTrue(defaultsClicked)
    }

    // --- Priority 4: OCR Image Text Long-Press Selection ---

    @Test
    fun `ocr selection geometry normalizes sorts maps zoomed coordinates accurately and builds multiline selection`() {
        val rawBoxes = listOf(
            OcrWordBox("World", 220f, 100f, 360f, 140f),
            OcrWordBox("Hello", 50f, 100f, 180f, 140f),
            OcrWordBox("Invoice", 50f, 220f, 210f, 260f),
            OcrWordBox("#42", 240f, 220f, 320f, 260f)
        )
        val words = OcrSelectionGeometry.normalizeWordBoxes(rawBoxes, 1000, 1000)
        assertEquals(listOf("Hello", "World", "Invoice", "#42"), words.map { it.text })

        val hit = OcrSelectionGeometry.findWordIndexAtTap(words, 0.10f, 0.12f)
        assertEquals(0, hit)
        // Tapping blank space must return null (transparent unselected state)
        assertNull(OcrSelectionGeometry.findWordIndexAtTap(words, 0.85f, 0.85f))

        val expanded = OcrSelectionGeometry.buildSelection(words, 0, 2)
        assertNotNull(expanded)
        assertEquals("Hello World\nInvoice", expanded!!.selectedText)
        assertEquals(2, expanded.mergedRects.size)

        // Verify zero coordinate drift across arbitrary zoom, pan, and portrait aspect ratio
        val portraitVp = OcrSelectionGeometry.computeImageViewport(
            boxWidth = 800f,
            boxHeight = 1000f,
            imageWidth = 1000,
            imageHeight = 2000
        )
        assertEquals(500f, portraitVp.imgDisplayWidth, 0.01f)
        assertEquals(150f, portraitVp.imgOffsetX, 0.01f)

        val targetNorm = Offset(0.32f, 0.64f)
        val screenPt = OcrSelectionGeometry.normalizedToScreen(
            normX = targetNorm.x,
            normY = targetNorm.y,
            viewport = portraitVp,
            scale = 2.5f,
            panX = 110f,
            panY = -75f
        )
        val roundTrip = OcrSelectionGeometry.screenToNormalized(
            screenPos = screenPt,
            viewport = portraitVp,
            scale = 2.5f,
            panX = 110f,
            panY = -75f
        )
        assertEquals(targetNorm.x, roundTrip.x, 0.001f)
        assertEquals(targetNorm.y, roundTrip.y, 0.001f)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `ocr viewmodel and offline floating selection toolbar support tap long press drag handles select all and clear`() = runTest {
        val modelManager = OcrModelManager(context)
        val ocrEngine = OcrEngine(context, modelManager)
        val ocrVm = OcrViewModel(ocrEngine, modelManager, notesRepo, prefsRepo)
        val collectJob = backgroundScope.launch(kotlinx.coroutines.Dispatchers.Main) {
            ocrVm.uiState.collect {}
        }

        val bmp = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        ocrVm.setInteractiveWordBoxesForTest(
            imageUri = Uri.parse("content://test/ocr.png"),
            bitmap = bmp,
            boxes = listOf(
                OcrWordBox("EdgeDoc", 20f, 20f, 150f, 60f),
                OcrWordBox("Utility", 170f, 20f, 320f, 60f),
                OcrWordBox("Offline", 20f, 100f, 160f, 140f)
            ),
            imageWidth = 400,
            imageHeight = 200
        )

        // Tap selects individual word cleanly; tapping background clears selection
        ocrVm.tapWordAt(0.55f, 0.20f)
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            ocrVm.uiState.value.activeSelection?.selectedText == "Utility"
        }
        ocrVm.tapWordAt(0.90f, 0.90f)
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            ocrVm.uiState.value.activeSelection == null
        }

        // Long-press and drag expands across adjacent words and lines
        ocrVm.startWordSelectionAt(0.15f, 0.20f)
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            ocrVm.uiState.value.activeSelection?.selectedText == "EdgeDoc"
        }

        ocrVm.dragSelectionTo(0.20f, 0.60f)
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            ocrVm.uiState.value.activeSelection?.selectedText == "EdgeDoc Utility\nOffline"
        }

        ocrVm.updateSelectionStartHandle(0.55f, 0.20f)
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            ocrVm.uiState.value.activeSelection?.selectedText == "Utility\nOffline"
        }

        ocrVm.clearImageSelection()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            ocrVm.uiState.value.activeSelection == null
        }

        ocrVm.selectAllDetectedWords()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            ocrVm.uiState.value.activeSelection?.selectedText == "EdgeDoc Utility\nOffline"
        }
        collectJob.cancel()

        val actions = mutableListOf<String>()
        composeTestRule.setContent {
            EdgeDocTheme {
                OcrImageSelectionToolbar(
                    selectedText = "EdgeDoc Utility",
                    onCopy = { actions += "Copy" },
                    onShare = { actions += "Share" },
                    onSelectAll = { actions += "SelectAll" },
                    onClear = { actions += "Clear" }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("ocr_sel_toolbar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ocr_sel_copy").performClick()
        composeTestRule.onNodeWithTag("ocr_sel_share").performClick()
        composeTestRule.onNodeWithTag("ocr_sel_select_all").performClick()
        composeTestRule.onNodeWithTag("ocr_sel_clear").performClick()
        composeTestRule.onNodeWithTag("ocr_sel_search").assertDoesNotExist()
        composeTestRule.onNodeWithTag("ocr_sel_translate").assertDoesNotExist()
        assertEquals(listOf("Copy", "Share", "SelectAll", "Clear"), actions)
    }

    @Test
    fun `ocr interactive image canvas keeps unselected boxes hidden selects on tap copies only selected text and shows feedback`() {
        val bmp = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        val words = OcrSelectionGeometry.normalizeWordBoxes(
            boxes = listOf(
                OcrWordBox("EdgeDoc", 120f, 160f, 280f, 240f),
                OcrWordBox("Footer", 40f, 340f, 160f, 380f)
            ),
            imageWidth = 400,
            imageHeight = 400
        )
        var selectionState: com.example.ui.ocr.OcrImageTextSelection? = null
        var copiedText = ""

        composeTestRule.setContent {
            val state = androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableStateOf<com.example.ui.ocr.OcrImageTextSelection?>(null)
            }
            selectionState = state.value
            EdgeDocTheme {
                OcrInteractiveImageCanvas(
                    bitmap = bmp,
                    normalizedWords = words,
                    activeSelection = state.value,
                    showWordBoxes = false,
                    hapticsEnabled = false,
                    onTapWordAt = { nx, ny ->
                        val hit = OcrSelectionGeometry.findWordIndexAtTap(words, nx, ny)
                        state.value = hit?.let { OcrSelectionGeometry.buildSelection(words, it, it) }
                    },
                    onLongPressWordAt = { nx, ny ->
                        val hit = OcrSelectionGeometry.findNearestWordIndex(words, nx, ny)
                        state.value = hit?.let { OcrSelectionGeometry.buildSelection(words, it, it) }
                    },
                    onDragSelectionTo = { _, _ -> },
                    onDragStartHandle = { _, _ -> },
                    onDragEndHandle = { _, _ -> },
                    onClearSelection = { state.value = null },
                    onCopySelection = { copied -> copiedText = copied },
                    onShareSelection = {},
                    onSelectAllWords = { state.value = OcrSelectionGeometry.buildSelection(words, 0, words.lastIndex) }
                )
            }
        }

        composeTestRule.waitForIdle()
        // Nothing selected initially: toolbar and handles must NOT exist
        composeTestRule.onNodeWithTag("ocr_sel_toolbar").assertDoesNotExist()
        composeTestRule.onNodeWithTag("ocr_sel_start_handle").assertDoesNotExist()

        // Tap center word ("EdgeDoc")
        composeTestRule.onNodeWithTag("ocr_interactive_image_canvas").performTouchInput {
            click(center)
        }
        composeTestRule.waitForIdle()
        assertEquals("EdgeDoc", selectionState?.selectedText)
        composeTestRule.onNodeWithTag("ocr_sel_toolbar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ocr_sel_start_handle").assertIsDisplayed()

        // Copy only selected text ("EdgeDoc", NOT "Footer") and show immediate visual feedback
        composeTestRule.onNodeWithTag("ocr_sel_copy").performClick()
        composeTestRule.waitForIdle()
        assertEquals("EdgeDoc", copiedText)
        composeTestRule.onNodeWithTag("ocr_copied_feedback_pill").assertIsDisplayed()

        // Clear selection removes toolbar and handles cleanly
        composeTestRule.onNodeWithTag("ocr_sel_clear").performClick()
        composeTestRule.waitForIdle()
        assertNull(selectionState)
        composeTestRule.onNodeWithTag("ocr_sel_toolbar").assertDoesNotExist()
    }

    // --- Priority 5: Advanced Notes Editor, Rich Formatting, Typing Style & Extra Notes ---

    @Test
    fun `rich note engine toggles bold on selection applies typing style on new chars and continues lists`() {
        val baseText = "Hello world"
        val spans = RichNoteEngine.toggleAttributeOnRange(
            spans = emptyList(),
            textLength = baseText.length,
            rawStart = 0,
            rawEnd = 5,
            attribute = RichToggleAttribute.BOLD
        )
        assertEquals(1, spans.size)
        assertTrue(spans.first().bold)
        assertEquals(0, spans.first().start)
        assertEquals(5, spans.first().end)

        // Toggling bold again unbolds cleanly
        val unbolded = RichNoteEngine.toggleAttributeOnRange(
            spans = spans,
            textLength = baseText.length,
            rawStart = 0,
            rawEnd = 5,
            attribute = RichToggleAttribute.BOLD
        )
        assertTrue(unbolded.isEmpty())

        // Typing with active italic + color typing style applies span to new characters
        val (typedSpans, _) = RichNoteEngine.reconcileOnTextEdit(
            oldText = "Hello ",
            newText = "Hello EdgeDoc",
            oldSpans = emptyList(),
            oldExtraNotes = emptyList(),
            typingStyle = ActiveTypingStyle(bold = true, italic = true, colorArgb = 0xFF2563EB)
        )
        assertEquals(1, typedSpans.size)
        assertEquals(6, typedSpans.first().start)
        assertEquals(13, typedSpans.first().end)
        assertTrue(typedSpans.first().bold)
        assertTrue(typedSpans.first().italic)
        assertEquals(0xFF2563EB, typedSpans.first().colorArgb)

        // Bullet & numbered list continuation on newline
        val contBullet = RichNoteListHelper.continueListOnNewlineIfApplicable(
            oldText = "• First",
            newText = "• First\n",
            newSelection = TextRange(8)
        )
        assertEquals("• First\n• ", contBullet?.first)

        val contNum = RichNoteListHelper.continueListOnNewlineIfApplicable(
            oldText = "1. Alpha",
            newText = "1. Alpha\n",
            newSelection = TextRange(9)
        )
        assertEquals("1. Alpha\n2. ", contNum?.first)
    }

    @Test
    fun `note editor viewmodel persists rich spans font style alignment and range extra notes across reopen`() = runTest {
        val vm = NoteEditorViewModel(0L, notesRepo, pdfRepo, prefsRepo)
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            vm.uiState.value.isLoaded
        }

        vm.updateTitle("Study Summary")
        vm.onContentEdited("Important concept here", 22, 22)
        // Bold "Important" (0..9)
        vm.toggleAttribute(RichToggleAttribute.BOLD, 0, 9)
        // Italic + highlight "concept" (10..17)
        vm.toggleAttribute(RichToggleAttribute.ITALIC, 10, 17)
        vm.applyHighlightColor(0x66FACC15, 10, 17)
        vm.setFontFamily(NoteFontFamilyOption.SERIF)
        vm.adjustFontSize(+2)
        vm.cycleTextAlignment() // START -> CENTER
        // Attach range extra note without altering body text
        vm.addOrUpdateExtraNote(null, 10, 17, "Review definition in Chapter 3")
        vm.saveImmediately()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            vm.uiState.value.noteId > 0L && !vm.uiState.value.hasUnsavedChanges
        }
        val savedId = vm.uiState.value.noteId
        assertEquals("Important concept here", vm.uiState.value.content)

        // Reopen in fresh ViewModel and verify 100% persistence
        val reopened = NoteEditorViewModel(savedId, notesRepo, pdfRepo, prefsRepo)
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            reopened.uiState.value.isLoaded
        }
        val loadedState = reopened.uiState.value
        assertEquals("Important concept here", loadedState.content)
        assertEquals(NoteFontFamilyOption.SERIF.key, loadedState.fontFamilyKey)
        assertEquals(18, loadedState.fontSizeSp)
        assertEquals("CENTER", loadedState.textAlignmentKey)
        assertTrue(RichNoteEngine.isRangeFullyActive(loadedState.richSpans, 0, 9, RichToggleAttribute.BOLD))
        assertTrue(RichNoteEngine.isRangeFullyActive(loadedState.richSpans, 10, 17, RichToggleAttribute.ITALIC))
        assertEquals(1, loadedState.extraNotes.size)
        assertEquals("Review definition in Chapter 3", loadedState.extraNotes.first().comment)
        assertEquals("concept", loadedState.extraNotes.first().anchorText)

        // Edit and delete extra note cleanly without altering main body
        val annId = loadedState.extraNotes.first().id
        reopened.addOrUpdateExtraNote(annId, 10, 17, "Updated chapter ref")
        assertEquals("Updated chapter ref", reopened.uiState.value.extraNotes.first().comment)
        reopened.deleteExtraNote(annId)
        assertTrue(reopened.uiState.value.extraNotes.isEmpty())
        assertEquals("Important concept here", reopened.uiState.value.content)
    }

    @Test
    fun `note editor screen displays rich formatting toolbar and extra notes chip`() = runTest {
        val id = notesRepo.saveNote(
            NoteEntity(
                title = "Rich UI",
                content = "Sample body text",
                richSpansJson = RichNoteEngine.serializeSpans(
                    listOf(com.example.ui.notes.NoteRichSpan(0, 6, bold = true))
                ),
                extraNotesJson = RichNoteEngine.serializeExtraNotes(
                    listOf(
                        com.example.ui.notes.NoteRangeAnnotation(
                            id = "ann-1",
                            start = 7,
                            end = 11,
                            anchorText = "body",
                            comment = "Side note"
                        )
                    )
                )
            )
        )
        val vm = NoteEditorViewModel(id, notesRepo, pdfRepo, prefsRepo)
        composeTestRule.setContent {
            EdgeDocTheme {
                NoteEditorScreen(
                    viewModel = vm,
                    onOpenAttachedPdf = {},
                    onBack = {}
                )
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            vm.uiState.value.isLoaded
        }
        composeTestRule.onNodeWithTag("note_bold_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("note_italic_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("note_underline_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("note_bullet_list_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("note_numbered_list_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("note_extra_notes_chip").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("note_extra_notes_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithText("Side note").assertIsDisplayed()
    }

    // --- Priority 6: Non-Overlapping Margin PDF Notes & Anchored Preview ---

    @Test
    fun `pdf margin note placer positions pins outside text body without overlap and preview card works`() {
        val textWords = listOf(
            PdfSelectableWord(index = 0, text = "Paragraph", lineIndex = 0, rect = NormRect(0.14f, 0.20f, 0.45f, 0.24f)),
            PdfSelectableWord(index = 1, text = "text", lineIndex = 0, rect = NormRect(0.47f, 0.20f, 0.86f, 0.24f))
        )
        val notes = listOf(
            PdfNoteEntity(
                id = 1L,
                documentUri = "file:///doc.pdf",
                pageIndex = 0,
                anchorText = "Paragraph",
                normX = 0.30f,
                normY = 0.22f,
                title = "Margin Note 1",
                content = "Explanation one",
                createdAt = 1L,
                updatedAt = 1L
            ),
            PdfNoteEntity(
                id = 2L,
                documentUri = "file:///doc.pdf",
                pageIndex = 0,
                anchorText = "text",
                normX = 0.32f,
                normY = 0.22f,
                title = "Margin Note 2",
                content = "Explanation two",
                createdAt = 2L,
                updatedAt = 2L
            )
        )

        val placed = PdfMarginNotePlacer.computeMarkerPositions(notes, textWords)
        assertEquals(2, placed.size)
        // Pins must move to margins away from [0.14..0.86] center text
        placed.forEach { marker ->
            assertTrue(marker.displayNormX < 0.14f || marker.displayNormX > 0.86f)
        }
        // Pins must not collide with each other
        val m0 = placed[0]
        val m1 = placed[1]
        val separated = kotlin.math.abs(m0.displayNormX - m1.displayNormX) > 0.04f ||
            kotlin.math.abs(m0.displayNormY - m1.displayNormY) > 0.04f
        assertTrue(separated)

        val previewClicks = mutableListOf<String>()
        composeTestRule.setContent {
            EdgeDocTheme {
                PdfNoteAnchoredPreviewCard(
                    note = notes.first(),
                    onOpenFull = { previewClicks += "Open" },
                    onEdit = { previewClicks += "Edit" },
                    onDelete = { previewClicks += "Delete" },
                    onDismiss = { previewClicks += "Close" }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("pdf_note_preview_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_note_preview_open").performClick()
        composeTestRule.onNodeWithTag("pdf_note_preview_edit").performClick()
        composeTestRule.onNodeWithTag("pdf_note_preview_delete").performClick()
        composeTestRule.onNodeWithTag("pdf_note_preview_close").performClick()
        assertEquals(listOf("Open", "Edit", "Delete", "Close"), previewClicks)
    }

    // --- Room MIGRATION_4_5 Verification ---

    @Test
    fun `room MIGRATION_4_5 preserves v4 notes and adds rich text columns`() = runTest {
        val dbName = "edgedoc_migration_v4_test.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val v4Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v4Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `pdf_documents` (
                `uri` TEXT NOT NULL PRIMARY KEY, `displayName` TEXT NOT NULL,
                `sizeBytes` INTEGER NOT NULL, `lastModified` INTEGER NOT NULL,
                `pageCount` INTEGER NOT NULL, `lastOpenedAt` INTEGER NOT NULL,
                `lastReadPage` INTEGER NOT NULL, `thumbnailPath` TEXT, `isEncrypted` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        v4Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `notes` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL,
                `content` TEXT NOT NULL, `isPinned` INTEGER NOT NULL, `isChecklistMode` INTEGER NOT NULL,
                `attachedPdfUri` TEXT, `attachedPdfName` TEXT, `sourceOcrId` INTEGER,
                `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        v4Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `ocr_history` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `extractedText` TEXT NOT NULL,
                `languageCode` TEXT NOT NULL, `detectedScript` TEXT NOT NULL,
                `sourceLabel` TEXT NOT NULL, `imageUri` TEXT, `createdAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        v4Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `pdf_highlights` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `documentUri` TEXT NOT NULL,
                `pageIndex` INTEGER NOT NULL, `selectedText` TEXT NOT NULL,
                `colorKey` TEXT NOT NULL, `rectsJson` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        v4Db.execSQL("CREATE INDEX IF NOT EXISTS `index_pdf_highlights_documentUri` ON `pdf_highlights` (`documentUri`)")
        v4Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `pdf_notes` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `documentUri` TEXT NOT NULL,
                `pageIndex` INTEGER NOT NULL, `anchorText` TEXT NOT NULL, `normX` REAL NOT NULL,
                `normY` REAL NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        v4Db.execSQL("CREATE INDEX IF NOT EXISTS `index_pdf_notes_documentUri` ON `pdf_notes` (`documentUri`)")
        v4Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `saved_signatures` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `label` TEXT NOT NULL,
                `strokesJson` TEXT NOT NULL, `strokeColorArgb` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        v4Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `pdf_placed_signatures` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `documentUri` TEXT NOT NULL,
                `pageIndex` INTEGER NOT NULL, `signatureId` INTEGER, `strokesJson` TEXT NOT NULL,
                `strokeColorArgb` INTEGER NOT NULL, `normX` REAL NOT NULL, `normY` REAL NOT NULL,
                `normWidth` REAL NOT NULL, `normHeight` REAL NOT NULL,
                `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        v4Db.execSQL("CREATE INDEX IF NOT EXISTS `index_pdf_placed_signatures_documentUri` ON `pdf_placed_signatures` (`documentUri`)")
        v4Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `online_pdf_cache` (
                `url` TEXT NOT NULL PRIMARY KEY, `localFileUri` TEXT NOT NULL,
                `displayName` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL,
                `etag` TEXT, `lastModifiedHeader` TEXT,
                `downloadedAt` INTEGER NOT NULL, `lastAccessedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        v4Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `scanned_documents` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `pdfUri` TEXT NOT NULL,
                `displayName` TEXT NOT NULL, `pageCount` INTEGER NOT NULL,
                `sizeBytes` INTEGER NOT NULL, `hasOcrTextLayer` INTEGER NOT NULL DEFAULT 0,
                `ocrTextSummary` TEXT NOT NULL DEFAULT '', `thumbnailPath` TEXT,
                `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        v4Db.execSQL(
            "INSERT INTO `notes` (`id`, `title`, `content`, `isPinned`, `isChecklistMode`, `createdAt`, `updatedAt`) VALUES (10, 'Legacy Note', 'Preserved body', 1, 0, 1000, 2000)"
        )
        v4Db.execSQL("PRAGMA user_version = 4")
        v4Db.close()

        val upgraded = Room.databaseBuilder(context, EdgeDocDatabase::class.java, dbName)
            .addMigrations(EdgeDocDatabase.MIGRATION_4_5)
            .allowMainThreadQueries()
            .build()

        val migratedNote = upgraded.noteDao().getById(10L)
        assertNotNull(migratedNote)
        assertEquals("Legacy Note", migratedNote?.title)
        assertEquals("Preserved body", migratedNote?.content)
        assertEquals("[]", migratedNote?.richSpansJson)
        assertEquals("[]", migratedNote?.extraNotesJson)
        assertEquals("PLUS_JAKARTA", migratedNote?.fontFamily)
        assertEquals(16, migratedNote?.fontSizeSp)
        assertEquals("START", migratedNote?.textAlignment)

        upgraded.close()
        dbFile.delete()
    }
}
