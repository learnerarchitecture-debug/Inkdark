package app.inkdark.reader.data

import android.content.Context
import app.inkdark.reader.automation.CleanupLogic
import app.inkdark.reader.automation.DatedItem
import app.inkdark.reader.core.AppSettings
import app.inkdark.reader.core.Prefs
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.core.appSettingsFromJson
import app.inkdark.reader.core.appSettingsToJson
import app.inkdark.reader.core.readerPrefsFromJson
import app.inkdark.reader.core.readerPrefsToJson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Bookmark(
    val id: String,
    val label: String,
    val percent: Float,
    val anchor: Int,
    val createdAt: Long,
)

/**
 * A user note or highlight attached to one reading position. [quote] is a short excerpt captured
 * when the note was added so the note stays meaningful even if the document changes slightly.
 */
data class Annotation(
    val id: String,
    val anchor: Int,
    val percent: Float,
    val quote: String,
    val note: String,
    val createdAt: Long,
    val color: String = "blue",
)

data class DocEntry(
    val uri: String,
    val name: String,
    val sizeBytes: Long,
    val formatGroup: String,
    val formatLabel: String,
    val formatBadge: String,
    val addedAt: Long,
    val lastOpenedAt: Long,
    val openCount: Int = 1,
    val progressPercent: Float = 0f,
    val anchor: Int = 0,
    val favorite: Boolean = false,
    val settings: ReaderPrefs? = null,
    val bookmarks: List<Bookmark> = emptyList(),
    val annotations: List<Annotation> = emptyList(),
    /** User-defined shelves (v1.7); free-form names, trimmed and capped at 24 per entry. */
    val collections: List<String> = emptyList(),
    /** Free-form tags (v1.7), same cap; both stay local and never sync. */
    val tags: List<String> = emptyList(),
)

fun bookmarkToJson(b: Bookmark): JSONObject = JSONObject().apply {
    put("id", b.id); put("label", b.label); put("percent", b.percent.toDouble())
    put("anchor", b.anchor); put("createdAt", b.createdAt)
}

fun bookmarkFromJson(o: JSONObject): Bookmark = Bookmark(
    id = o.optString("id", UUID.randomUUID().toString()),
    label = o.optString("label", "Bookmark"),
    percent = o.optDouble("percent", 0.0).toFloat(),
    anchor = o.optInt("anchor", 0),
    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
)

fun annotationToJson(a: Annotation): JSONObject = JSONObject().apply {
    put("id", a.id); put("anchor", a.anchor); put("percent", a.percent.toDouble())
    put("quote", a.quote); put("note", a.note); put("createdAt", a.createdAt); put("color", a.color)
}

fun annotationFromJson(o: JSONObject): Annotation = Annotation(
    id = o.optString("id", UUID.randomUUID().toString()),
    anchor = o.optInt("anchor", 0),
    percent = o.optDouble("percent", 0.0).toFloat(),
    quote = o.optString("quote", "").take(500),
    note = o.optString("note", "").take(2000),
    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
    color = o.optString("color", "blue"),
)

fun entryToJson(e: DocEntry): JSONObject = JSONObject().apply {
    put("uri", e.uri); put("name", e.name); put("sizeBytes", e.sizeBytes)
    put("formatGroup", e.formatGroup); put("formatLabel", e.formatLabel); put("formatBadge", e.formatBadge)
    put("addedAt", e.addedAt); put("lastOpenedAt", e.lastOpenedAt); put("openCount", e.openCount)
    put("progressPercent", e.progressPercent.toDouble()); put("anchor", e.anchor); put("favorite", e.favorite)
    if (e.settings != null) put("settings", readerPrefsToJson(e.settings))
    put("bookmarks", JSONArray().apply { e.bookmarks.forEach { put(bookmarkToJson(it)) } })
    put("annotations", JSONArray().apply { e.annotations.forEach { put(annotationToJson(it)) } })
    put("collections", JSONArray().apply { e.collections.forEach { put(it) } })
    put("tags", JSONArray().apply { e.tags.forEach { put(it) } })
}

private fun stringArrayFromJson(arr: JSONArray?, limit: Int = 24): List<String> =
    arr?.let { a ->
        (0 until a.length()).mapNotNull { i -> a.optString(i).trim().takeIf { it.isNotEmpty() } }
            .map { LibraryShelves.normalizeTag(it) }.filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }.take(limit)
    } ?: emptyList()

