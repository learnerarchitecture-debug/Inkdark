package app.inkdark.reader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ReadingGoalsTest {

    /** Fixed local-noon millis so DST edges never flip a day key. */
    private fun millisAt(y: Int, month: Int, day: Int, hour: Int = 12): Long {
        val cal = Calendar.getInstance()
        cal.clear()
        cal.set(y, month, day, hour, 0, 0)
        return cal.timeInMillis
    }

    private fun dayBefore(millis: Long, days: Int): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = millis
        cal.add(Calendar.DAY_OF_MONTH, -days)
        return cal.timeInMillis
    }

    private val today = millisAt(2026, Calendar.JUNE, 15)
    private val yesterday = dayBefore(today, 1)
    private val fiveDaysAgo = dayBefore(today, 5)

    @Test
    fun `dayKey is an 8-digit local date`() {
        val key = ReadingGoalLogic.dayKey(today)
        assertEquals(8, key.length)
        assertTrue(key.all { it.isDigit() })
        assertEquals(key, ReadingGoalLogic.dayKey(millisAt(2026, Calendar.JUNE, 15, 23)))
    }

    @Test
    fun `first session starts a streak of one`() {
        val goals = ReadingGoals()
        val updated = ReadingGoalLogic.addMinutes(goals, 10, today)
        assertEquals(1, updated.streakDays)
        assertEquals(10, updated.totalMinutes)
        assertEquals(ReadingGoalLogic.dayKey(today), updated.lastReadDay)
    }

    @Test
    fun `same-day sessions do not grow the streak`() {
        val once = ReadingGoalLogic.addMinutes(ReadingGoals(), 10, today)
        val twice = ReadingGoalLogic.addMinutes(once, 15, today)
        assertEquals(1, twice.streakDays)
        assertEquals(25, twice.totalMinutes)
        assertEquals(ReadingGoalLogic.dayKey(today), twice.lastReadDay)
    }

    @Test
    fun `yesterday extends the streak by one`() {
        val yesterdaySession = ReadingGoalLogic.addMinutes(ReadingGoals(), 10, yesterday)
        val todaySession = ReadingGoalLogic.addMinutes(yesterdaySession, 10, today)
        assertEquals(2, todaySession.streakDays)
        assertEquals(20, todaySession.totalMinutes)
    }

    @Test
    fun `a gap resets the streak to one`() {
        val yesterdaySession = ReadingGoalLogic.addMinutes(ReadingGoals(), 10, yesterday)
        val gapSession = ReadingGoalLogic.addMinutes(yesterdaySession, 10, fiveDaysAgo)
        assertEquals(1, gapSession.streakDays)
        assertEquals(20, gapSession.totalMinutes)
        assertEquals(ReadingGoalLogic.dayKey(fiveDaysAgo), gapSession.lastReadDay)
    }

    @Test
    fun `minutes are clamped to the per-call bound`() {
        val huge = ReadingGoalLogic.addMinutes(ReadingGoals(), 10_000, today)
        assertEquals(ReadingGoalLogic.MAX_MINUTES_PER_CALL, huge.totalMinutes)
        val negative = ReadingGoalLogic.addMinutes(ReadingGoals(), -5, today)
        assertEquals(ReadingGoals(), negative) // zero-length session changes nothing
        val zero = ReadingGoalLogic.addMinutes(ReadingGoals(), 0, today)
        assertEquals(0, zero.streakDays)
        assertEquals(null, zero.lastReadDay)
    }

    @Test
    fun `progress percent is clamped and disabled goals report zero`() {
        val enabled = ReadingGoals(dailyMinutes = 20, goalEnabled = true)
        assertEquals(25f, ReadingGoalLogic.progressPercent(enabled, 5), 1e-4f)
        assertEquals(50f, ReadingGoalLogic.progressPercent(enabled, 10), 1e-4f)
        assertEquals(100f, ReadingGoalLogic.progressPercent(enabled, 25), 1e-4f)
        assertEquals(0f, ReadingGoalLogic.progressPercent(enabled, -3), 1e-4f)

        val disabled = ReadingGoals(dailyMinutes = 20, goalEnabled = false)
        assertEquals(0f, ReadingGoalLogic.progressPercent(disabled, 100), 1e-4f)

        val noTarget = ReadingGoals(dailyMinutes = 0, goalEnabled = true)
        assertEquals(0f, ReadingGoalLogic.progressPercent(noTarget, 10), 1e-4f)
    }

    @Test
    fun `streak labels`() {
        assertEquals("No streak yet", ReadingGoalLogic.streakLabel(ReadingGoals(streakDays = 0)))
        assertEquals("1-day streak", ReadingGoalLogic.streakLabel(ReadingGoals(streakDays = 1)))
        assertEquals("7-day streak", ReadingGoalLogic.streakLabel(ReadingGoals(streakDays = 7)))
    }
}