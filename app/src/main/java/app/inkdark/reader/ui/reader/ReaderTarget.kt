package app.inkdark.reader.ui.reader

import org.json.JSONObject

/**
 * A pending document open. Stored as JSON in rememberSaveable so the reader survives process
 * death; [ephemeral] marks shared-text cache files that should never enter the library.
 */
data class ReaderTarget(
    val uri: String,
    val name: String,
    val size: Long = -1L,
    val mime: String? = null,
    val incognito: Boolean = false,
    val ephemeral: Boolean = false,
    /**
     * True when this document was opened from another app (an incoming VIEW/SEND intent, e.g. a
     * file shared from WhatsApp). Closing the last externally-opened tab finishes the activity so
     * Android returns to the app InkDark was launched from, instead of landing on InkDark's home.
     */
    val fromExternal: Boolean = false,
)

fun readerTargetToJson(t: ReaderTarget): String = JSONObject().apply {
    put("uri", t.uri)
    put("name", t.name)
    put("size", t.size)
    put("mime", t.mime ?: JSONObject.NULL)
    put("incognito", t.incognito)
    put("ephemeral", t.ephemeral)
    put("fromExternal", t.fromExternal)
}.toString()

fun readerTargetFromJson(raw: String?): ReaderTarget? {
    if (raw.isNullOrBlank()) return null
    return runCatching {
        val o = JSONObject(raw)
        val uri = o.optString("uri", "")
        if (uri.isBlank()) return null
        ReaderTarget(
            uri = uri,
            name = o.optString("name", "Untitled"),
            size = o.optLong("size", -1L),
            mime = o.opt("mime") as? String,
            incognito = o.optBoolean("incognito", false),
            ephemeral = o.optBoolean("ephemeral", false),
            fromExternal = o.optBoolean("fromExternal", false),
        )
    }.getOrNull()
}
