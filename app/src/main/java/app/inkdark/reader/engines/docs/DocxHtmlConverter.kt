package app.inkdark.reader.engines.docs

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

/**
 * Converts a Word DOCX `word/document.xml` into an HTML fragment for the locked-down reader
 * WebView. It preserves the document's real structure — headings, paragraphs, bullet/numbered
 * lists and bordered tables — plus inline bold / italic / underline / strike / colour, so a
 * document reads much closer to "as given" than a flat text dump. All text is HTML-escaped and
 * no scripts, stylesheets or external resources are ever emitted; the reader injects its own
 * theme CSS (including dark mode) around the fragment.
 *
 * Pure Kotlin + Jsoup XML parsing; no Android APIs, no network.
 */
object DocxHtmlConverter {

    /** Reads word/document.xml from a DOCX package and converts it. Returns null on any failure. */
    fun fromBytes(bytes: ByteArray): String? = runCatching {
        val entries = ZipBytes.readEntries(bytes, { it == "word/document.xml" })
        val xml = entries["word/document.xml"]?.toString(Charsets.UTF_8) ?: return@runCatching null
        fromDocumentXml(xml)
    }.getOrNull()

    /** Converts a document.xml string to an HTML body fragment. */
    fun fromDocumentXml(xml: String): String {
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val body = firstByLocal(doc, "body") ?: doc
        val out = StringBuilder()
        walkBody(body, out)
        return out.toString().trim()
    }

    // ---------------------------------------------------------------------------------------
    // Structure
    // ---------------------------------------------------------------------------------------

    private fun walkBody(el: Element, out: StringBuilder) {
        val listItems = ArrayList<String>()
        var listOrdered: Boolean? = null

        fun flushList() {
            val ordered = listOrdered ?: return
            out.append(if (ordered) "<ol>" else "<ul>")
            for (item in listItems) out.append("<li>").append(item).append("</li>")
            out.append(if (ordered) "</ol>" else "</ul>")
            listItems.clear()
            listOrdered = null
        }

        for (child in el.children()) {
            when (localOf(child)) {
                "p" -> {
                    val inline = inlineHtml(child)
                    val heading = headingLevel(child)
                    val listKind = listKind(child)
                    when {
                        heading != null -> {
                            flushList()
                            if (inline.isNotBlank()) out.append("<h").append(heading).append('>').append(inline).append("</h").append(heading).append('>')
                        }
                        listKind != null -> {
                            if (listOrdered != null && listOrdered != listKind) flushList()
                            listOrdered = listKind
                            if (inline.isNotBlank()) listItems += stripLeadingNumber(inline, listKind)
                        }
                        inline.isNotBlank() -> {
                            flushList()
                            out.append("<p>").append(inline).append("</p>")
                        }
                        else -> flushList()
                    }
                }
                "tbl" -> {
                    flushList()
                    tableHtml(child)?.let { out.append(it) }
                }
                "sdt" -> {
                    val content = child.children().firstOrNull { localOf(it) == "sdtContent" }
                    if (content != null) walkBody(content, out)
                }
                "customXml", "ins" -> walkBody(child, out)
                "sectPr", "bookmarkStart", "bookmarkEnd", "proofErr" -> Unit
                else -> Unit
            }
        }
        flushList()
    }

    private fun tableHtml(tbl: Element): String? {
        val rows = ArrayList<List<Element>>()
        fun collect(el: Element) {
            for (c in el.children()) {
                when (localOf(c)) {
                    "tr" -> rows += c.children().filter { localOf(it) == "tc" }
                    "tbody", "thead", "tfoot" -> collect(c)
                    else -> Unit
                }
            }
        }
        collect(tbl)
        if (rows.isEmpty()) return null
        val sb = StringBuilder("<table>")
        rows.forEachIndexed { rIdx, cells ->
            sb.append("<tr>")
            for (cell in cells) {
                val tag = if (rIdx == 0) "th" else "td"
                val span = cell.children().firstOrNull { localOf(it) == "tcPr" }
                    ?.children()?.firstOrNull { localOf(it) == "gridSpan" }
                    ?.attr("w:val")?.toIntOrNull()
                val colspanAttr = if (span != null && span > 1) " colspan=\"$span\"" else ""
                sb.append('<').append(tag).append(colspanAttr).append('>')
                    .append(cellInlineHtml(cell))
                    .append("</").append(tag).append('>')
            }
            sb.append("</tr>")
        }
        sb.append("</table>")
        return sb.toString()
    }

    // ---------------------------------------------------------------------------------------
    // Inline content
    // ---------------------------------------------------------------------------------------

    /** Inline HTML for a paragraph (its runs, including any text-box runs). */
    private fun inlineHtml(p: Element): String {
        val sb = StringBuilder()
        collectRuns(p, sb)
        return sb.toString()
    }

