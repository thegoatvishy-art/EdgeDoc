package com.example.ui.notes

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LoraSerif
import com.example.ui.theme.PlusJakartaSans
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

@Serializable
data class NoteRichSpan(
    val start: Int,
    val end: Int,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val colorArgb: Long? = null,
    val highlightArgb: Long? = null
) {
    val isEmptyStyle: Boolean
        get() = !bold && !italic && !underline && !strikethrough && colorArgb == null && highlightArgb == null
}

@Serializable
data class NoteRangeAnnotation(
    val id: String = UUID.randomUUID().toString(),
    val start: Int,
    val end: Int,
    val anchorText: String,
    val comment: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class ActiveTypingStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val colorArgb: Long? = null,
    val highlightArgb: Long? = null
) {
    fun hasAnyFormatting(): Boolean {
        return bold || italic || underline || strikethrough || colorArgb != null || highlightArgb != null
    }
}

enum class NoteFontFamilyOption(
    val key: String,
    val label: String,
    val fontFamily: FontFamily
) {
    PLUS_JAKARTA("PLUS_JAKARTA", "Jakarta Sans", PlusJakartaSans),
    SERIF("SERIF", "Lora Serif", LoraSerif),
    MONO("MONO", "JetBrains Mono", JetBrainsMono),
    SANS_SERIF("SANS_SERIF", "System Sans", FontFamily.SansSerif),
    SYSTEM_MONO("SYSTEM_MONO", "System Mono", FontFamily.Monospace);

    companion object {
        fun fromKey(key: String?): NoteFontFamilyOption {
            return entries.firstOrNull { it.key == key } ?: PLUS_JAKARTA
        }
    }
}

enum class NoteTextAlignOption(
    val key: String,
    val label: String,
    val textAlign: TextAlign
) {
    START("START", "Left", TextAlign.Start),
    CENTER("CENTER", "Center", TextAlign.Center),
    END("END", "Right", TextAlign.End),
    JUSTIFY("JUSTIFY", "Justify", TextAlign.Justify);

    companion object {
        fun fromKey(key: String?): NoteTextAlignOption {
            return entries.firstOrNull { it.key == key } ?: START
        }
    }
}

data class NoteColorOption(
    val label: String,
    val argb: Long?
)

object NoteColorPresets {
    val textColors = listOf(
        NoteColorOption("Default", null),
        NoteColorOption("Royal Blue", 0xFF2563EB),
        NoteColorOption("Emerald", 0xFF059669),
        NoteColorOption("Crimson", 0xFFDC2626),
        NoteColorOption("Amber", 0xFFD97706),
        NoteColorOption("Violet", 0xFF7C3AED)
    )

    val highlightColors = listOf(
        NoteColorOption("None", null),
        NoteColorOption("Yellow", 0x66FACC15),
        NoteColorOption("Mint", 0x664ADE80),
        NoteColorOption("Sky", 0x6638BDF8),
        NoteColorOption("Rose", 0x66F472B6),
        NoteColorOption("Lavender", 0x66A78BFA)
    )
}

enum class RichToggleAttribute {
    BOLD,
    ITALIC,
    UNDERLINE,
    STRIKETHROUGH
}

object RichNoteEngine {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun serializeSpans(spans: List<NoteRichSpan>): String {
        return runCatching { json.encodeToString(spans) }.getOrDefault("[]")
    }

    fun deserializeSpans(rawJson: String?): List<NoteRichSpan> {
        if (rawJson.isNullOrBlank() || rawJson == "[]") return emptyList()
        return runCatching { json.decodeFromString<List<NoteRichSpan>>(rawJson) }
            .getOrDefault(emptyList())
    }

    fun serializeExtraNotes(notes: List<NoteRangeAnnotation>): String {
        return runCatching { json.encodeToString(notes) }.getOrDefault("[]")
    }

    fun deserializeExtraNotes(rawJson: String?): List<NoteRangeAnnotation> {
        if (rawJson.isNullOrBlank() || rawJson == "[]") return emptyList()
        return runCatching { json.decodeFromString<List<NoteRangeAnnotation>>(rawJson) }
            .getOrDefault(emptyList())
    }

