package app.inkdark.reader.automation

import app.inkdark.reader.core.AppSettings
import app.inkdark.reader.core.DocFormat
import app.inkdark.reader.core.FormatGroup
import app.inkdark.reader.core.ReaderFont
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.core.isNightNow

/**
 * Smart per-format reading profiles. Applied automatically the first time a file is opened
 * (when "Auto profiles" is on) and used as the baseline for per-file overrides.
 */
object AutoProfiles {

    data class Profile(
        val group: FormatGroup,
        val title: String,
        val detail: String,
    )

    val profiles: List<Profile> = listOf(
        Profile(FormatGroup.TEXT, "Plain text", "Serif type, 17sp, comfortable line height · editable, exportable, printable"),
        Profile(FormatGroup.LOG, "Logs", "Monospace 13sp · line numbers · level tinting · regex, filters, timestamps and tail"),
        Profile(FormatGroup.MARKDOWN, "Markdown", "Rendered view with serif reading type · outline and notes"),
        Profile(FormatGroup.HTML, "HTML", "Offline reader mode · theme-matched CSS · original pinch zoom"),
        Profile(FormatGroup.JSON, "JSON", "Validated tree view · JSONPath queries · copy path/value · monospace raw fallback"),
        Profile(FormatGroup.XML, "XML", "Collapsible tree · XPath queries · malformed input shown with line/column"),
        Profile(FormatGroup.CSV, "CSV / TSV", "Table view with sticky header · sort, filter, stats, freeze column and copy tools"),
        Profile(FormatGroup.CODE, "Code", "Monospace 13sp · line numbers · wrap off · regex search and diff compare"),
        Profile(FormatGroup.PDF, "PDF", "White rendered pages on-device · pinch zoom · page overview · two-page mode · text layer view"),
        Profile(FormatGroup.EPUB, "EPUB", "Chapters extracted in spine order · serif reading type"),
        Profile(FormatGroup.MOBI, "MOBI", "Unencrypted text extracted on-device · serif reading type"),
        Profile(FormatGroup.WORD, "Word", "DOC/DOCX/ODT/RTF text and tables · serif reading type"),
        Profile(FormatGroup.SPREADSHEET, "Spreadsheets", "XLS/XLSX cells per sheet · sans type · wrapping"),
        Profile(FormatGroup.PRESENTATION, "Slides", "PPT/PPTX slide text extracted · sans type"),
        Profile(FormatGroup.IMAGE, "Images", "Full-screen on-device viewer · pinch zoom and pan"),
        Profile(FormatGroup.ARCHIVE, "Archives", "ZIP/TAR/GZ/TGZ/BZ2/XZ/7z file list with on-device previews"),
    )

    fun apply(format: DocFormat, base: ReaderPrefs): ReaderPrefs = when (format.group) {
        FormatGroup.TEXT -> base.copy(font = ReaderFont.SERIF)
        FormatGroup.LOG -> base.copy(
            font = ReaderFont.MONO, fontSize = 13f, lineHeight = 1.45f,
            lineNumbers = true, wordWrap = true, focusRuler = false,
        )
        FormatGroup.MARKDOWN -> base.copy(font = ReaderFont.SERIF, mdRendered = true)
        FormatGroup.HTML -> base.copy(font = ReaderFont.SERIF, htmlMode = "reader")
        FormatGroup.JSON -> base.copy(font = ReaderFont.MONO, fontSize = 13f, lineHeight = 1.4f, jsonTree = true, wordWrap = false)
        FormatGroup.XML -> base.copy(font = ReaderFont.MONO, fontSize = 13f, lineHeight = 1.4f, xmlTree = true, wordWrap = false)
        FormatGroup.CSV -> base.copy(font = ReaderFont.SANS, fontSize = 14f, lineHeight = 1.4f, csvTable = true)
        FormatGroup.CODE -> base.copy(
            font = ReaderFont.MONO, fontSize = 13f, lineHeight = 1.4f,
            lineNumbers = true, wordWrap = false, focusRuler = false,
        )
        FormatGroup.PDF -> base.copy(
            font = ReaderFont.SERIF, fontSize = 17f, lineHeight = 1.6f, pdfRendered = true,
        )
        FormatGroup.EPUB, FormatGroup.MOBI, FormatGroup.WORD -> base.copy(
            font = ReaderFont.SERIF, fontSize = 17f, lineHeight = 1.6f,
        )
        FormatGroup.SPREADSHEET -> base.copy(
            font = ReaderFont.SANS, fontSize = 13f, lineHeight = 1.4f, wordWrap = true,
        )
        FormatGroup.PRESENTATION -> base.copy(
            font = ReaderFont.SANS, fontSize = 15f, lineHeight = 1.5f,
        )
        FormatGroup.IMAGE, FormatGroup.ARCHIVE -> base
    }

    /**
     * Baseline settings for a document opened for the first time: global defaults, optionally
     * auto night filter based on the local schedule, then the format's smart profile.
     */
    fun baseline(format: DocFormat, settings: AppSettings): ReaderPrefs {
        var base = settings.defaults
        if (settings.autoNight && isNightNow(settings.nightStartHour, settings.nightEndHour)) {
            base = base.copy(nightFilter = maxOf(base.nightFilter, 55))
        }
        return if (settings.autoProfiles) apply(format, base) else base
    }
}
