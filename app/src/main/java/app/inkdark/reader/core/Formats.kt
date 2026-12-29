package app.inkdark.reader.core

import app.inkdark.reader.engines.code.CodeLanguage
import app.inkdark.reader.engines.code.CodeLanguages

enum class FormatGroup(val label: String) {
    TEXT("Text"), LOG("Log"), MARKDOWN("Markdown"), HTML("HTML"),
    JSON("JSON"), XML("XML"), CSV("CSV"), CODE("Code"),
}

enum class HomeCategory(val label: String) {
    ALL("All"), TEXT("Text"), MARKDOWN("Markdown"), WEB("Web"), DATA("Data"), CODE("Code"),
}

/**
 * Resolved document format. [codeLanguage] is set for CODE and for HTML/XML/JSON raw highlighting.
 */
data class DocFormat(
    val group: FormatGroup,
    val label: String,
    val codeLanguage: CodeLanguage? = null,
    val lenientJson: Boolean = false,
    val jsonLines: Boolean = false,
) {
    val badge: String
        get() = when (group) {
            FormatGroup.TEXT -> "TXT"
            FormatGroup.LOG -> "LOG"
            FormatGroup.MARKDOWN -> "MD"
            FormatGroup.HTML -> "<>"
            FormatGroup.JSON -> "{ }"
            FormatGroup.XML -> "</>"
            FormatGroup.CSV -> "CSV"
            FormatGroup.CODE -> codeLanguage?.badge ?: "CODE"
        }

    val isTextual: Boolean get() = true

    val category: HomeCategory
        get() = when (group) {
            FormatGroup.TEXT, FormatGroup.LOG -> HomeCategory.TEXT
            FormatGroup.MARKDOWN -> HomeCategory.MARKDOWN
            FormatGroup.HTML -> HomeCategory.WEB
            FormatGroup.JSON, FormatGroup.XML, FormatGroup.CSV -> HomeCategory.DATA
            FormatGroup.CODE -> HomeCategory.CODE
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
        CodeLanguages.byExt[ext]?.let { lang ->
            return DocFormat(FormatGroup.CODE, lang.name, lang)
        }
        if (ext in TEXT_EXT || base == "readme" || base == "license") return DocFormat(FormatGroup.TEXT, "Plain text")
        return null
    }

    fun fromMime(mime: String?): DocFormat? {
        if (mime.isNullOrBlank()) return null
        val m = mime.lowercase().substringBefore(';').trim()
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
