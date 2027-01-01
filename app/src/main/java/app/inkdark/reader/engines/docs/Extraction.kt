package app.inkdark.reader.engines.docs

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** User-facing extraction failure. The message is shown directly in the reader error state. */
open class ExtractionException(message: String) : Exception(message)

/** Result of an on-device text extraction. */
data class ExtractedText(
    val text: String,
    val metaLabel: String,
    val truncated: Boolean = false,
)

object TextSanitizer {

    const val MAX_CHARS = 2_500_000

    /**
     * Cleans extracted text: normalises line endings, drops control characters, trims trailing
     * whitespace per line, collapses runs of blank lines and enforces the character cap.
     * Set [collapseSpaces] to false for tab-separated table output.
     */
    fun normalize(raw: String, collapseSpaces: Boolean = true, preserveTabs: Boolean = true): Pair<String, Boolean> {
        val sb = StringBuilder(minOf(raw.length, MAX_CHARS + 64))
        val line = StringBuilder(160)
        var pendingBlank = false
        var hasContent = false
        var truncated = false
        var index = 0
        val n = raw.length
        while (index < n && sb.length <= MAX_CHARS) {
            var end = index
            while (end < n && raw[end] != '\n' && raw[end] != '\r') end++
            line.setLength(0)
            var prevSpace = false
            for (j in index until end) {
                val c = raw[j]
                when {
                    c == '\u0000' || c == '\uFEFF' -> Unit
                    c == '\u00A0' || c == '\t' && !preserveTabs -> {
                        if (!collapseSpaces || !prevSpace) { line.append(' '); prevSpace = true }
                    }
                    c == '\t' -> { line.append('\t'); prevSpace = false }
                    c < ' ' -> Unit
                    c == ' ' -> {
                        if (!collapseSpaces || !prevSpace) { line.append(' '); prevSpace = true }
                    }
                    else -> { line.append(c); prevSpace = false }
                }
            }
            // Advance past the line break (\r\n counts as one).
            index = end
            if (index < n) {
                if (raw[index] == '\r') {
                    index++
                    if (index < n && raw[index] == '\n') index++
                } else {
                    index++
                }
            }
            var start = 0
            while (start < line.length && line[start] == ' ') start++
            var stop = line.length
            while (stop > start && (line[stop - 1] == ' ' || line[stop - 1] == '\t')) stop--
            if (start >= stop) {
                if (hasContent) pendingBlank = true
                continue
            }
            if (hasContent) sb.append('\n')
            if (pendingBlank) {
                if (sb.isNotEmpty() && sb[sb.length - 1] != '\n') sb.append('\n') else sb.append('\n')
                pendingBlank = false
            }
            sb.append(line, start, stop)
            hasContent = true
            if (sb.length > MAX_CHARS) { truncated = true; sb.setLength(MAX_CHARS); break }
        }
        return sb.toString() to truncated
    }
}

/** Minimal, safe HTML-to-text conversion for e-books and extracted markup. */
object HtmlPlainText {

    private val BLOCK_TAGS = setOf(
        "p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "li", "tr", "table", "section",
        "article", "blockquote", "pre", "hr", "dt", "dd", "ul", "ol", "figure", "figcaption",
        "header", "footer", "aside", "nav", "main",
    )

    private val EXTRA_BREAK_TAGS = setOf("table", "section", "article", "ul", "ol", "hr", "header", "footer")

    fun toText(html: String, baseUri: String = ""): String {
        val doc = Jsoup.parse(html, baseUri)
        doc.select("script, style, noscript, svg").remove()
        val sb = StringBuilder()
        val body = doc.body()
        if (body != null) render(body, sb) else render(doc, sb)
        return sb.toString()
    }

