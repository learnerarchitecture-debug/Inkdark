package app.inkdark.reader.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Volume-key events seen by the reader. A token lets the reader acknowledge each event. */
data class ReaderKeyEvent(val keyCode: Int, val token: Long)

/**
 * Tiny in-process bridge between [android.app.Activity.onKeyDown] and the open reader.
 * InkDark never installs a global key listener or accessibility service: the activity only
 * forwards volume keys while a reader has claimed them (see [setActive]), so system volume keeps
 * working everywhere else in the app. The reader decides whether to page based on the user's
 * "volume keys turn pages" setting. Clearing [setActive] also drops any pending event, so a key
 * pressed while no reader is listening can never cause a phantom scroll later.
 */
object ReaderKeys {

    private val _events = MutableStateFlow<ReaderKeyEvent?>(null)
    val events: StateFlow<ReaderKeyEvent?> = _events

    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active

    private var sequence = 0L

    /** The reader claims volume paging while it is the active, paging-enabled pane. */
    fun setActive(value: Boolean) {
        _active.value = value
        if (!value) _events.value = null
    }

    /** Returns true when the event was a volume key AND a reader is actively listening for it. */
    fun dispatch(keyCode: Int): Boolean {
        if (!_active.value) return false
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