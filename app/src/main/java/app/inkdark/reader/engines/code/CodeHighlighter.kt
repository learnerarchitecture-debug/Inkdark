package app.inkdark.reader.engines.code

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

data class SyntaxPalette(
    val keyword: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val type: Color,
    val punctuation: Color,
    val key: Color,
)

/**
 * Lightweight, dependency-free syntax highlighter. Pure Kotlin, runs on-device,
 * colours per line and carries block-comment state across lines.
 */
object CodeHighlighter {

    private val BUILTIN_TYPES = setOf(
        "String", "Int", "Integer", "Long", "Boolean", "Float", "Double", "Char", "Byte", "Short",
        "Any", "Unit", "Void", "List", "Map", "Set", "Array", "Object", "Number", "StringBuilder",
        "Exception", "Vec", "Option", "Result", "usize", "i32", "i64", "u32", "u64", "f32", "f64",
        "uint", "uint8_t", "int32_t", "int64_t", "size_t", "string", "vector",
    )

    fun highlight(
        lines: List<String>,
        language: CodeLanguage?,
        palette: SyntaxPalette,
        maxLines: Int = 6000,
    ): List<AnnotatedString> {
        if (language == null) return lines.map { AnnotatedString(it) }
        return when (language.name) {
            "XML", "HTML" -> highlightMarkup(lines, palette, maxLines)
            "JSON" -> lines.mapIndexed { idx, l ->
                if (idx < maxLines) highlightJsonLine(l, palette) else AnnotatedString(l)
            }
            else -> highlightCode(lines, language, palette, maxLines)
        }
    }

    fun highlightJsonLine(line: String, p: SyntaxPalette): AnnotatedString = buildAnnotatedString {
        val n = line.length
        var i = 0
        while (i < n) {
            val c = line[i]
            when {
                c == '"' -> {
                    var j = i + 1
                    while (j < n) {
                        val ch = line[j]
                        if (ch == '\\') { j += 2; continue }
                        if (ch == '"') { j++; break }
                        j++
                    }
                    val end = minOf(j, n)
                    var k = end
                    while (k < n && line[k].isWhitespace()) k++
                    val isKey = k < n && line[k] == ':'
                    withStyle(SpanStyle(color = if (isKey) p.key else p.string)) {
                        append(line.substring(i, end))
                    }
                    i = end
                }
                c == '-' || c.isDigit() -> {
                    var j = i + 1
                    while (j < n && (line[j].isDigit() || line[j] in ".eE+_")) j++
                    withStyle(SpanStyle(color = p.number)) { append(line.substring(i, j)) }
                    i = j
                }
                c.isLetter() -> {
                    var j = i
                    while (j < n && (line[j].isLetterOrDigit() || line[j] == '_')) j++
                    val word = line.substring(i, j)
                    val isKw = word == "true" || word == "false" || word == "null"
                    withStyle(SpanStyle(color = if (isKw) p.keyword else p.string)) { append(word) }
                    i = j
                }
                c in "{}[],:" -> {
                    withStyle(SpanStyle(color = p.punctuation)) { append(c) }
                    i++
                }
                else -> {
                    append(c)
                    i++
                }
            }
        }
    }

