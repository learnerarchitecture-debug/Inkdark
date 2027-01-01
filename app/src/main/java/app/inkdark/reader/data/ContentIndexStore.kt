package app.inkdark.reader.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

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
 */
class ContentIndexStore(context: Context) {

    private val file: File = File(context.applicationContext.filesDir, FILE_NAME)
    private val loading = AtomicBoolean(false)
    private val _snippets = MutableStateFlow(load())
    val snippets: StateFlow<List<ContentSnippet>> = _snippets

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
        persist(list)
    }

    fun remove(uri: String) {
        if (_snippets.value.none { it.uri == uri }) return
        val list = _snippets.value.filterNot { it.uri == uri }
        _snippets.value = list
        persist(list)
    }

    fun clear() {
        _snippets.value = emptyList()
        runCatching { if (file.exists()) file.delete() }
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
        val idx = text.lowercase(java.util.Locale.ROOT).indexOf(needle)
        if (idx < 0) return text.take(radius * 2)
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
        if (!loading.compareAndSet(false, true)) return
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
        } finally {
            loading.set(false)
        }
    }

    companion object {
        private const val FILE_NAME = "inkdark_content_index.json"
        private const val SNIPPET_CHARS = 24_000
        private const val MAX_ENTRIES = 120
        private const val MAX_TOTAL_CHARS = 2_400_000
    }
}