package com.example.data.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class GitHubReleaseAssetDto(
    val name: String = "",
    @SerialName("browser_download_url")
    val browserDownloadUrl: String = "",
    val size: Long = 0L,
    @SerialName("content_type")
    val contentType: String = ""
)

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name")
    val tagName: String = "",
    val name: String = "",
    val body: String? = null,
    @SerialName("html_url")
    val htmlUrl: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("published_at")
    val publishedAt: String = "",
    val assets: List<GitHubReleaseAssetDto> = emptyList()
)

object ReleaseNotesParser {

    private val json = Json { ignoreUnknownKeys = true }

    private val semVerExtractRegex = Regex("""v?(\d+(?:\.\d+){1,3}(?:-[0-9A-Za-z.-]+)?)(?:\+(\d+))?""", RegexOption.IGNORE_CASE)
    private val buildTagSuffixRegex = Regex("""-build\.(\d+)$""", RegexOption.IGNORE_CASE)
    private val versionCodeBodyRegex = Regex("""(?:version\s*code|versioncode|build\s*(?:number|code)?)\s*[:=#-]?\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val headingRegex = Regex("""^\s{0,3}#{1,6}\s+(.+?)\s*#*\s*$""")
    private val boldSectionRegex = Regex("""^\s*\*\*(.+?)\*\*\s*:?\s*$""")
    private val dividerRegex = Regex("""^\s*[-*_=]{3,}\s*$""")
    private val bulletPrefixRegex = Regex("""^\s*(?:[-*+•]|\d+[.)])\s+(?:\[[ xX]\]\s+)?""")
    private val markdownLinkRegex = Regex("""\[([^\]]+)]\(([^)]+)\)""")
    private val trailingPrMetaRegex = Regex("""\s+by\s+@[\w-]+\s+in\s+https?://\S+.*$""", RegexOption.IGNORE_CASE)
    private val trailingPrNumberRegex = Regex("""\s*\(#\d+\)\s*$""")
    private val trailingUrlRegex = Regex("""\s*https?://\S+\s*$""")
    private val htmlCommentRegex = Regex("""<!--.*?-->""")

    fun parseReleasePayload(rawJson: String): AppUpdateManifest {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            throw IllegalArgumentException("Empty update response.")
        }

        // First detect GitHub Releases API shape ("tag_name" or "assets" or "html_url")
        if (trimmed.contains("\"tag_name\"") || trimmed.contains("\"html_url\"")) {
            val dto = json.decodeFromString(GitHubReleaseDto.serializer(), trimmed)
            return fromGitHubRelease(dto)
        }

        val manifest = json.decodeFromString(AppUpdateManifest.serializer(), trimmed)
        val normalizedNotes = manifest.releaseNotes
        val parsedHighlights = if (manifest.highlights.isNotEmpty()) {
            manifest.highlights.take(3)
        } else {
            extractTopHighlights(normalizedNotes, maxCount = 3)
        }
        return manifest.copy(
            versionName = normalizeVersionName(manifest.versionName),
            highlights = parsedHighlights
        )
    }

    fun fromGitHubRelease(dto: GitHubReleaseDto): AppUpdateManifest {
        val body = dto.body.orEmpty()
        val rawTag = dto.tagName.trim()
        val rawTitle = dto.name.trim()

        val tagMatch = semVerExtractRegex.find(rawTag)
        val titleMatch = semVerExtractRegex.find(rawTitle)

        val apkAsset = selectApkAsset(dto.assets)
        val assetMatch = apkAsset?.name?.let { semVerExtractRegex.find(it) }

        val resolvedMatch = tagMatch ?: titleMatch ?: assetMatch
        val versionName = resolvedMatch?.groupValues?.getOrNull(1)
            ?.let(::normalizeVersionName)
            ?.takeIf { it.isNotBlank() }
            ?: normalizeVersionName(rawTag.ifBlank { rawTitle })

        val buildFromTag = resolvedMatch?.groupValues?.getOrNull(2)?.toIntOrNull()
        val buildFromTitle = versionCodeBodyRegex.find(rawTitle)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val buildFromBody = versionCodeBodyRegex.find(body)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val resolvedVersionCode = buildFromTag ?: buildFromBody ?: buildFromTitle ?: 0

        val releasePageUrl = dto.htmlUrl.trim().takeIf {
            it.startsWith("https://", ignoreCase = true)
        }.orEmpty()

        return AppUpdateManifest(
            versionCode = resolvedVersionCode,
            versionName = versionName,
            releaseNotes = body,
            apkUrl = apkAsset?.browserDownloadUrl?.trim().orEmpty(),
            sizeBytes = apkAsset?.size ?: 0L,
            releasePageUrl = releasePageUrl,
            tagName = rawTag,
            highlights = extractTopHighlights(body, maxCount = 3)
        )
    }

