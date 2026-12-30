package app.inkdark.reader.core

import app.inkdark.reader.engines.code.CodeLanguage
import app.inkdark.reader.engines.code.CodeLanguages

enum class FormatGroup(val label: String) {
    TEXT("Text"), LOG("Log"), MARKDOWN("Markdown"), HTML("HTML"),
    JSON("JSON"), XML("XML"), CSV("CSV"), CODE("Code"),
    PDF("PDF"), EPUB("EPUB"), MOBI("MOBI"),
    WORD("Word"), SPREADSHEET("Spreadsheet"), PRESENTATION("Slides"),
    IMAGE("Image"), ARCHIVE("Archive"),
}

enum class HomeCategory(val label: String) {
    ALL("All"), TEXT("Text"), MARKDOWN("Markdown"), WEB("Web"), DATA("Data"), CODE("Code"),
    DOCUMENTS("Docs"), IMAGES("Images"), ARCHIVES("Archives"),
}

/**
 * Resolved document format. [codeLanguage] is set for CODE and for HTML/XML/JSON raw highlighting.
 * [badgeOverride] lets binary families show a specific extension badge (DOCX, XLSX, PNG, ...).
 */
data class DocFormat(
    val group: FormatGroup,
    val label: String,
    val codeLanguage: CodeLanguage? = null,
    val lenientJson: Boolean = false,
    val jsonLines: Boolean = false,
    val badgeOverride: String? = null,
) {
    val badge: String
        get() = badgeOverride ?: when (group) {
            FormatGroup.TEXT -> "TXT"
            FormatGroup.LOG -> "LOG"
            FormatGroup.MARKDOWN -> "MD"
            FormatGroup.HTML -> "<>"
            FormatGroup.JSON -> "{ }"
            FormatGroup.XML -> "</>"
            FormatGroup.CSV -> "CSV"
            FormatGroup.CODE -> codeLanguage?.badge ?: "CODE"
            FormatGroup.PDF -> "PDF"
            FormatGroup.EPUB -> "EPUB"
            FormatGroup.MOBI -> "MOBI"
            FormatGroup.WORD -> "DOC"
            FormatGroup.SPREADSHEET -> "XLS"
            FormatGroup.PRESENTATION -> "PPT"
            FormatGroup.IMAGE -> "IMG"
            FormatGroup.ARCHIVE -> "ZIP"
        }

    /** True for formats decoded straight from bytes by [TextDecode] (encoding-aware text). */
    val isRawText: Boolean
        get() = group == FormatGroup.TEXT || group == FormatGroup.LOG || group == FormatGroup.MARKDOWN ||
            group == FormatGroup.HTML || group == FormatGroup.JSON || group == FormatGroup.XML ||
            group == FormatGroup.CSV || group == FormatGroup.CODE

    /** True when the document is presented as readable text (raw or extracted on-device). */
    val isTextOutput: Boolean
        get() = isRawText || group == FormatGroup.PDF || group == FormatGroup.EPUB ||
            group == FormatGroup.MOBI || group == FormatGroup.WORD ||
            group == FormatGroup.SPREADSHEET || group == FormatGroup.PRESENTATION

    val category: HomeCategory
        get() = when (group) {
            FormatGroup.TEXT, FormatGroup.LOG -> HomeCategory.TEXT
            FormatGroup.MARKDOWN -> HomeCategory.MARKDOWN
            FormatGroup.HTML -> HomeCategory.WEB
            FormatGroup.JSON, FormatGroup.XML, FormatGroup.CSV -> HomeCategory.DATA
            FormatGroup.CODE -> HomeCategory.CODE
            FormatGroup.PDF, FormatGroup.EPUB, FormatGroup.MOBI, FormatGroup.WORD,
            FormatGroup.SPREADSHEET, FormatGroup.PRESENTATION -> HomeCategory.DOCUMENTS
            FormatGroup.IMAGE -> HomeCategory.IMAGES
            FormatGroup.ARCHIVE -> HomeCategory.ARCHIVES
        }
}

object Formats {