    private fun highlightMarkup(lines: List<String>, p: SyntaxPalette, maxLines: Int): List<AnnotatedString> {
        var inComment = false
        var inCdata = false
        val out = ArrayList<AnnotatedString>(lines.size)
        val commentSpan = SpanStyle(color = p.comment, fontStyle = FontStyle.Italic)

        for ((idx, line) in lines.withIndex()) {
            if (idx >= maxLines) {
                out.add(AnnotatedString(line))
                continue
            }
            val b = AnnotatedString.Builder()
            val n = line.length
            var i = 0
            while (i < n) {
                if (inComment) {
                    val end = line.indexOf("-->", i)
                    if (end < 0) {
                        b.withStyle(commentSpan) { append(line.substring(i)) }
                        i = n
                    } else {
                        b.withStyle(commentSpan) { append(line.substring(i, end + 3)) }
                        i = end + 3
                        inComment = false
                    }
                    continue
                }
                if (inCdata) {
                    val end = line.indexOf("]]>", i)
                    if (end < 0) {
                        b.withStyle(SpanStyle(color = p.string)) { append(line.substring(i)) }
                        i = n
                    } else {
                        b.withStyle(SpanStyle(color = p.string)) { append(line.substring(i, end + 3)) }
                        i = end + 3
                        inCdata = false
                    }
                    continue
                }
                val c = line[i]
                when {
                    line.startsWith("<!--", i) -> {
                        inComment = true
                        b.withStyle(commentSpan) { append("<!--") }
                        i += 4
                    }
                    line.startsWith("<![CDATA[", i) -> {
                        inCdata = true
                        b.withStyle(SpanStyle(color = p.string)) { append("<![CDATA[") }
                        i += 9
                    }
                    c == '<' -> {
                        var j = i + 1
                        val prefix = StringBuilder("<")
                        if (j < n && (line[j] == '/' || line[j] == '?' || line[j] == '!')) {
                            prefix.append(line[j])
                            j++
                        }
                        b.withStyle(SpanStyle(color = p.punctuation)) { append(prefix.toString()) }
                        val nameStart = j
                        while (j < n && (line[j].isLetterOrDigit() || line[j] in "_:-.")) j++
                        if (j > nameStart) {
                            b.withStyle(SpanStyle(color = p.keyword, fontWeight = FontWeight.SemiBold)) {
                                append(line.substring(nameStart, j))
                            }
                        }
                        while (j < n) {
                            val ch = line[j]
                            when {
                                ch == '>' -> {
                                    b.withStyle(SpanStyle(color = p.punctuation)) { append('>') }
                                    j++
                                    break
                                }
                                ch == '/' && j + 1 < n && line[j + 1] == '>' -> {
                                    b.withStyle(SpanStyle(color = p.punctuation)) { append("/>") }
                                    j += 2
                                    break
                                }
                                ch == '"' || ch == '\'' -> {
                                    var k = j + 1
                                    while (k < n && line[k] != ch) k++
                                    if (k < n) k++
                                    b.withStyle(SpanStyle(color = p.string)) { append(line.substring(j, minOf(k, n))) }
                                    j = minOf(k, n)
                                }
                                ch == '=' -> {
                                    b.withStyle(SpanStyle(color = p.punctuation)) { append('=') }
                                    j++
                                }
                                ch.isWhitespace() -> {
                                    b.append(ch)
                                    j++
                                }
                                else -> {
                                    val s = j
                                    while (j < n && !line[j].isWhitespace() && line[j] !in "=/>\"'") j++
                                    if (j == s) {
                                        b.append(line[j])
                                        j++
                                    } else {
                                        b.withStyle(SpanStyle(color = p.type)) { append(line.substring(s, j)) }
                                    }
                                }
                            }
                        }
                        i = j
                    }
                    c == '&' -> {
                        val semi = line.indexOf(';', i + 1)
                        if (semi in (i + 2)..(i + 10)) {
                            b.withStyle(SpanStyle(color = p.number)) { append(line.substring(i, semi + 1)) }
                            i = semi + 1
                        } else {
                            b.append(c)
                            i++
                        }
                    }
                    else -> {
                        val nextLt = line.indexOf('<', i).let { if (it < 0) n else it }
                        val nextAmp = line.indexOf('&', i).let { if (it < 0) n else it }
                        val end = minOf(nextLt, nextAmp).let { if (it <= i) i + 1 else it }
                        b.append(line.substring(i, end))
                        i = end
                    }
                }
            }
            out.add(b.toAnnotatedString())
        }
        return out
    }