    private fun selectApkAsset(assets: List<GitHubReleaseAssetDto>): GitHubReleaseAssetDto? {
        val apkAssets = assets.filter {
            it.name.endsWith(".apk", ignoreCase = true) &&
                it.browserDownloadUrl.startsWith("https://", ignoreCase = true)
        }
        if (apkAssets.isEmpty()) return null
        return apkAssets.firstOrNull {
            !it.name.contains("debug", ignoreCase = true) &&
                !it.name.contains("unsigned", ignoreCase = true)
        } ?: apkAssets.firstOrNull {
            !it.name.contains("unsigned", ignoreCase = true)
        } ?: apkAssets.first()
    }

    fun normalizeVersionName(raw: String): String {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore("+")
            .trim()
        return buildTagSuffixRegex.replace(cleaned, "").trim()
    }

    fun compareSemanticVersions(remoteRaw: String, currentRaw: String): Int {
        val remoteNorm = normalizeVersionName(remoteRaw)
        val currentNorm = normalizeVersionName(currentRaw)

        val remoteCore = remoteNorm.substringBefore("-")
        val currentCore = currentNorm.substringBefore("-")

        val remoteParts = remoteCore.split(".")
            .mapNotNull { segment -> segment.filter(Char::isDigit).toIntOrNull() }
        val currentParts = currentCore.split(".")
            .mapNotNull { segment -> segment.filter(Char::isDigit).toIntOrNull() }

        if (remoteParts.isEmpty() || currentParts.isEmpty()) return 0

        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r.compareTo(c)
        }

