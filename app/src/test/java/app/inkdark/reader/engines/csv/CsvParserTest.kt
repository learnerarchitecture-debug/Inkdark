package app.inkdark.reader.engines.csv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvParserTest {

    @Test
    fun `delimiter detection picks the consistent separator`() {
        assertEquals(',', CsvParser.detectDelimiter("a,b,c\n1,2,3\n4,5,6"))
        assertEquals(';', CsvParser.detectDelimiter("a;b;c\n1;2;3"))
        assertEquals('\t', CsvParser.detectDelimiter("a\tb\tc\n1\t2\t3"))
        assertEquals('|', CsvParser.detectDelimiter("a|b|c\n1|2|3"))
        assertEquals(',', CsvParser.detectDelimiter(""))
    }

    @Test
    fun `tsv file name forces tab delimiter`() {
        assertEquals('\t', CsvParser.detectDelimiter("a,b\n1,2", "data.tsv"))
        assertEquals('\t', CsvParser.detectDelimiter("a,b\n1,2", "DATA.TSV"))
    }

    @Test
    fun `quotes commas newlines and escaped quotes follow rfc 4180`() {
        val text = "name,note\n\"Doe, Jane\",\"says \"\"hi\"\"\"\n\"multi\nline\",plain\n"
        val data = CsvParser.parse(text, ',')
        assertEquals(',', data.delimiter)
        assertFalse(data.truncated)
        assertEquals(
            listOf(
                listOf("name", "note"),
                listOf("Doe, Jane", "says \"hi\""),
                listOf("multi\nline", "plain"),
            ),
            data.rows,
        )
    }

    @Test
    fun `crlf line endings and blank lines are handled`() {
        val data = CsvParser.parse("a,b\r\n\r\n1,2\r\n3,4\r\n", ',')
        assertEquals(listOf(listOf("a", "b"), listOf("1", "2"), listOf("3", "4")), data.rows)
    }

    @Test
    fun `last row without trailing newline is kept`() {
        val data = CsvParser.parse("a,b\n1,2", ',')
        assertEquals(listOf(listOf("a", "b"), listOf("1", "2")), data.rows)
    }

    @Test
    fun `row limit marks the result truncated`() {
        val text = (1..CsvParser.MAX_ROWS + 500).joinToString("\n") { "row$it,value$it" }
        val data = CsvParser.parse(text, ',')
        assertEquals(CsvParser.MAX_ROWS, data.rows.size)
        assertTrue(data.truncated)
        assertEquals("row1", data.rows.first().first())
    }

    @Test
    fun `delimiter labels are human readable`() {
        assertEquals("comma", CsvParser.delimiterLabel(','))
        assertEquals("TAB", CsvParser.delimiterLabel('\t'))
        assertEquals("semicolon", CsvParser.delimiterLabel(';'))
        assertEquals("pipe", CsvParser.delimiterLabel('|'))
    }
}
