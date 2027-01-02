package app.inkdark.reader.engines.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle

/**
 * Block model shared by the Markdown renderer and the HTML reader-mode extractor,
 * so both formats get the exact same reading surface.
 */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class CodeBlock(val lang: String?, val code: String) : MdBlock
    data class ListBlock(val items: List<String>, val ordered: Boolean = false, val start: Int = 1) : MdBlock
    data class TaskList(val items: List<Pair<Boolean, String>>) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data object Rule : MdBlock
}

object MdParser {

    private val HEADING = Regex("^(#{1,6})\\s+(.*?)\\s*#*\\s*$")
    private val HR = Regex("^\\s{0,3}([-*_])(\\s*\\1){2,}\\s*$")
    private val LIST = Regex("^(\\s{0,3})([-*+]|(\\d{1,9})[.)])\\s+(.*)$")
    private val TASK = Regex("^\\[([ xX])]\\s+(.*)$")
    private val TABLE_SEP = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)+\\|?\\s*$")
    private val SETEXT_H1 = Regex("^=+$")
    private val SETEXT_H2 = Regex("^-+$")

    fun parse(text: String): List<MdBlock> {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val out = ArrayList<MdBlock>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                i++
                continue
            }

            val fence = fenceMarker(trimmed)
            if (fence != null) {
                val lang = trimmed.removePrefix(fence).trim().takeIf { it.isNotEmpty() }
                val code = ArrayList<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith(fence)) {
                    code.add(lines[i])
                    i++
                }
                if (i < lines.size) i++
                out.add(MdBlock.CodeBlock(lang, code.joinToString("\n")))
                continue
            }

            val heading = HEADING.matchEntire(trimmed)
            if (heading != null) {
                out.add(MdBlock.Heading(heading.groupValues[1].length, heading.groupValues[2].trim()))
                i++
                continue
            }

            // Setext heading: text line followed by === or ---
            if (i + 1 < lines.size) {
                val next = lines[i + 1].trim()
                if (SETEXT_H1.matches(next)) {
                    out.add(MdBlock.Heading(1, trimmed))
                    i += 2
                    continue
                }
                if (SETEXT_H2.matches(next)) {
                    out.add(MdBlock.Heading(2, trimmed))
                    i += 2
                    continue
                }
            }

            if (HR.matches(trimmed)) {
                out.add(MdBlock.Rule)
                i++
                continue
            }

            if (trimmed.contains('|') && i + 1 < lines.size && TABLE_SEP.matches(lines[i + 1])) {
                val headers = splitTableRow(trimmed)
                val rows = ArrayList<List<String>>()
                i += 2
                while (i < lines.size && lines[i].contains('|') && lines[i].trim().isNotEmpty()) {
                    rows.add(splitTableRow(lines[i].trim()))
                    i++
                }
                out.add(MdBlock.Table(headers, rows))
                continue
            }

            if (trimmed.startsWith(">")) {
                val quote = ArrayList<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quote.add(lines[i].trim().removePrefix(">").trimStart())
                    i++
                }
                out.add(MdBlock.Quote(quote.joinToString("\n").trim()))
                continue
            }

            val listFirst = LIST.matchEntire(line)
            if (listFirst != null) {
                val ordered = listFirst.groupValues[3].isNotEmpty()
                val start = if (ordered) listFirst.groupValues[3].toIntOrNull() ?: 1 else 1
                val items = ArrayList<String>()
                var j = i
                while (j < lines.size) {
                    val m = LIST.matchEntire(lines[j]) ?: break
                    items.add(m.groupValues[4].trim())
                    j++
                }
                i = j
                val tasks = items.map { TASK.matchEntire(it) }
                if (items.isNotEmpty() && tasks.all { it != null }) {
                    out.add(MdBlock.TaskList(tasks.map { (it!!.groupValues[1] != " ") to it.groupValues[2].trim() }))
                } else {
                    out.add(MdBlock.ListBlock(items, ordered, start))
                }
                continue
            }

            // Paragraph
            val para = StringBuilder()
            var j = i
            while (j < lines.size) {
                val l = lines[j]
                if (l.trim().isEmpty()) break
                if (j > i && isBlockStart(lines, j)) break
                if (para.isNotEmpty()) {
                    if (lines[j - 1].endsWith("  ")) para.append('\n') else para.append(' ')
                }
                para.append(l.trim())
                j++
            }
            out.add(MdBlock.Paragraph(para.toString().trim()))
            i = j
        }
        return out
    }

    private fun fenceMarker(trimmed: String): String? = when {
        trimmed.startsWith("```") -> "```"
        trimmed.startsWith("~~~") -> "~~~"
        else -> null
    }

    private fun isBlockStart(lines: List<String>, idx: Int): Boolean {
        val t = lines[idx].trim()
        if (fenceMarker(t) != null) return true
        if (HEADING.matches(t)) return true
        if (HR.matches(t)) return true
        if (t.startsWith(">")) return true
        if (LIST.matchEntire(lines[idx]) != null) return true
        if (t.contains('|') && idx + 1 < lines.size && TABLE_SEP.matches(lines[idx + 1])) return true
        return false
    }

    private fun splitTableRow(row: String): List<String> {
        var r = row.trim()
        if (r.startsWith("|")) r = r.substring(1)
        if (r.endsWith("|")) r = r.dropLast(1)
        val sentinel = '\u0001'
        r = r.replace("\\|", sentinel.toString())
        return r.split('|').map { it.replace(sentinel, '|').trim() }
    }
}