    private val MARKDOWN_EXT = setOf("md", "markdown", "mdx", "mdown", "mkd")
    private val HTML_EXT = setOf("html", "htm", "xhtml")
    private val JSON_EXT = setOf("json", "jsonc", "json5", "geojson", "webmanifest")
    private val JSON_LINES_EXT = setOf("jsonl", "ndjson")
    private val XML_EXT = setOf("xml", "xsd", "xsl", "xslt", "xaml", "plist", "svg", "rss", "atom", "opml")
    private val CSV_EXT = setOf("csv", "tsv")
    private val LOG_EXT = setOf("log")
    private val TEXT_EXT = setOf(
        "txt", "text", "nfo", "me", "ini", "cfg", "conf", "env", "properties", "gitignore", "editorconfig",
        "license", "readme", "authors", "changelog", "diz",
    )

    private val PDF_EXT = setOf("pdf")
    private val EPUB_EXT = setOf("epub")
    private val MOBI_EXT = setOf("mobi", "prc", "azw")
    private val DOCX_EXT = setOf("docx")
    private val DOC_EXT = setOf("doc")
    private val RTF_EXT = setOf("rtf")
    private val ODT_EXT = setOf("odt")
    private val XLSX_EXT = setOf("xlsx")
    private val XLS_EXT = setOf("xls")
    private val PPTX_EXT = setOf("pptx")
    private val PPT_EXT = setOf("ppt")

    private val IMAGE_BADGES = mapOf(
        "png" to "PNG", "jpg" to "JPG", "jpeg" to "JPG", "gif" to "GIF",
        "webp" to "WEBP", "bmp" to "BMP", "heic" to "HEIC", "heif" to "HEIF",
    )

    private val ARCHIVE_BADGES = mapOf(
        "zip" to "ZIP", "tar" to "TAR", "gz" to "GZ", "gzip" to "GZ", "tgz" to "TGZ",
        "rar" to "RAR", "7z" to "7Z", "bz2" to "BZ2", "xz" to "XZ",
    )

    private fun binaryByExt(ext: String): DocFormat? {
        if (ext in PDF_EXT) return DocFormat(FormatGroup.PDF, "PDF document", badgeOverride = "PDF")
        if (ext in EPUB_EXT) return DocFormat(FormatGroup.EPUB, "EPUB e-book", badgeOverride = "EPUB")
        if (ext in MOBI_EXT) return DocFormat(FormatGroup.MOBI, "MOBI e-book", badgeOverride = "MOBI")
        if (ext in DOCX_EXT) return DocFormat(FormatGroup.WORD, "Word document (DOCX)", badgeOverride = "DOCX")
        if (ext in DOC_EXT) return DocFormat(FormatGroup.WORD, "Word document (DOC)", badgeOverride = "DOC")
        if (ext in RTF_EXT) return DocFormat(FormatGroup.WORD, "Rich text (RTF)", badgeOverride = "RTF")
        if (ext in ODT_EXT) return DocFormat(FormatGroup.WORD, "OpenDocument text (ODT)", badgeOverride = "ODT")
        if (ext in XLSX_EXT) return DocFormat(FormatGroup.SPREADSHEET, "Excel workbook (XLSX)", badgeOverride = "XLSX")
        if (ext in XLS_EXT) return DocFormat(FormatGroup.SPREADSHEET, "Excel workbook (XLS)", badgeOverride = "XLS")
        if (ext in PPTX_EXT) return DocFormat(FormatGroup.PRESENTATION, "PowerPoint slides (PPTX)", badgeOverride = "PPTX")
        if (ext in PPT_EXT) return DocFormat(FormatGroup.PRESENTATION, "PowerPoint slides (PPT)", badgeOverride = "PPT")
        IMAGE_BADGES[ext]?.let { badge ->
            val label = when (ext) {
                "jpg", "jpeg" -> "JPEG image"
                "png" -> "PNG image"
                "gif" -> "GIF image"
                "webp" -> "WebP image"
                "bmp" -> "BMP image"
                else -> "${badge.lowercase().replaceFirstChar { it.uppercase() }} image"
            }
            return DocFormat(FormatGroup.IMAGE, label, badgeOverride = badge)
        }
        ARCHIVE_BADGES[ext]?.let { badge ->
            val label = when (ext) {
                "zip" -> "ZIP archive"
                "tar" -> "TAR archive"
                "gz", "gzip" -> "GZ archive"
                "tgz" -> "TAR.GZ archive"
                "rar" -> "RAR archive"
                "7z" -> "7Z archive"
                "bz2" -> "BZ2 archive"
                "xz" -> "XZ archive"
                else -> "Archive"
            }
            return DocFormat(FormatGroup.ARCHIVE, label, badgeOverride = badge)
        }
        return null
    }

