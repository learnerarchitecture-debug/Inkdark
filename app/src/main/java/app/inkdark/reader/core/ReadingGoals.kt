package app.inkdark.reader.core

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Persisted reading-goal state.
 *
 * @param dailyMinutes per-day target used for the progress ring.
 * @param streakDays consecutive-day reading streak.
 * @param lastReadDay yyyyMMdd (default time zone) of the last session that added minutes, or null.
 * @param totalMinutes lifetime accumulated minutes.
 * @param goalEnabled false until the user opts in; progress stays at 0 while disabled.
 */
data class ReadingGoals(
    val dailyMinutes: Int = 15,
    val streakDays: Int = 0,
    val lastReadDay: String? = null,
    val totalMinutes: Int = 0,
    val goalEnabled: Boolean = false,
)

/**
 * Pure, deterministic goal math. All functions take explicit epoch millis so tests can pin
 * time; day keys use the JVM default time zone via [Calendar]/[SimpleDateFormat].
 */
object ReadingGoalLogic {

    /** Upper bound for a single addMinutes call, so a stuck timer cannot inflate totals. */
    const val MAX_MINUTES_PER_CALL = 240

    private val DAY_FORMAT = SimpleDateFormat("yyyyMMdd", Locale.US)

    /** yyyyMMdd key for [millis] in the default time zone. */
    fun dayKey(millis: Long): String = synchronized(DAY_FORMAT) { DAY_FORMAT.format(Date(millis)) }

    /** yyyyMMdd key of the day before [millis], DST-safe via calendar arithmetic. */
    private fun previousDayKey(millis: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = millis
        cal.add(Calendar.DAY_OF_MONTH, -1)
        return dayKey(cal.timeInMillis)
    }

    /**
     * Records a reading session of [minutes] (clamped to 0..[MAX_MINUTES_PER_CALL]) at
     * [nowMillis]. A zero-length session leaves the goals untouched. The streak grows by one
     * when the previous session was yesterday, resets to one after a gap, and stays put when
     * the session lands on the same day as [ReadingGoals.lastReadDay].
     */
    fun addMinutes(goals: ReadingGoals, minutes: Int, nowMillis: Long): ReadingGoals {
        val clamped = minutes.coerceIn(0, MAX_MINUTES_PER_CALL)
        if (clamped == 0) return goals
        val today = dayKey(nowMillis)
        val streak = when (goals.lastReadDay) {
            null -> 1
            today -> goals.streakDays.coerceAtLeast(1)
            previousDayKey(nowMillis) -> goals.streakDays + 1
            else -> 1
        }
        return goals.copy(
            streakDays = streak,
            lastReadDay = today,
            totalMinutes = goals.totalMinutes + clamped,
        )
    }

    /**
     * Today's progress toward [ReadingGoals.dailyMinutes] as a 0..100 float. Disabled goals
     * (or a non-positive target) report 0.
     */
    fun progressPercent(goals: ReadingGoals, todayMinutes: Int): Float {
        if (!goals.goalEnabled || goals.dailyMinutes <= 0) return 0f
        return (todayMinutes * 100f / goals.dailyMinutes).coerceIn(0f, 100f)
    }

    /** Short human label for the streak, e.g. "No streak yet" or "5-day streak". */
    fun streakLabel(goals: ReadingGoals): String = when {
        goals.streakDays <= 0 -> "No streak yet"
        goals.streakDays == 1 -> "1-day streak"
        else -> "${goals.streakDays}-day streak"
    }
}