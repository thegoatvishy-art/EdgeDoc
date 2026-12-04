package com.example

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.EdgeDocDatabase
import com.example.data.notes.NotesRepository
import com.example.data.ocr.OcrModelManager
import com.example.data.pdf.PdfPageCache
import com.example.data.pdf.PdfRepository
import com.example.data.preferences.AccentPalette
import com.example.data.preferences.AppIconManager
import com.example.data.preferences.PreferencesRepository
import com.example.data.preferences.ThemeMode
import com.example.ui.settings.AppearanceSettingsScreen
import com.example.ui.settings.SettingsDestination
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import com.example.ui.theme.AmoledBackground
import com.example.ui.theme.AmoledSurface
import com.example.ui.theme.AmoledSurfaceContainer
import com.example.ui.theme.AmoledSurfaceContainerHigh
import com.example.ui.theme.EdgeDocTheme
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceContainer
import com.example.ui.theme.PaperBackground
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ThemeModesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: EdgeDocDatabase
    private lateinit var notesRepo: NotesRepository
    private lateinit var pdfRepo: PdfRepository
    private lateinit var prefsRepo: PreferencesRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, EdgeDocDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        notesRepo = NotesRepository(db.noteDao(), db.ocrHistoryDao())
        pdfRepo = PdfRepository(context, db.pdfDao(), PdfPageCache())
        prefsRepo = PreferencesRepository(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `three theme modes produce distinct light dark charcoal and amoled pure black color schemes`() {
        var modeState by mutableStateOf(ThemeMode.LIGHT)
        var capturedBg = Color.Unspecified
        var capturedSurface = Color.Unspecified
        var capturedContainer = Color.Unspecified
        var capturedHigh = Color.Unspecified
        var capturedTint = Color.Unspecified

        composeTestRule.setContent {
            EdgeDocTheme(
                themeMode = modeState,
                dynamicColor = false,
                accentPalette = AccentPalette.INDIGO
            ) {
                capturedBg = MaterialTheme.colorScheme.background
                capturedSurface = MaterialTheme.colorScheme.surface
                capturedContainer = MaterialTheme.colorScheme.surfaceContainer
                capturedHigh = MaterialTheme.colorScheme.surfaceContainerHigh
                capturedTint = MaterialTheme.colorScheme.surfaceTint
            }
        }

        composeTestRule.waitForIdle()
        assertEquals(PaperBackground, capturedBg)

        // Immediate switch to Dark Mode (charcoal grey surfaces, not pure black)
        composeTestRule.runOnIdle { modeState = ThemeMode.DARK }
        composeTestRule.waitForIdle()
        assertEquals(ObsidianBackground, capturedBg)
        assertEquals(ObsidianSurface, capturedSurface)
        assertEquals(ObsidianSurfaceContainer, capturedContainer)
        assertNotEquals(Color.Black, capturedBg)
        assertNotEquals(Color.Black, capturedContainer)

        // Immediate switch to AMOLED Mode (pure #000000 main background & major surfaces)
        composeTestRule.runOnIdle { modeState = ThemeMode.AMOLED }
        composeTestRule.waitForIdle()
        assertEquals(Color.Black, capturedBg)
        assertEquals(AmoledBackground, capturedBg)
        assertEquals(AmoledSurface, capturedSurface)
        assertEquals(AmoledSurfaceContainer, capturedContainer)
        assertEquals(AmoledSurfaceContainerHigh, capturedHigh)
        assertEquals(Color.Transparent, capturedTint)
    }

    @Test
    fun `amoled mode preserves pure black surfaces even when dynamic color is enabled`() {
        var capturedBg = Color.Unspecified
        var capturedSurface = Color.Unspecified
        var capturedContainer = Color.Unspecified
        var capturedTint = Color.Unspecified

        composeTestRule.setContent {
            EdgeDocTheme(
                themeMode = ThemeMode.AMOLED,
                dynamicColor = true,
                accentPalette = AccentPalette.MONET_DYNAMIC
            ) {
                capturedBg = MaterialTheme.colorScheme.background
                capturedSurface = MaterialTheme.colorScheme.surface
                capturedContainer = MaterialTheme.colorScheme.surfaceContainer
                capturedTint = MaterialTheme.colorScheme.surfaceTint
            }
        }

        composeTestRule.waitForIdle()
        assertEquals(Color.Black, capturedBg)
        assertEquals(Color.Black, capturedSurface)
        assertEquals(AmoledSurfaceContainer, capturedContainer)
        assertEquals(Color.Transparent, capturedTint)
    }

    @Test
    fun `appearance settings displays light dark and amoled options switches immediately and persists`() = runTest {
        prefsRepo.setThemeMode(ThemeMode.LIGHT)
        val modelManager = OcrModelManager(context)
        val iconManager = AppIconManager(context)
        val vm = SettingsViewModel(
            preferencesRepository = prefsRepo,
            ocrModelManager = modelManager,
            pdfRepository = pdfRepo,
            notesRepository = notesRepo,
            appIconManager = iconManager
        )

        var observedBg = Color.Unspecified
        composeTestRule.setContent {
            val uiState by vm.uiState.collectAsStateWithLifecycle()
            val prefs = uiState.preferences
            EdgeDocTheme(
                themeMode = prefs.themeMode,
                dynamicColor = false,
                accentPalette = AccentPalette.INDIGO
            ) {
                observedBg = MaterialTheme.colorScheme.background
                AppearanceSettingsScreen(
                    viewModel = vm,
                    onBack = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("theme_chip_light").assertIsDisplayed().assertIsSelected()
        composeTestRule.onNodeWithTag("theme_chip_dark").assertIsDisplayed()
        composeTestRule.onNodeWithTag("theme_chip_amoled").assertIsDisplayed()
        composeTestRule.onNodeWithTag("theme_selected_badge_light", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(PaperBackground, observedBg)

        // Tap Dark
        composeTestRule.onNodeWithTag("theme_chip_dark").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            vm.uiState.value.preferences.themeMode == ThemeMode.DARK
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("theme_chip_dark").assertIsSelected()
        composeTestRule.onNodeWithTag("theme_selected_badge_dark", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(ObsidianBackground, observedBg)

        // Tap AMOLED
        composeTestRule.onNodeWithTag("theme_chip_amoled").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            vm.uiState.value.preferences.themeMode == ThemeMode.AMOLED
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("theme_chip_amoled").assertIsSelected()
        composeTestRule.onNodeWithTag("theme_selected_badge_amoled", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(Color.Black, observedBg)

        // Simulate app restart via fresh PreferencesRepository reading persisted DataStore
        val restartedRepo = PreferencesRepository(context)
        assertEquals(ThemeMode.AMOLED, restartedRepo.userPreferences.first().themeMode)

        // Verify Light persistence too
        composeTestRule.onNodeWithTag("theme_chip_light").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            vm.uiState.value.preferences.themeMode == ThemeMode.LIGHT
        }
        assertEquals(ThemeMode.LIGHT, restartedRepo.userPreferences.first().themeMode)
    }

    @Test
    fun `settings search finds amoled theme option and navigates to appearance`() {
        val opened = mutableListOf<SettingsDestination>()

        composeTestRule.setContent {
            EdgeDocTheme(themeMode = ThemeMode.AMOLED) {
                SettingsScreen(
                    onOpenDestination = { opened.add(it) },
                    onBack = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_search_input").performTextInput("amoled")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_search_result_app_theme_mode").assertIsDisplayed().performClick()
        assertEquals(listOf(SettingsDestination.APPEARANCE), opened)
        composeTestRule.onNodeWithText("Theme").assertIsDisplayed()
    }
}