        val remotePre = remoteNorm.substringAfter("-", "")
        val currentPre = currentNorm.substringAfter("-", "")
        return when {
            remotePre.isEmpty() && currentPre.isNotEmpty() -> 1
            remotePre.isNotEmpty() && currentPre.isEmpty() -> -1
            else -> remotePre.compareTo(currentPre, ignoreCase = true)
        }
    }

    fun isNewerRelease(
        manifest: AppUpdateManifest,
        currentVersionName: String,
        currentVersionCode: Int
    ): Boolean {
        if (manifest.versionCode > 0 && currentVersionCode > 0) {
            if (manifest.versionCode != currentVersionCode) {
                return manifest.versionCode > currentVersionCode
            }
            return compareSemanticVersions(manifest.versionName, currentVersionName) > 0
        }
        return compareSemanticVersions(manifest.versionName, currentVersionName) > 0
    }

    fun isReleaseSkipped(
        manifest: AppUpdateManifest,
        skippedVersionCode: Long,
        skippedReleaseKey: String
    ): Boolean {
        if (skippedVersionCode <= 0L && skippedReleaseKey.isBlank()) return false

        if (manifest.versionCode > 0 && skippedVersionCode > 0L) {
            return manifest.versionCode.toLong() <= skippedVersionCode
        }

        val normalizedSkippedKey = skippedReleaseKey.trim()
        if (normalizedSkippedKey.isEmpty()) return false
        if (manifest.uniqueReleaseKey == normalizedSkippedKey) return true

        if (normalizedSkippedKey.startsWith("vn:") && manifest.versionName.isNotBlank()) {
            val skippedVer = normalizedSkippedKey.removePrefix("vn:")
            return compareSemanticVersions(manifest.versionName, skippedVer) <= 0
        }
        return false
    }

    private enum class HighlightBucket(val rank: Int) {
        FEATURE(0),
        IMPROVEMENT(1),
        FIX(2),
        GENERAL(3)
    }

    private data class RankedHighlight(
        val bucket: HighlightBucket,
        val order: Int,
        val text: String
    )

    fun extractTopHighlights(markdown: String, maxCount: Int = 3): List<String> {
        if (markdown.isBlank() || maxCount <= 0) return emptyList()

        val cleanedInput = htmlCommentRegex.replace(markdown, "")
        val lines = cleanedInput.lines()

        var inCodeBlock = false
        var currentSectionBucket = HighlightBucket.GENERAL
        var ignoreSection = false
        val bulleted = mutableListOf<RankedHighlight>()
        val plainCandidates = mutableListOf<RankedHighlight>()
        var orderCounter = 0

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("```")) {
                inCodeBlock = !inCodeBlock
                continue
            }
            if (inCodeBlock || trimmed.isEmpty() || dividerRegex.matches(trimmed)) continue

            val headingMatch = headingRegex.find(trimmed)
            if (headingMatch != null) {
                val headingText = headingMatch.groupValues[1].trim()
                ignoreSection = isIgnorableSection(headingText)
                if (!ignoreSection) {
                    currentSectionBucket = classifySection(headingText)
                }
                continue
            }

            val boldHeadingMatch = boldSectionRegex.find(trimmed)
            if (boldHeadingMatch != null) {
                val headingText = boldHeadingMatch.groupValues[1].trim()
                ignoreSection = isIgnorableSection(headingText)
                if (!ignoreSection) {
                    currentSectionBucket = classifySection(headingText)
                }
                continue
            }

            if (ignoreSection || isNoiseLine(trimmed)) continue

            val isBullet = bulletPrefixRegex.containsMatchIn(trimmed)
            val cleanedLine = cleanHighlightLine(trimmed)
            if (!isMeaningfulHighlight(cleanedLine)) continue

            val lineBucket = classifyHighlightText(cleanedLine, currentSectionBucket)
            val ranked = RankedHighlight(
                bucket = lineBucket,
                order = orderCounter++,
                text = truncateHighlight(cleanedLine)
            )
            if (isBullet) {
                bulleted += ranked
            } else {
                plainCandidates += ranked
            }
        }

        val source = if (bulleted.isNotEmpty()) bulleted else plainCandidates
        val seen = HashSet<String>()
        return source
            .sortedWith(compareBy<RankedHighlight> { it.bucket.rank }.thenBy { it.order })
            .filter { seen.add(it.text.lowercase()) }
            .take(maxCount)
            .map { it.text }
    }

    private fun isIgnorableSection(heading: String): Boolean {
        val lower = heading.lowercase()
        return lower.contains("full changelog") ||
            lower.contains("checksum") ||
            lower.contains("sha256") ||
            lower.contains("sha-256") ||
            lower.contains("md5") ||
            lower.contains("installation") ||
            lower.contains("install") && lower.contains("how to") ||
            lower.contains("assets") ||
            lower.contains("contributors") ||
            lower.contains("verification") ||
            lower.contains("build info") ||
            lower.contains("downloads")
    }

    private fun classifySection(heading: String): HighlightBucket {
        val lower = heading.lowercase()
        return when {
            lower.contains("feature") ||
                lower.contains("what's new") ||
                lower.contains("whats new") ||
                lower.contains("highlight") ||
                lower.contains("added") ||
                lower.contains("new") -> HighlightBucket.FEATURE
            lower.contains("improv") ||
                lower.contains("enhanc") ||
                lower.contains("perform") ||
                lower.contains("updat") ||
                lower.contains("chang") ||
                lower.contains("polish") -> HighlightBucket.IMPROVEMENT
            lower.contains("fix") ||
                lower.contains("bug") ||
                lower.contains("stabil") ||
                lower.contains("secur") ||
                lower.contains("patch") -> HighlightBucket.FIX
            else -> HighlightBucket.GENERAL
        }
    }

    private fun classifyHighlightText(text: String, sectionBucket: HighlightBucket): HighlightBucket {
        if (sectionBucket != HighlightBucket.GENERAL) return sectionBucket
        val lower = text.lowercase()
        return when {
            lower.startsWith("add") ||
                lower.startsWith("new") ||
                lower.startsWith("introduc") ||
                lower.startsWith("support") -> HighlightBucket.FEATURE
            lower.startsWith("improv") ||
                lower.startsWith("enhanc") ||
                lower.startsWith("faster") ||
                lower.startsWith("optimi") ||
                lower.startsWith("redesign") ||
                lower.startsWith("updat") -> HighlightBucket.IMPROVEMENT
            lower.startsWith("fix") ||
                lower.startsWith("resolv") ||
                lower.startsWith("correct") ||
                lower.startsWith("patch") -> HighlightBucket.FIX
            else -> HighlightBucket.GENERAL
        }
    }

    private fun isNoiseLine(line: String): Boolean {
        val lower = line.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://")) return true
        if (lower.contains("full changelog")) return true
        if (lower.contains("sha256") || lower.contains("sha-256") || lower.contains("md5") || lower.contains("checksum")) return true
        if (lower.startsWith("automatically generated ") && lower.contains("apk")) return true
        if (lower.startsWith("built from the latest")) return true
        if (lower.startsWith("production-signed edgedoc apk")) return true
        if (lower.startsWith("install this apk only if")) return true
        if (Regex("""^[a-f0-9]{32,128}\s*\*?\S*$""").matches(lower)) return true
        if (Regex("""^[-*+•]?\s*`?[\w.-]+\.apk`?\b.*$""", RegexOption.IGNORE_CASE).matches(line)) return true
        return false
    }

    private fun cleanHighlightLine(line: String): String {
        var s = bulletPrefixRegex.replace(line, "")
        s = markdownLinkRegex.replace(s) { it.groupValues[1] }
        s = trailingPrMetaRegex.replace(s, "")
        s = trailingPrNumberRegex.replace(s, "")
        s = trailingUrlRegex.replace(s, "")
        s = s.replace("**", "")
            .replace("__", "")
            .replace("`", "")
        // Remove leading non-alphanumeric decorative emoji/symbols while keeping meaningful text
        s = s.dropWhile { ch -> !ch.isLetterOrDigit() && ch != '"' && ch != '\'' }
        s = s.replace(Regex("""\s+"""), " ").trim()
        // Strip trailing colon if leftover from bold label-only line
        if (s.endsWith(":")) {
            s = s.dropLast(1).trim()
        }
        return s
    }

    private fun isMeaningfulHighlight(text: String): Boolean {
        if (text.length < 6) return false
        if (!text.any { it.isLetter() }) return false
        val lower = text.lowercase()
        if (lower.startsWith("versioncode") || lower.startsWith("version code")) return false
        if (lower.startsWith("version:") || lower.startsWith("version name:")) return false
        if (lower.startsWith("application id:") || lower.startsWith("package:")) return false
        if (lower.startsWith("sha-256:") || lower.startsWith("sha256:")) return false
        if (lower == "whats new" || lower == "what's new" || lower == "changelog" || lower == "what's changed") return false
        return true
    }

    private fun truncateHighlight(text: String, maxChars: Int = 112): String {
        if (text.length <= maxChars) return text
        val cut = text.substring(0, maxChars - 1)
        val lastSpace = cut.lastIndexOf(' ')
        val base = if (lastSpace > maxChars / 2) cut.substring(0, lastSpace) else cut
        return base.trimEnd(',', ';', '.', ' ') + "…"
    }
}
