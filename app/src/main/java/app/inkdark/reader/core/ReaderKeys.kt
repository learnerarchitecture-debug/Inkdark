package app.inkdark.reader.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Volume-key events seen by the reader. A token lets the reader acknowledge each event. */
data class ReaderKeyEvent(val keyCode: Int, val token: Long)

/**
 * Tiny in-process bridge between [android.app.Activity.onKeyDown] and the open reader.
 * InkDark never installs a global key listener or accessibility service: the activity only
 * forwards volume keys while InkDark itself is in the foreground, and the reader decides whether
 * to consume them based on the user's "volume keys turn pages" setting.
 */
object ReaderKeys {

    private val _events = MutableStateFlow<ReaderKeyEvent?>(null)
    val events: StateFlow<ReaderKeyEvent?> = _events

    private var sequence = 0L

    /** Returns true when the event was a volume key and should be consumed by the activity. */
    fun dispatch(keyCode: Int): Boolean {
        if (keyCode != android.view.KeyEvent.KEYCODE_VOLUME_UP &&
            keyCode != android.view.KeyEvent.KEYCODE_VOLUME_DOWN
        ) return false
        _events.value = ReaderKeyEvent(keyCode, ++sequence)
        return true
    }

    fun consume(token: Long) {
        val current = _events.value ?: return
        if (current.token == token) _events.value = null
    }
}