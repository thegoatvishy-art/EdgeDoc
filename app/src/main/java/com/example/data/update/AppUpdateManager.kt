package com.example.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

data class InstalledVersionInfo(
    val versionName: String,
    val versionCode: Int
) {
    companion object {
        fun read(context: Context?): InstalledVersionInfo {
            if (context == null) {
                return InstalledVersionInfo(
                    versionName = BuildConfig.VERSION_NAME,
                    versionCode = BuildConfig.VERSION_CODE
                )
            }
            return runCatching {
                val pm = context.packageManager
                val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(context.packageName, 0)
                }
                val name = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
                val rawCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    pkgInfo.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    pkgInfo.versionCode.toLong()
                }
                InstalledVersionInfo(
                    versionName = name,
                    versionCode = rawCode.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                )
            }.getOrElse {
                InstalledVersionInfo(
                    versionName = BuildConfig.VERSION_NAME,
                    versionCode = BuildConfig.VERSION_CODE
                )
            }
        }
    }
}

@Serializable
data class AppUpdateManifest(
    val versionCode: Int = 0,
    val versionName: String = "",
    val releaseNotes: String = "",
    val apkUrl: String = "",
    val sizeBytes: Long = 0L,
    val releasePageUrl: String = "",
    val tagName: String = "",
    val highlights: List<String> = emptyList()
) {
    val uniqueReleaseKey: String
        get() = when {
            versionCode > 0 -> "vc:$versionCode"
            versionName.isNotBlank() -> "vn:${ReleaseNotesParser.normalizeVersionName(versionName)}"
            tagName.isNotBlank() -> "tag:${tagName.trim()}"
            else -> ""
        }
}

sealed interface AppUpdateState {
    val currentVersionName: String
    val currentVersionCode: Int

    data class Idle(
        override val currentVersionName: String = BuildConfig.VERSION_NAME,
        override val currentVersionCode: Int = BuildConfig.VERSION_CODE,
        val lastCheckedAtMillis: Long = 0L
    ) : AppUpdateState

    data class Checking(
        override val currentVersionName: String = BuildConfig.VERSION_NAME,
        override val currentVersionCode: Int = BuildConfig.VERSION_CODE
    ) : AppUpdateState

    data class NotConfigured(
        override val currentVersionName: String = BuildConfig.VERSION_NAME,
        override val currentVersionCode: Int = BuildConfig.VERSION_CODE,
        val detail: String = "No external app update server is configured in this offline build."
    ) : AppUpdateState

    data class UpToDate(
        override val currentVersionName: String = BuildConfig.VERSION_NAME,
        override val currentVersionCode: Int = BuildConfig.VERSION_CODE,
        val checkedAtMillis: Long
    ) : AppUpdateState

    data class UpdateAvailable(
        override val currentVersionName: String = BuildConfig.VERSION_NAME,
        override val currentVersionCode: Int = BuildConfig.VERSION_CODE,
        val manifest: AppUpdateManifest
    ) : AppUpdateState

    data class Downloading(
        override val currentVersionName: String = BuildConfig.VERSION_NAME,
        override val currentVersionCode: Int = BuildConfig.VERSION_CODE,
        val manifest: AppUpdateManifest,
        val progress: Float,
        val bytesRead: Long,
        val totalBytes: Long
    ) : AppUpdateState

    data class ReadyToInstall(
        override val currentVersionName: String = BuildConfig.VERSION_NAME,
        override val currentVersionCode: Int = BuildConfig.VERSION_CODE,
        val manifest: AppUpdateManifest,
        val downloadedApkPath: String
    ) : AppUpdateState

    data class Error(
        override val currentVersionName: String = BuildConfig.VERSION_NAME,
        override val currentVersionCode: Int = BuildConfig.VERSION_CODE,
        val message: String
    ) : AppUpdateState
}

