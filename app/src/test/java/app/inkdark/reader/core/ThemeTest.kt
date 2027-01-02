package app.inkdark.reader.core

import app.inkdark.reader.ui.theme.ChromePalettes
import app.inkdark.reader.ui.theme.PageThemes
import app.inkdark.reader.ui.theme.resolveChromePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {

    @Test
    fun `app theme defaults to InkDark dark chrome and parses saved names safely`() {
        assertEquals(AppTheme.DARK, AppSettings().appTheme)
        assertEquals(AppTheme.DARK, AppTheme.fromSaved(null))
        assertEquals(AppTheme.DARK, AppTheme.fromSaved("dark"))
        assertEquals(AppTheme.DARK, AppTheme.fromSaved("unknown"))
        for (theme in AppTheme.entries) {
            assertEquals(theme, AppTheme.fromSaved(theme.name))
        }
    }

    @Test
    fun `system app theme follows the device dark mode setting`() {
        assertEquals(ChromePalettes.Dark, resolveChromePalette(AppTheme.SYSTEM, systemDark = true))
        assertEquals(ChromePalettes.Light, resolveChromePalette(AppTheme.SYSTEM, systemDark = false))
        assertEquals(ChromePalettes.Dark, resolveChromePalette(AppTheme.DARK, systemDark = false))
        assertEquals(ChromePalettes.Black, resolveChromePalette(AppTheme.BLACK, systemDark = true))
        assertEquals(ChromePalettes.Light, resolveChromePalette(AppTheme.LIGHT, systemDark = true))
    }

    @Test
    fun `chrome palettes cover dark, true black and light roles`() {
        assertEquals(3, listOf(ChromePalettes.Dark, ChromePalettes.Black, ChromePalettes.Light).map { it.id }.toSet().size)
        assertFalse(ChromePalettes.Dark.isLight)
        assertFalse(ChromePalettes.Black.isLight)
        assertTrue(ChromePalettes.Light.isLight)
        // True-black AMOLED chrome is darker than the navy InkDark chrome.
        assertTrue(luminance(ChromePalettes.Black.void) < luminance(ChromePalettes.Dark.void))
        assertTrue(luminance(ChromePalettes.Light.void) > 0.8f)
        // Text and background stay on opposite ends of the scale in every palette.
        for (palette in listOf(ChromePalettes.Dark, ChromePalettes.Black, ChromePalettes.Light)) {
            val text = luminance(palette.text)
            val bg = luminance(palette.void)
            if (palette.isLight) assertTrue(text < bg) else assertTrue(text > bg)
        }
    }

    @Test
    fun `page themes now include twelve readable light and dark options`() {
        assertEquals(12, PageThemes.all.size)
        assertEquals(12, PageThemes.all.map { it.id }.toSet().size)
        assertEquals(12, PageThemes.all.map { it.label.lowercase() }.toSet().size)

        val expected = listOf(
            "paper", "sepia", "solar", "sage", "void",
            "amoled", "gray", "nord", "dracula", "gruvbox", "ocean", "plum",
        )
        assertEquals(expected, PageThemes.all.map { it.id })
        for (theme in PageThemes.all) {
            assertEquals(theme, PageThemes.byId(theme.id))
            val bg = luminance(theme.bg)
            val fg = luminance(theme.fg)
            if (theme.isLight) {
                assertTrue("${theme.id} should be light", bg > 0.55f)
                assertTrue("${theme.id} text should be dark", fg < bg)
            } else {
                assertTrue("${theme.id} should be dark", bg < 0.25f)
                assertTrue("${theme.id} text should be light", fg > bg)
            }
        }
        assertEquals(PageThemes.Paper, PageThemes.byId("does-not-exist"))
    }

    @Test
    fun `new themes are distinct and custom colours still fall back safely`() {
        val colors = PageThemes.all.map { it.bg.value }
        assertTrue(colors.toSet().size >= 10)
        assertNotEquals(PageThemes.Void.bg, PageThemes.Nord.bg)
        assertNotEquals(PageThemes.Paper.bg, PageThemes.Solar.bg)
        val fallback = PageThemes.custom(background = null, text = null, accent = null)
        assertEquals(PageThemes.Paper.bg, fallback.bg)
        assertEquals(PageThemes.Paper.fg, fallback.fg)
        assertTrue(PageThemes.custom("#FDF6E3", null, null).isLight)
        assertFalse(PageThemes.custom("#0B1D2A", null, null).isLight)
    }

    @Test
    fun `match app page theme follows dark, black, light and system chrome`() {
        assertEquals(PageThemes.Void, PageThemes.resolve(PAGE_THEME_MATCH_APP, ChromePalettes.Dark))
        assertEquals(PageThemes.Amoled, PageThemes.resolve(PAGE_THEME_MATCH_APP, ChromePalettes.Black))
        assertEquals(PageThemes.Paper, PageThemes.resolve(PAGE_THEME_MATCH_APP, ChromePalettes.Light))
        assertEquals(
            PageThemes.Void,
            PageThemes.resolve(PAGE_THEME_MATCH_APP, resolveChromePalette(AppTheme.SYSTEM, systemDark = true)),
        )
        assertEquals(
            PageThemes.Paper,
            PageThemes.resolve(PAGE_THEME_MATCH_APP, resolveChromePalette(AppTheme.SYSTEM, systemDark = false)),
        )
        // Explicit page themes stay fixed regardless of the app chrome.
        assertEquals(PageThemes.Paper, PageThemes.resolve("paper", ChromePalettes.Dark))
        assertEquals(PageThemes.Sepia, PageThemes.resolve("sepia", ChromePalettes.Light))
        assertEquals(PageThemes.Nord, PageThemes.resolve("nord", ChromePalettes.Light))
        // Unknown ids fall back to the readable Paper page.
        assertEquals(PageThemes.Paper, PageThemes.resolve("unknown", ChromePalettes.Dark))
    }

    @Test
    fun `migration moves old white defaults to match app and keeps explicit looks`() {
        assertEquals("app", PAGE_THEME_MATCH_APP)
        assertEquals(3, APPEARANCE_VERSION)
        assertEquals(PAGE_THEME_MATCH_APP, ReaderPrefs().pageTheme)

        // v2 stored the old default "paper" for defaults and per-file settings.
        assertEquals(
            PAGE_THEME_MATCH_APP,
            migrateReaderPrefs(ReaderPrefs(pageTheme = "paper"), version = 2).pageTheme,
        )
        // Untouched pre-1.2.6 dark look becomes Match app with the forced night tint cleared.
        val legacy = migrateReaderPrefs(ReaderPrefs(pageTheme = "void", nightFilter = 30), version = 1)
        assertEquals(PAGE_THEME_MATCH_APP, legacy.pageTheme)
        assertEquals(0, legacy.nightFilter)

        // Explicit non-default themes and current-version choices are kept.
        assertEquals("sepia", migrateReaderPrefs(ReaderPrefs(pageTheme = "sepia"), version = 2).pageTheme)
        assertEquals("custom", migrateReaderPrefs(ReaderPrefs(pageTheme = "custom"), version = 2).pageTheme)
        assertEquals("void", migrateReaderPrefs(ReaderPrefs(pageTheme = "void"), version = 2).pageTheme)
        assertEquals("paper", migrateReaderPrefs(ReaderPrefs(pageTheme = "paper"), version = 3).pageTheme)
    }

    private fun luminance(color: androidx.compose.ui.graphics.Color): Float =
        0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue
}
