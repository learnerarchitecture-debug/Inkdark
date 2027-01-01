package app.inkdark.reader.engines.docs

import app.inkdark.reader.engines.markdown.MdBlock
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import java.math.BigDecimal
import java.nio.charset.Charset

/** DOCX / XLSX / PPTX / ODT / RTF extractors built on Jsoup's XML parser and java.util.zip. */
object OfficeExtractor {

    // ---------------------------------------------------------------------------------------
    // Shared XML helpers
    // ---------------------------------------------------------------------------------------

    private fun parseXml(text: String): Document = Jsoup.parse(text, "", Parser.xmlParser())

    private fun localOf(el: Element): String = el.tagName().substringAfterLast(':')

    private fun descendantsByLocal(root: Element, local: String): List<Element> =
        root.getAllElements().filter { localOf(it) == local }

    private fun firstByLocal(root: Element, local: String): Element? =
        root.getAllElements().firstOrNull { localOf(it) == local }

    private fun Element.attrAny(vararg names: String): String {
        for (n in names) {
            val v = attr(n)
            if (v.isNotBlank()) return v
        }
        return ""
    }

    private fun Element.allText(): String =
        childNodes().joinToString("") { node -> if (node is TextNode) node.wholeText else "" }

    private fun decodeXml(data: ByteArray): String {
        val head = String(data, 0, minOf(data.size, 200), Charsets.ISO_8859_1)
        val enc = Regex("encoding\\s*=\\s*[\"']([A-Za-z0-9._-]+)[\"']").find(head)?.groupValues?.get(1)
        val charset = runCatching { Charset.forName(enc ?: "UTF-8") }.getOrDefault(Charsets.UTF_8)
        return String(data, charset).removePrefix("\uFEFF")
    }

    // ---------------------------------------------------------------------------------------
    // DOCX
    // ---------------------------------------------------------------------------------------

    fun extractDocx(bytes: ByteArray): ExtractedText {
        val entries = ZipBytes.readEntries(bytes, { name ->
            name == "word/document.xml" || name == "word/footnotes.xml" || name == "word/endnotes.xml"
        })
        val docData = entries["word/document.xml"]
            ?: throw ExtractionException("This DOCX file is missing word/document.xml — it may be damaged or not a Word document.")
        val doc = parseXml(decodeXml(docData))
        val root = firstByLocal(doc, "body") ?: doc.children().firstOrNull() ?: doc
        val sb = StringBuilder()
        appendDocxBlocks(root, sb)

        for ((key, heading) in listOf("word/footnotes.xml" to "Footnotes", "word/endnotes.xml" to "Endnotes")) {
            val data = entries[key] ?: continue
            val part = parseXml(decodeXml(data))
            val notes = StringBuilder()
            for (note in descendantsByLocal(part, "footnote") + descendantsByLocal(part, "endnote")) {
                val type = note.attr("w:type")
                if (type == "separator" || type == "continuationSeparator" || type == "continuationNotice") continue
                val id = note.attr("w:id")
                val text = StringBuilder()
                appendDocxBlocks(note, text)
                val clean = text.toString().trim()
                if (clean.isNotEmpty()) {
                    if (notes.isNotEmpty()) notes.append("\n\n")
                    notes.append("[${id.ifBlank { "?" }}] ").append(clean)
                }
            }
            if (notes.isNotEmpty()) {
                if (sb.isNotEmpty()) sb.append("\n\n")
                sb.append(heading).append("\n\n").append(notes)
            }
        }
        val (text, cut) = TextSanitizer.normalize(sb.toString())
        if (text.isBlank()) {
            throw ExtractionException("This Word document contains no readable text (it may hold only images or embedded objects).")
        }
        return ExtractedText(text, "DOCX · extracted text", cut)
    }

    private fun appendDocxBlocks(container: Element, out: StringBuilder) {
        for (child in container.children()) {
            when (localOf(child)) {
                "p" -> {
                    out.append(docxParagraphText(child)).append('\n')
                }
                "tbl" -> {
                    for (row in child.children().filter { localOf(it) == "tr" }) {
                        val cells = row.children().filter { localOf(it) == "tc" }.map { cell ->
                            val cellText = StringBuilder()
                            for (p in cell.children().filter { localOf(it) == "p" }) {
                                cellText.append(docxParagraphText(p).replace('\n', ' ').trim())
                                cellText.append(' ')
                            }
                            cellText.toString().trim()
                        }
                        out.append(cells.joinToString(" | ")).append('\n')
                    }
                    out.append('\n')
                }
                "sdt" -> {
                    val content = child.children().firstOrNull { localOf(it) == "sdtContent" }
                    if (content != null) appendDocxBlocks(content, out)
                }
                "customXml", "ins" -> appendDocxBlocks(child, out)
                "sectPr", "bookmarkStart", "bookmarkEnd" -> Unit
                else -> Unit
            }
        }
    }