    private fun render(node: Node, sb: StringBuilder) {
        when (node) {
            is TextNode -> {
                val text = node.wholeText
                if (text.isNotEmpty()) sb.append(text)
            }
            is Element -> {
                val tag = node.normalName()
                if (tag == "br") {
                    sb.append('\n')
                    return
                }
                if (tag == "td" || tag == "th") {
                    val startedRow = sb.isNotEmpty() && sb.last() != '\n'
                    if (startedRow) sb.append('\t')
                    for (child in node.childNodes()) render(child, sb)
                    return
                }
                val block = tag in BLOCK_TAGS
                if (block && sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                if (tag == "li") sb.append("• ")
                for (child in node.childNodes()) render(child, sb)
                if (block && sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                if (tag in EXTRA_BREAK_TAGS && sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
            }
            else -> {
                for (child in node.childNodes()) render(child, sb)
            }
        }
    }
}

/** Sequential ZIP entry reader with strict size caps for Office / EPUB / ODT extraction. */
object ZipBytes {

    fun readEntries(
        bytes: ByteArray,
        wanted: (String) -> Boolean,
        maxEntryBytes: Int = 32 * 1024 * 1024,
        maxTotalBytes: Int = 96 * 1024 * 1024,
        maxEntries: Int = 12_000,
    ): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        var total = 0
        var seen = 0
        try {
            java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes)).use { zis ->
                while (seen < maxEntries) {
                    val entry = zis.nextEntry ?: break
                    seen++
                    val name = entry.name.replace('\\', '/')
                    if (!entry.isDirectory && wanted(name)) {
                        val data = readLimited(zis, maxEntryBytes)
                        if (data != null) {
                            out[name] = data
                            total += data.size
                            if (total > maxTotalBytes) break
                        }
                    }
                    zis.closeEntry()
                }
            }
        } catch (e: ExtractionException) {
            throw e
        } catch (e: Exception) {
            throw ExtractionException("This ${"ZIP"} container could not be read — the file may be damaged or use an unsupported compression method.")
        }
        return out
    }

    fun listNames(bytes: ByteArray, maxEntries: Int = 5_000): List<String> {
        val names = ArrayList<String>()
        try {
            java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes)).use { zis ->
                while (names.size < maxEntries) {
                    val entry = zis.nextEntry ?: break
                    if (!entry.isDirectory) names += entry.name.replace('\\', '/')
                    zis.closeEntry()
                }
            }
        } catch (_: Exception) {
            // Return whatever was readable.
        }
        return names
    }

    fun readLimited(input: java.io.InputStream, cap: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val r = input.read(buf)
            if (r < 0) break
            if (total + r > cap) return null
            out.write(buf, 0, r)
            total += r
        }
        return out.toByteArray()
    }
}

object ByteHelpers {

    fun u16le(bytes: ByteArray, off: Int): Int =
        (bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8)

    fun u32le(bytes: ByteArray, off: Int): Int =
        (bytes[off].toInt() and 0xFF) or
            ((bytes[off + 1].toInt() and 0xFF) shl 8) or
            ((bytes[off + 2].toInt() and 0xFF) shl 16) or
            ((bytes[off + 3].toInt() and 0xFF) shl 24)

    fun u16be(bytes: ByteArray, off: Int): Int =
        ((bytes[off].toInt() and 0xFF) shl 8) or (bytes[off + 1].toInt() and 0xFF)

    fun u32be(bytes: ByteArray, off: Int): Long =
        (((bytes[off].toInt() and 0xFF).toLong() shl 24) or
            ((bytes[off + 1].toInt() and 0xFF).toLong() shl 16) or
            ((bytes[off + 2].toInt() and 0xFF).toLong() shl 8) or
            (bytes[off + 3].toInt() and 0xFF).toLong())

    fun u64le(bytes: ByteArray, off: Int): Long {
        var r = 0L
        for (i in 7 downTo 0) r = (r shl 8) or (bytes[off + i].toLong() and 0xFF)
        return r
    }

    fun decodeUtf16le(bytes: ByteArray, off: Int, len: Int): String {
        val chars = CharArray(len / 2)
        for (i in chars.indices) chars[i] = u16le(bytes, off + i * 2).toChar()
        return String(chars)
    }

    fun indexOf(bytes: ByteArray, pattern: ByteArray, from: Int = 0): Int {
        if (pattern.isEmpty()) return from
        val last = bytes.size - pattern.size
        var i = from.coerceAtLeast(0)
        outer@ while (i <= last) {
            for (j in pattern.indices) {
                if (bytes[i + j] != pattern[j]) { i++; continue@outer }
            }
            return i
        }
        return -1
    }
}
