package com.example

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.preferences.PreferencesRepository
import com.example.data.update.AppUpdateManager
import com.example.data.update.AppUpdateManifest
import com.example.data.update.AppUpdateState
import com.example.data.update.InstalledVersionInfo
import com.example.data.update.ReleaseNotesParser
import com.example.ui.settings.AboutScreen
import com.example.ui.theme.EdgeDocTheme
import com.example.ui.update.EdgeDocUpdateDialog
import com.example.ui.update.EdgeDocUpdateDialogsHost
import com.example.ui.update.FloatingUpdatePill
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdateTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var prefsRepo: PreferencesRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        prefsRepo = PreferencesRepository(context)
    }

    private fun buildValidApkBytes(): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zip.write("manifest-placeholder".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("classes.dex"))
            zip.write(ByteArray(64) { 0x42 })
            zip.closeEntry()
        }
        return baos.toByteArray()
    }

    private fun githubReleaseJson(
        tagName: String,
        title: String = "EdgeDoc $tagName",
        body: String,
        htmlUrl: String = "https://github.com/thegoatvishy-art/EdgeDoc/releases/tag/$tagName",
        apkUrl: String = "https://github.com/thegoatvishy-art/EdgeDoc/releases/download/$tagName/EdgeDoc-$tagName-release.apk",
        apkSize: Long
    ): String {
        val escapedBody = body
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
        return """
            {
              "tag_name": "$tagName",
              "name": "$title",
              "body": "$escapedBody",
              "html_url": "$htmlUrl",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "EdgeDoc-$tagName-release.apk",
                  "browser_download_url": "$apkUrl",
                  "size": $apkSize,
                  "content_type": "application/vnd.android.package-archive"
                }
              ]
            }
        """.trimIndent()
    }

    private fun fakeHttpClient(
        releaseJsonProvider: () -> String,
        apkBytesProvider: () -> ByteArray,
        apkDownloadGate: CountDownLatch? = null
    ): OkHttpClient {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            val url = request.url.toString()
            when {
                url.contains("/releases/latest") -> {
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(releaseJsonProvider().toResponseBody("application/json".toMediaType()))
                        .build()
                }
                url.endsWith(".apk") -> {
                    apkDownloadGate?.await(5, TimeUnit.SECONDS)
                    val bytes = apkBytesProvider()
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(bytes.toResponseBody("application/vnd.android.package-archive".toMediaType()))
                        .build()
                }
                else -> {
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(404)
                        .message("Not Found")
                        .body("".toResponseBody("text/plain".toMediaType()))
                        .build()
                }
            }
        }
        return OkHttpClient.Builder().addInterceptor(interceptor).build()
    }

    @Test
    fun `release notes parser extracts top 3 prioritized highlights strips noise and handles empty changelog`() {
        val markdown = """
            ## What's New in EdgeDoc v1.0.1
            
            ### Bug Fixes
            - Fixed dark mode contrast issue in reader toolbar (#14)
            
            ### New Features
            - **Smart OCR Batching**: Extract text across multi-page scans in one tap by @vishay in https://github.com/thegoatvishy-art/EdgeDoc/pull/15
            - Added sticky Material 3 Expressive update pill
            
            ### Improvements
            - Faster PDF thumbnail rendering on cold launch
            
            ### Checksums
            - `EdgeDoc-v1.0.1.apk`: sha256:abcdef1234567890
            
            **Full Changelog**: https://github.com/thegoatvishy-art/EdgeDoc/compare/v1.0.0...v1.0.1
        """.trimIndent()

        val highlights = ReleaseNotesParser.extractTopHighlights(markdown, maxCount = 3)
        assertEquals(3, highlights.size)
        // New Features should be prioritized first, then Improvements
        assertEquals("Smart OCR Batching: Extract text across multi-page scans in one tap", highlights[0])
        assertEquals("Added sticky Material 3 Expressive update pill", highlights[1])
        assertEquals("Faster PDF thumbnail rendering on cold launch", highlights[2])

        val emptyHighlights = ReleaseNotesParser.extractTopHighlights(
            "---\n**Full Changelog**: https://github.com/thegoatvishy-art/EdgeDoc/compare/v1.0.0...v1.0.1\nSHA256: 0123456789abcdef0123456789abcdef"
        )
        assertTrue(emptyHighlights.isEmpty())
    }

    @Test
    fun `package info version is read dynamically and full release notes opens exact github html_url`() {
        val installed = InstalledVersionInfo.read(context)
        assertEquals(BuildConfig.VERSION_NAME, installed.versionName)
        assertEquals(BuildConfig.VERSION_CODE, installed.versionCode)

        val exactReleaseUrl = "https://github.com/thegoatvishy-art/EdgeDoc/releases/tag/v1.0.1"
        val manifest = AppUpdateManifest(
            versionCode = installed.versionCode + 1,
            versionName = "1.0.1",
            apkUrl = "https://github.com/thegoatvishy-art/EdgeDoc/releases/download/v1.0.1/EdgeDoc-v1.0.1-release.apk",
            releasePageUrl = exactReleaseUrl,
            highlights = listOf(
                "Added compact update progress pill",
                "Improved PDF scanner edge snapping"
            )
        )

        var hostActivity: Activity? = null
        composeTestRule.setContent {
            hostActivity = LocalContext.current as? Activity
            EdgeDocTheme {
                EdgeDocUpdateDialog(
                    currentVersionName = installed.versionName,
                    currentVersionCode = installed.versionCode,
                    manifest = manifest,
                    onUpdateNow = {},
                    onLater = {},
                    onSkipVersion = {},
                    onOpenFullReleaseNotes = { url ->
                        com.example.ui.settings.openExternalUrl(context, url)
                    }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("update_available_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("update_current_version").assertIsDisplayed()
        composeTestRule.onNodeWithTag("update_new_version").assertIsDisplayed()
        composeTestRule.onNodeWithText("v${installed.versionName}").assertIsDisplayed()
        composeTestRule.onNodeWithText("v1.0.1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("update_highlight_item_0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("update_highlight_item_1").assertIsDisplayed()

        composeTestRule.onNodeWithTag("update_full_release_notes_link").performClick()
        val launched = Shadows.shadowOf(requireNotNull(hostActivity)).nextStartedActivity
        assertNotNull(launched)
        assertEquals(Intent.ACTION_VIEW, launched.action)
        assertEquals(exactReleaseUrl, launched.dataString)
    }

    @Test
    fun `empty changelog displays fallback message without inventing highlights`() {
        val manifest = AppUpdateManifest(
            versionCode = 2,
            versionName = "1.0.1",
            apkUrl = "https://github.com/thegoatvishy-art/EdgeDoc/releases/download/v1.0.1/EdgeDoc.apk",
            releasePageUrl = "https://github.com/thegoatvishy-art/EdgeDoc/releases/tag/v1.0.1",
            highlights = emptyList()
        )
        composeTestRule.setContent {
            EdgeDocTheme {
                EdgeDocUpdateDialog(
                    currentVersionName = "1.0.0",
                    currentVersionCode = 1,
                    manifest = manifest,
                    onUpdateNow = {},
                    onLater = {},
                    onSkipVersion = {},
                    onOpenFullReleaseNotes = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("update_highlights_fallback").assertIsDisplayed()
    }

    @Test
    fun `later dismisses for active session then reappears on next launch or manual check`() = runTest {
        prefsRepo.clearSkippedUpdate()
        val apkBytes = buildValidApkBytes()
        val json = githubReleaseJson(
            tagName = "v1.0.1",
            body = "versionCode: 2\n- Added smart scanner filters\n- Improved OCR selection",
            apkSize = apkBytes.size.toLong()
        )
        val client = fakeHttpClient({ json }, { apkBytes })

        val session1Manager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = client
        )

        val state1 = session1Manager.checkForAppUpdate(manual = false)
        assertTrue(state1 is AppUpdateState.UpdateAvailable)
        assertTrue(session1Manager.uiSession.value.showUpdateDialog)

        // Tap "Later"
        session1Manager.remindLater()
        assertFalse(session1Manager.uiSession.value.showUpdateDialog)
        assertEquals(0L, prefsRepo.userPreferences.first().skippedUpdateVersionCode)

        // Automatic check in the SAME session must NOT reopen dialog
        session1Manager.checkForAppUpdate(manual = false)
        assertFalse(session1Manager.uiSession.value.showUpdateDialog)

        // Manual check in the SAME session MUST reopen dialog
        session1Manager.checkForAppUpdate(manual = true)
        assertTrue(session1Manager.uiSession.value.showUpdateDialog)

        // Future app launch (fresh AppUpdateManager instance) shows the update automatically again
        val session2Manager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = client
        )
        session2Manager.checkForAppUpdate(
            manual = false,
            skippedVersionCode = prefsRepo.userPreferences.first().skippedUpdateVersionCode,
            skippedReleaseKey = prefsRepo.userPreferences.first().skippedUpdateReleaseKey
        )
        assertTrue(session2Manager.uiSession.value.showUpdateDialog)
    }

    @Test
    fun `skip this version suppresses automatic checks allows newer versions and remains accessible manually`() = runTest {
        val apkBytes = buildValidApkBytes()
        val currentRelease = AtomicReference(
            githubReleaseJson(
                tagName = "v1.0.1",
                body = "versionCode: 2\n- Feature A\n- Feature B",
                apkSize = apkBytes.size.toLong()
            )
        )
        val client = fakeHttpClient({ currentRelease.get() }, { apkBytes })

        val mgr1 = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = client
        )
        mgr1.checkForAppUpdate(manual = false)
        assertTrue(mgr1.uiSession.value.showUpdateDialog)

        val available = mgr1.state.value as AppUpdateState.UpdateAvailable
        prefsRepo.setSkippedUpdate(available.manifest.versionCode.toLong(), available.manifest.uniqueReleaseKey)
        mgr1.onSkippedVersionSelected(available.manifest)
        assertFalse(mgr1.uiSession.value.showUpdateDialog)

        // Next launch: automatic check must suppress v1.0.1
        val savedPrefs = prefsRepo.userPreferences.first()
        val mgr2 = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = client
        )
        mgr2.checkForAppUpdate(
            manual = false,
            skippedVersionCode = savedPrefs.skippedUpdateVersionCode,
            skippedReleaseKey = savedPrefs.skippedUpdateReleaseKey
        )
        assertTrue(mgr2.state.value is AppUpdateState.UpdateAvailable)
        assertFalse(mgr2.uiSession.value.showUpdateDialog)

        // Manual check must STILL reveal the skipped v1.0.1 update!
        mgr2.checkForAppUpdate(
            manual = true,
            skippedVersionCode = savedPrefs.skippedUpdateVersionCode,
            skippedReleaseKey = savedPrefs.skippedUpdateReleaseKey
        )
        assertTrue(mgr2.uiSession.value.showUpdateDialog)

        // When a newer version (v1.0.2, versionCode 3) is published, automatic check shows it normally!
        currentRelease.set(
            githubReleaseJson(
                tagName = "v1.0.2",
                body = "versionCode: 3\n- Brand new v1.0.2 feature\n- Performance boost",
                apkSize = apkBytes.size.toLong()
            )
        )
        val mgr3 = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = client
        )
        mgr3.checkForAppUpdate(
            manual = false,
            skippedVersionCode = savedPrefs.skippedUpdateVersionCode,
            skippedReleaseKey = savedPrefs.skippedUpdateReleaseKey
        )
        assertTrue(mgr3.uiSession.value.showUpdateDialog)
        assertEquals("1.0.2", (mgr3.state.value as AppUpdateState.UpdateAvailable).manifest.versionName)
    }

    @Test
    fun `update now minimizes to floating pill supports expand minimize keeps app usable and shows update ready after verification`() = runTest {
        prefsRepo.clearSkippedUpdate()
        val apkBytes = buildValidApkBytes()
        val gate = CountDownLatch(1)
        val json = githubReleaseJson(
            tagName = "v1.0.1",
            body = "versionCode: 2\n- Added floating update pill\n- Improved stability",
            apkSize = apkBytes.size.toLong()
        )
        val client = fakeHttpClient({ json }, { apkBytes }, apkDownloadGate = gate)

        val manager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = client
        )

        var appButtonClicks = 0
        composeTestRule.setContent {
            val uiState = manager.state.collectAsStateWithLifecycle().value
            val session = manager.uiSession.collectAsStateWithLifecycle().value
            EdgeDocTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    androidx.compose.material3.Button(
                        onClick = { appButtonClicks++ },
                        modifier = Modifier
                            .align(Alignment.Center)
                            .testTag("underlying_app_button")
                    ) {
                        Text("Use EdgeDoc")
                    }

                    FloatingUpdatePill(
                        visible = uiState is AppUpdateState.Downloading && !session.isDownloadExpanded,
                        downloadingState = uiState as? AppUpdateState.Downloading,
                        onExpand = { manager.expandDownloadPill() },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )

                    EdgeDocUpdateDialogsHost(
                        appUpdateManager = manager,
                        preferencesRepository = prefsRepo,
                        autoCheckOnStart = true
                    )
                }
            }
        }

        // Wait for auto-check to present the minimal sticky dialog
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodes(hasTestTag("update_available_dialog")).fetchSemanticsNodes().isNotEmpty()
        }

        // Click Update Now -> minimizes dialog & shows persistent floating pill
        composeTestRule.onNodeWithTag("update_now_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodes(hasTestTag("update_floating_pill")).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("update_available_dialog").assertDoesNotExist()

        // App remains completely interactive during background download
        composeTestRule.onNodeWithTag("underlying_app_button").performClick()
        assertEquals(1, appButtonClicks)

        // Expand pill -> Expanded Download Dialog -> Minimize back to pill
        composeTestRule.onNodeWithTag("update_pill_expand_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("update_downloading_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("update_download_minimize_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("update_downloading_dialog").assertDoesNotExist()
        composeTestRule.onNodeWithTag("update_floating_pill").assertIsDisplayed()

        // Release download gate -> APK verifies -> Downloading removed -> Update Ready dialog shown!
        gate.countDown()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodes(hasTestTag("update_ready_dialog")).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("update_floating_pill").assertDoesNotExist()
        composeTestRule.onNodeWithTag("update_install_now_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("update_install_later_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("update_ready_dialog").assertDoesNotExist()
    }

    @Test
    fun `corrupted non-apk payload fails verification cleanly`() = runTest {
        val corruptBytes = "<html>Not an APK</html>".toByteArray()
        val json = githubReleaseJson(
            tagName = "v1.0.1",
            body = "versionCode: 2\n- Feature X",
            apkSize = corruptBytes.size.toLong()
        )
        val client = fakeHttpClient({ json }, { corruptBytes })
        val manager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = client
        )

        val check = manager.checkForAppUpdate(manual = true) as AppUpdateState.UpdateAvailable
        val result = manager.downloadAvailableUpdate(check.manifest)
        assertTrue(result is AppUpdateState.Error)
        assertFalse(manager.uiSession.value.showReadyDialog)
    }

    @Test
    fun `about screen always renders check for updates row and triggers callback`() {
        var checked = false
        composeTestRule.setContent {
            EdgeDocTheme {
                AboutScreen(
                    appUpdateState = AppUpdateState.UpToDate(checkedAtMillis = 1234L),
                    onCheckForUpdates = { checked = true },
                    onBack = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("about_check_updates_row").assertIsDisplayed().performClick()
        assertTrue(checked)
    }

    @Test
    fun `about screen renders updates row even with defaults and shows checking spinner`() {
        composeTestRule.setContent {
            EdgeDocTheme {
                AboutScreen(
                    appUpdateState = AppUpdateState.Checking(),
                    onBack = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("about_check_updates_row").assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_updates_checking_indicator", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun `release notes parser handles android-release workflow tag and strips metadata bullets`() {
        val workflowBody = """
            Production-signed EdgeDoc APK.

            - Application ID: com.aistudio.edgedoc.vkmxqz
            - Version: 1.0.2
            - Version code: 3
            - SHA-256: 0123456789abcdef

            Install this APK only if you understand that it uses the permanent EdgeDoc production signing certificate.

            ## What's Changed
            * Added compact sticky update dialog by @thegoatvishy-art in https://github.com/thegoatvishy-art/EdgeDoc/pull/19
            * Improved scanner edge alignment (#20)
        """.trimIndent()
        val json = githubReleaseJson(
            tagName = "v1.0.2-build.14",
            title = "EdgeDoc 1.0.2 (Build 14)",
            body = workflowBody,
            apkSize = 1024L
        )
        val parsed = ReleaseNotesParser.parseReleasePayload(json)
        assertEquals("1.0.2", parsed.versionName)
        assertEquals(3, parsed.versionCode)
        assertEquals(2, parsed.highlights.size)
        assertEquals("Added compact sticky update dialog", parsed.highlights[0])
        assertEquals("Improved scanner edge alignment", parsed.highlights[1])
    }
}
