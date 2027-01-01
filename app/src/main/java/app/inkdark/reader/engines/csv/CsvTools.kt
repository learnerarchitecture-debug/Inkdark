package app.inkdark.reader.engines.csv

/** One sorted/filtered output unit for [CsvTools]. */
object CsvTools {

    // ---- sorting ----

    data class SortSpec(val column: Int, val ascending: Boolean, val numeric: Boolean)

    /**
     * Sorts the body rows (header kept in place when [hasHeader]) by [SortSpec.column].
     * The sort is stable. Numeric mode parses cells with the locale-independent
     * [String.toDouble] (no thousands separators); when every non-blank cell in the column
     * parses, blanks sort last and numbers compare numerically, otherwise the column falls
     * back to plain string comparison with blanks last.
     */
    fun sort(data: CsvData, spec: SortSpec, hasHeader: Boolean): CsvData {
        if (data.rows.isEmpty()) return data
        val bodyStart = if (hasHeader) 1 else 0
        if (data.rows.size <= bodyStart) return data

        val header = if (hasHeader) listOf(data.rows[0]) else emptyList()
        val body = data.rows.subList(bodyStart, data.rows.size)

        val numericValues = ArrayList<Double?>(body.size)
        if (spec.numeric) {
            var allNumeric = true
            for (row in body) {
                val cell = cellOf(row, spec.column)
                val parsed = if (cell.isBlank()) null else cell.trim().toDoubleOrNull()
                if (cell.isNotBlank() && parsed == null) allNumeric = false
                numericValues.add(parsed)
            }
            if (!allNumeric) {
                // Mixed content: fall back to string comparison, blanks still last.
                return sortStrings(header, body, spec, data.delimiter, data.truncated)
            }
        }

        val indexed = body.withIndex().toMutableList()
        indexed.sortWith(Comparator { x, y ->
            val aCell = cellOf(x.value, spec.column)
            val bCell = cellOf(y.value, spec.column)
            val aBlank = aCell.isBlank()
            val bBlank = bCell.isBlank()
            // Blank cells always sink to the bottom, in both directions.
            if (aBlank && bBlank) return@Comparator 0
            if (aBlank) return@Comparator 1
            if (bBlank) return@Comparator -1
            val cmp: Int
            if (spec.numeric) {
                val a = numericValues[x.index]?.let { it } ?: Double.NaN
                val b = numericValues[y.index]?.let { it } ?: Double.NaN
                cmp = if (a == b) 0 else if (a < b) -1 else 1
            } else {
                cmp = aCell.compareTo(bCell)
            }
            if (cmp == 0) 0 else if (spec.ascending) cmp else -cmp
        })
        // sortWith is stable; equal keys keep their original relative order.
        val sortedBody = indexed.map { it.value }
        return CsvData(data.delimiter, header + sortedBody, data.truncated)
    }

    private fun sortStrings(
        header: List<List<String>>,
        body: List<List<String>>,
        spec: SortSpec,
        delimiter: Char,
        truncated: Boolean,
    ): CsvData {
        val indexed = body.withIndex().toMutableList()
        indexed.sortWith(Comparator { x, y ->
            val a = cellOf(x.value, spec.column)
            val b = cellOf(y.value, spec.column)
            val aBlank = a.isBlank()
            val bBlank = b.isBlank()
            if (aBlank && bBlank) return@Comparator 0
            if (aBlank) return@Comparator 1
            if (bBlank) return@Comparator -1
            val cmp = a.compareTo(b)
            if (cmp == 0) 0 else if (spec.ascending) cmp else -cmp
        })
        return CsvData(delimiter, header + indexed.map { it.value }, truncated)
    }

    // ---- filtering ----

    data class FilterSpec(val query: String, val column: Int? = null, val regex: Boolean = false)

