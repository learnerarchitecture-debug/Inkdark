package app.inkdark.reader.core

/**
 * One recorded reading interval (foreground minutes for one file on one local day). Sessions are
 * only ever written while InkDark is in the foreground and incognito is off.
 */
data class ReadingSession(
    val dayKey: String,
    val uri: String,
    val name: String,
    val formatGroup: String,
    val minutes: Int,
    val at: Long,
)

/**
 * Pure aggregation over [ReadingSession] lists for the local stats dashboard. Deterministic and
 * Android-free so JVM tests can pin the clock; day keys come from [ReadingGoalLogic.dayKey].
 */
object ReadingStats {

    fun totalMinutes(sessions: List<ReadingSession>): Int =
        sessions.sumOf { it.minutes.coerceAtLeast(0) }

    /**
     * Minutes per day for the [days] local days ending today (oldest first). Days without
     * reading report 0 so charts keep a steady shape.
     */
    fun lastDays(sessions: List<ReadingSession>, nowMillis: Long, days: Int): List<Pair<String, Int>> {
        val safeDays = days.coerceIn(1, 365)
        val byDay = sessions.groupingBy { it.dayKey }.fold(0) { acc, s -> acc + s.minutes.coerceAtLeast(0) }
        return (safeDays - 1 downTo 0).map { offset ->
            val cal = java.util.Calendar.getInstance()
            cal.timeInMillis = nowMillis
            cal.add(java.util.Calendar.DAY_OF_MONTH, -offset)
            val key = ReadingGoalLogic.dayKey(cal.timeInMillis)
            key to (byDay[key] ?: 0)
        }
    }

    /** Minutes grouped by format label, largest first. */
    fun byFormat(sessions: List<ReadingSession>): List<Pair<String, Int>> =
        sessions.groupingBy { it.formatGroup.ifBlank { "TEXT" } }.fold(0) { acc, s -> acc + s.minutes.coerceAtLeast(0) }
            .entries.sortedByDescending { it.value }.map { it.key to it.value }

    /** Minutes grouped by file name, largest first; used for the "most read" list. */
    fun byFile(sessions: List<ReadingSession>): List<Pair<String, Int>> =
        sessions.groupingBy { it.name.ifBlank { "Untitled" } }.fold(0) { acc, s -> acc + s.minutes.coerceAtLeast(0) }
            .entries.sortedByDescending { it.value }.map { it.key to it.value }

    fun activeDays(sessions: List<ReadingSession>): Int =
        sessions.map { it.dayKey }.distinct().size

    fun averagePerActiveDay(sessions: List<ReadingSession>): Int {
        val active = activeDays(sessions)
        if (active == 0) return 0
        return totalMinutes(sessions) / active
    }

    /** Consecutive-day streak ending today or yesterday (a gap older than that resets to 0). */
    fun currentStreak(sessions: List<ReadingSession>, nowMillis: Long): Int {
        val days = sessions.map { it.dayKey }.toSet()
        if (days.isEmpty()) return 0
        var streak = 0
        var cal = java.util.Calendar.getInstance()
        cal.timeInMillis = nowMillis
        // A streak may end yesterday (today not read yet); otherwise it must include today.
        if (!days.contains(ReadingGoalLogic.dayKey(cal.timeInMillis))) {
            cal.add(java.util.Calendar.DAY_OF_MONTH, -1)
            if (!days.contains(ReadingGoalLogic.dayKey(cal.timeInMillis))) return 0
        }
        while (days.contains(ReadingGoalLogic.dayKey(cal.timeInMillis))) {
            streak++
            cal.add(java.util.Calendar.DAY_OF_MONTH, -1)
        }
        return streak
    }

    fun bestStreak(sessions: List<ReadingSession>): Int {
        val days = sessions.map { it.dayKey }.distinct().sorted()
        if (days.isEmpty()) return 0
        var best = 1
        var run = 1
        for (i in 1 until days.size) {
            val cal = java.util.Calendar.getInstance()
            cal.timeInMillis = dayKeyToMillis(days[i - 1])
            cal.add(java.util.Calendar.DAY_OF_MONTH, 1)
            if (ReadingGoalLogic.dayKey(cal.timeInMillis) == days[i]) {
                run++
                best = maxOf(best, run)
            } else {
                run = 1
            }
        }
        return best
    }

    private fun dayKeyToMillis(key: String): Long = runCatching {
        java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).parse(key)?.time ?: System.currentTimeMillis()
    }.getOrDefault(System.currentTimeMillis())
}