    fun sanitizeSpans(spans: List<NoteRichSpan>, textLength: Int): List<NoteRichSpan> {
        if (textLength <= 0) return emptyList()
        return normalizeAndMerge(
            spans.mapNotNull { span ->
                val s = span.start.coerceIn(0, textLength)
                val e = span.end.coerceIn(0, textLength)
                if (e > s && !span.isEmptyStyle) span.copy(start = s, end = e) else null
            }
        )
    }

    fun styleAtCursor(spans: List<NoteRichSpan>, cursor: Int): ActiveTypingStyle {
        if (spans.isEmpty() || cursor <= 0) return ActiveTypingStyle()
        val probe = cursor - 1
        var bold = false
        var italic = false
        var underline = false
        var strikethrough = false
        var colorArgb: Long? = null
        var highlightArgb: Long? = null
        spans.forEach { span ->
            if (probe in span.start until span.end) {
                if (span.bold) bold = true
                if (span.italic) italic = true
                if (span.underline) underline = true
                if (span.strikethrough) strikethrough = true
                if (span.colorArgb != null) colorArgb = span.colorArgb
                if (span.highlightArgb != null) highlightArgb = span.highlightArgb
            }
        }
        return ActiveTypingStyle(bold, italic, underline, strikethrough, colorArgb, highlightArgb)
    }

    fun isRangeFullyActive(
        spans: List<NoteRichSpan>,
        start: Int,
        end: Int,
        attribute: RichToggleAttribute
    ): Boolean {
        if (end <= start) return false
        for (pos in start until end) {
            val activeAtPos = spans.any { span ->
                pos in span.start until span.end && when (attribute) {
                    RichToggleAttribute.BOLD -> span.bold
                    RichToggleAttribute.ITALIC -> span.italic
                    RichToggleAttribute.UNDERLINE -> span.underline
                    RichToggleAttribute.STRIKETHROUGH -> span.strikethrough
                }
            }
            if (!activeAtPos) return false
        }
        return true
    }

    fun toggleAttributeOnRange(
        spans: List<NoteRichSpan>,
        textLength: Int,
        rawStart: Int,
        rawEnd: Int,
        attribute: RichToggleAttribute
    ): List<NoteRichSpan> {
        val start = min(rawStart, rawEnd).coerceIn(0, textLength)
        val end = max(rawStart, rawEnd).coerceIn(0, textLength)
        if (end <= start) return spans
        val targetValue = !isRangeFullyActive(spans, start, end, attribute)
        return applyTransformToRange(spans, textLength, start, end) { existing ->
            val base = existing ?: NoteRichSpan(start, end)
            when (attribute) {
                RichToggleAttribute.BOLD -> base.copy(bold = targetValue)
                RichToggleAttribute.ITALIC -> base.copy(italic = targetValue)
                RichToggleAttribute.UNDERLINE -> base.copy(underline = targetValue)
                RichToggleAttribute.STRIKETHROUGH -> base.copy(strikethrough = targetValue)
            }
        }
    }

    fun applyColorOnRange(
        spans: List<NoteRichSpan>,
        textLength: Int,
        rawStart: Int,
        rawEnd: Int,
        colorArgb: Long?
    ): List<NoteRichSpan> {
        val start = min(rawStart, rawEnd).coerceIn(0, textLength)
        val end = max(rawStart, rawEnd).coerceIn(0, textLength)
        if (end <= start) return spans
        return applyTransformToRange(spans, textLength, start, end) { existing ->
            (existing ?: NoteRichSpan(start, end)).copy(colorArgb = colorArgb)
        }
    }

    fun applyHighlightOnRange(
        spans: List<NoteRichSpan>,
        textLength: Int,
        rawStart: Int,
        rawEnd: Int,
        highlightArgb: Long?
    ): List<NoteRichSpan> {
        val start = min(rawStart, rawEnd).coerceIn(0, textLength)
        val end = max(rawStart, rawEnd).coerceIn(0, textLength)
        if (end <= start) return spans
        return applyTransformToRange(spans, textLength, start, end) { existing ->
            (existing ?: NoteRichSpan(start, end)).copy(highlightArgb = highlightArgb)
        }
    }