data class UpdateUiSessionState(
    val showUpdateDialog: Boolean = false,
    val isDownloadExpanded: Boolean = false,
    val showReadyDialog: Boolean = false,
    val dismissedForSessionKey: String? = null,
    val lastAvailableManifest: AppUpdateManifest? = null,
    val statusNotice: String? = null
)

class AppUpdateManager(
    private val context: Context?,
    private val cacheDir: File,
    private val configuredManifestUrl: String? = DEFAULT_GITHUB_RELEASES_URL,
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val versionProvider: () -> InstalledVersionInfo = { InstalledVersionInfo.read(context) }
) {
    constructor(
        cacheDir: File,
        configuredManifestUrl: String? = null,
        httpClient: OkHttpClient = defaultHttpClient()
    ) : this(
        context = null,
        cacheDir = cacheDir,
        configuredManifestUrl = configuredManifestUrl,
        httpClient = httpClient
    )

    companion object {
        const val DEFAULT_GITHUB_RELEASES_URL =
            "https://api.github.com/repos/thegoatvishy-art/EdgeDoc/releases/latest"

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeDownloadJob: Job? = null

    private val initialVersion = versionProvider()
    private val _state = MutableStateFlow<AppUpdateState>(
        AppUpdateState.Idle(
            currentVersionName = initialVersion.versionName,
            currentVersionCode = initialVersion.versionCode
        )
    )
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val _uiSession = MutableStateFlow(UpdateUiSessionState())
    val uiSession: StateFlow<UpdateUiSessionState> = _uiSession.asStateFlow()

    val isUpdateSourceConfigured: Boolean
        get() = !configuredManifestUrl.isNullOrBlank() &&
            configuredManifestUrl.startsWith("https://", ignoreCase = true)

    fun readCurrentVersion(): InstalledVersionInfo = versionProvider()

    suspend fun checkForAppUpdate(
        manual: Boolean = false,
        skippedVersionCode: Long = 0L,
        skippedReleaseKey: String = ""
    ): AppUpdateState = withContext(Dispatchers.IO) {
        val installed = readCurrentVersion()
        val currentState = _state.value
        if (currentState is AppUpdateState.Downloading) {
            if (manual) {
                _uiSession.update { it.copy(isDownloadExpanded = true) }
            }
            return@withContext currentState
        }
        if (currentState is AppUpdateState.ReadyToInstall) {
            if (manual) {
                _uiSession.update { it.copy(showReadyDialog = true, showUpdateDialog = false) }
            }
            return@withContext currentState
        }

        val url = configuredManifestUrl?.trim().orEmpty()
        if (url.isEmpty() || !url.startsWith("https://", ignoreCase = true)) {
            val result = AppUpdateState.NotConfigured(
                currentVersionName = installed.versionName,
                currentVersionCode = installed.versionCode
            )
            _state.value = result
            return@withContext result
        }

        _state.value = AppUpdateState.Checking(
            currentVersionName = installed.versionName,
            currentVersionCode = installed.versionCode
        )

        return@withContext try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "EdgeDoc-Android/${installed.versionName}")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val err = AppUpdateState.Error(
                        currentVersionName = installed.versionName,
                        currentVersionCode = installed.versionCode,
                        message = "Update check failed (HTTP ${response.code})."
                    )
                    _state.value = err
                    return@withContext err
                }
                val body = response.body?.string().orEmpty()
                val manifest = ReleaseNotesParser.parseReleasePayload(body)
                val isNewer = ReleaseNotesParser.isNewerRelease(
                    manifest = manifest,
                    currentVersionName = installed.versionName,
                    currentVersionCode = installed.versionCode
                )

                if (!isNewer) {
                    val upToDate = AppUpdateState.UpToDate(
                        currentVersionName = installed.versionName,
                        currentVersionCode = installed.versionCode,
                        checkedAtMillis = System.currentTimeMillis()
                    )
                    _state.value = upToDate
                    _uiSession.update { it.copy(showUpdateDialog = false) }
                    return@withContext upToDate
                }

                if (!manifest.apkUrl.startsWith("https://", ignoreCase = true)) {
                    val noApkState = if (manual) {
                        AppUpdateState.Error(
                            currentVersionName = installed.versionName,
                            currentVersionCode = installed.versionCode,
                            message = "Release v${manifest.versionName} does not include a downloadable APK."
                        )
                    } else {
                        AppUpdateState.UpToDate(
                            currentVersionName = installed.versionName,
                            currentVersionCode = installed.versionCode,
                            checkedAtMillis = System.currentTimeMillis()
                        )
                    }
                    _state.value = noApkState
                    return@withContext noApkState
                }

                val available = AppUpdateState.UpdateAvailable(
                    currentVersionName = installed.versionName,
                    currentVersionCode = installed.versionCode,
                    manifest = manifest
                )
                _state.value = available

                val skipped = ReleaseNotesParser.isReleaseSkipped(
                    manifest = manifest,
                    skippedVersionCode = skippedVersionCode,
                    skippedReleaseKey = skippedReleaseKey
                )
                val dismissedThisSession =
                    _uiSession.value.dismissedForSessionKey == manifest.uniqueReleaseKey

                val shouldPresentDialog = manual || (!skipped && !dismissedThisSession)
                _uiSession.update { session ->
                    session.copy(
                        showUpdateDialog = shouldPresentDialog,
                        lastAvailableManifest = manifest,
                        dismissedForSessionKey = if (manual) null else session.dismissedForSessionKey
                    )
                }
                available
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = AppUpdateState.Error(
                currentVersionName = installed.versionName,
                currentVersionCode = installed.versionCode,
                message = e.message ?: "Unable to check for app updates."
            )
            _state.value = err
            err
        }
    }

    fun startBackgroundDownload(manifest: AppUpdateManifest): Job {
        activeDownloadJob?.cancel()
        _uiSession.update {
            it.copy(
                showUpdateDialog = false,
                isDownloadExpanded = false,
                showReadyDialog = false,
                lastAvailableManifest = manifest,
                statusNotice = null
            )
        }
        val job = backgroundScope.launch {
            downloadAvailableUpdate(manifest)
        }
        activeDownloadJob = job
        return job
    }

    suspend fun downloadAvailableUpdate(manifest: AppUpdateManifest): AppUpdateState = withContext(Dispatchers.IO) {
        val installed = readCurrentVersion()
        if (!manifest.apkUrl.startsWith("https://", ignoreCase = true)) {
            val err = AppUpdateState.Error(
                currentVersionName = installed.versionName,
                currentVersionCode = installed.versionCode,
                message = "Invalid APK update download URL."
            )
            _state.value = err
            return@withContext err
        }

        val safeVersion = manifest.versionName
            .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            .ifBlank { manifest.versionCode.toString() }
        val updatesDir = File(cacheDir, "app_updates").apply { mkdirs() }
        val tempFile = File(updatesDir, "EdgeDoc-$safeVersion.apk.tmp")
        val targetFile = File(updatesDir, "EdgeDoc-$safeVersion.apk")
        tempFile.delete()

        _state.value = AppUpdateState.Downloading(
            currentVersionName = installed.versionName,
            currentVersionCode = installed.versionCode,
            manifest = manifest,
            progress = 0f,
            bytesRead = 0L,
            totalBytes = manifest.sizeBytes
        )

        return@withContext try {
            val req = Request.Builder()
                .url(manifest.apkUrl)
                .header("User-Agent", "EdgeDoc-Android/${installed.versionName}")
                .get()
                .build()

            httpClient.newCall(req).execute().use { response ->
                if (!response.isSuccessful) {
                    val err = AppUpdateState.Error(
                        currentVersionName = installed.versionName,
                        currentVersionCode = installed.versionCode,
                        message = "Download failed (HTTP ${response.code})."
                    )
                    _state.value = err
                    return@withContext err
                }
                val body = response.body ?: run {
                    val err = AppUpdateState.Error(
                        currentVersionName = installed.versionName,
                        currentVersionCode = installed.versionCode,
                        message = "Empty APK response body."
                    )
                    _state.value = err
                    return@withContext err
                }
                val total = body.contentLength().takeIf { it > 0L } ?: manifest.sizeBytes
                var readTotal = 0L
                val buf = ByteArray(16 * 1024)
                body.byteStream().use { input ->
                    tempFile.outputStream().use { output ->
                        while (true) {
                            val count = input.read(buf)
                            if (count <= 0) break
                            output.write(buf, 0, count)
                            readTotal += count
                            val frac = if (total > 0L) (readTotal.toFloat() / total).coerceIn(0f, 1f) else 0f
                            _state.value = AppUpdateState.Downloading(
                                currentVersionName = installed.versionName,
                                currentVersionCode = installed.versionCode,
                                manifest = manifest,
                                progress = frac,
                                bytesRead = readTotal,
                                totalBytes = total
                            )
                        }
                    }
                }
            }

            val verificationFailure = verifyDownloadedApk(tempFile, manifest, installed)
            if (verificationFailure != null) {
                tempFile.delete()
                val err = AppUpdateState.Error(
                    currentVersionName = installed.versionName,
                    currentVersionCode = installed.versionCode,
                    message = verificationFailure
                )
                _state.value = err
                _uiSession.update { it.copy(isDownloadExpanded = false, showReadyDialog = false) }
                return@withContext err
            }

            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            val ready = AppUpdateState.ReadyToInstall(
                currentVersionName = installed.versionName,
                currentVersionCode = installed.versionCode,
                manifest = manifest,
                downloadedApkPath = targetFile.absolutePath
            )
            _state.value = ready
            _uiSession.update {
                it.copy(
                    showUpdateDialog = false,
                    isDownloadExpanded = false,
                    showReadyDialog = true,
                    lastAvailableManifest = manifest
                )
            }
            ready
        } catch (e: CancellationException) {
            tempFile.delete()
            val installedNow = readCurrentVersion()
            _state.value = AppUpdateState.UpdateAvailable(
                currentVersionName = installedNow.versionName,
                currentVersionCode = installedNow.versionCode,
                manifest = manifest
            )
            _uiSession.update { it.copy(isDownloadExpanded = false) }
            throw e
        } catch (e: Exception) {
            tempFile.delete()
            val err = AppUpdateState.Error(
                currentVersionName = installed.versionName,
                currentVersionCode = installed.versionCode,
                message = e.message ?: "Failed to download update package."
            )
            _state.value = err
            _uiSession.update { it.copy(isDownloadExpanded = false) }
            err
        }
    }

    internal fun verifyDownloadedApk(
        apkFile: File,
        manifest: AppUpdateManifest,
        installed: InstalledVersionInfo
    ): String? {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return "Downloaded APK file is empty."
        }
        if (manifest.sizeBytes > 0L && apkFile.length() != manifest.sizeBytes) {
            return "Downloaded APK size mismatch (${apkFile.length()} of ${manifest.sizeBytes} bytes)."
        }
        val validZip = runCatching {
            ZipFile(apkFile).use { zip ->
                zip.getEntry("AndroidManifest.xml") != null
            }
        }.getOrDefault(false)
        if (!validZip) {
            return "Downloaded file is not a valid Android APK package."
        }
        val ctx = context
        if (ctx != null) {
            val archiveInfo = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ctx.packageManager.getPackageArchiveInfo(
                        apkFile.absolutePath,
                        PackageManager.PackageInfoFlags.of(0)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    ctx.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
                }
            }.getOrNull()

            if (archiveInfo != null) {
                if (archiveInfo.packageName != ctx.packageName) {
                    return "Update package ID mismatch (${archiveInfo.packageName})."
                }
                val archiveCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    archiveInfo.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    archiveInfo.versionCode.toLong()
                }
                if (installed.versionCode > 0 && archiveCode > 0L && archiveCode < installed.versionCode.toLong()) {
                    return "Downloaded APK version ($archiveCode) is older than installed (${installed.versionCode})."
                }
            }
        }
        return null
    }

    fun remindLater(manifest: AppUpdateManifest? = currentManifestOrNull()) {
        _uiSession.update {
            it.copy(
                showUpdateDialog = false,
                dismissedForSessionKey = manifest?.uniqueReleaseKey ?: it.dismissedForSessionKey
            )
        }
    }

    fun onSkippedVersionSelected(manifest: AppUpdateManifest? = currentManifestOrNull()) {
        _uiSession.update {
            it.copy(
                showUpdateDialog = false,
                dismissedForSessionKey = manifest?.uniqueReleaseKey ?: it.dismissedForSessionKey
            )
        }
    }

    fun openUpdateDialog() {
        val current = _state.value
        when (current) {
            is AppUpdateState.UpdateAvailable -> {
                _uiSession.update {
                    it.copy(
                        showUpdateDialog = true,
                        lastAvailableManifest = current.manifest,
                        dismissedForSessionKey = null
                    )
                }
            }
            is AppUpdateState.Downloading -> {
                _uiSession.update { it.copy(isDownloadExpanded = true) }
            }
            is AppUpdateState.ReadyToInstall -> {
                _uiSession.update { it.copy(showReadyDialog = true, showUpdateDialog = false) }
            }
            else -> Unit
        }
    }

    fun expandDownloadPill() {
        if (_state.value is AppUpdateState.Downloading) {
            _uiSession.update { it.copy(isDownloadExpanded = true) }
        }
    }

    fun minimizeDownloadUi() {
        _uiSession.update { it.copy(isDownloadExpanded = false) }
    }

    fun cancelActiveDownload() {
        activeDownloadJob?.cancel()
        activeDownloadJob = null
        _uiSession.update { it.copy(isDownloadExpanded = false) }
    }

    fun dismissReadyDialog() {
        _uiSession.update { it.copy(showReadyDialog = false) }
    }

    fun installDownloadedUpdate(hostContext: Context): Boolean {
        val ready = _state.value as? AppUpdateState.ReadyToInstall ?: return false
        val apkFile = File(ready.downloadedApkPath)
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            val installed = readCurrentVersion()
            _state.value = AppUpdateState.Error(
                currentVersionName = installed.versionName,
                currentVersionCode = installed.versionCode,
                message = "Downloaded APK is missing. Please download the update again."
            )
            _uiSession.update { it.copy(showReadyDialog = false) }
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !hostContext.packageManager.canRequestPackageInstalls()
        ) {
            val permissionIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${hostContext.packageName}")
            ).apply {
                if (hostContext !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            runCatching { hostContext.startActivity(permissionIntent) }
            _uiSession.update {
                it.copy(statusNotice = "Allow EdgeDoc to install app updates, then tap Install Now again.")
            }
            return false
        }

        return runCatching {
            val apkUri = FileProvider.getUriForFile(
                hostContext,
                "${hostContext.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (hostContext !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            hostContext.startActivity(installIntent)
            _uiSession.update { it.copy(showReadyDialog = false, statusNotice = null) }
            true
        }.getOrElse { err ->
            _uiSession.update {
                it.copy(statusNotice = err.message ?: "Unable to launch package installer.")
            }
            false
        }
    }

    fun clearStatusNotice() {
        _uiSession.update { it.copy(statusNotice = null) }
    }

    fun resetState() {
        activeDownloadJob?.cancel()
        activeDownloadJob = null
        val installed = readCurrentVersion()
        _state.value = AppUpdateState.Idle(
            currentVersionName = installed.versionName,
            currentVersionCode = installed.versionCode
        )
        _uiSession.value = UpdateUiSessionState()
    }

    private fun currentManifestOrNull(): AppUpdateManifest? {
        return when (val s = _state.value) {
            is AppUpdateState.UpdateAvailable -> s.manifest
            is AppUpdateState.Downloading -> s.manifest
            is AppUpdateState.ReadyToInstall -> s.manifest
            else -> _uiSession.value.lastAvailableManifest
        }
    }
}
