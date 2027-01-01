package app.inkdark.reader.engines.text

/**
 * A parsed search query for the in-book find UI.
 *
 * @param raw the query exactly as the user typed it (may still contain /flags syntax).
 * @param regex true when the user asked for regular-expression mode.
 * @param pattern compiled regex, or null for plain literal mode (and for invalid regexes).
 * @param error non-null when the query could not be compiled; [pattern] is then null.
 */
data class SearchQuery(val raw: String, val regex: Boolean, val pattern: Regex?, val error: String?)

/**
 * Parses user search input into a [SearchQuery].
 *
 * Plain mode (regex = false) keeps [SearchQuery.pattern] null and matching is a literal,
 * case-configurable contains. Two regex escape hatches are honored even in plain mode:
 * a raw query of the form `/pattern/flags` (with an unescaped closing slash) is compiled
 * as a regex, and in regex mode a trailing `/i` or `/I` suffix toggles case-insensitivity.
 * Flags i, g, m and s are understood; g is accepted but matching always remains find-all,
 * because the reader highlights every occurrence.
 */
object SearchQueryParser {

    private const val MAX_PATTERN_LENGTH = 2000

    fun parse(raw: String, regex: Boolean): SearchQuery {
        if (regex) {
            // Trailing "/i" or "/I" suffix toggles case-insensitive mode.
            var body = raw
            var options = emptySet<RegexOption>()
            val m = TRAILING_I_FLAG.find(raw)
            if (m != null) {
                body = m.groupValues[1]
                options = options + RegexOption.IGNORE_CASE
            }
            if (body.isEmpty()) {
                return SearchQuery(raw, regex, null, "Empty regular expression")
            }
            return compile(raw, body, options)
        }

        // Explicit "/pattern/flags" syntax is accepted even in plain mode.
        if (raw.startsWith("/")) {
            val closing = findUnescapedSlash(raw, 1)
            if (closing > 0) {
                val body = raw.substring(1, closing)
                val flags = raw.substring(closing + 1)
                if (body.isEmpty()) {
                    return SearchQuery(raw, true, null, "Empty regular expression")
                }
                val options = parseFlags(flags)
                if (options == null) {
                    // The tail isn't valid flags — this is almost certainly a literal string
                    // that happens to contain slashes (e.g. the path /usr/bin in a log file).
                    // Fall back to a literal search instead of erroring with no matches.
                    return SearchQuery(raw, false, null, null)
                }
                return compile(raw, body, options)
            }
        }

        // Plain literal search.
        return SearchQuery(raw, false, null, null)
    }

    private fun compile(raw: String, body: String, options: Set<RegexOption>): SearchQuery {
        if (body.length > MAX_PATTERN_LENGTH) {
            return SearchQuery(raw, true, null, "Pattern too long (max $MAX_PATTERN_LENGTH characters)")
        }
        val pattern = try {
            Regex(body, options)
        } catch (e: Exception) {
            null
        }
        if (pattern == null) {
            return SearchQuery(raw, true, null, "Invalid regular expression")
        }
        return SearchQuery(raw, true, pattern, null)
    }

    /** Parses "i", "ig", ... into regex options, or null when a flag is unknown. */
    private fun parseFlags(flags: String): Set<RegexOption>? {
        if (flags.isEmpty()) return emptySet()
        var options = emptySet<RegexOption>()
        for (c in flags) {
            options = when (c) {
                'i', 'I' -> options + RegexOption.IGNORE_CASE
                'g', 'G' -> options // accepted; matching always finds all occurrences
                'm', 'M' -> options + RegexOption.MULTILINE
                's', 'S' -> options + RegexOption.DOT_MATCHES_ALL
                else -> return null
            }
        }
        return options
    }

    /**
     * Index of the first '/' at or after [from] that is not escaped, or -1. Escaping depends on
     * the backslashes IMMEDIATELY BEFORE a slash, so the scan runs forward and tracks their
     * parity (the old backward scan counted backslashes to the right, which mis-read cases
     * like `/a\/` as having a closing delimiter).
     */
    private fun findUnescapedSlash(s: String, from: Int): Int {
        var backslashes = 0
        for (i in from until s.length) {
            when (s[i]) {
                '\\' -> backslashes++
                '/' -> if (backslashes % 2 == 0) return i
                else -> backslashes = 0
            }
        }
        return -1
    }

    private val TRAILING_I_FLAG = Regex("^(.*)/[iI]$")
}

/**
 * True when [text] contains this query. Literal mode honors [ignoreCase]; regex mode uses
 * the flags the pattern was compiled with (a trailing /i already toggled case-insensitivity),
 * so [ignoreCase] is only consulted for patterns compiled without the i flag being irrelevant
 * here. Blank queries never match.
 */
fun SearchQuery.matches(text: String, ignoreCase: Boolean = true): Boolean {
    if (raw.isBlank()) return false
    val p = pattern ?: return text.contains(raw, ignoreCase = ignoreCase)
    return p.containsMatchIn(text)
}

/**
 * All non-overlapping match ranges of this query in [text], ascending. Blank queries and
 * query errors yield an empty list. Zero-length regex matches are skipped and scanning
 * advances past them, so pathological patterns cannot loop forever.
 */
fun SearchQuery.findRanges(text: String, ignoreCase: Boolean = true): List<IntRange> {
    if (raw.isBlank() || error != null) return emptyList()
    val p = pattern
    if (p == null) {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<IntRange>()
        var idx = 0
        while (idx <= text.length - raw.length) {
            val found = text.indexOf(raw, idx, ignoreCase = ignoreCase)
            if (found < 0) break
            out.add(found until (found + raw.length))
            idx = found + raw.length
        }
        return out
    }
    val out = ArrayList<IntRange>()
    var start = 0
    while (start <= text.length && out.size < 5000) {
        val m = p.find(text, start) ?: break
        val range = m.range
        if (range.isEmpty()) {
            // Skip zero-length matches but advance, e.g. pattern "a*" on "aaa".
            start = range.first + 1
            continue
        }
        out.add(range)
        start = range.last + 1
    }
    return out
}

/** Indexes of [lines] that match this query, up to [max] results. */
fun SearchQuery.findLineMatches(lines: List<String>, ignoreCase: Boolean = true, max: Int = 5000): List<Int> {
    if (raw.isBlank() || error != null) return emptyList()
    val out = ArrayList<Int>()
    for (i in lines.indices) {
        if (matches(lines[i], ignoreCase)) {
            out.add(i)
            if (out.size >= max) break
        }
    }
    return out
}