fun entryFromJson(o: JSONObject): DocEntry = DocEntry(
    uri = o.optString("uri"),
    name = o.optString("name", "Untitled"),
    sizeBytes = o.optLong("sizeBytes", -1L),
    formatGroup = o.optString("formatGroup", "TEXT"),
    formatLabel = o.optString("formatLabel", "Text"),
    formatBadge = o.optString("formatBadge", "TXT"),
    addedAt = o.optLong("addedAt", System.currentTimeMillis()),
    lastOpenedAt = o.optLong("lastOpenedAt", System.currentTimeMillis()),
    openCount = o.optInt("openCount", 1),
    progressPercent = o.optDouble("progressPercent", 0.0).toFloat().coerceIn(0f, 1f),
    anchor = o.optInt("anchor", 0),
    favorite = o.optBoolean("favorite", false),
    settings = o.optJSONObject("settings")?.let { readerPrefsFromJson(it) },
    bookmarks = o.optJSONArray("bookmarks")?.let { arr ->
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { bookmarkFromJson(it) } }
    } ?: emptyList(),
    annotations = o.optJSONArray("annotations")?.let { arr ->
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { annotationFromJson(it) } }
    } ?: emptyList(),
    collections = stringArrayFromJson(o.optJSONArray("collections")),
    tags = stringArrayFromJson(o.optJSONArray("tags")),
)

/**
 * Library of opened documents: recents, favorites, progress, bookmarks and per-file
 * reader settings. Persisted as one small JSON blob in app-private SharedPreferences.
 * Local only — reading and library data never touch the network.
 */
