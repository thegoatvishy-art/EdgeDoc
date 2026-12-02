package com.example.data.pdf

import android.content.Context
import android.net.Uri
import com.example.data.db.OnlinePdfCacheDao
import com.example.data.db.OnlinePdfCacheEntity
import com.example.data.db.PdfDao
import com.example.data.db.PdfDocumentEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed interface TranslationOutcome {
    data class Success(val translatedText: String, val providerLabel: String) : TranslationOutcome
    data class Error(val message: String, val canFallbackToBrowser: Boolean = true) : TranslationOutcome
}

class PdfNetworkRepository(
    private val context: Context,
    private val pdfDao: PdfDao,
    private val onlinePdfCacheDao: OnlinePdfCacheDao?,
    private val pdfRepository: PdfRepository
) {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val onlinePdfsDir: File by lazy {
        File(context.filesDir, "online_pdfs").apply { mkdirs() }
    }

    fun observeCachedOnlinePdfs(): Flow<List<OnlinePdfCacheEntity>>? = onlinePdfCacheDao?.observeAll()

    suspend fun getCachedByLocalUri(localUri: String): OnlinePdfCacheEntity? {
        return onlinePdfCacheDao?.getByLocalUri(localUri)
    }

    fun validatePdfUrl(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter a PDF URL."))
        }
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("Malformed URL."))
        val scheme = parsed.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return Result.failure(IllegalArgumentException("Only http:// and https:// PDF links are supported."))
        }
        val host = parsed.host
        if (host.isNullOrBlank() || !host.contains('.')) {
            return Result.failure(IllegalArgumentException("URL must include a valid domain host."))
        }
        return Result.success(trimmed)
    }

    fun downloadOnlinePdf(
        rawUrl: String,
        forceRefresh: Boolean = false
    ): Flow<OnlineDownloadProgress> = flow {
        val validUrl = validatePdfUrl(rawUrl).getOrElse { err ->
            emit(OnlineDownloadProgress.Error(err.message ?: "Invalid URL."))
            return@flow
        }

        // Reuse already cached online PDF if local file is intact and refresh not requested
        if (!forceRefresh && onlinePdfCacheDao != null) {
            val cached = onlinePdfCacheDao.getByUrl(validUrl)
            if (cached != null) {
                val cachedPath = Uri.parse(cached.localFileUri).path
                val cachedFile = cachedPath?.let { File(it) }
                if (cachedFile != null && cachedFile.exists() && cachedFile.length() > 100L) {
                    onlinePdfCacheDao.markAccessed(validUrl, System.currentTimeMillis())
                    emit(
                        OnlineDownloadProgress.Completed(
                            localUri = cached.localFileUri,
                            displayName = cached.displayName,
                            sizeBytes = cachedFile.length(),
                            fromCache = true
                        )
                    )
                    return@flow
                }
            }
        }

        val urlHash = sha256Hex(validUrl).take(16)
        val fileName = derivePdfFileName(validUrl, urlHash)
        val destFile = File(onlinePdfsDir, "${urlHash}_$fileName")
        val partFile = File(onlinePdfsDir, "${urlHash}_$fileName.part")

        emit(OnlineDownloadProgress.Downloading(0L, -1L))

        val request = Request.Builder()
            .url(validUrl)
            .header("Accept", "application/pdf,*/*")
            .build()

        val call = client.newCall(request)
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    emit(OnlineDownloadProgress.Error("Download failed (HTTP ${response.code}). Check the URL and try again."))
                    return@flow
                }
                val body = response.body
                if (body == null) {
                    emit(OnlineDownloadProgress.Error("Server returned an empty response."))
                    return@flow
                }

                val totalBytes = body.contentLength()
                val contentType = response.header("Content-Type")?.lowercase().orEmpty()
                val headerFileName = extractFileNameFromDisposition(response.header("Content-Disposition"))
                val finalDisplayName = (headerFileName ?: fileName).let {
                    if (it.endsWith(".pdf", ignoreCase = true)) it else "$it.pdf"
                }

                var bytesReadTotal = 0L
                val buffer = ByteArray(16 * 1024)
                var headerChecked = false

                body.byteStream().use { input ->
                    FileOutputStream(partFile, false).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            if (!headerChecked && read >= 4) {
                                headerChecked = true
                                val magic = String(buffer, 0, minOf(read, 5), StandardCharsets.US_ASCII)
                                val looksLikeHtml = magic.startsWith("<html", ignoreCase = true) ||
                                    magic.startsWith("<!doc", ignoreCase = true)
                                if (looksLikeHtml || (!magic.startsWith("%PDF") && !contentType.contains("pdf"))) {
                                    partFile.delete()
                                    emit(OnlineDownloadProgress.Error("The URL did not return a valid PDF document."))
                                    return@flow
                                }
                            }
                            output.write(buffer, 0, read)
                            bytesReadTotal += read
                            emit(OnlineDownloadProgress.Downloading(bytesReadTotal, totalBytes))
                        }
                        output.flush()
                    }
                }

                if (bytesReadTotal < 8L) {
                    partFile.delete()
                    emit(OnlineDownloadProgress.Error("Downloaded file is empty or invalid."))
                    return@flow
                }

                if (destFile.exists()) destFile.delete()
                if (!partFile.renameTo(destFile)) {
                    partFile.copyTo(destFile, overwrite = true)
                    partFile.delete()
                }

                val localUri = Uri.fromFile(destFile).toString()
                val inspected = pdfRepository.inspectPdf(Uri.fromFile(destFile))
                if (inspected.pageCount <= 0 && !inspected.isEncrypted) {
                    destFile.delete()
                    emit(OnlineDownloadProgress.Error("Downloaded file is corrupted or not a valid PDF."))
                    return@flow
                }

                val now = System.currentTimeMillis()
                pdfDao.upsert(
                    PdfDocumentEntity(
                        uri = localUri,
                        displayName = finalDisplayName,
                        sizeBytes = destFile.length(),
                        lastModified = now,
                        pageCount = inspected.pageCount,
                        lastOpenedAt = now,
                        lastReadPage = 0,
                        thumbnailPath = inspected.thumbnailPath,
                        isEncrypted = inspected.isEncrypted
                    )
                )
                onlinePdfCacheDao?.upsert(
                    OnlinePdfCacheEntity(
                        url = validUrl,
                        localFileUri = localUri,
                        displayName = finalDisplayName,
                        sizeBytes = destFile.length(),
                        etag = response.header("ETag"),
                        lastModifiedHeader = response.header("Last-Modified"),
                        downloadedAt = now,
                        lastAccessedAt = now
                    )
                )

                emit(
                    OnlineDownloadProgress.Completed(
                        localUri = localUri,
                        displayName = finalDisplayName,
                        sizeBytes = destFile.length(),
                        fromCache = false
                    )
                )
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            partFile.delete()
            call.cancel()
            throw ce
        } catch (e: Exception) {
            partFile.delete()
            emit(OnlineDownloadProgress.Error(e.message ?: "Network error while downloading PDF."))
        }
    }.flowOn(Dispatchers.IO)

    suspend fun translateText(
        text: String,
        sourceLangCode: String,
        targetLangCode: String
    ): TranslationOutcome = withContext(Dispatchers.IO) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return@withContext TranslationOutcome.Error("No text selected to translate.", canFallbackToBrowser = false)
        }
        val effectiveSource = if (sourceLangCode == targetLangCode) {
            if (sourceLangCode == "en") "hi" else "en"
        } else {
            sourceLangCode
        }
        val clipped = if (trimmed.length > 480) trimmed.take(480) else trimmed
        val encodedText = URLEncoder.encode(clipped, "UTF-8")
        val langPair = URLEncoder.encode("$effectiveSource|$targetLangCode", "UTF-8")
        val url = "https://api.mymemory.translated.net/get?q=$encodedText&langpair=$langPair"

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext TranslationOutcome.Error(
                        "Translation service returned HTTP ${response.code}. You can open this text in browser Translate.",
                        canFallbackToBrowser = true
                    )
                }
                val raw = response.body?.string().orEmpty()
                val json = JSONObject(raw)
                val status = json.optInt("responseStatus", 200)
                val responseData = json.optJSONObject("responseData")
                val translated = responseData?.optString("translatedText")?.trim().orEmpty()
                if (status in 200..299 && translated.isNotEmpty()) {
                    TranslationOutcome.Success(
                        translatedText = translated,
                        providerLabel = "MyMemory Translate"
                    )
                } else {
                    val details = json.optString("responseDetails").ifBlank { "Translation unavailable for this pair." }
                    TranslationOutcome.Error(details, canFallbackToBrowser = true)
                }
            }
        }.getOrElse { err ->
            TranslationOutcome.Error(
                "Offline or unreachable translation service (${err.localizedMessage ?: "network error"}).",
                canFallbackToBrowser = true
            )
        }
    }

    private fun derivePdfFileName(url: String, fallbackHash: String): String {
        val lastSeg = Uri.parse(url).lastPathSegment
            ?.substringBefore('?')
            ?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            ?.takeIf { it.isNotBlank() && it != "/" }
            ?: "online_$fallbackHash.pdf"
        return if (lastSeg.endsWith(".pdf", ignoreCase = true)) lastSeg else "$lastSeg.pdf"
    }

    private fun extractFileNameFromDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val match = Regex("filename=\"?([^\";]+)\"?").find(header) ?: return null
        return match.groupValues.getOrNull(1)?.trim()?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            ?.takeIf { it.isNotBlank() }
    }

    private fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
