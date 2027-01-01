package app.inkdark.reader.data

import android.content.Context
import app.inkdark.reader.core.ReadingGoals
import app.inkdark.reader.core.ReadingGoalLogic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * Local reading-goal state: daily minutes, current streak and lifetime totals. No accounts,
 * no sync and no notifications — the numbers are only shown inside InkDark. Today's minutes are
 * kept separately from the lifetime total and reset when the local calendar day changes.
 */
class ReadingGoalsStore(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences("inkdark_goals", Context.MODE_PRIVATE)
    private val _goals = MutableStateFlow(load())
    val goals: StateFlow<ReadingGoals> = _goals

    private var todayMinutes = loadTodayMinutes()

    private fun load(): ReadingGoals = runCatching {
        val raw = sp.getString(KEY, null) ?: return@runCatching ReadingGoals()
        val o = JSONObject(raw)
        ReadingGoals(
            dailyMinutes = o.optInt("dailyMinutes", 15).coerceIn(1, 240),
            streakDays = o.optInt("streakDays", 0).coerceAtLeast(0),
            lastReadDay = o.optString("lastReadDay").takeIf { it.isNotBlank() },
            totalMinutes = o.optInt("totalMinutes", 0).coerceAtLeast(0),
            goalEnabled = o.optBoolean("goalEnabled", false),
        )
    }.getOrDefault(ReadingGoals())

    private fun loadTodayMinutes(): Int {
        val raw = sp.getString(KEY, null) ?: return 0
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return 0
        val today = ReadingGoalLogic.dayKey(System.currentTimeMillis())
        val day = o.optString("todayDay").takeIf { it.isNotBlank() }
        return if (day == today) o.optInt("todayMinutes", 0).coerceIn(0, 1440) else 0
    }

    private fun persist(value: ReadingGoals) {
        sp.edit().putString(KEY, JSONObject().apply {
            put("dailyMinutes", value.dailyMinutes)
            put("streakDays", value.streakDays)
            put("lastReadDay", value.lastReadDay ?: JSONObject.NULL)
            put("totalMinutes", value.totalMinutes)
            put("goalEnabled", value.goalEnabled)
            put("todayMinutes", todayMinutes)
            put("todayDay", ReadingGoalLogic.dayKey(System.currentTimeMillis()))
        }.toString()).apply()
    }

    fun recordReading(minutes: Int) {
        val now = System.currentTimeMillis()
        val today = ReadingGoalLogic.dayKey(now)
        val current = _goals.value
        val sameDay = current.lastReadDay == today
        if (!sameDay) todayMinutes = 0
        todayMinutes = (todayMinutes + minutes.coerceIn(0, ReadingGoalLogic.MAX_MINUTES_PER_CALL)).coerceIn(0, 1440)
        val next = ReadingGoalLogic.addMinutes(current, minutes, now)
        _goals.value = next
        persist(next)
    }

    fun update(transform: (ReadingGoals) -> ReadingGoals) {
        val next = transform(_goals.value)
        if (next == _goals.value) return
        _goals.value = next
        persist(next)
    }

    fun todayMinutes(): Int {
        val today = ReadingGoalLogic.dayKey(System.currentTimeMillis())
        return if (_goals.value.lastReadDay == today) todayMinutes else 0
    }

    companion object {
        private const val KEY = "goals_v1"
    }
}