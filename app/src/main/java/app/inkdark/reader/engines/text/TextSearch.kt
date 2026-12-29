package app.inkdark.reader.engines.text

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle

fun findRanges(text: String, query: String, ignoreCase: Boolean = true): List<IntRange> {
    if (query.isEmpty() || text.isEmpty()) return emptyList()
    val out = ArrayList<IntRange>()
    var idx = 0
    val step = maxOf(1, query.length)
    while (idx <= text.length - query.length) {
        val found = text.indexOf(query, idx, ignoreCase = ignoreCase)
        if (found < 0) break
        out.add(found until (found + query.length))
        idx = found + step
    }
    return out
}

fun findLineMatches(lines: List<String>, query: String, max: Int = 5000): List<Int> {
    if (query.isEmpty()) return emptyList()
    val out = ArrayList<Int>()
    for (i in lines.indices) {
        if (lines[i].contains(query, ignoreCase = true)) {
            out.add(i)
            if (out.size >= max) break
        }
    }
    return out
}

fun AnnotatedString.highlightQuery(query: String, bg: Color, fg: Color? = null): AnnotatedString {
    if (query.isEmpty()) return this
    val ranges = findRanges(text, query)
    if (ranges.isEmpty()) return this
    val b = AnnotatedString.Builder(this)
    val style = SpanStyle(background = bg, color = fg ?: Color.Unspecified)
    for (r in ranges) {
        val start = r.first.coerceIn(0, text.length)
        val end = (r.last + 1).coerceIn(0, text.length)
        if (end > start) b.addStyle(style, start, end)
    }
    return b.toAnnotatedString()
}

fun String.highlightQuery(query: String, bg: Color, fg: Color? = null): AnnotatedString =
    AnnotatedString(this).highlightQuery(query, bg, fg)
