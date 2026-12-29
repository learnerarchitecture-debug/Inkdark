package app.inkdark.reader.core

import java.util.Calendar
import java.util.Locale

fun humanSize(bytes: Long): String {
    if (bytes < 0) return ""
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

fun relativeTime(ms: Long, now: Long = System.currentTimeMillis()): String {
    if (ms <= 0) return "never"
    val diff = now - ms
    if (diff < 60_000) return "just now"
    val mins = diff / 60_000
    if (mins < 60) return "${mins}m ago"
    val hours = mins / 60
    if (hours < 24) return "${hours}h ago"
    val days = hours / 24
    if (days == 1L) return "yesterday"
    if (days < 7) return "${days}d ago"
    val cal = Calendar.getInstance().apply { timeInMillis = ms }
    val nowCal = Calendar.getInstance().apply { timeInMillis = now }
    return if (cal.get(Calendar.YEAR) == nowCal.get(Calendar.YEAR)) {
        String.format(Locale.US, "%d %s", cal.get(Calendar.DAY_OF_MONTH), cal.getDisplayName(Calendar.MONTH, Calendar.SHORT, Locale.US))
    } else {
        String.format(Locale.US, "%d %s %d", cal.get(Calendar.DAY_OF_MONTH), cal.getDisplayName(Calendar.MONTH, Calendar.SHORT, Locale.US), cal.get(Calendar.YEAR))
    }
}

fun isNightNow(startHour: Int, endHour: Int): Boolean {
    if (startHour == endHour) return false
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return if (startHour > endHour) hour >= startHour || hour < endHour
    else hour in startHour until endHour
}

fun hourLabel(hour: Int): String = String.format(Locale.US, "%02d:00", ((hour % 24) + 24) % 24)

fun countLines(text: String): Int {
    if (text.isEmpty()) return 0
    var n = 1
    for (c in text) if (c == '\n') n++
    return n
}