class LibraryStore(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences("inkdark_library", Context.MODE_PRIVATE)
    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<DocEntry>> = _entries

    private fun load(): List<DocEntry> = runCatching {
        val raw = sp.getString(KEY, null) ?: return@runCatching emptyList()
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { entryFromJson(it) } }
            .filter { it.uri.isNotBlank() }
    }.getOrDefault(emptyList())

    private fun persist() {
        val arr = JSONArray()
        _entries.value.forEach { arr.put(entryToJson(it)) }
        sp.edit().putString(KEY, arr.toString()).apply()
    }

    private fun mutate(transform: (List<DocEntry>) -> List<DocEntry>) {
        _entries.value = transform(_entries.value)
        persist()
    }

    fun get(uri: String): DocEntry? = _entries.value.firstOrNull { it.uri == uri }

    /**
     * Records an open in the library. When [incognito] is true the document is NOT stored:
     * an ephemeral entry is returned so the reader can work normally without leaving a trace.
     */
    fun recordOpen(
        uri: String,
        name: String,
        sizeBytes: Long,
        formatGroup: String,
        formatLabel: String,
        formatBadge: String,
        incognito: Boolean,
    ): DocEntry {
        val now = System.currentTimeMillis()
        val ephemeral = DocEntry(
            uri = uri, name = name, sizeBytes = sizeBytes,
            formatGroup = formatGroup, formatLabel = formatLabel, formatBadge = formatBadge,
            addedAt = now, lastOpenedAt = now, openCount = 1,
        )
        if (incognito) return ephemeral
        val existing = get(uri)
        val updated = (existing ?: ephemeral).copy(
            name = name,
            sizeBytes = sizeBytes,
            formatGroup = formatGroup,
            formatLabel = formatLabel,
            formatBadge = formatBadge,
            lastOpenedAt = now,
            openCount = (existing?.openCount ?: 0) + 1,
        )
        mutate { list ->
            val combined = list.filter { it.uri != uri } + updated
            // Never evict a starred file (with its bookmarks/notes/settings) just because 300
            // newer documents were opened; fill any remaining space with the most recent others.
            val favorites = combined.filter { it.favorite }.sortedByDescending { it.lastOpenedAt }.take(MAX_ENTRIES)
            val others = combined.filterNot { it.favorite }.sortedByDescending { it.lastOpenedAt }
                .take((MAX_ENTRIES - favorites.size).coerceAtLeast(0))
            (favorites + others).sortedByDescending { it.lastOpenedAt }
        }
        return updated
    }

    fun updateProgress(uri: String, percent: Float, anchor: Int, incognito: Boolean) {
        if (incognito) return
        val p = percent.coerceIn(0f, 1f)
        mutate { list ->
            list.map {
                if (it.uri == uri) it.copy(progressPercent = p, anchor = anchor.coerceAtLeast(0)) else it
            }
        }
    }

    fun updateSettings(uri: String, settings: ReaderPrefs, incognito: Boolean) {
        if (incognito) return
        mutate { list -> list.map { if (it.uri == uri) it.copy(settings = settings) else it } }
    }

    /** Drops the per-file override so the file falls back to the format baseline again. */
    fun clearSettings(uri: String) {
        mutate { list -> list.map { if (it.uri == uri) it.copy(settings = null) else it } }
    }

    fun toggleFavorite(uri: String) {
        mutate { list -> list.map { if (it.uri == uri) it.copy(favorite = !it.favorite) else it } }
    }

    fun setFavorite(uri: String, favorite: Boolean) {
        mutate { list -> list.map { if (it.uri == uri) it.copy(favorite = favorite) else it } }
    }

    fun addBookmark(uri: String, label: String, percent: Float, anchor: Int) {
        val bm = Bookmark(UUID.randomUUID().toString(), label, percent.coerceIn(0f, 1f), anchor.coerceAtLeast(0), System.currentTimeMillis())
        mutate { list -> list.map { if (it.uri == uri) it.copy(bookmarks = it.bookmarks + bm) else it } }
    }

    fun removeBookmark(uri: String, id: String) {
        mutate { list -> list.map { if (it.uri == uri) it.copy(bookmarks = it.bookmarks.filterNot { b -> b.id == id }) else it } }
    }

    /** Renames a bookmark (hub manager); blank labels keep the old name. */
    fun renameBookmark(uri: String, id: String, label: String) {
        val clean = label.trim().take(80)
        if (clean.isEmpty()) return
        mutate { list ->
            list.map { entry ->
                if (entry.uri != uri) return@map entry
                entry.copy(bookmarks = entry.bookmarks.map { if (it.id == id) it.copy(label = clean) else it })
            }
        }
    }

    fun addAnnotation(uri: String, anchor: Int, percent: Float, quote: String, note: String, color: String = "blue") {
        val annotation = Annotation(
            id = UUID.randomUUID().toString(),
            anchor = anchor.coerceAtLeast(0),
            percent = percent.coerceIn(0f, 1f),
            quote = quote.take(500),
            note = note.take(2000),
            createdAt = System.currentTimeMillis(),
            color = color,
        )
        mutate { list -> list.map { if (it.uri == uri) it.copy(annotations = it.annotations + annotation) else it } }
    }

    fun updateAnnotation(uri: String, id: String, note: String, color: String) {
        mutate { list ->
            list.map { entry ->
                if (entry.uri != uri) return@map entry
                entry.copy(
                    annotations = entry.annotations.map {
                        if (it.id == id) it.copy(note = note.take(2000), color = color) else it
                    },
                )
            }
        }
    }

    fun removeAnnotation(uri: String, id: String) {
        mutate { list -> list.map { if (it.uri == uri) it.copy(annotations = it.annotations.filterNot { a -> a.id == id }) else it } }
    }

    fun clearAnnotations(uri: String) {
        mutate { list -> list.map { if (it.uri == uri) it.copy(annotations = emptyList()) else it } }
    }

    /** Replaces an entry's collection shelves (normalized, deduped, capped). */
    fun setCollections(uri: String, collections: List<String>) {
        val clean = collections.map { LibraryShelves.normalizeTag(it) }.filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }.take(24)
        mutate { list -> list.map { if (it.uri == uri) it.copy(collections = clean) else it } }
    }

    /** Replaces an entry's tags (normalized, deduped, capped). */
    fun setTags(uri: String, tags: List<String>) {
        val clean = tags.map { LibraryShelves.normalizeTag(it) }.filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }.take(24)
        mutate { list -> list.map { if (it.uri == uri) it.copy(tags = clean) else it } }
    }

    fun toggleCollection(uri: String, collection: String) {
        val entry = get(uri) ?: return
        setCollections(uri, LibraryShelves.toggleCollection(entry, collection))
    }

    fun toggleTag(uri: String, tag: String) {
        val entry = get(uri) ?: return
        setTags(uri, LibraryShelves.toggleTag(entry, tag))
    }

    fun remove(uri: String) {
        mutate { list -> list.filterNot { it.uri == uri } }
    }

    /**
     * Re-points a library entry at a new content URI after the user re-picked the file (the old
     * grant expired or the file moved). Bookmarks, notes, progress and per-file settings are kept;
     * only the URI (and optionally the display name/size) change. Returns true when an entry moved.
     */
    fun relink(oldUri: String, newUri: String, newName: String? = null, newSize: Long? = null): Boolean {
        if (oldUri.isBlank() || newUri.isBlank() || oldUri == newUri) return false
        var moved = false
        mutate { list ->
            list.map { entry ->
                if (entry.uri != oldUri) return@map entry
                moved = true
                entry.copy(
                    uri = newUri,
                    name = newName?.takeIf { it.isNotBlank() } ?: entry.name,
                    sizeBytes = newSize ?: entry.sizeBytes,
                )
            }
        }
        return moved
    }

    fun clearRecents() {
        mutate { emptyList() }
    }

    /**
     * Auto-cleanup: forgets non-favorite entries not opened for more than [maxAgeDays] days.
     * Favorites (with their bookmarks, notes and settings) are always kept. Returns the number
     * of entries removed.
     */
    fun trimOlderThan(maxAgeDays: Int, now: Long = System.currentTimeMillis()): Int {
        if (maxAgeDays <= 0) return 0
        val items = _entries.value.map {
            DatedItem(
                key = it.uri,
                timestamp = if (it.lastOpenedAt > 0L) it.lastOpenedAt else it.addedAt,
                keep = it.favorite,
            )
        }
        val stale = CleanupLogic.staleKeys(items, now, maxAgeDays = maxAgeDays)
        if (stale.isEmpty()) return 0
        mutate { list -> list.filterNot { it.uri in stale } }
        return stale.size
    }

    fun mergeEntries(imported: List<DocEntry>) {
        mutate { current ->
            val map = LinkedHashMap<String, DocEntry>()
            current.forEach { map[it.uri] = it }
            for (inc in imported) {
                if (inc.uri.isBlank()) continue
                val existing = map[inc.uri]
                map[inc.uri] = if (existing == null) inc else existing.copy(
                    name = inc.name.ifBlank { existing.name },
                    sizeBytes = if (inc.sizeBytes >= 0) inc.sizeBytes else existing.sizeBytes,
                    lastOpenedAt = maxOf(existing.lastOpenedAt, inc.lastOpenedAt),
                    openCount = maxOf(existing.openCount, inc.openCount),
                    progressPercent = maxOf(existing.progressPercent, inc.progressPercent),
                    anchor = if (inc.progressPercent > existing.progressPercent) inc.anchor else existing.anchor,
                    favorite = existing.favorite || inc.favorite,
                    settings = inc.settings ?: existing.settings,
                    bookmarks = (existing.bookmarks + inc.bookmarks).distinctBy { it.id },
                    annotations = (existing.annotations + inc.annotations).distinctBy { it.id },
                    collections = (existing.collections + inc.collections).distinctBy { it.lowercase() }.take(24),
                    tags = (existing.tags + inc.tags).distinctBy { it.lowercase() }.take(24),
                )
            }
            map.values.sortedByDescending { it.lastOpenedAt }.take(MAX_ENTRIES)
        }
    }

    companion object {
        private const val KEY = "entries_v1"
        private const val MAX_ENTRIES = 300
    }
}