    private fun applyTransformToRange(
        spans: List<NoteRichSpan>,
        textLength: Int,
        start: Int,
        end: Int,
        transform: (NoteRichSpan?) -> NoteRichSpan
    ): List<NoteRichSpan> {
        val perChar = arrayOfNulls<NoteRichSpan>(textLength)
        for (span in spans) {
            val s = span.start.coerceIn(0, textLength)
            val e = span.end.coerceIn(0, textLength)
            for (i in s until e) {
                val cur = perChar[i]
                perChar[i] = if (cur == null) {
                    span.copy(start = i, end = i + 1)
                } else {
                    cur.copy(
                        bold = cur.bold || span.bold,
                        italic = cur.italic || span.italic,
                        underline = cur.underline || span.underline,
                        strikethrough = cur.strikethrough || span.strikethrough,
                        colorArgb = span.colorArgb ?: cur.colorArgb,
                        highlightArgb = span.highlightArgb ?: cur.highlightArgb
                    )
                }
            }
        }
        for (i in start until end) {
            val updated = transform(perChar[i]).copy(start = i, end = i + 1)
            perChar[i] = if (updated.isEmptyStyle) null else updated
        }
        val rebuilt = mutableListOf<NoteRichSpan>()
        var current: NoteRichSpan? = null
        for (i in 0 until textLength) {
            val chSpan = perChar[i]
            if (chSpan == null) {
                current?.let { rebuilt += it }
                current = null
            } else if (current != null && sameStyle(current, chSpan)) {
                current = current.copy(end = i + 1)
            } else {
                current?.let { rebuilt += it }
                current = chSpan
            }
        }
        current?.let { rebuilt += it }
        return rebuilt
    }

    fun reconcileOnTextEdit(
        oldText: String,
        newText: String,
        oldSpans: List<NoteRichSpan>,
        oldExtraNotes: List<NoteRangeAnnotation>,
        typingStyle: ActiveTypingStyle
    ): Pair<List<NoteRichSpan>, List<NoteRangeAnnotation>> {
        if (oldText == newText) return oldSpans to oldExtraNotes

        var prefix = 0
        val minLen = min(oldText.length, newText.length)
        while (prefix < minLen && oldText[prefix] == newText[prefix]) {
            prefix++
        }
        var suffix = 0
        while (
            suffix < (oldText.length - prefix) &&
            suffix < (newText.length - prefix) &&
            oldText[oldText.length - 1 - suffix] == newText[newText.length - 1 - suffix]
        ) {
            suffix++
        }

        val deletedCount = (oldText.length - prefix - suffix).coerceAtLeast(0)
        val insertedCount = (newText.length - prefix - suffix).coerceAtLeast(0)
        val delta = insertedCount - deletedCount
        val editEndOld = prefix + deletedCount

        val shiftedSpans = mutableListOf<NoteRichSpan>()
        for (span in oldSpans) {
            when {
                span.end <= prefix -> shiftedSpans += span
                span.start >= editEndOld -> {
                    shiftedSpans += span.copy(
                        start = (span.start + delta).coerceIn(0, newText.length),
                        end = (span.end + delta).coerceIn(0, newText.length)
                    )
                }
                else -> {
                    val leftEnd = prefix
                    if (span.start < leftEnd) {
                        shiftedSpans += span.copy(start = span.start, end = leftEnd)
                    }
                    val rightStartOld = editEndOld
                    if (span.end > rightStartOld) {
                        val ns = (rightStartOld + delta).coerceIn(0, newText.length)
                        val ne = (span.end + delta).coerceIn(0, newText.length)
                        if (ne > ns) {
                            shiftedSpans += span.copy(start = ns, end = ne)
                        }
                    }
                }
            }
        }

        if (insertedCount > 0 && typingStyle.hasAnyFormatting()) {
            val insEnd = (prefix + insertedCount).coerceIn(0, newText.length)
            if (insEnd > prefix) {
                shiftedSpans += NoteRichSpan(
                    start = prefix,
                    end = insEnd,
                    bold = typingStyle.bold,
                    italic = typingStyle.italic,
                    underline = typingStyle.underline,
                    strikethrough = typingStyle.strikethrough,
                    colorArgb = typingStyle.colorArgb,
                    highlightArgb = typingStyle.highlightArgb
                )
            }
        }

        val shiftedExtras = oldExtraNotes.mapNotNull { ann ->
            val newStart: Int
            val newEnd: Int
            when {
                ann.end <= prefix -> {
                    newStart = ann.start
                    newEnd = ann.end
                }
                ann.start >= editEndOld -> {
                    newStart = (ann.start + delta).coerceIn(0, newText.length)
                    newEnd = (ann.end + delta).coerceIn(0, newText.length)
                }
                else -> {
                    newStart = ann.start.coerceIn(0, newText.length)
                    newEnd = (ann.end + delta).coerceIn(0, newText.length)
                }
            }
            if (newEnd > newStart && newEnd <= newText.length) {
                ann.copy(
                    start = newStart,
                    end = newEnd,
                    anchorText = newText.substring(newStart, newEnd)
                )
            } else {
                null
            }
        }

        return sanitizeSpans(shiftedSpans, newText.length) to shiftedExtras
    }

