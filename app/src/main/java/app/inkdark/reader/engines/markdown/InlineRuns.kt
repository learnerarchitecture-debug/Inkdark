package app.inkdark.reader.engines.markdown

/** One inline span of text with its emphasis state, produced by [InlineMarkdownParser]. */
data class InlineRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strike: Boolean = false,
    val code: Boolean = false,
)

/**
 * Minimal Markdown inline parser that turns `**bold**`, `*italic*`, `__bold__`, `_italic_`,
 * `~~strike~~` and `` `code` `` into a flat list of [InlineRun]s. Used by the print renderer to
 * draw emphasis without pulling in Compose. The state machine mirrors the reader's
 * `inlineMarkdown`; unclosed markers fall back to literal text and every branch advances the
 * cursor, so pathological input can't loop.
 */
object InlineMarkdownParser {

    fun parse(text: String): List<InlineRun> {
        val runs = ArrayList<InlineRun>()
        if (text.isEmpty()) return runs
        var bold = false
        var italic = false
        var strike = false
        val buf = StringBuilder()

        fun flush() {
            if (buf.isNotEmpty()) {
                runs += InlineRun(buf.toString(), bold, italic, strike)
                buf.setLength(0)
            }
        }

        fun isWordChar(c: Char) = c.isLetterOrDigit()

        var i = 0
        val n = text.length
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
                        val inner = text.substring(i + 1, end).ifEmpty { " " }
                        runs += InlineRun(inner, bold, italic, strike, code = true)
                        i = end + 1
                    } else {
                        buf.append(c); i++
                    }
                }
                text.startsWith("**", i) || text.startsWith("__", i) -> {
                    val marker = text.substring(i, i + 2)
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
                        !isDouble && italic && prevNotSpace && (c == '*' || nextNotWord) -> {
                            flush(); italic = false; i++
                        }
                        !isDouble && prevOk && nextOk && text.indexOf(c, i + 1) >= 0 -> {
                            flush(); italic = true; i++
                        }
                        else -> { buf.append(c); i++ }
                    }
                }
                else -> { buf.append(c); i++ }
            }
        }
        flush()
        return runs.filter { it.text.isNotEmpty() }
    }

    /** Concatenated plain text of [runs] (markers removed). */
    fun plainText(runs: List<InlineRun>): String = buildString { runs.forEach { append(it.text) } }
}