package app.inkdark.reader.data

import android.content.Context
import app.inkdark.reader.core.ReadingSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local reading-stats history: one JSON array of [ReadingSession] records in app-private
 * SharedPreferences. Capped so a long-lived install can't grow without bound, and pruned to the
 * last [MAX_AGE_DAYS] days on load. Never leaves the device.
 */
class ReadingStatsStore(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences("inkdark_stats", Context.MODE_PRIVATE)
    private val _sessions = MutableStateFlow(load())
    val sessions: StateFlow<List<ReadingSession>> = _sessions

    fun recordSession(session: ReadingSession) {
        if (session.minutes <= 0) return
        val next = (_sessions.value + session)
            .sortedByDescending { it.at }
            .take(MAX_SESSIONS)
        _sessions.value = next
        persist(next)
    }

    fun clear() {
        _sessions.value = emptyList()
        sp.edit().remove(KEY).apply()
    }

    private fun load(): List<ReadingSession> = runCatching {
        val raw = sp.getString(KEY, null) ?: return@runCatching emptyList()
        val arr = JSONArray(raw)
        val cutoff = System.currentTimeMillis() - MAX_AGE_DAYS * 86_400_000L
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val session = ReadingSession(
                dayKey = o.optString("dayKey", ""),
                uri = o.optString("uri", ""),
                name = o.optString("name", ""),
                formatGroup = o.optString("formatGroup", "TEXT"),
                minutes = o.optInt("minutes", 0).coerceIn(0, 1440),
                at = o.optLong("at", System.currentTimeMillis()),
            )
            session.takeIf { it.dayKey.isNotBlank() && it.at >= cutoff }
        }.sortedByDescending { it.at }.take(MAX_SESSIONS)
    }.getOrDefault(emptyList())

    private fun persist(sessions: List<ReadingSession>) {
        val arr = JSONArray()
        sessions.forEach {
            arr.put(
                JSONObject().apply {
                    put("dayKey", it.dayKey)
                    put("uri", it.uri)
                    put("name", it.name.take(160))
                    put("formatGroup", it.formatGroup.take(24))
                    put("minutes", it.minutes)
                    put("at", it.at)
                },
            )
        }
        sp.edit().putString(KEY, arr.toString()).apply()
    }

    companion object {
        private const val KEY = "sessions_v1"
        private const val MAX_SESSIONS = 400
        private const val MAX_AGE_DAYS = 120
    }
}