    private fun highlightCode(
        lines: List<String>,
        lang: CodeLanguage,
        p: SyntaxPalette,
        maxLines: Int,
    ): List<AnnotatedString> {
        val out = ArrayList<AnnotatedString>(lines.size)
        var inBlock = false
        val kwSet = if (lang.caseInsensitive) lang.keywords.map { it.lowercase() }.toSet() else lang.keywords
        val blockStart = lang.blockComment?.first
        val blockEnd = lang.blockComment?.second
        val lineComments = lang.lineComments.sortedByDescending { it.length }
        val isCLike = lang.name == "C" || lang.name == "C++" || lang.name == "C#"
        val commentSpan = SpanStyle(color = p.comment, fontStyle = FontStyle.Italic)

        for ((idx, line) in lines.withIndex()) {
            if (idx >= maxLines) {
                out.add(AnnotatedString(line))
                continue
            }
            val b = AnnotatedString.Builder()
            val plain = StringBuilder()
            fun flushPlain() {
                if (plain.isNotEmpty()) {
                    b.append(plain.toString())
                    plain.clear()
                }
            }
            fun styled(text: String, style: SpanStyle) {
                if (text.isEmpty()) return
                flushPlain()
                b.withStyle(style) { append(text) }
            }

            val n = line.length
            var i = 0
            while (i < n) {
                if (inBlock) {
                    val closer = blockEnd
                    val end = if (closer != null) line.indexOf(closer, i) else -1
                    if (closer == null || end < 0) {
                        styled(line.substring(i), commentSpan)
                        i = n
                    } else {
                        styled(line.substring(i, end + closer.length), commentSpan)
                        i = end + closer.length
                        inBlock = false
                    }
                    continue
                }
                val c = line[i]
                val lc = lineComments.firstOrNull { line.startsWith(it, i) }
                if (lc != null) {
                    styled(line.substring(i), commentSpan)
                    i = n
                    break
                }
                if (blockStart != null && line.startsWith(blockStart, i)) {
                    styled(blockStart, commentSpan)
                    i += blockStart.length
                    inBlock = true
                    continue
                }
                if (isCLike && c == '#' && line.substring(0, i).isBlank()) {
                    styled(line.substring(i), SpanStyle(color = p.type))
                    i = n
                    break
                }
                if (c in lang.stringQuotes) {
                    var j = i + 1
                    while (j < n) {
                        val ch = line[j]
                        if (ch == '\\') {
                            j += 2
                            continue
                        }
                        if (ch == c) {
                            j++
                            break
                        }
                        j++
                    }
                    val end = minOf(j, n)
                    styled(line.substring(i, end), SpanStyle(color = p.string))
                    i = end
                    continue
                }
                if (c.isDigit() || (c == '.' && i + 1 < n && line[i + 1].isDigit())) {
                    var j = i + 1
                    var last = c
                    while (j < n) {
                        val ch = line[j]
                        if (ch.isLetterOrDigit() || ch == '_' || ch == '.') {
                            last = ch
                            j++
                            continue
                        }
                        if ((ch == '+' || ch == '-') && (last == 'e' || last == 'E')) {
                            last = ch
                            j++
                            continue
                        }
                        break
                    }
                    styled(line.substring(i, j), SpanStyle(color = p.number))
                    i = j
                    continue
                }
                if (c == '@' && i + 1 < n && (line[i + 1].isLetter() || line[i + 1] == '_')) {
                    var j = i + 1
                    while (j < n && (line[j].isLetterOrDigit() || line[j] == '_')) j++
                    styled(line.substring(i, j), SpanStyle(color = p.type))
                    i = j
                    continue
                }
                if (c.isLetter() || c == '_' || c == '$') {
                    var j = i + 1
                    while (j < n && (line[j].isLetterOrDigit() || line[j] == '_' || line[j] == '$')) j++
                    val word = line.substring(i, j)
                    val key = if (lang.caseInsensitive) word.lowercase() else word
                    when {
                        key in kwSet -> styled(word, SpanStyle(color = p.keyword, fontWeight = FontWeight.Medium))
                        word in BUILTIN_TYPES -> styled(word, SpanStyle(color = p.type))
                        else -> plain.append(word)
                    }
                    i = j
                    continue
                }
                if (c in "{}[]()") {
                    styled(c.toString(), SpanStyle(color = p.punctuation))
                } else {
                    plain.append(c)
                }
                i++
            }
            flushPlain()
            out.add(b.toAnnotatedString())
        }
        return out
    }
}
