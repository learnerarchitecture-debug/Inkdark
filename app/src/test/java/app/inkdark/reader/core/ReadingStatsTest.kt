package app.inkdark.reader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ReadingStatsTest {

    private fun session(dayOffset: Int, minutes: Int, name: String = "book.epub", format: String = "EPUB") = ReadingSession(
        dayKey = dayKeyFromOffset(dayOffset),
        uri = "content://test/$name",
        name = name,
        formatGroup = format,
        minutes = minutes,
        at = System.currentTimeMillis() + dayOffset * 86_400_000L,
    )

    private fun dayKeyFromOffset(offset: Int): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_MONTH, offset)
        return ReadingGoalLogic.dayKey(cal.timeInMillis)
    }

    @Test
    fun `total minutes sums sessions`() {
        assertEquals(75, ReadingStats.totalMinutes(listOf(session(0, 30), session(-1, 45))))
        assertEquals(0, ReadingStats.totalMinutes(emptyList()))
    }

    @Test
    fun `last days returns steady oldest-first series ending today`() {
        val now = System.currentTimeMillis()
        val series = ReadingStats.lastDays(listOf(session(0, 20), session(-1, 40)), now, 7)
        assertEquals(7, series.size)
        assertEquals(0, series.first().second)
        assertEquals(40, series[series.size - 2].second)
        assertEquals(20, series.last().second)
        assertTrue(series.last().first == ReadingGoalLogic.dayKey(now))
    }

    @Test
    fun `streak counts today or yesterday chains and resets on gaps`() {
        val todayYesterday = listOf(session(0, 10), session(-1, 10))
        assertEquals(2, ReadingStats.currentStreak(todayYesterday, System.currentTimeMillis()))
        assertEquals(1, ReadingStats.currentStreak(listOf(session(-1, 10)), System.currentTimeMillis()))
        assertEquals(0, ReadingStats.currentStreak(listOf(session(-3, 10)), System.currentTimeMillis()))
        assertEquals(0, ReadingStats.currentStreak(emptyList(), System.currentTimeMillis()))
        val longChain = (0..4).map { session(-it, 5) }
        assertEquals(5, ReadingStats.currentStreak(longChain, System.currentTimeMillis()))
    }

    @Test
    fun `best streak finds the longest consecutive run`() {
        val sessions = listOf(
            session(0, 5), session(-1, 5), session(-2, 5),
            session(-5, 5), session(-6, 5),
        )
        assertEquals(3, ReadingStats.bestStreak(sessions))
        assertEquals(0, ReadingStats.bestStreak(emptyList()))
    }

    @Test
    fun `format and file breakdowns sort by minutes`() {
        val sessions = listOf(
            session(0, 10, "a.txt", "TEXT"),
            session(-1, 40, "a.txt", "TEXT"),
            session(-2, 20, "b.pdf", "PDF"),
        )
        val formats = ReadingStats.byFormat(sessions)
        assertEquals("TEXT", formats.first().first)
        assertEquals(50, formats.first().second)
        val files = ReadingStats.byFile(sessions)
        assertEquals("a.txt", files.first().first)
        assertEquals(50, files.first().second)
    }

    @Test
    fun `average divides by active days only`() {
        val sessions = listOf(session(0, 30), session(0, 10), session(-2, 20))
        assertEquals(2, ReadingStats.activeDays(sessions))
        assertEquals(30, ReadingStats.averagePerActiveDay(sessions))
        assertEquals(0, ReadingStats.averagePerActiveDay(emptyList()))
    }
}