/**
 * Plain-text projection of inline markdown. Links/images collapse to their label; emphasis and
 * code spans are removed by running the SAME parser the renderer uses, so what search, TTS and
 * word counts see matches what is displayed. (A blind character-strip used to eat intra-word
 * underscores and asterisks — `word_count`, `a*b` — which the renderer shows literally, making
 * those visible strings unsearchable.)
 */
fun stripInlineMarkdown(s: String): String = s
    .replace(Regex("!\\[([^]]*)]\\([^)]*\\)"), "$1")
    .replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "$1")
    .let { InlineMarkdownParser.plainText(InlineMarkdownParser.parse(it)) }

/** Plain-text projection used for TTS, word counts and search across rendered blocks. */
fun blocksToPlainText(blocks: List<MdBlock>): String = buildString {
    for (b in blocks) {
        when (b) {
            is MdBlock.Heading -> appendLine(stripInlineMarkdown(b.text))
            is MdBlock.Paragraph -> appendLine(stripInlineMarkdown(b.text))
            is MdBlock.CodeBlock -> appendLine(b.code)
            is MdBlock.ListBlock -> b.items.forEachIndexed { idx, it ->
                appendLine((if (b.ordered) "${b.start + idx}. " else "• ") + stripInlineMarkdown(it))
            }
            is MdBlock.TaskList -> b.items.forEach { (done, text) ->
                appendLine((if (done) "[x] " else "[ ] ") + stripInlineMarkdown(text))
            }
            is MdBlock.Quote -> appendLine(stripInlineMarkdown(b.text))
            is MdBlock.Table -> {
                appendLine(b.headers.joinToString(" | ") { stripInlineMarkdown(it) })
                b.rows.forEach { row -> appendLine(row.joinToString(" | ") { stripInlineMarkdown(it) }) }
            }
            MdBlock.Rule -> Unit
        }
        appendLine()
    }
}.trim()

fun blocksWordCount(blocks: List<MdBlock>): Int =
    blocksToPlainText(blocks).split(Regex("\\s+")).count { it.isNotBlank() }

/**
 * Re-serializes rendered blocks back to Markdown source. Used by "Export article" so a reader-mode
 * HTML/Word document can be saved as portable Markdown without losing structure.
 */
fun blocksToMarkdown(blocks: List<MdBlock>): String = buildString {
    for (b in blocks) {
        when (b) {
            is MdBlock.Heading -> append("#".repeat(b.level.coerceIn(1, 6))).append(' ').appendLine(b.text)
            is MdBlock.Paragraph -> appendLine(b.text)
            is MdBlock.CodeBlock -> {
                appendLine("```" + b.lang.orEmpty())
                appendLine(b.code.trimEnd())
                appendLine("```")
            }
            is MdBlock.ListBlock -> b.items.forEachIndexed { idx, item ->
                appendLine((if (b.ordered) "${b.start + idx}. " else "- ") + item)
            }
            is MdBlock.TaskList -> b.items.forEach { (done, text) ->
                appendLine("- [${if (done) "x" else " "}] $text")
            }
            is MdBlock.Quote -> appendLine(b.text.lines().joinToString("\n") { "> $it" })
            is MdBlock.Table -> {
                appendLine("| " + b.headers.joinToString(" | ") + " |")
                appendLine("|" + b.headers.joinToString("|") { " --- " } + "|")
                b.rows.forEach { row -> appendLine("| " + row.joinToString(" | ") + " |") }
            }
            MdBlock.Rule -> appendLine("---")
        }
        appendLine()
    }
}.trim() + "\n"

