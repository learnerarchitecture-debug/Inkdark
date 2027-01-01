package app.inkdark.reader.engines.csv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvToolsTest {

    private fun data(rows: List<List<String>>) = CsvData(',', rows, truncated = false)

    private val table = data(
        listOf(
            listOf("name", "age", "city"),
            listOf("carol", "30", "Rome"),
            listOf("alice", "9", "Oslo"),
            listOf("", "42", ""),
            listOf("bob", "", "Oslo"),
            listOf("dave", "7", "Lima"),
        )
    )

    @Test
    fun `sort keeps the header in place`() {
        val sorted = CsvTools.sort(table, CsvTools.SortSpec(0, ascending = true, numeric = false), hasHeader = true)
        assertEquals(listOf("name", "age", "city"), sorted.rows[0])
        assertEquals(6, sorted.rows.size)
    }

    @Test
    fun `string sort is ascending and stable`() {
        val rows = listOf(
            listOf("b", "2"),
            listOf("a", "1"),
            listOf("b", "1"),
        )
        val sorted = CsvTools.sort(data(rows), CsvTools.SortSpec(0, true, false), hasHeader = false)
        // The two "b" rows keep their original relative order (stable).
        assertEquals(listOf(listOf("a", "1"), listOf("b", "2"), listOf("b", "1")), sorted.rows)
    }

    @Test
    fun `numeric sort compares by value not string`() {
        val sorted = CsvTools.sort(table, CsvTools.SortSpec(1, ascending = true, numeric = true), hasHeader = true)
        val ages = sorted.rows.drop(1).map { it[1] }
        // 7, 9, 30, 42 numerically; blank last.
        assertEquals(listOf("7", "9", "30", "42", ""), ages)
    }

    @Test
    fun `numeric sort falls back to strings when mixed`() {
        val rows = listOf(listOf("10"), listOf("abc"), listOf("9"))
        val sorted = CsvTools.sort(data(rows), CsvTools.SortSpec(0, true, true), hasHeader = false)
        assertEquals(listOf("10", "9", "abc"), sorted.rows.map { it[0] })
    }

    @Test
    fun `descending sort still sinks blanks`() {
        val sorted = CsvTools.sort(table, CsvTools.SortSpec(1, ascending = false, numeric = true), hasHeader = true)
        val ages = sorted.rows.drop(1).map { it[1] }
        assertEquals(listOf("42", "30", "9", "7", ""), ages)
    }

    @Test
    fun `sort without header treats every row as body`() {
        val rows = listOf(listOf("2"), listOf("10"), listOf("1"))
        val sorted = CsvTools.sort(data(rows), CsvTools.SortSpec(0, true, true), hasHeader = false)
        assertEquals(listOf("1", "2", "10"), sorted.rows.map { it[0] })
    }

    @Test
    fun `filter does case-insensitive contains across cells`() {
        val filtered = CsvTools.filter(table, CsvTools.FilterSpec("OSLO"), hasHeader = true)
        assertEquals(listOf("name", "age", "city"), filtered.rows[0])
        assertEquals(3, filtered.rows.size) // header + alice + bob
        assertTrue(filtered.rows.all { it.any { cell -> cell.contains("Oslo", ignoreCase = true) || cell == "name" } })
    }

    @Test
    fun `filter can target one column and use regex`() {
        val column = CsvTools.filter(table, CsvTools.FilterSpec("^a", column = 0, regex = true), hasHeader = true)
        assertEquals(2, column.rows.size)
        assertEquals("alice", column.rows[1][0])

        val invalid = CsvTools.filter(table, CsvTools.FilterSpec("(", regex = true), hasHeader = true)
        assertEquals(table, invalid)

        val empty = CsvTools.filter(table, CsvTools.FilterSpec(""), hasHeader = true)
        assertEquals(table, empty)
    }

    @Test
    fun `column stats cover numeric and blank cells`() {
        val stats = CsvTools.columnStats(table, column = 1, hasHeader = true)
        assertEquals("age", stats.name)
        assertEquals(5, stats.count)
        assertEquals(4, stats.numericCount)
        assertEquals(7.0, stats.min!!, 1e-9)
        assertEquals(42.0, stats.max!!, 1e-9)
        assertEquals(88.0, stats.sum!!, 1e-9)
        assertEquals(22.0, stats.average!!, 1e-9)
        assertEquals(4, stats.distinct) // 7, 9, 30, 42 are distinct; blank excluded
        assertEquals(1, stats.blank)
        assertEquals(2, stats.longest) // "30"/"42"/"30"... longest numeric string is 2 chars
    }

    @Test
    fun `column stats for missing column are empty but valid`() {
        val stats = CsvTools.columnStats(table, column = 9, hasHeader = true)
        assertEquals(0, stats.numericCount)
        assertNull(stats.min)
        assertNull(stats.average)
        assertEquals(5, stats.count)
    }

    @Test
    fun `rowToText quotes delimiters and quotes`() {
        assertEquals("a,b,c", CsvTools.rowToText(listOf("a", "b", "c"), ','))
        assertEquals("\"a,b\",c", CsvTools.rowToText(listOf("a,b", "c"), ','))
        assertEquals("\"say \"\"hi\"\"\"", CsvTools.rowToText(listOf("say \"hi\""), ','))
        assertEquals("a\tb", CsvTools.rowToText(listOf("a", "b"), '\t'))
    }

    @Test
    fun `columnToText emits header then values one per line`() {
        val text = CsvTools.columnToText(table, column = 0, hasHeader = true, delimiter = ',')
        assertEquals("name\ncarol\nalice\n\nbob\ndave", text)
    }

    @Test
    fun `cellAt indexes rows including header when requested`() {
        assertEquals("name", CsvTools.cellAt(table, 0, 0, hasHeader = true))
        assertEquals("carol", CsvTools.cellAt(table, 1, 0, hasHeader = true))
        // Without a header the rows are body-only, so row 0 is the first body row.
        val bodyOnly = data(table.rows.drop(1))
        assertEquals("carol", CsvTools.cellAt(bodyOnly, 0, 0, hasHeader = false))
        assertNull(CsvTools.cellAt(table, 99, 0, hasHeader = true))
        assertNull(CsvTools.cellAt(table, -1, 0, hasHeader = true))
        assertNull(CsvTools.cellAt(table, 0, -1, hasHeader = true))
        assertEquals("", CsvTools.cellAt(table, 0, 9, hasHeader = true))
    }
}