package app.inkdark.reader.automation

import app.inkdark.reader.core.AppSettings
import app.inkdark.reader.core.DocFormat
import app.inkdark.reader.core.FormatGroup
import app.inkdark.reader.core.PAGE_THEME_MATCH_APP
import app.inkdark.reader.core.ReaderFont
import app.inkdark.reader.core.ReaderPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilesTest {

    private val settingsOff = AppSettings(autoNight = false, autoProfiles = true)

    @Test
    fun `every format group has a profile`() {
        val groups = AutoProfiles.profiles.map { it.group }.toSet()
        assertEquals(FormatGroup.entries.toSet(), groups)
    }

    @Test
    fun `auto profiles tailor type and view mode per format`() {
        val base = ReaderPrefs()

        val log = AutoProfiles.apply(DocFormat(FormatGroup.LOG, "Log"), base)
        assertEquals(ReaderFont.MONO, log.font)
        assertEquals(13f, log.fontSize)
        assertTrue(log.lineNumbers)
        assertFalse(log.focusRuler)

        val json = AutoProfiles.apply(DocFormat(FormatGroup.JSON, "JSON"), base)
        assertEquals(ReaderFont.MONO, json.font)
        assertTrue(json.jsonTree)
        assertFalse(json.wordWrap)

        val xml = AutoProfiles.apply(DocFormat(FormatGroup.XML, "XML"), base)
        assertTrue(xml.xmlTree)

        val csv = AutoProfiles.apply(DocFormat(FormatGroup.CSV, "CSV"), base)
        assertEquals(ReaderFont.SANS, csv.font)
        assertTrue(csv.csvTable)

        val md = AutoProfiles.apply(DocFormat(FormatGroup.MARKDOWN, "Markdown"), base)
        assertEquals(ReaderFont.SERIF, md.font)
        assertTrue(md.mdRendered)

        val html = AutoProfiles.apply(DocFormat(FormatGroup.HTML, "HTML"), base)
        assertEquals("reader", html.htmlMode)
        assertEquals(ReaderFont.SERIF, html.font)

        val code = AutoProfiles.apply(DocFormat(FormatGroup.CODE, "Kotlin"), base)
        assertEquals(ReaderFont.MONO, code.font)
        assertFalse(code.wordWrap)
        assertTrue(code.lineNumbers)

        val text = AutoProfiles.apply(DocFormat(FormatGroup.TEXT, "Plain text"), base)
        assertEquals(ReaderFont.SERIF, text.font)
    }

    @Test
    fun `baseline applies the format profile when auto profiles are on`() {
        val format = DocFormat(FormatGroup.LOG, "Log")
        val baseline = AutoProfiles.baseline(format, settingsOff)
        assertEquals(ReaderFont.MONO, baseline.font)
        assertTrue(baseline.lineNumbers)
    }

    @Test
    fun `baseline leaves defaults untouched when everything is off`() {
        val defaults = ReaderPrefs(font = ReaderFont.SANS, nightFilter = 12, lineNumbers = false)
        val settings = AppSettings(defaults = defaults, autoNight = false, autoProfiles = false)
        assertEquals(defaults, AutoProfiles.baseline(DocFormat(FormatGroup.LOG, "Log"), settings))
    }

    @Test
    fun `default page follows the app theme with no night tint`() {
        val defaults = ReaderPrefs()
        assertEquals(PAGE_THEME_MATCH_APP, defaults.pageTheme)
        assertEquals(0, defaults.nightFilter)
        assertFalse(AppSettings().autoNight)

        val pdf = AutoProfiles.baseline(DocFormat(FormatGroup.PDF, "PDF"), AppSettings())
        assertEquals(PAGE_THEME_MATCH_APP, pdf.pageTheme)
        assertEquals(0, pdf.nightFilter)
        assertTrue(pdf.pdfRendered)
    }

    @Test
    fun `auto night raises the night filter to at least 55 percent`() {
        // 0 -> 24 covers every hour of the day, so the night branch always runs.
        val allDay = AppSettings(
            defaults = ReaderPrefs(nightFilter = 10),
            autoNight = true,
            nightStartHour = 0,
            nightEndHour = 24,
            autoProfiles = false,
        )
        val night = AutoProfiles.baseline(DocFormat(FormatGroup.TEXT, "Plain text"), allDay)
        assertEquals(55, night.nightFilter)

        // A stronger user default (80%) is never lowered.
        val stronger = allDay.copy(defaults = ReaderPrefs(nightFilter = 80))
        assertEquals(80, AutoProfiles.baseline(DocFormat(FormatGroup.TEXT, "Plain text"), stronger).nightFilter)

        // start == end means "disabled" in isNightNow.
        val disabled = allDay.copy(nightStartHour = 5, nightEndHour = 5)
        assertEquals(10, AutoProfiles.baseline(DocFormat(FormatGroup.TEXT, "Plain text"), disabled).nightFilter)
    }
}