/** Offline, user-controlled backup of library metadata and reading settings (never the PIN). */
object BackupCodec {

    fun export(settings: AppSettings, entries: List<DocEntry>): String = JSONObject().apply {
        put("app", "InkDark")
        put("version", 1)
        put("exportedAt", System.currentTimeMillis())
        put("settings", appSettingsToJson(settings.copy(incognito = false)))
        put("entries", JSONArray().apply { entries.forEach { put(entryToJson(it)) } })
    }.toString(2)

    /** Returns a human summary. Throws [IllegalArgumentException] on malformed input. */
    fun import(json: String, prefs: Prefs, library: LibraryStore): String {
        val root = runCatching { JSONObject(json) }.getOrElse { throw IllegalArgumentException("Not a valid InkDark backup file") }
        if (root.optString("app") != "InkDark") throw IllegalArgumentException("This file was not exported by InkDark")
        val settingsObj = root.optJSONObject("settings")
        if (settingsObj != null) prefs.replaceAll(appSettingsFromJson(settingsObj))
        val arr = root.optJSONArray("entries") ?: JSONArray()
        val entries = (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { entryFromJson(it) } }
        library.mergeEntries(entries)
        return "Restored ${entries.size} ${if (entries.size == 1) "file" else "files"} and reading settings"
    }
}
