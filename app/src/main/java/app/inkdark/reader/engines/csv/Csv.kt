package app.inkdark.reader.engines.csv

data class CsvData(
    val delimiter: Char,
    val rows: List<List<String>>,
    val truncated: Boolean,
)

/** RFC 4180-style CSV/TSV parser with delimiter auto-detection and quote handling. */
object CsvParser {

    const val MAX_ROWS = 5000

    private val CANDIDATES = charArrayOf(',', ';', '\t', '|')

    fun detectDelimiter(text: String, fileName: String? = null): Char {
        if (fileName != null && fileName.lowercase().endsWith(".tsv")) return '\t'
        val sample = text.lineSequence().filter { it.isNotBlank() }.take(5).toList()
        if (sample.isEmpty()) return ','
        var best = ','
        var bestScore = -1
        for (cand in CANDIDATES) {
            val counts = sample.map { countOutsideQuotes(it, cand) }
            val total = counts.sum()
            if (total == 0) continue
            val consistent = if (counts[0] > 0 && counts.all { it == counts[0] }) 10_000 else 0
            val score = consistent + total * 10
            if (score > bestScore) {
                bestScore = score
                best = cand
            }
        }
        return best
    }

    fun parse(text: String, delimiter: Char): CsvData {
        val rows = ArrayList<List<String>>()
        var truncated = false
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val n = text.length

        while (i < n) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < n && text[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    }
                    inQuotes = false
                    i++
                } else {
                    field.append(c)
                    i++
                }
            } else {
                when (c) {
                    '"' -> {
                        if (field.isEmpty()) inQuotes = true else field.append(c)
                        i++
                    }
                    delimiter -> {
                        row.add(field.toString())
                        field.setLength(0)
                        i++
                    }
                    '\n', '\r' -> {
                        row.add(field.toString())
                        field.setLength(0)
                        rows.add(row)
                        row = ArrayList()
                        i++
                        if (c == '\r' && i < n && text[i] == '\n') i++
                        if (rows.size >= MAX_ROWS) {
                            truncated = true
                            break
                        }
                    }
                    else -> {
                        field.append(c)
                        i++
                    }
                }
            }
        }
        if (!truncated && (field.isNotEmpty() || row.isNotEmpty())) {
            row.add(field.toString())
            rows.add(row)
        }
        val cleaned = rows.filter { r -> r.any { it.isNotEmpty() } }
        return CsvData(delimiter, cleaned, truncated)
    }

    private fun countOutsideQuotes(line: String, ch: Char): Int {
        var inQuotes = false
        var count = 0
        for (c in line) {
            if (c == '"') inQuotes = !inQuotes
            else if (c == ch && !inQuotes) count++
        }
        return count
    }

    fun delimiterLabel(delimiter: Char): String = when (delimiter) {
        '\t' -> "TAB"
        ',' -> "comma"
        ';' -> "semicolon"
        '|' -> "pipe"
        else -> "'$delimiter'"
    }
}
