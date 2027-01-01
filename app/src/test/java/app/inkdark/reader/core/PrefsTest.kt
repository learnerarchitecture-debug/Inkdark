package app.inkdark.reader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsTest {

    @Test
    fun `normalizeHexColor accepts common hex forms`() {
        assertEquals("#FFFFFF", normalizeHexColor("#FFFFFF"))
        assertEquals("#FFFFFF", normalizeHexColor("ffffff"))
        assertEquals("#FF00AA", normalizeHexColor("#F0A"))
        assertEquals("#000000", normalizeHexColor("  #000000  "))
    }

    @Test
    fun `normalizeHexColor rejects anything else`() {
        assertEquals("", normalizeHexColor(""))
        assertEquals("", normalizeHexColor("#12345"))
        assertEquals("", normalizeHexColor("#GGGGGG"))
        assertEquals("", normalizeHexColor("white"))
    }

    @Test
    fun `new reader prefs have safe backward-compatible defaults`() {
        val prefs = ReaderPrefs()
        assertEquals("pages", prefs.pdfMode)
        assertEquals(0, prefs.pdfMargin)
        assertEquals(0, prefs.contentMargin)
        assertEquals("off", prefs.tapZones)
        assertTrue(prefs.volumeKeysPaging)
        assertEquals("auto", prefs.handedness)
        assertEquals(1f, prefs.ttsPitch)
        assertEquals(0, prefs.ttsSleepMinutes)
        assertEquals("", prefs.customBackground)
        assertEquals("", prefs.customFont)
    }

    @Test
    fun `library index is on by default and goals are opt-in`() {
        val settings = AppSettings()
        assertTrue(settings.indexLibraryContents)
        assertFalse(settings.librarySnippetPrivacy)
        assertFalse(settings.goalsEnabled)
        assertEquals(15, settings.dailyReadingMinutes)
        assertFalse(settings.defaultSearchRegex)
    }
}