    fun fromName(name: String?): DocFormat? {
        if (name.isNullOrBlank()) return null
        val clean = name.substringAfterLast('/').substringAfterLast('\\').lowercase()
        val dot = clean.lastIndexOf('.')
        val ext = if (dot >= 0 && dot < clean.length - 1) clean.substring(dot + 1) else ""
        val base = if (dot >= 0) clean.substring(0, dot) else clean

        if (ext.isEmpty()) {
            CodeLanguages.byFilename[clean]?.let { return DocFormat(FormatGroup.CODE, it.name, it) }
            if (clean in TEXT_EXT) return DocFormat(FormatGroup.TEXT, "Plain text")
            return null
        }
        if (ext in LOG_EXT) return DocFormat(FormatGroup.LOG, "Log")
        if (ext in MARKDOWN_EXT) return DocFormat(FormatGroup.MARKDOWN, "Markdown")
        if (ext in HTML_EXT) return DocFormat(FormatGroup.HTML, "HTML", CodeLanguages.byName["HTML"])
        if (ext in JSON_LINES_EXT) {
            return DocFormat(FormatGroup.JSON, "JSON Lines", CodeLanguages.byName["JSON"], jsonLines = true)
        }
        if (ext in JSON_EXT) {
            return DocFormat(
                FormatGroup.JSON, "JSON", CodeLanguages.byName["JSON"],
                lenientJson = ext == "jsonc" || ext == "json5",
            )
        }
        if (ext in XML_EXT) return DocFormat(FormatGroup.XML, "XML", CodeLanguages.byName["XML"])
        if (ext in CSV_EXT) return DocFormat(FormatGroup.CSV, if (ext == "tsv") "TSV" else "CSV")
        binaryByExt(ext)?.let { return it }
        CodeLanguages.byExt[ext]?.let { lang ->
            return DocFormat(FormatGroup.CODE, lang.name, lang)
        }
        if (ext in TEXT_EXT || base == "readme" || base == "license") return DocFormat(FormatGroup.TEXT, "Plain text")
        return null
    }

    private fun binaryByMime(m: String): DocFormat? {
        if (m == "application/pdf") return DocFormat(FormatGroup.PDF, "PDF document", badgeOverride = "PDF")
        if (m == "application/epub+zip") return DocFormat(FormatGroup.EPUB, "EPUB e-book", badgeOverride = "EPUB")
        if (m == "application/x-mobipocket-ebook" || m == "application/vnd.amazon.ebook") {
            return DocFormat(FormatGroup.MOBI, "MOBI e-book", badgeOverride = "MOBI")
        }
        if (m == "application/vnd.openxmlformats-officedocument.wordprocessingml.document") {
            return DocFormat(FormatGroup.WORD, "Word document (DOCX)", badgeOverride = "DOCX")
        }
        if (m == "application/msword") {
            return DocFormat(FormatGroup.WORD, "Word document (DOC)", badgeOverride = "DOC")
        }
        if (m == "application/rtf" || m == "text/rtf") {
            return DocFormat(FormatGroup.WORD, "Rich text (RTF)", badgeOverride = "RTF")
        }
        if (m == "application/vnd.oasis.opendocument.text") {
            return DocFormat(FormatGroup.WORD, "OpenDocument text (ODT)", badgeOverride = "ODT")
        }
        if (m == "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet") {
            return DocFormat(FormatGroup.SPREADSHEET, "Excel workbook (XLSX)", badgeOverride = "XLSX")
        }
        if (m == "application/vnd.ms-excel") {
            return DocFormat(FormatGroup.SPREADSHEET, "Excel workbook (XLS)", badgeOverride = "XLS")
        }
        if (m == "application/vnd.openxmlformats-officedocument.presentationml.presentation") {
            return DocFormat(FormatGroup.PRESENTATION, "PowerPoint slides (PPTX)", badgeOverride = "PPTX")
        }
        if (m == "application/vnd.ms-powerpoint") {
            return DocFormat(FormatGroup.PRESENTATION, "PowerPoint slides (PPT)", badgeOverride = "PPT")
        }
        if (m.startsWith("image/")) {
            val sub = m.removePrefix("image/").uppercase()
            val badge = when (sub) {
                "JPEG", "JPG" -> "JPG"
                "SVG+XML" -> "SVG"
                else -> sub.substringBefore('+').take(4)
            }
            return DocFormat(FormatGroup.IMAGE, "${badge.lowercase().replaceFirstChar { it.uppercase() }} image", badgeOverride = badge)
        }
        if (m == "application/zip" || m == "application/x-zip-compressed") {
            return DocFormat(FormatGroup.ARCHIVE, "ZIP archive", badgeOverride = "ZIP")
        }
        if (m == "application/x-tar") {
            return DocFormat(FormatGroup.ARCHIVE, "TAR archive", badgeOverride = "TAR")
        }
        if (m == "application/gzip" || m == "application/x-gzip") {
            return DocFormat(FormatGroup.ARCHIVE, "GZ archive", badgeOverride = "GZ")
        }
        if (m == "application/x-rar-compressed" || m == "application/vnd.rar") {
            return DocFormat(FormatGroup.ARCHIVE, "RAR archive", badgeOverride = "RAR")
        }
        if (m == "application/x-7z-compressed") {
            return DocFormat(FormatGroup.ARCHIVE, "7Z archive", badgeOverride = "7Z")
        }
        if (m == "application/x-bzip2") {
            return DocFormat(FormatGroup.ARCHIVE, "BZ2 archive", badgeOverride = "BZ2")
        }
        if (m == "application/x-xz") {
            return DocFormat(FormatGroup.ARCHIVE, "XZ archive", badgeOverride = "XZ")
        }
        return null
    }