    private fun docxParagraphText(p: Element): String {
        val sb = StringBuilder()
        fun walk(el: Element) {
            for (child in el.children()) {
                when (localOf(child)) {
                    "t" -> sb.append(child.allText())
                    "tab" -> sb.append('\t')
                    "br", "cr" -> sb.append('\n')
                    "noBreakHyphen" -> sb.append('-')
                    "txbxContent" -> appendTextBox(child, sb)
                    "drawing", "pict", "object" -> appendTextBoxesWithin(child, sb)
                    "del", "delText", "instrText", "fldChar", "commentReference", "footnoteReference", "endnoteReference" -> Unit
                    "rPr", "pPr", "sectPr" -> Unit
                    else -> walk(child)
                }
            }
        }
        walk(p)
        return sb.toString()
    }

    /** Text from a single w:txbxContent (a text box / shape body). */
    private fun appendTextBox(tb: Element, sb: StringBuilder) {
        for (tp in tb.children().filter { localOf(it) == "p" }) {
            val t = docxParagraphText(tp)
            if (t.isNotBlank()) {
                if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                sb.append(t)
            }
        }
    }

    /** Text from every w:txbxContent nested inside [el] (DrawingML / VML text boxes). */
    private fun appendTextBoxesWithin(el: Element, sb: StringBuilder) {
        for (tb in descendantsByLocal(el, "txbxContent")) {
            appendTextBox(tb, sb)
        }
    }

    // ---------------------------------------------------------------------------------------
    // DOCX inline emphasis — bold / italic / strike preserved as Markdown markers
    // ---------------------------------------------------------------------------------------

    /** One styled run of a paragraph: its text plus the bold/italic/strike state. */
    private data class DocxRun(val text: String, val bold: Boolean, val italic: Boolean, val strike: Boolean)

    /** Reads a w:b / w:i / w:strike toggle from a run-properties element (present-and-not-off = on). */
    private fun docxRunFlag(rPr: Element?, name: String): Boolean {
        if (rPr == null) return false
        val el = rPr.children().firstOrNull { localOf(it) == name } ?: return false
        val v = el.attr("w:val").trim()
        return v.isEmpty() || v == "1" || v == "true" || v == "on"
    }

    /**
     * Paragraph text with inline emphasis preserved as Markdown markers (**bold**, *italic*,
     * ~~strike~~) so the block renderer shows the same bold/italic the Word document has. The
     * plain-text projection ([stripInlineMarkdown]) removes the markers again for search and
     * read-aloud, so indexing and TTS still see clean text.
     */
    private fun docxParagraphMarkdown(p: Element): String {
        val runs = ArrayList<DocxRun>()
        collectDocxRuns(p, runs)
        return joinDocxRunsMarkdown(runs)
    }

    private fun collectDocxRuns(el: Element, runs: MutableList<DocxRun>) {
        walkDocx(el, false, false, false, runs)
    }

    private fun walkDocx(node: Element, bold: Boolean, italic: Boolean, strike: Boolean, runs: MutableList<DocxRun>) {
        for (child in node.children()) {
            when (localOf(child)) {
                "r" -> {
                    val rPr = child.children().firstOrNull { localOf(it) == "rPr" }
                    walkDocxRun(
                        child,
                        bold || docxRunFlag(rPr, "b"),
                        italic || docxRunFlag(rPr, "i"),
                        strike || docxRunFlag(rPr, "strike") || docxRunFlag(rPr, "dstrike"),
                        runs,
                    )
                }
                "txbxContent" -> {
                    runs += DocxRun("\n", false, false, false)
                    walkDocx(child, false, false, false, runs)
                }
                "drawing", "pict", "object" -> {
                    for (tb in descendantsByLocal(child, "txbxContent")) {
                        runs += DocxRun("\n", false, false, false)
                        walkDocx(tb, false, false, false, runs)
                    }
                }
                "del", "delText", "instrText", "fldChar", "commentReference",
                "footnoteReference", "endnoteReference", "rPr", "pPr", "sectPr",
                "bookmarkStart", "bookmarkEnd",
                -> Unit
                else -> walkDocx(child, bold, italic, strike, runs)
            }
        }
    }

    private fun walkDocxRun(r: Element, bold: Boolean, italic: Boolean, strike: Boolean, runs: MutableList<DocxRun>) {
        for (rc in r.children()) {
            when (localOf(rc)) {
                "t" -> runs += DocxRun(rc.allText(), bold, italic, strike)
                "tab" -> runs += DocxRun("\t", bold, italic, strike)
                "br", "cr" -> runs += DocxRun("\n", bold, italic, strike)
                "noBreakHyphen" -> runs += DocxRun("-", bold, italic, strike)
                "txbxContent" -> {
                    runs += DocxRun("\n", false, false, false)
                    walkDocx(rc, false, false, false, runs)
                }
                "drawing", "pict", "object" -> {
                    for (tb in descendantsByLocal(rc, "txbxContent")) {
                        runs += DocxRun("\n", false, false, false)
                        walkDocx(tb, false, false, false, runs)
                    }
                }
                "rPr", "del", "delText", "instrText", "fldChar", "commentReference",
                "footnoteReference", "endnoteReference",
                -> Unit
                else -> walkDocx(rc, bold, italic, strike, runs)
            }
        }
    }

