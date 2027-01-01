package app.inkdark.reader.engines.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogToolsTest {

    @Test
    fun `timestamps recognizes ISO 8601`() {
        val lines = listOf("2024-01-02T03:04:05Z boot complete", "no timestamp here")
        val result = LogTools.timestamps(lines)
        assertEquals(1, result.size)
        assertEquals(0, result[0].line)
        assertEquals("2024-01-02T03:04:05Z", result[0].label)
        assertTrue(result[0].sortKey > 0)
    }

    @Test
    fun `timestamps recognizes space-separated datetime with prefix`() {
        val lines = listOf("E/Tag: 2024-01-02 03:04:05 something")
        val result = LogTools.timestamps(lines)
        assertEquals(1, result.size)
        assertEquals("2024-01-02 03:04:05", result[0].label)
    }

    @Test
    fun `timestamps recognizes bare time and epoch millis`() {
        val time = LogTools.timestamps(listOf("03:04:05 tick"))
        assertEquals(1, time.size)
        assertEquals("03:04:05", time[0].label)
        assertEquals(((3 * 60 + 4) * 60 + 5) * 1000L, time[0].sortKey)

        val epoch = LogTools.timestamps(listOf("1700000000000 msg"))
        assertEquals(1, epoch.size)
        assertEquals(1700000000000L, epoch[0].sortKey)
    }

    @Test
    fun `timestamps respects the max cap and line order`() {
        val lines = List(10) { "2024-01-%02dT00:00:%02d line $it".format(it + 1, it) }
        val result = LogTools.timestamps(lines, max = 3)
        assertEquals(3, result.size)
        assertEquals(listOf(0, 1, 2), result.map { it.line })
    }

    @Test
    fun `parseEpoch extracts sortable keys`() {
        assertEquals(1700000000000L, LogTools.parseEpoch("1700000000000 hello"))
        assertEquals(((3 * 60 + 4) * 60 + 5) * 1000L, LogTools.parseEpoch("03:04:05 tick"))
        assertNull(LogTools.parseEpoch("nothing temporal"))
        val iso = LogTools.parseEpoch("2024-01-02T03:04:05Z x")
        assertTrue(iso != null && iso > 0)
    }

    @Test
    fun `levelOf detects common markers`() {
        assertEquals("ERROR", LogTools.levelOf("E/AndroidRuntime: crash"))
        assertEquals("ERROR", LogTools.levelOf("[E] boom"))
        assertEquals("ERROR", LogTools.levelOf("SEVERE: fatal thing"))
        assertEquals("ERROR", LogTools.levelOf("2024-01-01 T03:04 FATAL x"))
        assertEquals("WARN", LogTools.levelOf("W/Network: slow"))
        assertEquals("WARN", LogTools.levelOf("[W] careful"))
        assertEquals("WARN", LogTools.levelOf("warning: deprecated"))
        assertEquals("INFO", LogTools.levelOf("I/Activity: started"))
        assertEquals("INFO", LogTools.levelOf("info: all good"))
        assertEquals("DEBUG", LogTools.levelOf("D/Database: query"))
        assertEquals("TRACE", LogTools.levelOf("TRACE verbose details"))
        assertNull(LogTools.levelOf("just a normal line"))
        assertNull(LogTools.levelOf("LOWER/ case should not match"))
    }

    @Test
    fun `filterLevels returns matching indexes`() {
        val lines = listOf(
            "I/App: one",
            "E/App: two",
            "plain line",
            "W/App: four",
            "E/App: five",
        )
        assertEquals(listOf(1, 4), LogTools.filterLevels(lines, setOf("ERROR")))
        assertEquals(listOf(1, 3, 4), LogTools.filterLevels(lines, setOf("ERROR", "WARN")))
        assertEquals(lines.indices.toList(), LogTools.filterLevels(lines, emptySet()))
    }

    @Test
    fun `tail returns last non-blank indexes ascending`() {
        val lines = listOf("a", "", "b", "   ", "c", "")
        assertEquals(listOf(0, 2, 4), LogTools.tail(lines, 10))
        assertEquals(listOf(2, 4), LogTools.tail(lines, 2))
        assertEquals(emptyList<Int>(), LogTools.tail(lines, 0))
        assertEquals(emptyList<Int>(), LogTools.tail(emptyList(), 5))
    }

    @Test
    fun `tail caps at 5000 lines`() {
        val lines = List(9000) { "line $it" }
        val result = LogTools.tail(lines, 10_000)
        assertEquals(5000, result.size)
        assertEquals(8999, result.last())
        assertEquals(4000, result.first())
    }
}