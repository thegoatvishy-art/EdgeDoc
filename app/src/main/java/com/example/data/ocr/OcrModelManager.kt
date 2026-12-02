package com.example.data.ocr

import android.content.Context
import android.os.StatFs
import com.googlecode.tesseract.android.TessBaseAPI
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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

enum class OcrModelSpec(
    val id: String,
    val displayName: String,
    val supportedScripts: String,
    val fileName: String,
    val downloadUrl: String,
    val latestVersion: String,
    val approximateSizeBytes: Long,
    val expectedMinBytes: Long
) {
    LATIN(
        id = "eng",
        displayName = "English / Latin Model",
        supportedScripts = "English & Hinglish (Roman script)",
        fileName = "eng.traineddata",
        downloadUrl = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/eng.traineddata",
        latestVersion = "4.1.0",
        approximateSizeBytes = 4_113_088L,
        expectedMinBytes = 2_500_000L
    ),
    DEVANAGARI(
        id = "hin",
        displayName = "Hindi / Devanagari Model",
        supportedScripts = "Hindi (Devanagari script)",
        fileName = "hin.traineddata",
        downloadUrl = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/hin.traineddata",
        latestVersion = "4.1.0",
        approximateSizeBytes = 1_120_000L,
        expectedMinBytes = 650_000L
    )
}

enum class ModelInstallStatus {
    NOT_INSTALLED,
    DOWNLOADING,
    VERIFYING,
    INSTALLED,
    CORRUPTED,
    ERROR
}

data class OcrModelState(
    val spec: OcrModelSpec,
    val status: ModelInstallStatus = ModelInstallStatus.NOT_INSTALLED,
    val downloadProgress: Float = 0f,
    val installedVersion: String? = null,
    val storageBytes: Long = 0L,
    val updateAvailable: Boolean = false,
    val isActivelyInUse: Boolean = false,
    val errorMessage: String? = null
)

@Serializable
private data class InstalledModelMetadata(
    val id: String,
    val version: String,
    val sizeBytes: Long,
    val sha256: String,
    val etag: String? = null,
    val updateAvailable: Boolean = false
)

class OcrModelManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    val tessDataParentDir: File = context.filesDir
    private val tessDataDir: File = File(tessDataParentDir, "tessdata").apply { mkdirs() }
    private val stagingDir: File = File(context.filesDir, "tessdata_staging").apply { mkdirs() }
    private val metaFile: File = File(context.filesDir, "ocr_models_meta.json")

    private val activeJobs = mutableMapOf<String, Job>()
    private val activeUsageCounters = OcrModelSpec.entries.associate { it.id to AtomicInteger(0) }

    private val _modelsState = MutableStateFlow(
        OcrModelSpec.entries.associate { spec -> spec.id to OcrModelState(spec = spec) }
    )
    val modelsState: StateFlow<Map<String, OcrModelState>> = _modelsState.asStateFlow()

    init {
        refreshLocalModelStates()
    }

    fun refreshLocalModelStates() {
        val metadataMap = loadMetadata()
        val updated = OcrModelSpec.entries.associate { spec ->
            val file = File(tessDataDir, spec.fileName)
            val meta = metadataMap[spec.id]
            val inUse = (activeUsageCounters[spec.id]?.get() ?: 0) > 0
            val currentJobActive = activeJobs[spec.id]?.isActive == true

            val state = if (currentJobActive) {
                _modelsState.value[spec.id]?.copy(isActivelyInUse = inUse) ?: OcrModelState(spec)
            } else if (file.exists()) {
                val bytes = file.length()
                if (bytes >= spec.expectedMinBytes) {
                    val version = meta?.version ?: spec.latestVersion
                    val hasUpdate = (meta?.updateAvailable == true) || (version != spec.latestVersion)
                    OcrModelState(
                        spec = spec,
                        status = ModelInstallStatus.INSTALLED,
                        downloadProgress = 1f,
                        installedVersion = version,
                        storageBytes = bytes,
                        updateAvailable = hasUpdate,
                        isActivelyInUse = inUse
                    )
                } else {
                    OcrModelState(
                        spec = spec,
                        status = ModelInstallStatus.CORRUPTED,
                        storageBytes = bytes,
                        isActivelyInUse = inUse,
                        errorMessage = "Model file appears incomplete or corrupted. Please re-download."
                    )
                }
            } else {
                OcrModelState(
                    spec = spec,
                    status = ModelInstallStatus.NOT_INSTALLED,
                    isActivelyInUse = inUse
                )
            }
            spec.id to state
        }
        _modelsState.value = updated
    }

    fun isModelUsable(spec: OcrModelSpec): Boolean {
        val file = File(tessDataDir, spec.fileName)
        return file.exists() && file.length() >= spec.expectedMinBytes
    }

    fun totalInstalledStorageBytes(): Long {
        return OcrModelSpec.entries.sumOf { spec ->
            val f = File(tessDataDir, spec.fileName)
            if (f.exists()) f.length() else 0L
        }
    }

    fun acquireModelUse(modelId: String) {
        activeUsageCounters[modelId]?.incrementAndGet()
        updateModelState(modelId) { it.copy(isActivelyInUse = true) }
    }

    fun releaseModelUse(modelId: String) {
        val remaining = activeUsageCounters[modelId]?.decrementAndGet()?.coerceAtLeast(0) ?: 0
        if (remaining == 0) {
            activeUsageCounters[modelId]?.set(0)
        }
        updateModelState(modelId) { it.copy(isActivelyInUse = remaining > 0) }
    }

    fun downloadModel(spec: OcrModelSpec) {
        val existingJob = activeJobs[spec.id]
        if (existingJob?.isActive == true) {
            // Avoid duplicate downloads
            return
        }

        val job = scope.launch {
            val partFile = File(stagingDir, "${spec.id}.traineddata.part")
            val verifyParent = File(stagingDir, "verify_${spec.id}")
            val verifyTessDir = File(verifyParent, "tessdata")
            try {
                updateModelState(spec.id) {
                    it.copy(
                        status = ModelInstallStatus.DOWNLOADING,
                        downloadProgress = 0f,
                        errorMessage = null
                    )
                }

                // Check available private storage before downloading
                val stat = StatFs(context.filesDir.absolutePath)
                val availableBytes = stat.availableBytes
                if (availableBytes < spec.approximateSizeBytes + 8 * 1024 * 1024L) {
                    throw IllegalStateException("Insufficient storage space to download ${spec.displayName}.")
                }

                val request = Request.Builder().url(spec.downloadUrl).build()
                val response = httpClient.newCall(request).execute()
                if (!response.isSuccessful) {
                    response.close()
                    throw IllegalStateException("Download failed (HTTP ${response.code}). Check your internet connection.")
                }

                val body = response.body ?: run {
                    response.close()
                    throw IllegalStateException("Empty download response from server.")
                }

                val totalBytes = body.contentLength().takeIf { it > 0 } ?: spec.approximateSizeBytes
                val etag = response.header("ETag")

                partFile.parentFile?.mkdirs()
                if (partFile.exists()) partFile.delete()

                var downloaded = 0L
                val buffer = ByteArray(16 * 1024)
                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val progress = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
                            updateModelState(spec.id) { it.copy(downloadProgress = progress) }
                        }
                        output.flush()
                    }
                }
                response.close()

                // Verify integrity before installation
                updateModelState(spec.id) {
                    it.copy(status = ModelInstallStatus.VERIFYING, downloadProgress = 1f)
                }

                if (!partFile.exists() || partFile.length() < spec.expectedMinBytes) {
                    throw IllegalStateException("Downloaded file failed size integrity check.")
                }

                // Verify Tesseract engine can actually initialize this model
                verifyTessDir.mkdirs()
                val verifyTarget = File(verifyTessDir, spec.fileName)
                partFile.copyTo(verifyTarget, overwrite = true)

                val tess = TessBaseAPI()
                val verified = try {
                    tess.init(verifyParent.absolutePath, spec.id)
                } finally {
                    runCatching { tess.recycle() }
                }

                if (!verified) {
                    throw IllegalStateException("Model integrity verification failed: Tesseract could not load ${spec.fileName}.")
                }

                val sha256 = computeSha256(partFile)
                val finalFile = File(tessDataDir, spec.fileName)
                val tempFinal = File(tessDataDir, "${spec.fileName}.new")
                partFile.copyTo(tempFinal, overwrite = true)
                if (!tempFinal.renameTo(finalFile)) {
                    tempFinal.copyTo(finalFile, overwrite = true)
                    tempFinal.delete()
                }

                val metaMap = loadMetadata().toMutableMap()
                metaMap[spec.id] = InstalledModelMetadata(
                    id = spec.id,
                    version = spec.latestVersion,
                    sizeBytes = finalFile.length(),
                    sha256 = sha256,
                    etag = etag,
                    updateAvailable = false
                )
                saveMetadata(metaMap)

                updateModelState(spec.id) {
                    it.copy(
                        status = ModelInstallStatus.INSTALLED,
                        downloadProgress = 1f,
                        installedVersion = spec.latestVersion,
                        storageBytes = finalFile.length(),
                        updateAvailable = false,
                        errorMessage = null
                    )
                }
            } catch (ce: CancellationException) {
                updateModelState(spec.id) {
                    val alreadyInstalled = isModelUsable(spec)
                    it.copy(
                        status = if (alreadyInstalled) ModelInstallStatus.INSTALLED else ModelInstallStatus.NOT_INSTALLED,
                        downloadProgress = if (alreadyInstalled) 1f else 0f,
                        errorMessage = null
                    )
                }
                throw ce
            } catch (e: Exception) {
                updateModelState(spec.id) {
                    it.copy(
                        status = ModelInstallStatus.ERROR,
                        downloadProgress = 0f,
                        errorMessage = e.message ?: "Model download failed."
                    )
                }
            } finally {
                partFile.delete()
                verifyParent.deleteRecursively()
                activeJobs.remove(spec.id)
            }
        }
        activeJobs[spec.id] = job
    }

    fun cancelDownload(spec: OcrModelSpec) {
        activeJobs[spec.id]?.cancel()
        activeJobs.remove(spec.id)
    }

    suspend fun deleteModel(spec: OcrModelSpec): Result<Unit> = withContext(Dispatchers.IO) {
        if ((activeUsageCounters[spec.id]?.get() ?: 0) > 0) {
            return@withContext Result.failure(
                IllegalStateException("${spec.displayName} is currently being used by OCR. Please wait until recognition finishes.")
            )
        }
        if (activeJobs[spec.id]?.isActive == true) {
            return@withContext Result.failure(
                IllegalStateException("Cancel the active download before deleting ${spec.displayName}.")
            )
        }
        val file = File(tessDataDir, spec.fileName)
        if (file.exists() && !file.delete()) {
            return@withContext Result.failure(IllegalStateException("Failed to delete model file."))
        }
        val metaMap = loadMetadata().toMutableMap()
        metaMap.remove(spec.id)
        saveMetadata(metaMap)
        refreshLocalModelStates()
        Result.success(Unit)
    }

    suspend fun checkForUpdates(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var updatesFound = 0
            val metaMap = loadMetadata().toMutableMap()
            for (spec in OcrModelSpec.entries) {
                if (!isModelUsable(spec)) continue
                val req = Request.Builder().url(spec.downloadUrl).head().build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val remoteEtag = resp.header("ETag")
                        val remoteLength = resp.header("Content-Length")?.toLongOrNull()
                        val existing = metaMap[spec.id]
                        val changed = (remoteEtag != null && existing?.etag != null && remoteEtag != existing.etag) ||
                            (remoteLength != null && existing != null && remoteLength != existing.sizeBytes) ||
                            (existing?.version != spec.latestVersion)
                        if (existing != null) {
                            metaMap[spec.id] = existing.copy(updateAvailable = changed)
                        }
                        if (changed) updatesFound++
                    }
                }
            }
            saveMetadata(metaMap)
            refreshLocalModelStates()
            updatesFound
        }
    }

    private fun updateModelState(modelId: String, transform: (OcrModelState) -> OcrModelState) {
        _modelsState.update { current ->
            val old = current[modelId] ?: return@update current
            current + (modelId to transform(old))
        }
    }

    private fun loadMetadata(): Map<String, InstalledModelMetadata> {
        if (!metaFile.exists()) return emptyMap()
        return runCatching {
            val list = json.decodeFromString<List<InstalledModelMetadata>>(metaFile.readText())
            list.associateBy { it.id }
        }.getOrDefault(emptyMap())
    }

    private fun saveMetadata(map: Map<String, InstalledModelMetadata>) {
        runCatching {
            metaFile.writeText(json.encodeToString(map.values.toList()))
        }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
