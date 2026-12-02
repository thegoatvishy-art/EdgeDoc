package com.example.data.update

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

@Serializable
data class AppUpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val releaseNotes: String = "",
    val apkUrl: String,
    val sizeBytes: Long = 0L
)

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

/**
 * Clean app update architecture backed by real BuildConfig metadata and an optional
 * configured HTTPS release manifest URL. Never fakes update availability or invents servers.
 */
class AppUpdateManager(
    private val cacheDir: File,
    private val configuredManifestUrl: String? = null,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle())
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    val isUpdateSourceConfigured: Boolean
        get() = !configuredManifestUrl.isNullOrBlank() &&
            configuredManifestUrl.startsWith("https://", ignoreCase = true)

    suspend fun checkForAppUpdate(): AppUpdateState = withContext(Dispatchers.IO) {
        val url = configuredManifestUrl?.trim().orEmpty()
        if (url.isEmpty() || !url.startsWith("https://", ignoreCase = true)) {
            val result = AppUpdateState.NotConfigured()
            _state.value = result
            return@withContext result
        }

        _state.value = AppUpdateState.Checking()
        return@withContext try {
            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val err = AppUpdateState.Error(message = "Update check failed (HTTP ${response.code}).")
                    _state.value = err
                    return@withContext err
                }
                val body = response.body?.string().orEmpty()
                val manifest = json.decodeFromString(AppUpdateManifest.serializer(), body)
                val next = if (manifest.versionCode > BuildConfig.VERSION_CODE) {
                    AppUpdateState.UpdateAvailable(manifest = manifest)
                } else {
                    AppUpdateState.UpToDate(checkedAtMillis = System.currentTimeMillis())
                }
                _state.value = next
                next
            }
        } catch (e: Exception) {
            val err = AppUpdateState.Error(message = e.message ?: "Unable to check for app updates.")
            _state.value = err
            err
        }
    }

    suspend fun downloadAvailableUpdate(manifest: AppUpdateManifest): AppUpdateState = withContext(Dispatchers.IO) {
        if (!manifest.apkUrl.startsWith("https://", ignoreCase = true)) {
            val err = AppUpdateState.Error(message = "Invalid APK update download URL.")
            _state.value = err
            return@withContext err
        }

        val updatesDir = File(cacheDir, "app_updates").apply { mkdirs() }
        val targetFile = File(updatesDir, "EdgeDoc-${manifest.versionName}.apk")
        _state.value = AppUpdateState.Downloading(
            manifest = manifest,
            progress = 0f,
            bytesRead = 0L,
            totalBytes = manifest.sizeBytes
        )

        return@withContext try {
            val req = Request.Builder().url(manifest.apkUrl).get().build()
            httpClient.newCall(req).execute().use { response ->
                if (!response.isSuccessful) {
                    val err = AppUpdateState.Error(message = "Download failed (HTTP ${response.code}).")
                    _state.value = err
                    return@withContext err
                }
                val body = response.body ?: run {
                    val err = AppUpdateState.Error(message = "Empty APK response body.")
                    _state.value = err
                    return@withContext err
                }
                val total = body.contentLength().takeIf { it > 0 } ?: manifest.sizeBytes
                var readTotal = 0L
                val buf = ByteArray(16 * 1024)
                body.byteStream().use { input ->
                    targetFile.outputStream().use { output ->
                        while (true) {
                            val count = input.read(buf)
                            if (count <= 0) break
                            output.write(buf, 0, count)
                            readTotal += count
                            val frac = if (total > 0L) (readTotal.toFloat() / total).coerceIn(0f, 1f) else 0f
                            _state.value = AppUpdateState.Downloading(
                                manifest = manifest,
                                progress = frac,
                                bytesRead = readTotal,
                                totalBytes = total
                            )
                        }
                    }
                }
            }
            val ready = AppUpdateState.ReadyToInstall(
                manifest = manifest,
                downloadedApkPath = targetFile.absolutePath
            )
            _state.value = ready
            ready
        } catch (e: Exception) {
            targetFile.delete()
            val err = AppUpdateState.Error(message = e.message ?: "Failed to download update package.")
            _state.value = err
            err
        }
    }

    fun resetState() {
        _state.value = AppUpdateState.Idle()
    }
}