/**
 * Renders inline Markdown (bold, italic, strikethrough, code spans, links, images, escapes)
 * into an [AnnotatedString]. Links are styled but not tappable: InkDark never opens document links.
 */
fun inlineMarkdown(
    text: String,
    baseColor: Color,
    linkColor: Color,
    codeColor: Color,
    codeBg: Color,
    mono: FontFamily = FontFamily.Monospace,
): AnnotatedString = buildAnnotatedString {
    var bold = false
    var italic = false
    var strike = false
    val buf = StringBuilder()
    val n = text.length

    fun emit(s: String) {
        if (s.isEmpty()) return
        withStyle(
            SpanStyle(
                color = baseColor,
                fontWeight = if (bold) FontWeight.Bold else null,
                fontStyle = if (italic) FontStyle.Italic else null,
                textDecoration = if (strike) TextDecoration.LineThrough else null,
            )
        ) { append(s) }
    }

    fun flush() {
        if (buf.isNotEmpty()) {
            emit(buf.toString())
            buf.clear()
        }
    }

    fun isWordChar(c: Char) = c.isLetterOrDigit()

    var i = 0
    while (i < n) {
        val c = text[i]
        when {
            c == '\\' && i + 1 < n -> {
                buf.append(text[i + 1]); i += 2
            }
            c == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i) {
                    flush()
                    val code = text.substring(i + 1, end).ifEmpty { " " }
                    withStyle(SpanStyle(color = codeColor, background = codeBg, fontFamily = mono)) { append(code) }
                    i = end + 1
                } else {
                    buf.append(c); i++
                }
            }
            text.startsWith("**", i) || text.startsWith("__", i) -> {
                val marker = text.substring(i, i + 2)
                // The closing marker has no later marker to pair with, so also accept it while bold is active.
                if (bold || text.indexOf(marker, i + 2) >= 0) {
                    flush(); bold = !bold; i += 2
                } else {
                    buf.append(marker); i += 2
                }
            }
            text.startsWith("~~", i) -> {
                if (strike || text.indexOf("~~", i + 2) >= 0) {
                    flush(); strike = !strike; i += 2
                } else {
                    buf.append("~~"); i += 2
                }
            }
            c == '*' || c == '_' -> {
                val prevOk = c != '_' || i == 0 || !isWordChar(text[i - 1])
                val prevNotSpace = i > 0 && !text[i - 1].isWhitespace()
                val nextOk = i + 1 < n && !text[i + 1].isWhitespace()
                val nextNotWord = i + 1 >= n || !isWordChar(text[i + 1])
                val isDouble = text.startsWith(c.toString() + c, i)
                when {
                    // Closing marker of an emphasis span that is currently open. An underscore
                    // followed by a word character keeps being literal (snake_case inside emphasis).
                    !isDouble && italic && prevNotSpace && (c == '*' || nextNotWord) -> {
                        flush(); italic = false; i++
                    }
                    !isDouble && prevOk && nextOk && text.indexOf(c, i + 1) >= 0 -> {
                        flush(); italic = true; i++
                    }
                    else -> {
                        buf.append(c); i++
                    }
                }
            }
            c == '[' || (c == '!' && i + 1 < n && text[i + 1] == '[') -> {
                val isImage = c == '!'
                val open = if (isImage) i + 1 else i
                val closeBracket = text.indexOf(']', open + 1)
                if (closeBracket > 0 && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 2)
                    if (closeParen > 0) {
                        flush()
                        val label = text.substring(open + 1, closeBracket)
                        if (isImage) {
                            withStyle(SpanStyle(color = baseColor.copy(alpha = 0.65f), fontStyle = FontStyle.Italic)) {
                                append("image: " + label.ifEmpty { "untitled" })
                            }
                        } else {
                            withStyle(
                                SpanStyle(
                                    color = linkColor,
                                    textDecoration = TextDecoration.Underline,
                                    fontWeight = if (bold) FontWeight.Bold else null,
                                )
                            ) { append(label.ifEmpty { text.substring(closeBracket + 2, closeParen) }) }
                        }
                        i = closeParen + 1
                    } else {
                        buf.append(c); i++
                    }
                } else {
                    buf.append(c); i++
                }
            }
            else -> {
                buf.append(c); i++
            }
        }
    }
    flush()
}