    fun buildRichAnnotatedString(
        text: String,
        spans: List<NoteRichSpan>,
        extraNotes: List<NoteRangeAnnotation>,
        extraAnnotationColor: Color
    ): AnnotatedString {
        return buildAnnotatedString {
            append(text)
            spans.forEach { span ->
                val s = span.start.coerceIn(0, text.length)
                val e = span.end.coerceIn(0, text.length)
                if (e > s && !span.isEmptyStyle) {
                    val decoration = when {
                        span.underline && span.strikethrough ->
                            TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                        span.underline -> TextDecoration.Underline
                        span.strikethrough -> TextDecoration.LineThrough
                        else -> null
                    }
                    addStyle(
                        style = SpanStyle(
                            fontWeight = if (span.bold) FontWeight.Bold else null,
                            fontStyle = if (span.italic) FontStyle.Italic else null,
                            textDecoration = decoration,
                            color = span.colorArgb?.let { Color(it) } ?: Color.Unspecified,
                            background = span.highlightArgb?.let { Color(it) } ?: Color.Unspecified
                        ),
                        start = s,
                        end = e
                    )
                }
            }
            extraNotes.forEach { ann ->
                val s = ann.start.coerceIn(0, text.length)
                val e = ann.end.coerceIn(0, text.length)
                if (e > s) {
                    addStyle(
                        style = SpanStyle(
                            background = extraAnnotationColor.copy(alpha = 0.22f),
                            textDecoration = TextDecoration.Underline
                        ),
                        start = s,
                        end = e
                    )
                }
            }
        }
    }

    fun createRichVisualTransformation(
        spans: List<NoteRichSpan>,
        extraNotes: List<NoteRangeAnnotation>,
        extraAnnotationColor: Color
    ): VisualTransformation {
        return VisualTransformation { text ->
            TransformedText(
                text = buildRichAnnotatedString(
                    text = text.text,
                    spans = spans,
                    extraNotes = extraNotes,
                    extraAnnotationColor = extraAnnotationColor
                ),
                offsetMapping = OffsetMapping.Identity
            )
        }
    }

    private fun normalizeAndMerge(spans: List<NoteRichSpan>): List<NoteRichSpan> {
        if (spans.isEmpty()) return emptyList()
        val sorted = spans.sortedWith(compareBy({ it.start }, { it.end }))
        val out = mutableListOf<NoteRichSpan>()
        for (item in sorted) {
            val prev = out.lastOrNull()
            if (prev != null && prev.end >= item.start && sameStyle(prev, item)) {
                out[out.lastIndex] = prev.copy(end = max(prev.end, item.end))
            } else {
                out += item
            }
        }
        return out
    }

    private fun sameStyle(a: NoteRichSpan, b: NoteRichSpan): Boolean {
        return a.bold == b.bold &&
            a.italic == b.italic &&
            a.underline == b.underline &&
            a.strikethrough == b.strikethrough &&
            a.colorArgb == b.colorArgb &&
            a.highlightArgb == b.highlightArgb
    }
}

data class ListMutationResult(
    val newText: String,
    val newCursor: Int,
    val spans: List<NoteRichSpan>,
    val extraNotes: List<NoteRangeAnnotation>
)

object RichNoteListHelper {
    private val numberedRegex = Regex("""^(\d+)\.\s+""")

