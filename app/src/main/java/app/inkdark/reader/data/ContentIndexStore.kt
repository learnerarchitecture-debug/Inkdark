package app.inkdark.reader.data

import android.content.Context
import app.inkdark.reader.automation.CleanupLogic
import app.inkdark.reader.automation.DatedItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

data class ContentSnippet(
    val uri: String,
    val name: String,
    val text: String,
    val indexedAt: Long,
) {
    val normalized: String by lazy { text.lowercase(java.util.Locale.ROOT) }
}

data class ContentMatch(
    val uri: String,
    val name: String,
    val snippet: String,
    val matchCount: Int,
)

/**
 * Optional local full-text index for the library. Only text already opened in InkDark is indexed,
 * only the first [SNIPPET_CHARS] characters are kept, and everything lives in one app-private
 * JSON file. Incognito documents are never recorded. The index powers "search inside files"
 * without reading every document on every keystroke.
 *
 * All disk work (the startup load and every persist) runs on a single background thread: the
 * index file can be a few megabytes, and neither parsing nor writing it may happen on the main
 * thread. The in-memory state starts empty and is published once the load finishes, unless the
 * user already changed something in the meantime.
 */
class ContentIndexStore(context: Context) {

    private val file: File = File(context.applicationContext.filesDir, FILE_NAME)
    private val _snippets = MutableStateFlow<List<ContentSnippet>>(emptyList())
    val snippets: StateFlow<List<ContentSnippet>> = _snippets

    /** Set when the user recorded/removed/cleared before the background load finished. */
    private val dirty = AtomicBoolean(false)

