package com.example.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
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
import java.security.MessageDigest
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
    val packageId: String = "",
    val versionCode: Int = 0,
    val versionName: String = "",
    val releaseNotes: String = "",
    val apkUrl: String = "",
    val sizeBytes: Long = 0L,
    val sha256: String = "",
    val signingCertificateSha256: String = "",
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
    val statusNotice: String? = null,
    val downloadErrorMessage: String? = null
)

internal data class InspectedApkPackage(
    val packageName: String,
    val versionCode: Long,
    val activeSignerSha256s: Set<String>,
    val signingHistorySha256s: Set<String>,
    val hasVerifiedRotationHistory: Boolean = false
)

internal interface ApkPackageInspector {
    fun readInstalledPackage(context: Context): InspectedApkPackage?
    fun readArchivePackage(context: Context, apkFile: File): InspectedApkPackage?
}

internal object AndroidApkPackageInspector : ApkPackageInspector {

    override fun readInstalledPackage(context: Context): InspectedApkPackage? {
        val pm = context.packageManager
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull() ?: return null
        return extractFromPackageInfo(pkgInfo, Build.VERSION.SDK_INT)
    }

    override fun readArchivePackage(context: Context, apkFile: File): InspectedApkPackage? {
        val pm = context.packageManager
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull() ?: return null
        return extractFromPackageInfo(pkgInfo, Build.VERSION.SDK_INT)
    }

    internal fun extractFromPackageInfo(
        packageInfo: PackageInfo,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): InspectedApkPackage {
        val versionCode = if (sdkInt >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }

        val activeList: List<String>
        val historySet: Set<String>
        var hasRotationHistory = false

        if (sdkInt >= Build.VERSION_CODES.P) {
            val signingInfo = packageInfo.signingInfo
            if (signingInfo != null) {
                val apkSigners = signingInfo.apkContentsSigners
                    ?.mapNotNull { sig -> runCatching { sha256Fingerprint(sig.toByteArray()) }.getOrNull() }
                    .orEmpty()
                val pastHistory = !signingInfo.hasMultipleSigners() && signingInfo.hasPastSigningCertificates()
                val historySigners = if (pastHistory) {
                    signingInfo.signingCertificateHistory
                        ?.mapNotNull { sig -> runCatching { sha256Fingerprint(sig.toByteArray()) }.getOrNull() }
                        .orEmpty()
                } else {
                    emptyList()
                }
                activeList = apkSigners.ifEmpty {
                    historySigners.lastOrNull()?.let { listOf(it) }.orEmpty()
                }
                hasRotationHistory = pastHistory && historySigners.isNotEmpty()
                historySet = if (hasRotationHistory) {
                    (historySigners + activeList).toSet()
                } else {
                    activeList.toSet()
                }
            } else {
                val legacy = extractLegacySignatures(packageInfo)
                activeList = legacy
                historySet = legacy.toSet()
            }
        } else {
            val legacy = extractLegacySignatures(packageInfo)
            activeList = legacy
            historySet = legacy.toSet()
        }

        return InspectedApkPackage(
            packageName = packageInfo.packageName.orEmpty(),
            versionCode = versionCode,
            activeSignerSha256s = activeList.toSet(),
            signingHistorySha256s = historySet,
            hasVerifiedRotationHistory = hasRotationHistory
        )
    }

    @Suppress("DEPRECATION")
    private fun extractLegacySignatures(packageInfo: PackageInfo): List<String> {
        return packageInfo.signatures
            ?.mapNotNull { sig -> runCatching { sha256Fingerprint(sig.toByteArray()) }.getOrNull() }
            .orEmpty()
    }

    internal fun sha256Fingerprint(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString(":") { byte -> "%02X".format(byte) }
    }

