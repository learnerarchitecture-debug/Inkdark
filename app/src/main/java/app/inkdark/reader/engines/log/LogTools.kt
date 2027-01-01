package app.inkdark.reader.engines.log

import java.util.GregorianCalendar

/** A timestamp recognized inside a log line. */
data class LogTimestamp(val line: Int, val label: String, val sortKey: Long)

/**
 * Offline log-file helpers for the log viewer: timestamp harvesting, level detection,
 * level filtering, tail selection and epoch extraction for jump-to-time. All functions are
 * pure and line-index based; no Android APIs.
 */
object LogTools {

    /**
     * Matches a timestamp within the first 40 characters of a line:
     * ISO 8601 (`2024-01-02T03:04:05`, with optional fraction and zone),
     * `yyyy-MM-dd HH:mm:ss`, bare `HH:mm:ss`, and 13-digit epoch millis.
     * Group 1 is the datetime form; groups 2 and 3 are the time-only and epoch alternatives.
     */
    val TIMESTAMP: Regex = Regex(
        "^.{0,40}?" +
            "(?:(\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,9})?(?:Z|[+-]\\d{2}:?\\d{2})?))" +
            "|(?:(\\d{2}:\\d{2}:\\d{2}))" +
            "|(?:(\\d{13}))"
    )

    private val DATE_TIME_RE = Regex("^(\\d{4})-(\\d{2})-(\\d{2})[T ](\\d{2}):(\\d{2}):(\\d{2})")
    private val TIME_ONLY_RE = Regex("^(\\d{2}):(\\d{2}):(\\d{2})$")

    /** First timestamp of each line, up to [max] results, in line order. */
    fun timestamps(lines: List<String>, max: Int = 500): List<LogTimestamp> {
        val out = ArrayList<LogTimestamp>()
        if (max <= 0) return out
        for ((idx, line) in lines.withIndex()) {
            val m = TIMESTAMP.find(line) ?: continue
            // The lazy prefix means the match value may include leading text; take the
            // timestamp group only.
            val ts = m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } }
            val sortKey = sortKeyOf(ts) ?: continue
            out.add(LogTimestamp(idx, ts, sortKey))
            if (out.size >= max) break
        }
        return out
    }

    /**
     * Best-effort log level of a line: ERROR (also FATAL/SEVERE and logcat-style `E/` or
     * `[E]`), WARN (`W/`, `[W]`), INFO (`I/`, `[I]`), DEBUG (`D/`, `[D]`) or TRACE.
     * Null when no level marker is present.
     */
    fun levelOf(line: String): String? {
        if (ERROR_RE.containsMatchIn(line)) return "ERROR"
        if (WARN_RE.containsMatchIn(line)) return "WARN"
        if (INFO_RE.containsMatchIn(line)) return "INFO"
        if (DEBUG_RE.containsMatchIn(line)) return "DEBUG"
        if (TRACE_RE.containsMatchIn(line)) return "TRACE"
        return null
    }

    /**
     * Indexes of lines whose [levelOf] is contained in [levels]. An empty [levels] set means
     * "all lines". Lines without a detectable level are only included in the empty-set case.
     */
    fun filterLevels(lines: List<String>, levels: Set<String>): List<Int> {
        if (levels.isEmpty()) return lines.indices.toList()
        val wanted = levels.map { it.uppercase() }.toSet()
        val out = ArrayList<Int>()
        for ((idx, line) in lines.withIndex()) {
            val level = levelOf(line) ?: continue
            if (level in wanted) out.add(idx)
        }
        return out
    }

    /**
     * Indexes (ascending) of the last [maxLines] non-blank lines, at most 5000 of them.
     * A non-positive [maxLines] yields an empty list.
     */
    fun tail(lines: List<String>, maxLines: Int): List<Int> {
        val limit = maxLines.coerceAtMost(5000)
        if (limit <= 0) return emptyList()
        val out = ArrayList<Int>(limit)
        var idx = lines.size - 1
        while (idx >= 0 && out.size < limit) {
            if (lines[idx].isNotBlank()) out.add(idx)
            idx--
        }
        out.reverse()
        return out
    }

    /**
     * Epoch millis of the first timestamp recognized in [line], for sorting and jump-to-time.
     * Date-less `HH:mm:ss` stamps are keyed as millis-since-local-midnight so they still order
     * correctly against each other. Null when the line carries no timestamp.
     */
    fun parseEpoch(line: String): Long? {
        val m = TIMESTAMP.find(line) ?: return null
        val ts = m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } }
        return sortKeyOf(ts)
    }

    /** Converts a matched timestamp string into epoch millis (or time-of-day millis). */
    private fun sortKeyOf(ts: String): Long? {
        if (ts.length == 13 && ts.all { it.isDigit() }) return ts.toLong()
        // matchAt (not matchEntire): trailing zone offsets and fractions are ignored.
        DATE_TIME_RE.matchAt(ts, 0)?.let { m ->
            val cal = GregorianCalendar()
            cal.clear()
            cal.isLenient = false
            return runCatching {
                cal.set(
                    m.groupValues[1].toInt(),
                    m.groupValues[2].toInt() - 1,
                    m.groupValues[3].toInt(),
                    m.groupValues[4].toInt(),
                    m.groupValues[5].toInt(),
                    m.groupValues[6].toInt(),
                )
                cal.timeInMillis
            }.getOrNull()
        }
        TIME_ONLY_RE.matchEntire(ts)?.let { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            val s = m.groupValues[3].toInt()
            if (h > 23 || min > 59 || s > 59) return null
            return ((h * 60L + min) * 60L + s) * 1000L
        }
        return null
    }

    private val ERROR_RE = Regex(
        """\b(?:FATAL|SEVERE|ERROR)\b|(?<![A-Za-z0-9_])(?:E|\[E\])/|\[E\]""",
        RegexOption.IGNORE_CASE
    )
    private val WARN_RE = Regex(
        """\b(?:WARN|WARNING)\b|(?<![A-Za-z0-9_])(?:W|\[W\])/|\[W\]""",
        RegexOption.IGNORE_CASE
    )
    private val INFO_RE = Regex(
        """\bINFO\b|(?<![A-Za-z0-9_])(?:I|\[I\])/|\[I\]""",
        RegexOption.IGNORE_CASE
    )
    private val DEBUG_RE = Regex(
        """\bDEBUG\b|(?<![A-Za-z0-9_])(?:D|\[D\])/|\[D\]""",
        RegexOption.IGNORE_CASE
    )
    private val TRACE_RE = Regex("""\bTRACE\b""", RegexOption.IGNORE_CASE)
}