    /**
     * Latest list waiting to be written. A persist that arrives while another write is running
     * replaces the pending list instead of being dropped, so the newest state always reaches
     * disk (the old AtomicBoolean guard silently discarded it).
     */
    private val pendingPersist = AtomicReference<List<ContentSnippet>?>(null)

    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "inkdark-content-index").apply { isDaemon = true }
    }

    init {
        // Parsing the index must not run on the main thread during Application startup.
        io.execute {
            val loaded = load()
            if (loaded.isNotEmpty() && !dirty.get()) _snippets.value = loaded
        }
    }

    fun record(uri: String, name: String, text: String) {
        if (uri.isBlank() || text.isBlank()) return
        val clean = text.replace("\r\n", "\n").replace('\r', '\n')
        if (clean.isBlank()) return
        val snippet = ContentSnippet(uri, name, clean.take(SNIPPET_CHARS), System.currentTimeMillis())
        val next = ArrayList(_snippets.value)
        next.removeAll { it.uri == uri }
        next.add(0, snippet)
        trim(next)
        val list = next.toList()
        _snippets.value = list
        dirty.set(true)
        persist(list)
    }

    fun remove(uri: String) {
        if (_snippets.value.none { it.uri == uri }) return
        val list = _snippets.value.filterNot { it.uri == uri }
        _snippets.value = list
        dirty.set(true)
        persist(list)
    }

    fun clear() {
        _snippets.value = emptyList()
        dirty.set(true)
        // Queue an empty write so a persist already in flight can't resurrect the old index.
        pendingPersist.set(emptyList())
        io.execute { drainPersist() }
    }

    /** Case-insensitive substring search across indexed text. Returns at most [limit] matches. */
    fun search(query: String, limit: Int = 60): List<ContentMatch> {
        val needle = query.trim().lowercase(java.util.Locale.ROOT)
        if (needle.length < 2) return emptyList()
        val out = ArrayList<ContentMatch>()
        for (snippet in _snippets.value) {
            val count = countOccurrences(snippet.normalized, needle)
            if (count <= 0) continue
            out += ContentMatch(
                uri = snippet.uri,
                name = snippet.name,
                snippet = snippetAround(snippet.text, needle, 120),
                matchCount = count,
            )
            if (out.size >= limit) break
        }
        return out
    }

    fun has(uri: String): Boolean = _snippets.value.any { it.uri == uri }

    /**
     * Prunes snippets older than [maxAgeDays] and keeps at most [maxEntries] newest snippets.
     * Non-positive/oversized limits disable that criterion. Returns the number removed.
     */
    fun prune(maxAgeDays: Int, maxEntries: Int, now: Long = System.currentTimeMillis()): Int {
        val current = _snippets.value
        if (current.isEmpty()) return 0
        val cap = if (maxEntries in 1 until MAX_ENTRIES) maxEntries else Int.MAX_VALUE
        if (maxAgeDays <= 0 && cap == Int.MAX_VALUE) return 0
        val items = current.map { DatedItem(key = it.uri, timestamp = it.indexedAt) }
        val stale = CleanupLogic.staleKeys(items, now, maxAgeDays = maxAgeDays, maxEntries = cap)
        if (stale.isEmpty()) return 0
        val next = current.filterNot { it.uri in stale }
        _snippets.value = next
        dirty.set(true)
        persist(next)
        return stale.size
    }

    /** Queues [prune] behind the startup load so auto-cleanup sees the loaded index. */
    fun pruneQueued(maxAgeDays: Int, maxEntries: Int) {
        io.execute { prune(maxAgeDays, maxEntries) }
    }

    private fun countOccurrences(haystack: String, needle: String): Int {
        var count = 0
        var idx = haystack.indexOf(needle)
        while (idx >= 0) {
            count++
            idx = haystack.indexOf(needle, idx + needle.length)
        }
        return count
    }

    private fun snippetAround(text: String, needle: String, radius: Int): String {
        val lower = text.lowercase(java.util.Locale.ROOT)
        val idx = lower.indexOf(needle)
        if (idx < 0) return text.take(radius * 2)
        // Lowercasing can change the string's length (e.g. Turkish İ becomes "i" + a combining
        // dot), so an index found in the lowercased copy doesn't reliably map back onto the
        // original. When the lengths differ, fall back to the text head instead of slicing at
        // a wrong — or out-of-range — position.
        if (lower.length != text.length) return text.take(radius * 2)
        val start = (idx - radius).coerceAtLeast(0)
        val end = (idx + needle.length + radius).coerceAtMost(text.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < text.length) "…" else ""
        return prefix + text.substring(start, end).replace("\n", " ") + suffix
    }

    private fun trim(list: ArrayList<ContentSnippet>) {
        while (list.size > MAX_ENTRIES) list.removeAt(list.lastIndex)
        var total = list.sumOf { it.text.length }
        while (total > MAX_TOTAL_CHARS && list.isNotEmpty()) {
            val removed = list.removeAt(list.lastIndex)
            total -= removed.text.length
        }
    }

    private fun load(): List<ContentSnippet> = runCatching {
        if (!file.exists()) return@runCatching emptyList()
        val root = JSONObject(file.readText(Charsets.UTF_8))
        val arr = root.optJSONArray("snippets") ?: JSONArray()
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val uri = o.optString("uri")
            if (uri.isBlank()) null else ContentSnippet(
                uri = uri,
                name = o.optString("name", "Untitled"),
                text = o.optString("text"),
                indexedAt = o.optLong("indexedAt", 0L),
            )
        }.filter { it.text.isNotBlank() }
    }.getOrDefault(emptyList())

    private fun persist(list: List<ContentSnippet>) {
        pendingPersist.set(list)
        io.execute { drainPersist() }
    }

    /** Runs on the single IO thread: writes the newest pending list, superseding older ones. */
    private fun drainPersist() {
        while (true) {
            val list = pendingPersist.getAndSet(null) ?: return
            try {
                val root = JSONObject().apply {
                    put("version", 1)
                    put("updatedAt", System.currentTimeMillis())
                    put("snippets", JSONArray().apply {
                        list.forEach {
                            put(JSONObject().apply {
                                put("uri", it.uri)
                                put("name", it.name)
                                put("text", it.text)
                                put("indexedAt", it.indexedAt)
                            })
                        }
                    })
                }
                val temp = File(file.parentFile, file.name + ".tmp")
                temp.writeText(root.toString(), Charsets.UTF_8)
                if (!temp.renameTo(file)) {
                    if (file.exists()) file.delete()
                    temp.renameTo(file)
                }
            } catch (_: Exception) {
                // A broken index must never break reading; the next record attempt rewrites it.
            }
        }
    }

    companion object {
        private const val FILE_NAME = "inkdark_content_index.json"
        private const val SNIPPET_CHARS = 24_000
        private const val MAX_ENTRIES = 120
        private const val MAX_TOTAL_CHARS = 2_400_000
    }
}