    /** Inline HTML for a table cell (its paragraphs joined with spaces / <br>). */
    private fun cellInlineHtml(cell: Element): String {
        val parts = ArrayList<String>()
        for (p in cell.children().filter { localOf(it) == "p" }) {
            val html = inlineHtml(p)
            if (html.isNotBlank()) parts += html
        }
        // Nested tables inside a cell are rendered inline as well.
        for (t in cell.children().filter { localOf(it) == "tbl" }) {
            tableHtml(t)?.let { parts += it }
        }
        return parts.joinToString("<br>")
    }

    private fun collectRuns(el: Element, sb: StringBuilder) {
        for (child in el.children()) {
            when (localOf(child)) {
                "r" -> emitRun(child, sb)
                "txbxContent", "drawing", "pict", "object" -> collectRuns(child, sb)
                "hyperlink", "ins", "del", "customXml", "sdt", "smartTag", "p" -> collectRuns(child, sb)
                else -> Unit
            }
        }
    }

    private fun emitRun(r: Element, sb: StringBuilder) {
        val rPr = r.children().firstOrNull { localOf(it) == "rPr" }
        val bold = flagOn(rPr, "b")
        val italic = flagOn(rPr, "i")
        val underline = rPr?.children()?.any { localOf(it) == "u" } == true
        val strike = flagOn(rPr, "strike") || flagOn(rPr, "dstrike")
        val color = rPr?.children()?.firstOrNull { localOf(it) == "color" }?.attr("w:val")?.trim().orEmpty()

        val text = StringBuilder()
        for (rc in r.children()) {
            when (localOf(rc)) {
                "t" -> text.append(escape(rc.wholeText()))
                "tab" -> text.append("&#9;&#9;")
                "br", "cr" -> text.append("<br>")
                "noBreakHyphen" -> text.append("-")
                "softHyphen" -> Unit
                "sym" -> Unit
                else -> Unit
            }
        }
        // Text boxes / shapes nested in the run carry their own runs.
        for (rc in r.children()) {
            if (localOf(rc) == "txbxContent" || localOf(rc) == "drawing" || localOf(rc) == "pict" || localOf(rc) == "object") {
                collectRuns(rc, text)
            }
        }
        if (text.isEmpty()) return

        var html = text.toString()
        if (color.isNotBlank() && color != "auto" && color.length == 6 && color.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
            html = "<span style=\"color:#$color\">$html</span>"
        }
        if (strike) html = "<s>$html</s>"
        if (underline) html = "<u>$html</u>"
        if (italic) html = "<em>$html</em>"
        if (bold) html = "<strong>$html</strong>"
        sb.append(html)
    }

    // ---------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------

    private fun headingLevel(p: Element): Int? {
        val pPr = p.children().firstOrNull { localOf(it) == "pPr" } ?: return null
        val outline = pPr.children().firstOrNull { localOf(it) == "outlineLvl" }?.attr("w:val")?.toIntOrNull()
        if (outline != null && outline in 0..8) return outline + 1
        val style = pPr.children().firstOrNull { localOf(it) == "pStyle" }?.attr("w:val").orEmpty()
        if (style.isBlank()) return null
        Regex("(?i)heading\\s*(\\d)").find(style)?.let { return (it.groupValues[1].toIntOrNull() ?: 1).coerceIn(1, 6) }
        return when (val lower = style.lowercase()) {
            "title" -> 1
            "subtitle" -> 2
            else -> if (lower.contains("heading")) 1 else null
        }
    }

    /**
     * null = not a list item; false = bullet; true = numbered.
     * Known limitation: direct [w:numPr] paragraphs are kept as items but rendered as bullets —
     * deciding bullet vs numbered needs word/numbering.xml, which isn't parsed. Style-based
     * lists (ListBullet / ListNumber, the common case) are classified correctly.
     */
    private fun listKind(p: Element): Boolean? {
        val pPr = p.children().firstOrNull { localOf(it) == "pPr" } ?: return null
        if (pPr.children().any { localOf(it) == "numPr" }) return false
        val style = pPr.children().firstOrNull { localOf(it) == "pStyle" }?.attr("w:val").orEmpty().lowercase()
        if (style.isBlank()) return null
        return when {
            style.contains("listnumber") || style.contains("numbered") -> true
            style.contains("listbullet") || style.contains("bullet") -> false
            else -> null
        }
    }

    /** Numbered lists re-number themselves; drop a literal "1." the text may already carry. */
    private fun stripLeadingNumber(html: String, ordered: Boolean): String {
        if (!ordered) return html
        return html.replaceFirst(Regex("^\\s*(?:<strong>)?\\s*\\d{1,4}[.)\\]]\\s+(?:</strong>)?"), "")
    }

    private fun flagOn(rPr: Element?, name: String): Boolean {
        if (rPr == null) return false
        val el = rPr.children().firstOrNull { localOf(it) == name } ?: return false
        val v = el.attr("w:val").trim()
        return v.isEmpty() || v == "1" || v == "true" || v == "on"
    }

    private fun localOf(el: Element): String = el.tagName().substringAfterLast(':')

    private fun firstByLocal(root: Element, local: String): Element? =
        root.getAllElements().firstOrNull { localOf(it) == local }

    private fun escape(text: String): String = buildString(text.length) {
        for (c in text) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                else -> append(c)
            }
        }
    }
}