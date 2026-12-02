package com.example.util

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object Formatters {

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return if (digitGroups == 0) {
            "$bytes B"
        } else {
            String.format(Locale.getDefault(), "%.1f %s", value, units[digitGroups])
        }
    }

    fun formatDate(timestampMillis: Long): String {
        if (timestampMillis <= 0L) return ""
        val now = System.currentTimeMillis()
        val diff = now - timestampMillis
        return when {
            diff < 60_000L -> "Just now"
            diff < 3_600_000L -> "${diff / 60_000L}m ago"
            diff < 86_400_000L -> "${diff / 3_600_000L}h ago"
            else -> {
                val fmt = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
                fmt.format(Date(timestampMillis))
            }
        }
    }

    fun formatDateTime(timestampMillis: Long): String {
        if (timestampMillis <= 0L) return ""
        val fmt = SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault())
        return fmt.format(Date(timestampMillis))
    }

    /**
     * Parses basic **bold** markdown tokens into an AnnotatedString for rich note preview.
     */
    fun parseBoldMarkdown(text: String): AnnotatedString {
        return buildAnnotatedString {
            var index = 0
            while (index < text.length) {
                val startMarker = text.indexOf("**", index)
                if (startMarker == -1) {
                    append(text.substring(index))
                    break
                }
                val endMarker = text.indexOf("**", startMarker + 2)
                if (endMarker == -1) {
                    append(text.substring(index))
                    break
                }
                if (startMarker > index) {
                    append(text.substring(index, startMarker))
                }
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                append(text.substring(startMarker + 2, endMarker))
                pop()
                index = endMarker + 2
            }
        }
    }

    /**
     * Strips markdown bold tokens and checklist prefixes for clean single-line list previews.
     */
    fun stripFormattingForPreview(text: String): String {
        return text
            .replace("**", "")
            .lineSequence()
            .map { line ->
                line.removePrefix("- [ ] ")
                    .removePrefix("- [x] ")
                    .removePrefix("- [X] ")
                    .trim()
            }
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
    }
}

data class ChecklistItem(
    val id: Int,
    val checked: Boolean,
    val text: String
)

object ChecklistSerializer {
    fun parse(content: String): List<ChecklistItem> {
        if (content.isBlank()) return listOf(ChecklistItem(id = 0, checked = false, text = ""))
        return content.lines().mapIndexed { index, raw ->
            when {
                raw.startsWith("- [x] ") || raw.startsWith("- [X] ") ->
                    ChecklistItem(id = index, checked = true, text = raw.substring(6))
                raw.startsWith("- [ ] ") ->
                    ChecklistItem(id = index, checked = false, text = raw.substring(6))
                else ->
                    ChecklistItem(id = index, checked = false, text = raw)
            }
        }
    }

    fun serialize(items: List<ChecklistItem>): String {
        return items.joinToString("\n") { item ->
            val mark = if (item.checked) "x" else " "
            "- [$mark] ${item.text}"
        }
    }
}