    /** Merges adjacent same-style runs, then wraps each in Markdown emphasis markers. */
    private fun joinDocxRunsMarkdown(runs: List<DocxRun>): String {
        val merged = ArrayList<DocxRun>()
        for (r in runs) {
            if (r.text.isEmpty()) continue
            val last = merged.lastOrNull()
            if (last != null && last.bold == r.bold && last.italic == r.italic && last.strike == r.strike) {
                merged[merged.lastIndex] = DocxRun(last.text + r.text, r.bold, r.italic, r.strike)
            } else {
                merged += r
            }
        }
        val sb = StringBuilder()
        for (r in merged) {
            val t = r.text
            if (t.isEmpty()) continue
            if (t.isBlank()) {
                sb.append(t)
                continue
            }
            var body = t
            if (r.strike) body = "~~$body~~"
            if (r.italic) body = "*$body*"
            if (r.bold) body = "**$body**"
            sb.append(body)
        }
        return sb.toString()
    }

    // ---------------------------------------------------------------------------------------
    // DOCX — structured blocks (headings, paragraphs, lists and real tables)
    // ---------------------------------------------------------------------------------------

    /**
     * Walks word/document.xml into the shared [MdBlock] model so the reader can render headings,
     * lists and genuine tables instead of a flat text dump. Tables keep their rows and columns;
     * the first row is treated as the header. Footnotes/endnotes are appended as sections.
     */
    fun extractDocxBlocks(bytes: ByteArray): List<MdBlock> {
        val entries = ZipBytes.readEntries(bytes, { name ->
            name == "word/document.xml" || name == "word/footnotes.xml" || name == "word/endnotes.xml"
        })
        val docData = entries["word/document.xml"]
            ?: throw ExtractionException("This DOCX file is missing word/document.xml — it may be damaged or not a Word document.")
        val doc = parseXml(decodeXml(docData))
        val body = firstByLocal(doc, "body") ?: doc.children().firstOrNull() ?: doc
        val blocks = ArrayList<MdBlock>()
        val listBuffer = ArrayList<String>()
        var listOrdered = false

        fun flushList() {
            if (listBuffer.isNotEmpty()) {
                blocks += MdBlock.ListBlock(listBuffer.toList(), ordered = listOrdered)
                listBuffer.clear()
            }
        }

        fun walkContainer(container: Element) {
            for (child in container.children()) {
                when (localOf(child)) {
                    "p" -> {
                        val text = docxParagraphMarkdown(child).trim()
                        val heading = docxHeadingLevel(child)
                        val listOrderedFlag = docxListOrdered(child)
                        when {
                            heading != null -> {
                                flushList()
                                if (text.isNotEmpty()) blocks += MdBlock.Heading(heading, text)
                            }
                            listOrderedFlag != null -> {
                                // Start a new list when the bullet/number kind changes.
                                if (listBuffer.isNotEmpty() && listOrderedFlag != listOrdered) flushList()
                                listOrdered = listOrderedFlag
                                // Numbered lists re-number themselves; drop a literal "1." / "2)"
                                // prefix the document may already carry so items aren't double-numbered.
                                val item = if (listOrderedFlag) text.replaceFirst(LeadingListNumber, "") else text
                                if (item.isNotEmpty()) listBuffer += item
                            }
                            text.isNotEmpty() -> {
                                flushList()
                                blocks += MdBlock.Paragraph(text)
                            }
                            else -> flushList()
                        }
                    }
                    "tbl" -> {
                        flushList()
                        docxTable(child)?.let { blocks += it }
                    }
                    "sdt" -> {
                        val content = child.children().firstOrNull { localOf(it) == "sdtContent" }
                        if (content != null) walkContainer(content)
                    }
                    "customXml", "ins" -> walkContainer(child)
                    "sectPr", "bookmarkStart", "bookmarkEnd" -> Unit
                    else -> Unit
                }
            }
        }

        walkContainer(body)
        flushList()

        for ((key, heading) in listOf("word/footnotes.xml" to "Footnotes", "word/endnotes.xml" to "Endnotes")) {
            val data = entries[key] ?: continue
            val part = parseXml(decodeXml(data))
            val notes = ArrayList<Pair<String, String>>()
            for (note in descendantsByLocal(part, "footnote") + descendantsByLocal(part, "endnote")) {
                val type = note.attr("w:type")
                if (type == "separator" || type == "continuationSeparator" || type == "continuationNotice") continue
                val text = StringBuilder()
                appendDocxBlocks(note, text)
                val clean = text.toString().trim()
                if (clean.isNotEmpty()) notes += note.attr("w:id").ifBlank { "?" } to clean
            }
            if (notes.isNotEmpty()) {
                blocks += MdBlock.Heading(2, heading)
                for ((id, text) in notes) blocks += MdBlock.Paragraph("[$id] $text")
            }
        }
        return blocks
    }

    /** A literal list number such as "1.", "2)" or "3]" followed by whitespace, at the start of an item. */
    private val LeadingListNumber = Regex("^\\s*\\d{1,4}[.)\\]]\\s+")