    /**
     * Keeps rows whose selected cell (or, when [FilterSpec.column] is null, any cell)
     * contains [FilterSpec.query], case-insensitively, or matches it as a regex when
     * [FilterSpec.regex] is set. An empty query returns [data] unchanged. An invalid regex
     * also returns [data] unchanged rather than throwing, so the viewer never crashes on
     * half-typed patterns. The header row is always preserved.
     */
    fun filter(data: CsvData, spec: FilterSpec, hasHeader: Boolean): CsvData {
        if (spec.query.isEmpty()) return data
        val bodyStart = if (hasHeader) 1 else 0
        if (data.rows.size <= bodyStart) return data

        val header = if (hasHeader) listOf(data.rows[0]) else emptyList()
        val body = data.rows.subList(bodyStart, data.rows.size)

        val matcher: (String) -> Boolean = if (spec.regex) {
            val pattern = runCatching { Regex(spec.query, setOf(RegexOption.IGNORE_CASE)) }.getOrNull()
                ?: return data
            { text -> pattern.containsMatchIn(text) }
        } else {
            { text -> text.contains(spec.query, ignoreCase = true) }
        }

        val kept = ArrayList<List<String>>(body.size)
        for (row in body) {
            val cells: List<String> = if (spec.column != null) {
                listOf(cellOf(row, spec.column))
            } else {
                row
            }
            if (cells.any { matcher(it) }) kept.add(row)
        }
        return CsvData(data.delimiter, header + kept, data.truncated)
    }

    // ---- column statistics ----

    data class ColumnStats(
        val column: Int,
        val name: String?,
        val count: Int,
        val numericCount: Int,
        val min: Double?,
        val max: Double?,
        val sum: Double?,
        val average: Double?,
        val distinct: Int,
        val blank: Int,
        val longest: Int,
    )

    /** Summarizes one column of the body (or the whole table when [hasHeader] is false). */
    fun columnStats(data: CsvData, column: Int, hasHeader: Boolean): ColumnStats {
        val bodyStart = if (hasHeader) 1 else 0
        val name = if (hasHeader && data.rows.isNotEmpty()) cellOf(data.rows[0], column).ifBlank { null } else null
        if (data.rows.size <= bodyStart) {
            return ColumnStats(column, name, 0, 0, null, null, null, null, 0, 0, 0)
        }
        val body = data.rows.subList(bodyStart, data.rows.size)
        var numericCount = 0
        var min: Double? = null
        var max: Double? = null
        var sum = 0.0
        var blank = 0
        var longest = 0
        val distinctValues = HashSet<String>()
        for (row in body) {
            val cell = cellOf(row, column)
            if (cell.length > longest) longest = cell.length
            if (cell.isBlank()) {
                blank++
            } else {
                distinctValues.add(cell)
                val parsed = cell.trim().toDoubleOrNull()
                if (parsed != null) {
                    numericCount++
                    sum += parsed
                    if (min == null || parsed < min) min = parsed
                    if (max == null || parsed > max) max = parsed
                }
            }
        }
        val count = body.size
        return ColumnStats(
            column = column,
            name = name,
            count = count,
            numericCount = numericCount,
            min = min,
            max = max,
            sum = if (numericCount > 0) sum else null,
            average = if (numericCount > 0) sum / numericCount else null,
            distinct = distinctValues.size,
            blank = blank,
            longest = longest,
        )
    }

    // ---- text projections ----

    /** Joins one row into a CSV line, quoting fields that contain the delimiter or quotes. */
    fun rowToText(row: List<String>, delimiter: Char): String =
        row.joinToString(delimiter.toString()) { field ->
            val needsQuotes = field.contains(delimiter) || field.contains('"') ||
                field.contains('\n') || field.contains('\r')
            if (needsQuotes) "\"" + field.replace("\"", "\"\"") + "\"" else field
        }

    /**
     * Projects one column as text: the header cell first when [hasHeader], then every body
     * cell, one per line, each rendered with [rowToText] quoting rules.
     */
    fun columnToText(data: CsvData, column: Int, hasHeader: Boolean, delimiter: Char): String {
        val bodyStart = if (hasHeader) 1 else 0
        val lines = ArrayList<String>(data.rows.size)
        if (hasHeader && data.rows.isNotEmpty()) {
            lines.add(rowToText(listOf(cellOf(data.rows[0], column)), delimiter))
        }
        if (data.rows.size > bodyStart) {
            for (row in data.rows.subList(bodyStart, data.rows.size)) {
                lines.add(rowToText(listOf(cellOf(row, column)), delimiter))
            }
        }
        return lines.joinToString("\n")
    }

    /**
     * The cell at [row]/[column], or null when out of range. When [hasHeader] is true,
     * row 0 is the header row; otherwise rows index the body directly.
     */
    fun cellAt(data: CsvData, row: Int, column: Int, hasHeader: Boolean): String? {
        if (row < 0 || column < 0 || row >= data.rows.size) return null
        return cellOf(data.rows[row], column)
    }

    private fun cellOf(row: List<String>, column: Int): String =
        if (column in row.indices) row[column] else ""
}