    fun toggleBulletList(
        text: String,
        selStart: Int,
        selEnd: Int,
        spans: List<NoteRichSpan>,
        extraNotes: List<NoteRangeAnnotation>
    ): ListMutationResult {
        return transformSelectedLines(text, selStart, selEnd, spans, extraNotes) { lines ->
            val allBulleted = lines.all { it.startsWith("• ") }
            lines.map { line ->
                if (allBulleted) {
                    line.removePrefix("• ")
                } else {
                    val stripped = line.replace(numberedRegex, "")
                    if (stripped.startsWith("• ")) stripped else "• $stripped"
                }
            }
        }
    }

    fun toggleNumberedList(
        text: String,
        selStart: Int,
        selEnd: Int,
        spans: List<NoteRichSpan>,
        extraNotes: List<NoteRangeAnnotation>
    ): ListMutationResult {
        return transformSelectedLines(text, selStart, selEnd, spans, extraNotes) { lines ->
            val allNumbered = lines.all { numberedRegex.containsMatchIn(it) }
            lines.mapIndexed { idx, line ->
                if (allNumbered) {
                    line.replace(numberedRegex, "")
                } else {
                    val clean = line.removePrefix("• ").replace(numberedRegex, "")
                    "${idx + 1}. $clean"
                }
            }
        }
    }

    fun continueListOnNewlineIfApplicable(
        oldText: String,
        newText: String,
        newSelection: TextRange
    ): Pair<String, TextRange>? {
        if (!newSelection.collapsed) return null
        if (newText.length != oldText.length + 1) return null
        val cursor = newSelection.start
        if (cursor <= 0 || newText[cursor - 1] != '\n') return null

        val prevLineEnd = cursor - 1
        val prevLineStart = newText.lastIndexOf('\n', prevLineEnd - 1).let { if (it < 0) 0 else it + 1 }
        val prevLine = newText.substring(prevLineStart, prevLineEnd)

        return when {
            prevLine == "• " -> {
                // Pressing enter on empty bullet exits list
                val updated = newText.removeRange(prevLineStart, cursor)
                updated to TextRange(prevLineStart)
            }
            prevLine.startsWith("• ") -> {
                val updated = newText.substring(0, cursor) + "• " + newText.substring(cursor)
                updated to TextRange(cursor + 2)
            }
            numberedRegex.containsMatchIn(prevLine) -> {
                val match = numberedRegex.find(prevLine)!!
                val num = match.groupValues[1].toIntOrNull() ?: 1
                val body = prevLine.substring(match.range.last + 1)
                if (body.isEmpty()) {
                    val updated = newText.removeRange(prevLineStart, cursor)
                    updated to TextRange(prevLineStart)
                } else {
                    val marker = "${num + 1}. "
                    val updated = newText.substring(0, cursor) + marker + newText.substring(cursor)
                    updated to TextRange(cursor + marker.length)
                }
            }
            else -> null
        }
    }

    private fun transformSelectedLines(
        text: String,
        selStart: Int,
        selEnd: Int,
        spans: List<NoteRichSpan>,
        extraNotes: List<NoteRangeAnnotation>,
        transformer: (List<String>) -> List<String>
    ): ListMutationResult {
        val s = min(selStart, selEnd).coerceIn(0, text.length)
        val e = max(selStart, selEnd).coerceIn(0, text.length)
        val blockStart = text.lastIndexOf('\n', (s - 1).coerceAtLeast(0)).let {
            if (s == 0 || it < 0) 0 else it + 1
        }
        val blockEnd = text.indexOf('\n', e).let { if (it < 0) text.length else it }
        val blockText = text.substring(blockStart, blockEnd)
        val originalLines = blockText.split('\n')
        val transformed = transformer(originalLines).joinToString("\n")
        val updatedText = text.substring(0, blockStart) + transformed + text.substring(blockEnd)
        val (nextSpans, nextExtras) = RichNoteEngine.reconcileOnTextEdit(
            oldText = text,
            newText = updatedText,
            oldSpans = spans,
            oldExtraNotes = extraNotes,
            typingStyle = ActiveTypingStyle()
        )
        return ListMutationResult(
            newText = updatedText,
            newCursor = (blockStart + transformed.length).coerceIn(0, updatedText.length),
            spans = nextSpans,
            extraNotes = nextExtras
        )
    }
}
