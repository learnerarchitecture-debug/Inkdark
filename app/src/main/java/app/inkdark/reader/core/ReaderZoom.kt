package app.inkdark.reader.core

/** Maximum temporary pinch zoom for reflowable text readers (PDF pages use up to 5x). */
const val MAX_TEXT_ZOOM = 3f

/** Upper bound for a zoomed reader font size, in sp. */
const val MAX_TEXT_ZOOM_FONT_SIZE = 120f

/**
 * Applies a pinch scale change to a temporary text zoom factor, clamped to 1x..[MAX_TEXT_ZOOM].
 * Non-positive or non-finite scale changes are ignored so a stray pointer sample can't corrupt zoom.
 */
fun nextTextZoom(current: Float, scaleChange: Float): Float {
    val safeCurrent = if (current.isFinite()) current.coerceIn(1f, MAX_TEXT_ZOOM) else 1f
    if (!scaleChange.isFinite() || scaleChange <= 0f) return safeCurrent
    val next = (safeCurrent * scaleChange).coerceIn(1f, MAX_TEXT_ZOOM)
    return if (next <= 1.001f) 1f else next
}

/**
 * Returns [prefs] with its font size multiplied by the temporary pinch zoom. Everything else
 * (font family, line-height multiplier, theme, view modes, saved font size) is left untouched.
 */
fun zoomedTextPrefs(prefs: ReaderPrefs, zoom: Float): ReaderPrefs {
    if (!zoom.isFinite() || zoom <= 1.001f) return prefs
    val factor = zoom.coerceAtMost(MAX_TEXT_ZOOM)
    val size = (prefs.fontSize * factor).coerceIn(9f, MAX_TEXT_ZOOM_FONT_SIZE)
    return prefs.copy(fontSize = size)
}