    private fun docxHeadingLevel(p: Element): Int? {
        val pPr = p.children().firstOrNull { localOf(it) == "pPr" } ?: return null
        val outline = pPr.children().firstOrNull { localOf(it) == "outlineLvl" }?.attr("w:val")?.toIntOrNull()
        if (outline != null && outline in 0..8) return outline + 1
        val style = pPr.children().firstOrNull { localOf(it) == "pStyle" }?.attr("w:val").orEmpty()
        if (style.isBlank()) return null
        Regex("(?i)heading\\s*(\\d)").find(style)?.let { m ->
            return (m.groupValues[1].toIntOrNull() ?: 1).coerceIn(1, 6)
        }
        return when (val lower = style.lowercase()) {
            "title" -> 1
            "subtitle" -> 2
            else -> if (lower.contains("heading") || lower.contains("head1") || lower.contains("chapter")) 1 else null
        }
    }

    /**
     * Classifies a paragraph as a list item. Returns null for ordinary paragraphs, false for a
     * bulleted item and true for a numbered item. Handles both explicit numbering ([w:numPr]) and
     * the common Word list paragraph styles (ListBullet / ListNumber and their numbered variants),
     * which is how most real-world documents mark up lists.
     *
     * Known limitation: [w:numPr] alone doesn't say bullet vs numbered — that lives in
     * word/numbering.xml, which isn't parsed — so direct numPr paragraphs are kept as items but
     * rendered as bullets. Style-based lists (the common case) are classified correctly.
     */
    private fun docxListOrdered(p: Element): Boolean? {
        val pPr = p.children().firstOrNull { localOf(it) == "pPr" } ?: return null
        if (pPr.children().any { localOf(it) == "numPr" }) return false
        val style = pPr.children().firstOrNull { localOf(it) == "pStyle" }?.attr("w:val").orEmpty().lowercase()
        if (style.isBlank()) return null
        return when {
            style.contains("listnumber") || style.contains("numbered") || style.contains("listnum") -> true
            style.contains("listbullet") || style.contains("bullet") || style.contains("listbullet") -> false
            else -> null
        }
    }

    /** Builds a table block; the first row becomes the header. Merged cells are read as-is. */
    private fun docxTable(tbl: Element): MdBlock? {
        val rows = ArrayList<List<String>>()
        for (tr in tbl.children().filter { localOf(it) == "tr" }) {
            val cells = tr.children().filter { localOf(it) == "tc" }.map { tc ->
                val cellText = StringBuilder()
                for (p in tc.children().filter { localOf(it) == "p" }) {
                    if (cellText.isNotEmpty()) cellText.append(' ')
                    cellText.append(docxParagraphMarkdown(p).replace('\n', ' ').trim())
                }
                cellText.toString().trim()
            }
            if (cells.isNotEmpty()) rows += cells
        }
        if (rows.isEmpty()) return null
        val colCount = rows.maxOf { it.size }
        val normalized = rows.map { row -> row + List(colCount - row.size) { "" } }
        return MdBlock.Table(normalized.first(), normalized.drop(1))
    }

    // ---------------------------------------------------------------------------------------
    // XLSX
    // ---------------------------------------------------------------------------------------

