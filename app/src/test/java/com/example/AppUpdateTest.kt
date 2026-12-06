package com.example

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.os.Build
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
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.EdgeDocDatabase
import com.example.data.preferences.PreferencesRepository
import com.example.data.update.AndroidApkPackageInspector
import com.example.data.update.ApkPackageInspector
import com.example.data.update.AppUpdateManager
import com.example.data.update.AppUpdateManifest
import com.example.data.update.AppUpdateState
import com.example.data.update.InspectedApkPackage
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
        prefsRepo = PreferencesRepository(context)
    }

    @org.junit.After
    fun tearDown() {
        clearFileProviderCache()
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

        val nextVersionName = "9.8.0"
        val exactReleaseUrl = "https://github.com/thegoatvishy-art/EdgeDoc/releases/tag/v$nextVersionName"
        val manifest = AppUpdateManifest(
            versionCode = installed.versionCode + 1,
            versionName = nextVersionName,
            apkUrl = "https://github.com/thegoatvishy-art/EdgeDoc/releases/download/v$nextVersionName/EdgeDoc-v$nextVersionName-release.apk",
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
        composeTestRule.onNodeWithText("v$nextVersionName").assertIsDisplayed()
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
        val installed = InstalledVersionInfo.read(context)
        val nextCode = installed.versionCode + 1
        val apkBytes = buildValidApkBytes()
        val json = githubReleaseJson(
            tagName = "v9.8.0",
            body = "versionCode: $nextCode\n- Added smart scanner filters\n- Improved OCR selection",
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
        val installed = InstalledVersionInfo.read(context)
        val nextCode1 = installed.versionCode + 1
        val nextCode2 = installed.versionCode + 2
        val apkBytes = buildValidApkBytes()
        val currentRelease = AtomicReference(
            githubReleaseJson(
                tagName = "v9.8.0",
                body = "versionCode: $nextCode1\n- Feature A\n- Feature B",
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

        // Next launch: automatic check must suppress v9.8.0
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

        // Manual check must STILL reveal the skipped v9.8.0 update!
        mgr2.checkForAppUpdate(
            manual = true,
            skippedVersionCode = savedPrefs.skippedUpdateVersionCode,
            skippedReleaseKey = savedPrefs.skippedUpdateReleaseKey
        )
        assertTrue(mgr2.uiSession.value.showUpdateDialog)

        // When a newer version (v9.9.0) is published, automatic check shows it normally!
        currentRelease.set(
            githubReleaseJson(
                tagName = "v9.9.0",
                body = "versionCode: $nextCode2\n- Brand new v9.9.0 feature\n- Performance boost",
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
        assertEquals("9.9.0", (mgr3.state.value as AppUpdateState.UpdateAvailable).manifest.versionName)
    }

    @Test
    fun `update now minimizes to floating pill supports expand minimize keeps app usable and shows update ready after verification`() = runTest {
        prefsRepo.clearSkippedUpdate()
        val installed = InstalledVersionInfo.read(context)
        val nextCode = installed.versionCode + 1
        val apkBytes = buildValidApkBytes()
        val gate = CountDownLatch(1)
        val json = githubReleaseJson(
            tagName = "v9.8.0",
            body = "versionCode: $nextCode\n- Added floating update pill\n- Improved stability",
            apkSize = apkBytes.size.toLong()
        )
        val client = fakeHttpClient({ json }, { apkBytes }, apkDownloadGate = gate)

        val manager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = client
        ).apply {
            val prodCert = "26:60:1E:F1:43:EE:1B:C3:90:FA:F6:11:0B:A0:44:1F:5C:E1:92:19:DC:FE:BF:AA:1A:CD:30:02:D6:AD:B7:31"
            packageInspector = fixedPackageInspector(
                installed = InspectedApkPackage(
                    packageName = context.packageName,
                    versionCode = InstalledVersionInfo.read(context).versionCode.toLong(),
                    activeSignerSha256s = setOf(prodCert),
                    signingHistorySha256s = setOf(prodCert)
                ),
                archive = InspectedApkPackage(
                    packageName = context.packageName,
                    versionCode = InstalledVersionInfo.read(context).versionCode.toLong() + 1L,
                    activeSignerSha256s = setOf(prodCert),
                    signingHistorySha256s = setOf(prodCert)
                )
            )
        }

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
        val installed = InstalledVersionInfo.read(context)
        val nextCode = installed.versionCode + 1
        val corruptBytes = "<html>Not an APK</html>".toByteArray()
        val json = githubReleaseJson(
            tagName = "v9.8.0",
            body = "versionCode: $nextCode\n- Feature X",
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

    private fun fixedPackageInspector(
        installed: InspectedApkPackage?,
        archive: InspectedApkPackage?
    ): ApkPackageInspector = object : ApkPackageInspector {
        override fun readInstalledPackage(context: Context): InspectedApkPackage? = installed
        override fun readArchivePackage(context: Context, apkFile: java.io.File): InspectedApkPackage? = archive
    }

    @Test
    fun `apk signature verification accepts matching certificate and rejects mismatched or unsigned apks`() = runTest {
        val apkBytes = buildValidApkBytes()
        val prodCert = "26:60:1E:F1:43:EE:1B:C3:90:FA:F6:11:0B:A0:44:1F:5C:E1:92:19:DC:FE:BF:AA:1A:CD:30:02:D6:AD:B7:31"
        val debugCert = "DD:4D:9C:F2:93:EB:0C:5E:58:76:B0:36:7E:C0:D1:3A:16:9D:DF:F5:CA:17:72:82:D5:90:B8:60:6D:44:3C:1E"
        val json = githubReleaseJson(
            tagName = "v1.0.2",
            body = "versionCode: 3\n- Security fix",
            apkSize = apkBytes.size.toLong()
        )
        val installedCode = InstalledVersionInfo.read(context).versionCode.toLong()

        // 1. Matching signing certificate -> ReadyToInstall
        val matchingManager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = fakeHttpClient({ json }, { apkBytes })
        ).apply {
            packageInspector = fixedPackageInspector(
                installed = InspectedApkPackage(context.packageName, installedCode, setOf(prodCert), setOf(prodCert)),
                archive = InspectedApkPackage(context.packageName, installedCode + 1L, setOf(prodCert), setOf(prodCert))
            )
        }
        val available = matchingManager.checkForAppUpdate(manual = true) as AppUpdateState.UpdateAvailable
        val matchResult = matchingManager.downloadAvailableUpdate(available.manifest)
        assertTrue(matchResult is AppUpdateState.ReadyToInstall)
        assertEquals(null, matchingManager.uiSession.value.downloadErrorMessage)

        // 2. Mismatched signing certificate (e.g. Debug cert vs Production cert) -> Rejected
        val mismatchManager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = fakeHttpClient({ json }, { apkBytes })
        ).apply {
            packageInspector = fixedPackageInspector(
                installed = InspectedApkPackage(context.packageName, installedCode, setOf(prodCert), setOf(prodCert)),
                archive = InspectedApkPackage(context.packageName, installedCode + 1L, setOf(debugCert), setOf(debugCert))
            )
        }
        val mismatchResult = mismatchManager.downloadAvailableUpdate(available.manifest)
        assertTrue(mismatchResult is AppUpdateState.Error)
        val mismatchMsg = (mismatchResult as AppUpdateState.Error).message
        assertTrue(mismatchMsg.contains("signature mismatch", ignoreCase = true))
        assertEquals(mismatchMsg, mismatchManager.uiSession.value.downloadErrorMessage)
        assertFalse(mismatchManager.uiSession.value.showReadyDialog)

        // 3. Unsigned archive (no signing certificates) -> Rejected
        val unsignedManager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = fakeHttpClient({ json }, { apkBytes })
        ).apply {
            packageInspector = fixedPackageInspector(
                installed = InspectedApkPackage(context.packageName, installedCode, setOf(prodCert), setOf(prodCert)),
                archive = InspectedApkPackage(context.packageName, installedCode + 1L, emptySet(), emptySet())
            )
        }
        val unsignedResult = unsignedManager.downloadAvailableUpdate(available.manifest)
        assertTrue(unsignedResult is AppUpdateState.Error)
        assertTrue((unsignedResult as AppUpdateState.Error).message.contains("missing a valid signing certificate", ignoreCase = true))

        // 4. Real PackageManager inspector rejects invalid/unparseable dummy ZIP APK safely
        val realInspectorManager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = fakeHttpClient({ json }, { apkBytes })
        )
        val realResult = realInspectorManager.downloadAvailableUpdate(available.manifest)
        assertTrue(realResult is AppUpdateState.Error)

        // 5a. Unrelated cert without verified v3 rotation proof -> Rejected
        val rotatedCert = "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99"
        val unverifiedRotationManager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = fakeHttpClient({ json }, { apkBytes })
        ).apply {
            packageInspector = fixedPackageInspector(
                installed = InspectedApkPackage(context.packageName, installedCode, setOf(prodCert), setOf(prodCert)),
                archive = InspectedApkPackage(
                    context.packageName,
                    installedCode + 1L,
                    activeSignerSha256s = setOf(rotatedCert),
                    signingHistorySha256s = setOf(prodCert, rotatedCert),
                    hasVerifiedRotationHistory = false
                )
            )
        }
        val unverifiedResult = unverifiedRotationManager.downloadAvailableUpdate(available.manifest)
        assertTrue(unverifiedResult is AppUpdateState.Error)

        // 5b. Verified key rotation lineage (hasVerifiedRotationHistory = true) -> Accepted
        val rotationManager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = fakeHttpClient({ json }, { apkBytes })
        ).apply {
            packageInspector = fixedPackageInspector(
                installed = InspectedApkPackage(context.packageName, installedCode, setOf(prodCert), setOf(prodCert)),
                archive = InspectedApkPackage(
                    context.packageName,
                    installedCode + 1L,
                    activeSignerSha256s = setOf(rotatedCert),
                    signingHistorySha256s = setOf(prodCert, rotatedCert),
                    hasVerifiedRotationHistory = true
                )
            )
        }
        val rotationResult = rotationManager.downloadAvailableUpdate(available.manifest)
        assertTrue(rotationResult is AppUpdateState.ReadyToInstall)

        // 6. Package ID mismatch -> Rejected
        val wrongPkgManager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = fakeHttpClient({ json }, { apkBytes })
        ).apply {
            packageInspector = fixedPackageInspector(
                installed = InspectedApkPackage(context.packageName, installedCode, setOf(prodCert), setOf(prodCert)),
                archive = InspectedApkPackage("com.other.evil.app", installedCode + 1L, setOf(prodCert), setOf(prodCert))
            )
        }
        val wrongPkgResult = wrongPkgManager.downloadAvailableUpdate(available.manifest)
        assertTrue(wrongPkgResult is AppUpdateState.Error)
        assertTrue((wrongPkgResult as AppUpdateState.Error).message.contains("package ID mismatch", ignoreCase = true))

        // 7. Manifest/APK version mismatch -> Rejected
        val versionMismatchManager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = fakeHttpClient({ json }, { apkBytes })
        ).apply {
            packageInspector = fixedPackageInspector(
                installed = InspectedApkPackage(context.packageName, installedCode, setOf(prodCert), setOf(prodCert)),
                archive = InspectedApkPackage(context.packageName, installedCode + 99L, setOf(prodCert), setOf(prodCert))
            )
        }
        val versionMismatchResult = versionMismatchManager.downloadAvailableUpdate(available.manifest)
        assertTrue(versionMismatchResult is AppUpdateState.Error)
        assertTrue((versionMismatchResult as AppUpdateState.Error).message.contains("does not match release manifest", ignoreCase = true))

        // 8. Version downgrade -> Rejected
        if (installedCode > 1L) {
            val downgradeManifest = available.manifest.copy(versionCode = (installedCode - 1L).toInt())
            val downgradeManager = AppUpdateManager(
                context = context,
                cacheDir = context.cacheDir,
                configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
                httpClient = fakeHttpClient({ json }, { apkBytes })
            ).apply {
                packageInspector = fixedPackageInspector(
                    installed = InspectedApkPackage(context.packageName, installedCode, setOf(prodCert), setOf(prodCert)),
                    archive = InspectedApkPackage(context.packageName, installedCode - 1L, setOf(prodCert), setOf(prodCert))
                )
            }
            val downgradeResult = downgradeManager.downloadAvailableUpdate(downgradeManifest)
            assertTrue(downgradeResult is AppUpdateState.Error)
            assertTrue((downgradeResult as AppUpdateState.Error).message.contains("not newer than installed", ignoreCase = true))
        }
    }

    @Test
    fun `package info certificate extractor supports legacy api 26 signatures and api 28 plus signingInfo`() {
        val certBytesA = byteArrayOf(0x30, 0x82.toByte(), 0x01, 0x22, 0x10, 0x20, 0x30, 0x40)
        val expectedShaA = AndroidApkPackageInspector.sha256Fingerprint(certBytesA)

        // Legacy API 26-27 path (PackageInfo.signatures)
        val legacyPkg = PackageInfo().apply {
            packageName = "com.aistudio.edgedoc.vkmxqz"
            @Suppress("DEPRECATION")
            versionCode = 5
            @Suppress("DEPRECATION")
            signatures = arrayOf(Signature(certBytesA))
        }
        val extractedLegacy = AndroidApkPackageInspector.extractFromPackageInfo(
            packageInfo = legacyPkg,
            sdkInt = Build.VERSION_CODES.O
        )
        assertEquals("com.aistudio.edgedoc.vkmxqz", extractedLegacy.packageName)
        assertEquals(5L, extractedLegacy.versionCode)
        assertEquals(setOf(expectedShaA), extractedLegacy.activeSignerSha256s)

        // API 28+ path via SigningInfo (constructed via Robolectric shadow/parcel or PackageInfo)
        val certBytesB = byteArrayOf(0x30, 0x82.toByte(), 0x01, 0x22, 0x55, 0x66, 0x77, 0x88.toByte())
        val expectedShaB = AndroidApkPackageInspector.sha256Fingerprint(certBytesB)
        val signingInfo = runCatching {
            val detailsClass = Class.forName("android.content.pm.SigningDetails")
            val detailsCtor = detailsClass.getDeclaredConstructor(
                Array<Signature>::class.java,
                Int::class.javaPrimitiveType,
                Array<Signature>::class.java
            ).apply { isAccessible = true }
            val details = detailsCtor.newInstance(arrayOf(Signature(certBytesB)), 3, null)
            SigningInfo::class.java.getDeclaredConstructor(detailsClass)
                .apply { isAccessible = true }
                .newInstance(details)
        }.getOrNull()

        val modernPkg = PackageInfo().apply {
            packageName = "com.aistudio.edgedoc.vkmxqz"
            longVersionCode = 12L
            if (signingInfo != null) {
                this.signingInfo = signingInfo
            } else {
                @Suppress("DEPRECATION")
                signatures = arrayOf(Signature(certBytesB))
            }
        }
        val extractedModern = AndroidApkPackageInspector.extractFromPackageInfo(
            packageInfo = modernPkg,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        )
        assertEquals(12L, extractedModern.versionCode)
        assertEquals(setOf(expectedShaB), extractedModern.activeSignerSha256s)
    }

    @Test
    fun `signature mismatch during download surfaces verification error dialog in host`() = runTest {
        prefsRepo.clearSkippedUpdate()
        val apkBytes = buildValidApkBytes()
        val prodCert = "26:60:1E:F1:43:EE:1B:C3:90:FA:F6:11:0B:A0:44:1F:5C:E1:92:19:DC:FE:BF:AA:1A:CD:30:02:D6:AD:B7:31"
        val otherCert = "AA:11:BB:22:CC:33:DD:44:EE:55:FF:66:00:77:88:99:AA:11:BB:22:CC:33:DD:44:EE:55:FF:66:00:77:88:99"
        val json = githubReleaseJson(
            tagName = "v1.0.2",
            body = "versionCode: 3\n- Improvement",
            apkSize = apkBytes.size.toLong()
        )
        val installedCode = InstalledVersionInfo.read(context).versionCode.toLong()
        val manager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = fakeHttpClient({ json }, { apkBytes })
        ).apply {
            packageInspector = fixedPackageInspector(
                installed = InspectedApkPackage(context.packageName, installedCode, setOf(prodCert), setOf(prodCert)),
                archive = InspectedApkPackage(context.packageName, installedCode + 1L, setOf(otherCert), setOf(otherCert))
            )
        }

        composeTestRule.setContent {
            EdgeDocTheme {
                EdgeDocUpdateDialogsHost(
                    appUpdateManager = manager,
                    preferencesRepository = prefsRepo,
                    autoCheckOnStart = true
                )
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodes(hasTestTag("update_available_dialog")).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("update_now_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodes(hasTestTag("update_error_dialog")).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("update_error_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("update_error_dismiss_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("update_error_dialog").assertDoesNotExist()
    }

    @Test
    fun `manifest validation sha256 verification and download failures are enforced strictly`() = runTest {
        val apkBytes = buildValidApkBytes()
        val prodCert = "26:60:1E:F1:43:EE:1B:C3:90:FA:F6:11:0B:A0:44:1F:5C:E1:92:19:DC:FE:BF:AA:1A:CD:30:02:D6:AD:B7:31"
        val installedCode = InstalledVersionInfo.read(context).versionCode.toLong()
        val nextCode = (installedCode + 1L).toInt()
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(apkBytes)
        val validSha256 = digest.joinToString("") { "%02x".format(it) }
        val wrongSha256 = "0".repeat(64)

        // 1. Wrong package ID in manifest is rejected during checkForAppUpdate
        val badPkgJson = githubReleaseJson(
            tagName = "v9.8.0",
            body = "- Application ID: com.wrong.package\n- Version code: $nextCode\n- SHA-256: $validSha256",
            apkSize = apkBytes.size.toLong()
        )
        val badPkgManager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = fakeHttpClient({ badPkgJson }, { apkBytes })
        )
        val badPkgState = badPkgManager.checkForAppUpdate(manual = true)
        assertTrue(badPkgState is AppUpdateState.Error)
        assertTrue((badPkgState as AppUpdateState.Error).message.contains("package ID mismatch", ignoreCase = true))

        // 2. Draft release is rejected
        val draftJson = """
            {
              "tag_name": "v9.8.0",
              "name": "EdgeDoc 9.8.0",
              "body": "- Version code: $nextCode",
              "html_url": "https://github.com/thegoatvishy-art/EdgeDoc/releases/tag/v9.8.0",
              "draft": true,
              "assets": []
            }
        """.trimIndent()
        val draftManager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = fakeHttpClient({ draftJson }, { apkBytes })
        )
        assertTrue(draftManager.checkForAppUpdate(manual = true) is AppUpdateState.Error)

        // 3. Matching SHA-256 + matching cert -> accepted; Mismatched SHA-256 -> rejected
        val goodBody = """
            - Application ID: ${context.packageName}
            - Version code: $nextCode
            - SHA-256: $validSha256
            - Signing Certificate SHA-256: $prodCert
        """.trimIndent()
        val goodJson = githubReleaseJson(
            tagName = "v9.8.0",
            body = goodBody,
            apkSize = apkBytes.size.toLong()
        )
        val goodManager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = fakeHttpClient({ goodJson }, { apkBytes })
        ).apply {
            packageInspector = fixedPackageInspector(
                installed = InspectedApkPackage(context.packageName, installedCode, setOf(prodCert), setOf(prodCert)),
                archive = InspectedApkPackage(context.packageName, nextCode.toLong(), setOf(prodCert), setOf(prodCert))
            )
        }
        val goodAvail = goodManager.checkForAppUpdate(manual = true) as AppUpdateState.UpdateAvailable
        assertEquals(validSha256, goodAvail.manifest.sha256)
        assertEquals(context.packageName, goodAvail.manifest.packageId)
        assertTrue(goodManager.downloadAvailableUpdate(goodAvail.manifest) is AppUpdateState.ReadyToInstall)

        val badShaManifest = goodAvail.manifest.copy(sha256 = wrongSha256)
        val badShaResult = goodManager.downloadAvailableUpdate(badShaManifest)
        assertTrue(badShaResult is AppUpdateState.Error)
        assertTrue((badShaResult as AppUpdateState.Error).message.contains("checksum mismatch", ignoreCase = true))

        // 4. Download HTTP 500 failure is handled safely
        val failingDownloadClient = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(500)
                .message("Server Error")
                .body("error".toResponseBody("text/plain".toMediaType()))
                .build()
        }.build()
        val failMgr = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = failingDownloadClient
        )
        val failResult = failMgr.downloadAvailableUpdate(goodAvail.manifest)
        assertTrue(failResult is AppUpdateState.Error)
        assertTrue((failResult as AppUpdateState.Error).message.contains("HTTP 500"))

        // 5. edgedoc-update-manifest.json asset merge cross-verifies release metadata
        val mergedManifest = ReleaseNotesParser.mergeManifestAsset(
            goodAvail.manifest,
            """
            {
              "packageId": "${context.packageName}",
              "versionCode": $nextCode,
              "versionName": "9.8.0",
              "apkUrl": "${goodAvail.manifest.apkUrl}",
              "sizeBytes": ${apkBytes.size},
              "sha256": "$validSha256",
              "signingCertificateSha256": "$prodCert"
            }
            """.trimIndent()
        )
        assertEquals(validSha256, mergedManifest.sha256)
        assertEquals(prodCert, mergedManifest.signingCertificateSha256)
    }

    @Test
    fun `install intent construction uses FileProvider URI proper flags and blocks tampered cached apks`() = runTest {
        val apkBytes = buildValidApkBytes()
        val prodCert = "26:60:1E:F1:43:EE:1B:C3:90:FA:F6:11:0B:A0:44:1F:5C:E1:92:19:DC:FE:BF:AA:1A:CD:30:02:D6:AD:B7:31"
        val installedCode = InstalledVersionInfo.read(context).versionCode.toLong()
        val nextCode = (installedCode + 1L).toInt()
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(apkBytes)
        val validSha256 = digest.joinToString("") { "%02x".format(it) }

        val updatesDir = java.io.File(context.cacheDir, "app_updates").apply { mkdirs() }
        val apkFile = java.io.File(updatesDir, "EdgeDoc-9.8.0.apk")
        apkFile.writeBytes(apkBytes)

        val manager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL
        ).apply {
            packageInspector = fixedPackageInspector(
                installed = InspectedApkPackage(context.packageName, installedCode, setOf(prodCert), setOf(prodCert)),
                archive = InspectedApkPackage(context.packageName, nextCode.toLong(), setOf(prodCert), setOf(prodCert))
            )
        }

        val intent = manager.buildInstallIntent(context, apkFile)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("application/vnd.android.package-archive", intent.type)
        assertTrue((intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertEquals("content", intent.data?.scheme)
        assertEquals("${context.packageName}.fileprovider", intent.data?.authority)

        // Tampering with cached APK before install is caught by installDownloadedUpdate re-verification
        val json = githubReleaseJson(
            tagName = "v9.8.0",
            body = "- Application ID: ${context.packageName}\n- Version code: $nextCode\n- SHA-256: $validSha256",
            apkSize = apkBytes.size.toLong()
        )
        val verifyingManager = AppUpdateManager(
            context = context,
            cacheDir = context.cacheDir,
            configuredManifestUrl = AppUpdateManager.DEFAULT_GITHUB_RELEASES_URL,
            httpClient = fakeHttpClient({ json }, { apkBytes })
        ).apply {
            packageInspector = fixedPackageInspector(
                installed = InspectedApkPackage(context.packageName, installedCode, setOf(prodCert), setOf(prodCert)),
                archive = InspectedApkPackage(context.packageName, nextCode.toLong(), setOf(prodCert), setOf(prodCert))
            )
        }
        val avail = verifyingManager.checkForAppUpdate(manual = true) as AppUpdateState.UpdateAvailable
        val ready = verifyingManager.downloadAvailableUpdate(avail.manifest) as AppUpdateState.ReadyToInstall
        java.io.File(ready.downloadedApkPath).writeBytes("tampered-bytes".toByteArray())
        assertFalse(verifyingManager.installDownloadedUpdate(context))
        assertTrue(verifyingManager.state.value is AppUpdateState.Error)
    }

    @Test
    fun `room database full v1 to v5 migration preserves pdfs notes and ocr history without destructive reset`() = runTest {
        val dbName = "edgedoc_migration_v1_v5_test.db"
        context.deleteDatabase(dbName)

        val callback = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pdf_documents` (
                        `uri` TEXT NOT NULL PRIMARY KEY,
                        `displayName` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `lastModified` INTEGER NOT NULL,
                        `pageCount` INTEGER NOT NULL,
                        `lastOpenedAt` INTEGER NOT NULL,
                        `lastReadPage` INTEGER NOT NULL,
                        `thumbnailPath` TEXT
                    )
                    """.trimIndent()
                )
                db.execSQL(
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
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ocr_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `extractedText` TEXT NOT NULL,
                        `languageCode` TEXT NOT NULL,
                        `detectedScript` TEXT NOT NULL,
                        `sourceLabel` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("INSERT INTO `pdf_documents` VALUES ('file:///user/contract.pdf', 'Contract.pdf', 4096, 1000, 4, 2000, 2, NULL)")
                db.execSQL("INSERT INTO `notes` VALUES (1, 'My Important Note', 'Preserved body', 1, 0, NULL, NULL, NULL, 1000, 2000)")
                db.execSQL("INSERT INTO `ocr_history` VALUES (1, 'Scanned receipt', 'eng', 'Latin', 'Receipt.jpg', 1000)")
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build()
        )
        helper.writableDatabase.close()

        val migratedDb = Room.databaseBuilder(context, EdgeDocDatabase::class.java, dbName)
            .addMigrations(
                EdgeDocDatabase.MIGRATION_1_2,
                EdgeDocDatabase.MIGRATION_2_3,
                EdgeDocDatabase.MIGRATION_3_4,
                EdgeDocDatabase.MIGRATION_4_5
            )
            .allowMainThreadQueries()
            .build()

        try {
            val savedPdfs = migratedDb.pdfDao().observeAll().first()
            assertEquals(1, savedPdfs.size)
            assertEquals("Contract.pdf", savedPdfs[0].displayName)
            assertEquals(2, savedPdfs[0].lastReadPage)
            assertFalse(savedPdfs[0].isEncrypted)

            val savedNotes = migratedDb.noteDao().observeAllByUpdated().first()
            assertEquals(1, savedNotes.size)
            assertEquals("My Important Note", savedNotes[0].title)
            assertEquals("Preserved body", savedNotes[0].content)

            val savedOcr = migratedDb.ocrHistoryDao().observeAll().first()
            assertEquals(1, savedOcr.size)
            assertEquals("Scanned receipt", savedOcr[0].extractedText)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
