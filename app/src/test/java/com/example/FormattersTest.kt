package com.example

import com.example.util.ChecklistItem
import com.example.util.ChecklistSerializer
import com.example.util.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormattersTest {

    @Test
    fun `formatBytes formats B KB MB cleanly`() {
        assertEquals("0 B", Formatters.formatBytes(0))
        assertEquals("512 B", Formatters.formatBytes(512))
        assertEquals("1.0 KB", Formatters.formatBytes(1024))
        assertEquals("4.0 MB", Formatters.formatBytes(4L * 1024 * 1024))
    }

    @Test
    fun `parseBoldMarkdown extracts clean text without markers`() {
        val parsed = Formatters.parseBoldMarkdown("Hello **EdgeDoc** world")
        assertEquals("Hello EdgeDoc world", parsed.text)
        assertEquals(1, parsed.spanStyles.size)
    }

    @Test
    fun `checklist serializer roundtrips accurately`() {
        val items = listOf(
            ChecklistItem(0, false, "Scan receipt"),
            ChecklistItem(1, true, "Save PDF")
        )
        val raw = ChecklistSerializer.serialize(items)
        val parsed = ChecklistSerializer.parse(raw)
        assertEquals(2, parsed.size)
        assertFalse(parsed[0].checked)
        assertEquals("Scan receipt", parsed[0].text)
        assertTrue(parsed[1].checked)
        assertEquals("Save PDF", parsed[1].text)
    }
}