    fun fromMime(mime: String?): DocFormat? {
        if (mime.isNullOrBlank()) return null
        val m = mime.lowercase().substringBefore(';').trim()
        if (m == "image/svg+xml") return DocFormat(FormatGroup.XML, "XML", CodeLanguages.byName["XML"])
        binaryByMime(m)?.let { return it }
        return when {
            m == "text/html" -> DocFormat(FormatGroup.HTML, "HTML", CodeLanguages.byName["HTML"])
            m == "text/markdown" || m == "text/x-markdown" -> DocFormat(FormatGroup.MARKDOWN, "Markdown")
            m == "text/csv" -> DocFormat(FormatGroup.CSV, "CSV")
            m == "text/tab-separated-values" -> DocFormat(FormatGroup.CSV, "TSV")
            m == "application/json" || m.endsWith("+json") -> DocFormat(FormatGroup.JSON, "JSON", CodeLanguages.byName["JSON"])
            m == "application/xml" || m == "text/xml" || m.endsWith("+xml") ->
                DocFormat(FormatGroup.XML, "XML", CodeLanguages.byName["XML"])
            m == "application/javascript" || m == "text/javascript" || m == "application/x-javascript" ->
                DocFormat(FormatGroup.CODE, "JavaScript", CodeLanguages.byName["JavaScript"])
            m == "application/x-sh" || m == "application/x-shellscript" ->
                DocFormat(FormatGroup.CODE, "Shell", CodeLanguages.byName["Shell"])
            m == "application/x-yaml" || m == "text/yaml" ->
                DocFormat(FormatGroup.CODE, "YAML", CodeLanguages.byName["YAML"])
            m == "application/toml" -> DocFormat(FormatGroup.CODE, "TOML", CodeLanguages.byName["TOML"])
            m == "application/sql" -> DocFormat(FormatGroup.CODE, "SQL", CodeLanguages.byName["SQL"])
            m == "application/x-httpd-php" -> DocFormat(FormatGroup.CODE, "PHP", CodeLanguages.byName["PHP"])
            m == "text/plain" -> DocFormat(FormatGroup.TEXT, "Plain text")
            m.startsWith("text/") -> DocFormat(FormatGroup.TEXT, "Plain text")
            else -> null
        }
    }

    /** Resolve by name first (most reliable), then MIME, then fall back to plain text. */
    fun resolve(name: String?, mime: String?): DocFormat =
        fromName(name) ?: fromMime(mime) ?: DocFormat(FormatGroup.TEXT, "Plain text")
}