    fun extractXlsx(bytes: ByteArray): ExtractedText {
        val entries = ZipBytes.readEntries(bytes, { name ->
            name == "xl/workbook.xml" || name == "xl/_rels/workbook.xml.rels" ||
                name == "xl/sharedStrings.xml" ||
                (name.startsWith("xl/worksheets/") && name.endsWith(".xml"))
        }, maxEntryBytes = 40 * 1024 * 1024, maxTotalBytes = 160 * 1024 * 1024)
        val wbData = entries["xl/workbook.xml"]
            ?: throw ExtractionException("This XLSX workbook is missing xl/workbook.xml — it may be damaged or not an Excel workbook.")
        val wb = parseXml(decodeXml(wbData))
        val rels = HashMap<String, String>()
        entries["xl/_rels/workbook.xml.rels"]?.let { relData ->
            val relDoc = parseXml(decodeXml(relData))
            for (rel in descendantsByLocal(relDoc, "Relationship")) {
                val id = rel.attr("Id")
                val target = rel.attr("Target")
                if (id.isNotBlank() && target.isNotBlank()) rels[id] = target
            }
        }
        val sharedStrings = ArrayList<String>()
        entries["xl/sharedStrings.xml"]?.let { ssData ->
            val ss = parseXml(decodeXml(ssData))
            for (si in descendantsByLocal(ss, "si")) {
                sharedStrings += descendantsByLocal(si, "t").joinToString("") { it.allText() }
            }
        }

        data class SheetRef(val name: String, val path: String)

        val sheets = ArrayList<SheetRef>()
        for (sheet in descendantsByLocal(wb, "sheet")) {
            val name = sheet.attr("name").ifBlank { "Sheet ${sheets.size + 1}" }
            val rid = sheet.attributes().firstOrNull { it.key == "r:id" || it.key.endsWith(":id") }?.value.orEmpty()
            val target = rels[rid]
            val path = when {
                target.isNullOrBlank() -> ""
                target.startsWith("/") -> target.removePrefix("/")
                target.startsWith("xl/") -> target
                else -> "xl/" + target.removePrefix("./")
            }
            if (path.isNotEmpty()) sheets += SheetRef(name, path)
        }
        if (sheets.isEmpty()) {
            entries.keys.filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
                .sortedBy { Regex("(\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }
                .forEachIndexed { idx, path -> sheets += SheetRef("Sheet ${idx + 1}", path) }
        }
        if (sheets.isEmpty()) {
            throw ExtractionException("This XLSX workbook contains no worksheets.")
        }

        val out = StringBuilder()
        var usedSheets = 0
        for (sheet in sheets) {
            val data = entries[sheet.path] ?: continue
            val sheetDoc = parseXml(decodeXml(data))
            val sheetData = firstByLocal(sheetDoc, "sheetData") ?: continue
            var rowsWritten = 0
            val sheetText = StringBuilder()
            for (row in sheetData.children().filter { localOf(it) == "row" }) {
                val cells = sortedMapOf<Int, String>()
                var nextCol = 0
                for (c in row.children().filter { localOf(it) == "c" }) {
                    val ref = c.attr("r")
                    val col = if (ref.isNotEmpty()) columnIndex(ref) else nextCol
                    nextCol = col + 1
                    val value = xlsxCellValue(c, sharedStrings)
                    if (value.isNotEmpty()) cells[col] = value
                }
                if (cells.isEmpty()) continue
                val maxCol = cells.keys.max()
                val line = StringBuilder()
                for (col in 0..maxCol) {
                    if (col > 0) line.append('\t')
                    line.append(cells[col].orEmpty().replace('\n', ' ').replace('\t', ' '))
                }
                sheetText.append(line.toString().trimEnd('\t')).append('\n')
                rowsWritten++
                if (out.length + sheetText.length > TextSanitizer.MAX_CHARS + 512_000) break
            }
            if (rowsWritten == 0) continue
            usedSheets++
            if (out.isNotEmpty()) out.append('\n')
            out.append("## Sheet: ").append(sheet.name).append('\n').append(sheetText)
        }
        if (out.isBlank()) {
            throw ExtractionException("This XLSX workbook has no cell data to read.")
        }
        val (text, cut) = TextSanitizer.normalize(out.toString(), collapseSpaces = false)
        return ExtractedText(text, "XLSX · $usedSheets ${if (usedSheets == 1) "sheet" else "sheets"} · extracted text", cut)
    }

    private fun columnIndex(ref: String): Int {
        var col = 0
        var any = false
        for (ch in ref) {
            val upper = ch.uppercaseChar()
            if (upper in 'A'..'Z') {
                col = col * 26 + (upper - 'A' + 1)
                any = true
            } else break
        }
        return if (any) col - 1 else 0
    }

    private fun xlsxCellValue(c: Element, shared: List<String>): String {
        val type = c.attr("t")
        val v = c.children().firstOrNull { localOf(it) == "v" }?.text()?.trim().orEmpty()
        return when (type) {
            "s" -> v.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
            "inlineStr" -> {
                val isEl = c.children().firstOrNull { localOf(it) == "is" }
                isEl?.let { descendantsByLocal(it, "t").joinToString("") { t -> t.allText() } }.orEmpty()
            }
            "str" -> v
            "b" -> if (v == "1") "TRUE" else if (v == "0") "FALSE" else v
            "e" -> v
            "d" -> v
            else -> formatNumber(v)
        }
    }

    private fun formatNumber(raw: String): String {
        if (raw.isEmpty()) return ""
        val d = raw.toDoubleOrNull() ?: return raw
        if (d.isNaN() || d.isInfinite()) return raw
        return runCatching {
            val bd = BigDecimal(raw).stripTrailingZeros()
            if (bd.scale() <= 0) bd.toBigInteger().toString() else bd.toPlainString()
        }.getOrDefault(raw)
    }

    // ---------------------------------------------------------------------------------------
    // PPTX
    // ---------------------------------------------------------------------------------------

    fun extractPptx(bytes: ByteArray): ExtractedText {
        val entries = ZipBytes.readEntries(bytes, { name ->
            name == "ppt/presentation.xml" || name == "ppt/_rels/presentation.xml.rels" ||
                (name.startsWith("ppt/slides/") && name.endsWith(".xml") && !name.contains("_rels"))
        }, maxEntryBytes = 24 * 1024 * 1024, maxTotalBytes = 128 * 1024 * 1024)
        val presData = entries["ppt/presentation.xml"]
            ?: throw ExtractionException("This PPTX file is missing ppt/presentation.xml — it may be damaged or not a PowerPoint file.")
        val pres = parseXml(decodeXml(presData))
        val rels = HashMap<String, String>()
        entries["ppt/_rels/presentation.xml.rels"]?.let { relData ->
            val relDoc = parseXml(decodeXml(relData))
            for (rel in descendantsByLocal(relDoc, "Relationship")) {
                val id = rel.attr("Id")
                val target = rel.attr("Target")
                if (id.isNotBlank() && target.isNotBlank()) rels[id] = target
            }
        }
        val slidePaths = ArrayList<String>()
        for (sld in descendantsByLocal(pres, "sldId")) {
            val rid = sld.attributes().firstOrNull { it.key == "r:id" || it.key.endsWith(":id") }?.value.orEmpty()
            val target = rels[rid] ?: continue
            val path = when {
                target.startsWith("/") -> target.removePrefix("/")
                target.startsWith("ppt/") -> target
                else -> "ppt/" + target.removePrefix("./")
            }
            if (entries.containsKey(path)) slidePaths += path
        }
        if (slidePaths.isEmpty()) {
            entries.keys.filter { it.startsWith("ppt/slides/") && it.endsWith(".xml") }
                .sortedBy { Regex("(\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }
                .forEach { slidePaths += it }
        }
        if (slidePaths.isEmpty()) {
            throw ExtractionException("This PPTX file contains no slides InkDark could read.")
        }
        val out = StringBuilder()
        var slidesRead = 0
        slidePaths.forEachIndexed { index, path ->
            val data = entries[path] ?: return@forEachIndexed
            val slide = parseXml(decodeXml(data))
            val slideText = extractPptxSlideText(slide)
            if (slideText.isBlank()) return@forEachIndexed
            slidesRead++
            if (out.isNotEmpty()) out.append("\n\n")
            out.append("## Slide ").append(index + 1).append('\n').append(slideText.trim())
        }
        if (out.isBlank()) {
            throw ExtractionException("This PPTX presentation contains no readable text on its slides.")
        }
        val (text, cut) = TextSanitizer.normalize(out.toString())
        return ExtractedText(text, "PPTX · ${slidePaths.size} ${if (slidePaths.size == 1) "slide" else "slides"} · extracted text", cut)
    }

    private fun extractPptxSlideText(slide: Document): String {
        val lines = ArrayList<String>()
        for (el in slide.getAllElements()) {
            when (localOf(el)) {
                "sp" -> {
                    val paras = ArrayList<String>()
                    for (p in descendantsByLocal(el, "p")) {
                        val text = pptxParagraphText(p)
                        if (text.isNotBlank()) paras += text
                    }
                    if (paras.isNotEmpty()) {
                        lines += paras.joinToString("\n")
                    }
                }
                "tbl" -> {
                    for (row in descendantsByLocal(el, "tr")) {
                        val cells = descendantsByLocal(row, "tc").map { cell ->
                            descendantsByLocal(cell, "p").joinToString(" ") { p -> pptxParagraphText(p).trim() }.trim()
                        }
                        if (cells.any { it.isNotEmpty() }) lines += cells.joinToString(" | ")
                    }
                }
                else -> Unit
            }
        }
        return lines.joinToString("\n")
    }

    private fun pptxParagraphText(p: Element): String {
        val sb = StringBuilder()
        fun walk(el: Element) {
            for (child in el.children()) {
                when (localOf(child)) {
                    "t" -> sb.append(child.allText())
                    "br" -> sb.append('\n')
                    "tab" -> sb.append('\t')
                    "pPr", "rPr", "endParaRPr" -> Unit
                    else -> walk(child)
                }
            }
        }
        walk(p)
        return sb.toString().trimEnd()
    }

    // ---------------------------------------------------------------------------------------
    // ODT
    // ---------------------------------------------------------------------------------------

    fun extractOdt(bytes: ByteArray): ExtractedText {
        val entries = ZipBytes.readEntries(bytes, { name -> name == "content.xml" || name == "styles.xml" }, maxEntryBytes = 40 * 1024 * 1024)
        val content = entries["content.xml"]
            ?: throw ExtractionException("This ODT file is missing content.xml — it may be damaged or not an OpenDocument text file.")
        val doc = parseXml(decodeXml(content))
        val sb = StringBuilder()
        val root = doc.children().firstOrNull() ?: doc
        walkOdt(root, sb)
        val (text, cut) = TextSanitizer.normalize(sb.toString())
        if (text.isBlank()) {
            throw ExtractionException("This ODT document contains no readable text.")
        }
        return ExtractedText(text, "ODT · extracted text", cut)
    }

    private fun walkOdt(el: Element, out: StringBuilder) {
        val local = localOf(el)
        when (local) {
            "h", "p" -> {
                // Skip paragraphs nested directly under list items? No: lists are made of text:p, keep them.
                out.append(odtInlineText(el)).append('\n')
                return
            }
            "table-row" -> {
                val cells = el.children().filter { localOf(it) == "table-cell" || localOf(it) == "covered-table-cell" }.map { cell ->
                    val cellOut = StringBuilder()
                    walkOdt(cell, cellOut)
                    cellOut.toString().trim().replace('\n', ' ')
                }
                out.append(cells.joinToString(" | ")).append('\n')
                return
            }
        }
        for (child in el.children()) walkOdt(child, out)
    }

    private fun odtInlineText(el: Element): String {
        val sb = StringBuilder()
        fun walk(node: Element) {
            for (child in node.childNodes()) {
                when (child) {
                    is TextNode -> sb.append(child.wholeText)
                    is Element -> when (localOf(child)) {
                        "s" -> {
                            val count = child.attr("text:c").ifBlank { child.attr("c") }.toIntOrNull()?.coerceIn(1, 200) ?: 1
                            repeat(count) { sb.append(' ') }
                        }
                        "tab" -> sb.append('\t')
                        "line-break" -> sb.append('\n')
                        "space" -> sb.append(' ')
                        "note", "annotation", "comment" -> Unit
                        else -> walk(child)
                    }
                }
            }
        }
        walk(el)
        return sb.toString()
    }

    // ---------------------------------------------------------------------------------------
    // ODT — structured blocks (headings, paragraphs, lists and real tables)
    // ---------------------------------------------------------------------------------------

    /** Walks ODT content.xml into [MdBlock]s so headings, lists and tables render properly. */
    fun extractOdtBlocks(bytes: ByteArray): List<MdBlock> {
        val entries = ZipBytes.readEntries(bytes, { name -> name == "content.xml" })
        val content = entries["content.xml"]
            ?: throw ExtractionException("This ODT file is missing content.xml — it may be damaged or not an OpenDocument text file.")
        val doc = parseXml(decodeXml(content))
        val root = doc.children().firstOrNull() ?: doc
        val textRoot = descendantsByLocal(root, "text").firstOrNull() ?: root
        val blocks = ArrayList<MdBlock>()
        walkOdtBlocks(textRoot, blocks)
        return blocks
    }

    private fun walkOdtBlocks(el: Element, out: MutableList<MdBlock>) {
        for (child in el.children()) {
            when (localOf(child)) {
                "h" -> {
                    val text = odtInlineText(child).trim()
                    if (text.isNotEmpty()) {
                        val level = (child.attr("text:outline-level").ifBlank { child.attr("outline-level") })
                            .toIntOrNull()?.coerceIn(1, 6) ?: 1
                        out += MdBlock.Heading(level, text)
                    }
                }
                "p" -> {
                    val text = odtInlineText(child).trim()
                    if (text.isNotEmpty()) out += MdBlock.Paragraph(text)
                }
                "list" -> {
                    val items = ArrayList<String>()
                    collectOdtListItems(child, items)
                    if (items.isNotEmpty()) out += MdBlock.ListBlock(items, ordered = false)
                }
                "table" -> odtTable(child)?.let { out += it }
                "sequence", "binary-data" -> walkOdtBlocks(child, out)
                else -> if (child.children().isNotEmpty()) walkOdtBlocks(child, out)
            }
        }
    }

    private fun collectOdtListItems(listEl: Element, out: MutableList<String>) {
        for (item in listEl.children().filter { localOf(it) == "list-item" }) {
            val sb = StringBuilder()
            for (p in item.children().filter { localOf(it) == "p" }) {
                val t = odtInlineText(p).trim()
                if (t.isNotEmpty()) {
                    if (sb.isNotEmpty()) sb.append(' ')
                    sb.append(t)
                }
            }
            val text = sb.toString().trim()
            if (text.isNotEmpty()) out += text
        }
    }

    private fun odtTable(tableEl: Element): MdBlock? {
        val rows = ArrayList<List<String>>()
        fun collectRows(el: Element) {
            for (c in el.children()) {
                when (localOf(c)) {
                    "table-row" -> {
                        val cells = c.children()
                            .filter { localOf(it) == "table-cell" || localOf(it) == "covered-table-cell" }
                            .map { cell ->
                                val cellOut = StringBuilder()
                                walkOdtCellText(cell, cellOut)
                                cellOut.toString().trim().replace('\n', ' ')
                            }
                        if (cells.isNotEmpty()) rows += cells
                    }
                    "table-row-group", "table-body", "table-header" -> collectRows(c)
                    else -> Unit
                }
            }
        }
        collectRows(tableEl)
        if (rows.isEmpty()) return null
        val colCount = rows.maxOf { it.size }
        val normalized = rows.map { row -> row + List(colCount - row.size) { "" } }
        return MdBlock.Table(normalized.first(), normalized.drop(1))
    }

    private fun walkOdtCellText(el: Element, out: StringBuilder) {
        when (localOf(el)) {
            "p", "h" -> {
                out.append(odtInlineText(el))
                out.append(' ')
            }
            "list" -> {
                val items = ArrayList<String>()
                collectOdtListItems(el, items)
                out.append(items.joinToString(" "))
            }
            "table" -> out.append("(nested table) ")
            else -> for (c in el.children()) walkOdtCellText(c, out)
        }
    }

    // ---------------------------------------------------------------------------------------
    // RTF
    // ---------------------------------------------------------------------------------------

    fun extractRtf(bytes: ByteArray): ExtractedText {
        val src = String(bytes, Charsets.ISO_8859_1)
        if (!src.startsWith("{\\rtf")) throw ExtractionException("This doesn't look like a valid RTF document.")
        val out = StringBuilder()
        var i = 0
        val len = src.length
        var skipGroup = false
        var ucSkip = 1
        var pendingSkip = 0
        var codepage = 1252
        var charset: Charset = Charset.forName("windows-1252")
        val hexBytes = java.io.ByteArrayOutputStream()
        val groupStack = ArrayDeque<Pair<Boolean, Int>>()

        fun flushHex() {
            if (hexBytes.size() == 0) return
            val decoded = String(hexBytes.toByteArray(), charset)
            hexBytes.reset()
            if (!skipGroup) out.append(decoded)
        }

        fun appendText(text: String) {
            flushHex()
            if (skipGroup) return
            var s = text
            if (pendingSkip > 0) {
                val cut = minOf(pendingSkip, s.length)
                s = s.substring(cut)
                pendingSkip -= cut
            }
            if (s.isNotEmpty()) out.append(s)
        }

        val destinationWords = setOf(
            "fonttbl", "colortbl", "stylesheet", "info", "pict", "object", "header", "footer",
            "headerl", "headerr", "footerl", "footerr", "footnote", "xmlnstbl", "themedata",
            "colorschememapping", "datastore", "latentstyles", "listtable", "listoverridetable",
            "rsidtbl", "generator", "filetbl", "revtbl", "pgdsctbl", "upr", "ud", "nonshppict",
            "mmathPr", "fldinst", "listtext", "pntext", "listpicture", "bkmkstart", "bkmkend",
            "xe", "tc", "tcn", "atrfname", "fchars", "lchars", "pntxta", "pntxtb",
        )

        while (i < len) {
            val ch = src[i++]
            when (ch) {
                '{' -> {
                    groupStack.addLast(skipGroup to ucSkip)
                    // A group that begins with \* is an ignorable destination.
                    if (i < len && src[i] == '\\' && i + 1 < len && src[i + 1] == '*') {
                        skipGroup = true
                        i += 2
                    }
                }
                '}' -> {
                    flushHex()
                    val prev = groupStack.removeLastOrNull()
                    if (prev != null) {
                        skipGroup = prev.first
                        ucSkip = prev.second
                    }
                    pendingSkip = 0
                }
                '\r', '\n' -> Unit
                '\\' -> {
                    if (i >= len) break
                    val next = src[i++]
                    when {
                        next == '*' -> skipGroup = true
                        next == '\'' -> {
                            if (i + 1 < len) {
                                val hex = src.substring(i, i + 2)
                                i += 2
                                val b = hex.toIntOrNull(16)
                                if (b != null) {
                                    if (pendingSkip > 0) pendingSkip--
                                    else if (!skipGroup) hexBytes.write(b)
                                }
                            }
                        }
                        next == '\\' || next == '{' || next == '}' -> appendText(next.toString())
                        next == '~' -> appendText("\u00A0")
                        next == '_' -> appendText("\u2011")
                        next == '-' -> Unit
                        next == '\r' || next == '\n' -> Unit
                        next.isLetter() -> {
                            val start = i - 1
                            while (i < len && src[i].isLetter()) i++
                            val word = src.substring(start, i)
                            var sign = 1
                            if (i < len && src[i] == '-') { sign = -1; i++ }
                            val numStart = i
                            while (i < len && src[i].isDigit()) i++
                            val param = if (i > numStart) src.substring(numStart, i).toIntOrNull()?.times(sign) else null
                            if (i < len && src[i] == ' ') i++ // control-word delimiter
                            when (word) {
                                in destinationWords -> { skipGroup = true; flushHex() }
                                "ansicpg" -> {
                                    codepage = param ?: 1252
                                    // 65001/65000 are UTF-8 — "windows-65001" is not a real
                                    // charset name, so the old code silently fell back to 1252
                                    // and mojibake'd every \'xx UTF-8 byte escape.
                                    charset = if (codepage == 65001 || codepage == 65000) Charsets.UTF_8
                                    else runCatching { Charset.forName("windows-$codepage") }
                                        .getOrElse { Charset.forName("windows-1252") }
                                }
                                "uc" -> ucSkip = (param ?: 1).coerceIn(0, 10)
                                "u" -> {
                                    val n = param ?: 0
                                    val code = if (n < 0) n + 65536 else n
                                    appendText(code.toChar().toString())
                                    pendingSkip = ucSkip
                                }
                                "par", "line", "sect", "row" -> appendText("\n")
                                "page" -> appendText("\n\n")
                                "tab", "cell" -> appendText("\t")
                                "emdash" -> appendText("\u2014")
                                "endash" -> appendText("\u2013")
                                "lquote" -> appendText("\u2018")
                                "rquote" -> appendText("\u2019")
                                "ldblquote" -> appendText("\u201C")
                                "rdblquote" -> appendText("\u201D")
                                "bullet" -> appendText("\u2022")
                                "emspace", "enspace", "qmspace" -> appendText(" ")
                                "bin" -> {
                                    val n = param ?: 0
                                    if (n > 0) i = (i + n).coerceAtMost(len)
                                }
                                else -> Unit
                            }
                        }
                        else -> Unit
                    }
                }
                else -> {
                    if (pendingSkip > 0) {
                        pendingSkip--
                    } else {
                        appendText(ch.toString())
                    }
                }
            }
        }
        flushHex()
        val (text, cut) = TextSanitizer.normalize(out.toString())
        if (text.isBlank()) throw ExtractionException("This RTF document contains no readable text.")
        return ExtractedText(text, "RTF · extracted text", cut)
    }
}