    internal fun shortFingerprint(fingerprint: String): String {
        return if (fingerprint.length > 20) {
            "${fingerprint.take(11)}…${fingerprint.takeLast(8)}"
        } else {
            fingerprint
        }
    }
}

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

    internal var packageInspector: ApkPackageInspector = AndroidApkPackageInspector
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
        if (currentState is AppUpdateState.Checking) {
            return@withContext currentState
        }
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
                var manifest = ReleaseNotesParser.parseReleasePayload(body)

                val manifestAssetUrl = ReleaseNotesParser.extractManifestAssetUrl(body)
                if (!manifestAssetUrl.isNullOrBlank()) {
                    val manifestReq = Request.Builder()
                        .url(manifestAssetUrl)
                        .header("Accept", "application/json")
                        .header("User-Agent", "EdgeDoc-Android/${installed.versionName}")
                        .get()
                        .build()
                    httpClient.newCall(manifestReq).execute().use { assetResp ->
                        if (!assetResp.isSuccessful) {
                            val err = AppUpdateState.Error(
                                currentVersionName = installed.versionName,
                                currentVersionCode = installed.versionCode,
                                message = "Release manifest download failed (HTTP ${assetResp.code})."
                            )
                            _state.value = err
                            return@withContext err
                        }
                        val assetJson = assetResp.body?.string().orEmpty()
                        manifest = ReleaseNotesParser.mergeManifestAsset(manifest, assetJson)
                    }
                }

                val expectedPackageId = context?.packageName ?: BuildConfig.APPLICATION_ID
                val manifestFailure = ReleaseNotesParser.validateManifest(manifest, expectedPackageId)
                if (manifestFailure != null) {
                    val err = AppUpdateState.Error(
                        currentVersionName = installed.versionName,
                        currentVersionCode = installed.versionCode,
                        message = manifestFailure
                    )
                    _state.value = err
                    return@withContext err
                }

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
                statusNotice = null,
                downloadErrorMessage = null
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
                    val msg = "Download failed (HTTP ${response.code})."
                    val err = AppUpdateState.Error(
                        currentVersionName = installed.versionName,
                        currentVersionCode = installed.versionCode,
                        message = msg
                    )
                    _state.value = err
                    _uiSession.update {
                        it.copy(isDownloadExpanded = false, showReadyDialog = false, downloadErrorMessage = msg)
                    }
                    return@withContext err
                }
                val body = response.body ?: run {
                    val msg = "Empty APK response body."
                    val err = AppUpdateState.Error(
                        currentVersionName = installed.versionName,
                        currentVersionCode = installed.versionCode,
                        message = msg
                    )
                    _state.value = err
                    _uiSession.update {
                        it.copy(isDownloadExpanded = false, showReadyDialog = false, downloadErrorMessage = msg)
                    }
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
                _uiSession.update {
                    it.copy(
                        isDownloadExpanded = false,
                        showReadyDialog = false,
                        downloadErrorMessage = verificationFailure
                    )
                }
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
                    lastAvailableManifest = manifest,
                    downloadErrorMessage = null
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
            val msg = e.message ?: "Failed to download update package."
            val err = AppUpdateState.Error(
                currentVersionName = installed.versionName,
                currentVersionCode = installed.versionCode,
                message = msg
            )
            _state.value = err
            _uiSession.update {
                it.copy(isDownloadExpanded = false, showReadyDialog = false, downloadErrorMessage = msg)
            }
            err
        }
    }

    internal fun sha256File(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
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
        if (manifest.sha256.isNotBlank()) {
            if (!ReleaseNotesParser.isValidSha256Hex(manifest.sha256)) {
                return "Release manifest contains an invalid SHA-256 checksum."
            }
            val actualSha256 = runCatching { sha256File(apkFile) }.getOrNull().orEmpty()
            if (!actualSha256.equals(manifest.sha256.trim(), ignoreCase = true)) {
                return "Downloaded APK SHA-256 checksum mismatch. Update aborted for safety."
            }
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
            val archivePkg = packageInspector.readArchivePackage(ctx, apkFile)
                ?: return "Downloaded APK package could not be parsed or verified."

            if (archivePkg.packageName != ctx.packageName) {
                return "Update package ID mismatch (${archivePkg.packageName})."
            }
            if (manifest.packageId.isNotBlank() && archivePkg.packageName != manifest.packageId.trim()) {
                return "Downloaded APK package ID (${archivePkg.packageName}) does not match release manifest (${manifest.packageId})."
            }
            if (archivePkg.versionCode <= 0L) {
                return "Downloaded APK is missing a valid version code."
            }
            if (manifest.versionCode > 0 && archivePkg.versionCode != manifest.versionCode.toLong()) {
                return "Downloaded APK version (${archivePkg.versionCode}) does not match release manifest (${manifest.versionCode})."
            }
            if (installed.versionCode > 0 && archivePkg.versionCode <= installed.versionCode.toLong()) {
                return "Downloaded APK version (${archivePkg.versionCode}) is not newer than installed (${installed.versionCode})."
            }

            val installedPkg = packageInspector.readInstalledPackage(ctx)
            val installedSigners = installedPkg?.activeSignerSha256s.orEmpty()
            if (installedSigners.isEmpty()) {
                return "Unable to verify the installed EdgeDoc signing certificate. Update blocked for safety."
            }

            val archiveSigners = archivePkg.activeSignerSha256s
            if (archiveSigners.isEmpty()) {
                return "Downloaded APK is missing a valid signing certificate and cannot be installed."
            }

            if (manifest.signingCertificateSha256.isNotBlank()) {
                val expectedManifestCert = ReleaseNotesParser.normalizeCertFingerprint(manifest.signingCertificateSha256)
                if (expectedManifestCert.isEmpty() || expectedManifestCert !in archiveSigners) {
                    return "Downloaded APK certificate does not match the release manifest signing certificate."
                }
            }

            val exactMatch = archiveSigners == installedSigners
            val validRotationMatch = archivePkg.hasVerifiedRotationHistory &&
                installedSigners.size == 1 &&
                archiveSigners.size == 1 &&
                installedSigners.first() in archivePkg.signingHistorySha256s

            if (!exactMatch && !validRotationMatch) {
                val installedShort = AndroidApkPackageInspector.shortFingerprint(installedSigners.first())
                val archiveShort = AndroidApkPackageInspector.shortFingerprint(archiveSigners.first())
                return "Update signature mismatch: downloaded APK ($archiveShort) does not match installed EdgeDoc ($installedShort). Installation was blocked to prevent a signature conflict."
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

    internal fun buildInstallIntent(hostContext: Context, apkFile: File): Intent {
        val apkUri = FileProvider.getUriForFile(
            hostContext,
            "${hostContext.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (findActivity(hostContext) == null) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    private fun findActivity(context: Context): android.app.Activity? {
        var current: Context? = context
        while (current is android.content.ContextWrapper) {
            if (current is android.app.Activity) return current
            current = current.baseContext
        }
        return current as? android.app.Activity
    }

    fun installDownloadedUpdate(hostContext: Context): Boolean {
        val ready = _state.value as? AppUpdateState.ReadyToInstall ?: return false
        val apkFile = File(ready.downloadedApkPath)
        val installed = readCurrentVersion()
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            _state.value = AppUpdateState.Error(
                currentVersionName = installed.versionName,
                currentVersionCode = installed.versionCode,
                message = "Downloaded APK is missing. Please download the update again."
            )
            _uiSession.update { it.copy(showReadyDialog = false) }
            return false
        }

        val reverifyFailure = verifyDownloadedApk(apkFile, ready.manifest, installed)
        if (reverifyFailure != null) {
            apkFile.delete()
            _state.value = AppUpdateState.Error(
                currentVersionName = installed.versionName,
                currentVersionCode = installed.versionCode,
                message = reverifyFailure
            )
            _uiSession.update {
                it.copy(showReadyDialog = false, downloadErrorMessage = reverifyFailure)
            }
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !hostContext.packageManager.canRequestPackageInstalls()
        ) {
            val permissionIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${hostContext.packageName}")
            ).apply {
                if (findActivity(hostContext) == null) {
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
            val installIntent = buildInstallIntent(hostContext, apkFile)
            if (installIntent.resolveActivity(hostContext.packageManager) == null) {
                _uiSession.update {
                    it.copy(statusNotice = "No Android package installer is available on this device.")
                }
                return false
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

    fun dismissDownloadError() {
        _uiSession.update { it.copy(downloadErrorMessage = null) }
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
