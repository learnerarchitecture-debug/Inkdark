package app.inkdark.reader.engines.docs

import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream

/** EPUB (OCF/ZIP container + OPF spine) text extraction. */
object EpubExtractor {

    fun extract(bytes: ByteArray): ExtractedText {
        val entries = ZipBytes.readEntries(bytes, { name ->
            name == "META-INF/container.xml" ||
                name.endsWith(".opf") ||
                name.endsWith(".xhtml") || name.endsWith(".html") || name.endsWith(".htm") ||
                name.endsWith(".ncx") || name.endsWith(".xml")
        }, maxEntryBytes = 24 * 1024 * 1024, maxTotalBytes = 128 * 1024 * 1024)
        if (entries.isEmpty()) {
            throw ExtractionException("This EPUB is damaged or empty — no readable entries were found.")
        }
        val container = entries["META-INF/container.xml"]?.let { String(it, Charsets.UTF_8) }
            ?: throw ExtractionException("This EPUB is missing its META-INF/container.xml file.")
        val containerDoc = Jsoup.parse(container, "", Parser.xmlParser())
        val opfPath = containerDoc.selectFirst("rootfile")?.attr("full-path")?.takeIf { it.isNotBlank() }
            ?: entries.keys.firstOrNull { it.endsWith(".opf") }
            ?: throw ExtractionException("This EPUB doesn't declare a package document (.opf).")
        val opfBytes = entries[opfPath] ?: throw ExtractionException("This EPUB is damaged — its package document is missing.")
        val opfDoc = Jsoup.parse(String(opfBytes, Charsets.UTF_8), "", Parser.xmlParser())

        val baseDir = opfPath.substringBeforeLast('/', "")
        val manifest = HashMap<String, Pair<String, String>>() // id -> (href, mediaType)
        for (item in opfDoc.getElementsByTag("item")) {
            val id = item.attr("id")
            val href = item.attr("href")
            val mediaType = item.attr("media-type")
            if (id.isNotBlank() && href.isNotBlank()) manifest[id] = href to mediaType
        }
        val spine = ArrayList<String>()
        for (ref in opfDoc.getElementsByTag("itemref")) {
            val idref = ref.attr("idref")
            manifest[idref]?.first?.let { spine += it }
        }
        if (spine.isEmpty()) {
            // Fall back to every HTML/XHTML manifest item in document order.
            manifest.values.filter { it.second.contains("html", ignoreCase = true) }.forEach { spine += it.first }
        }
        if (spine.isEmpty()) {
            throw ExtractionException("This EPUB's spine is empty — there is no reading order to follow.")
        }

        val title = opfDoc.getElementsByTag("dc:title").firstOrNull()?.text()?.takeIf { it.isNotBlank() }
        val out = ArrayList<String>()
        var chapters = 0
        for (href in spine) {
            // Spine hrefs may contain any percent-encoding (%20, %2C, UTF-8 escapes for
            // non-ASCII names…), not just %20 — decode all of it before matching the entry.
            val path = resolvePath(baseDir, percentDecode(href.substringBefore('#')))
            val data = entries[path] ?: continue
            val html = decodeText(data)
            val doc = Jsoup.parse(html, "")
            val bodyText = HtmlPlainText.toText(html)
            val chapterText = bodyText.trim()
            if (chapterText.isEmpty()) continue
            chapters++
            val heading = doc.selectFirst("h1, h2, h3")?.text()?.trim()
                ?.takeIf { it.isNotBlank() && it.length <= 120 }
            val sb = StringBuilder()
            if (heading != null && !chapterText.startsWith(heading)) sb.append(heading).append("\n\n")
            sb.append(chapterText)
            out += sb.toString()
            if (out.sumOf { it.length } > TextSanitizer.MAX_CHARS * 2) break
        }
        if (out.isEmpty()) {
            throw ExtractionException("This EPUB has no readable text chapters.")
        }
        val raw = buildString {
            if (title != null) append(title).append("\n\n")
            append(out.joinToString("\n\n"))
        }
        val (text, cut) = TextSanitizer.normalize(raw)
        val label = if (chapters == 1) "EPUB · 1 chapter · extracted text" else "EPUB · $chapters chapters · extracted text"
        return ExtractedText(text = text, metaLabel = label, truncated = cut)
    }

    /**
     * Percent-decodes a URI path: every valid %XX escape becomes its byte (multi-byte UTF-8
     * sequences reassemble correctly), literal characters pass through as UTF-8, and '+' stays
     * a literal plus (this is a path, not a form query). Invalid escapes pass through as-is.
     */
    private fun percentDecode(s: String): String {
        if (s.indexOf('%') < 0) return s
        val out = java.io.ByteArrayOutputStream(s.length)
        var i = 0
        while (i < s.length) {
            if (s[i] == '%' && i + 2 < s.length && s.substring(i + 1, i + 3).toIntOrNull(16) != null) {
                out.write(s.substring(i + 1, i + 3).toInt(16))
                i += 3
                continue
            }
            var j = i + 1
            while (j < s.length && !(s[j] == '%' && j + 2 < s.length && s.substring(j + 1, j + 3).toIntOrNull(16) != null)) j++
            out.write(s.substring(i, j).toByteArray(Charsets.UTF_8))
            i = j
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun resolvePath(baseDir: String, href: String): String {
        val merged = if (baseDir.isEmpty()) href else "$baseDir/$href"
        val parts = ArrayList<String>()
        for (seg in merged.replace('\\', '/').split('/')) {
            when (seg) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
                else -> parts += seg
            }
        }
        return parts.joinToString("/")
    }

    private fun decodeText(bytes: ByteArray): String {
        val head = String(bytes, 0, minOf(bytes.size, 300), Charsets.ISO_8859_1)
        val enc = Regex("encoding\\s*=\\s*[\"']([A-Za-z0-9._-]+)[\"']").find(head)?.groupValues?.get(1)
        val charset = runCatching { java.nio.charset.Charset.forName(enc ?: "UTF-8") }.getOrDefault(Charsets.UTF_8)
        return String(bytes, charset).removePrefix("\uFEFF")
    }
}

/** PalmDOC / MOBI e-book extraction (unencrypted, PalmDOC or uncompressed text records). */
object MobiExtractor {

    fun extract(bytes: ByteArray): ExtractedText {
        if (bytes.size < 90) throw ExtractionException("This MOBI file is too small to be valid.")
        val type = String(bytes, 60, 8, Charsets.ISO_8859_1)
        if (type != "BOOKMOBI" && type != "TEXtREAd") {
            throw ExtractionException("This doesn't look like a valid MOBI or PalmDOC file.")
        }
        val recordCount = ByteHelpers.u16be(bytes, 76)
        if (recordCount < 2) throw ExtractionException("This MOBI file has no text records.")
        val offsets = LongArray(recordCount + 1)
        for (i in 0 until recordCount) {
            val off = 78 + i * 8
            if (off + 4 > bytes.size) throw ExtractionException("This MOBI file is truncated.")
            offsets[i] = ByteHelpers.u32be(bytes, off)
        }
        offsets[recordCount] = bytes.size.toLong()
        if (offsets[0] < 0 || offsets[0] >= bytes.size) throw ExtractionException("This MOBI file has an invalid record table.")
        val rec0Start = offsets[0].toInt()
        val rec0End = offsets[1].toInt().coerceIn(rec0Start, bytes.size)
        val rec0 = bytes.copyOfRange(rec0Start, rec0End)
        if (rec0.size < 16) throw ExtractionException("This MOBI file is truncated.")

        val compression = ByteHelpers.u16be(rec0, 0)
        val textLength = ByteHelpers.u32be(rec0, 4).toInt()
        val textRecordCount = ByteHelpers.u16be(rec0, 8)
        val encryption = if (rec0.size >= 14) ByteHelpers.u16be(rec0, 12) else 0
        if (encryption != 0) {
            throw ExtractionException("This MOBI e-book is encrypted with DRM, so its text can't be extracted on-device.")
        }
        if (compression != 1 && compression != 2) {
            throw ExtractionException(
                if (compression == 17480) "This MOBI e-book uses HUFF/CDIC compression, which InkDark doesn't support yet."
                else "This MOBI e-book uses an unsupported compression type ($compression)."
            )
        }
        if (textRecordCount < 1 || textRecordCount > recordCount) {
            throw ExtractionException("This MOBI file's text record table is invalid.")
        }

        // MOBI header: text encoding and EXTH title.
        var encodingName = "windows-1252"
        var exthTitle: String? = null
        if (rec0.size >= 24 && String(rec0, 16, 4, Charsets.ISO_8859_1) == "MOBI") {
            val mobiHeaderLen = ByteHelpers.u32be(rec0, 20).toInt()
            val textEncoding = ByteHelpers.u32be(rec0, 28).toInt()
            if (textEncoding == 65001) encodingName = "UTF-8"
            if (rec0.size >= 16 + 132) {
                val exthFlags = ByteHelpers.u32be(rec0, 16 + 128)
                if ((exthFlags and 0x40L) != 0L && mobiHeaderLen > 0) {
                    val exthStart = 16 + mobiHeaderLen
                    if (exthStart + 12 <= rec0.size && String(rec0, exthStart, 4, Charsets.ISO_8859_1) == "EXTH") {
                        val count = ByteHelpers.u32be(rec0, exthStart + 8).toInt()
                        var p = exthStart + 12
                        var i = 0
                        while (i < count && p + 8 <= rec0.size) {
                            val kind = ByteHelpers.u32be(rec0, p).toInt()
                            val len = ByteHelpers.u32be(rec0, p + 4).toInt()
                            if (len < 8 || p + len > rec0.size) break
                            if (kind == 503 || kind == 100 || kind == 99) {
                                val value = String(rec0, p + 8, len - 8, runCatching { java.nio.charset.Charset.forName(encodingName) }.getOrDefault(Charsets.ISO_8859_1))
                                    .trimEnd('\u0000')
                                if (value.isNotBlank()) {
                                    if (kind == 503) exthTitle = value else if (exthTitle == null && kind == 100) exthTitle = value
                                }
                            }
                            p += len
                        }
                    }
                }
            }
        }

        val textBytes = ByteArrayOutputStream()
        for (i in 0 until textRecordCount) {
            val start = offsets[i + 1].toInt()
            val end = if (i + 1 < recordCount) offsets[i + 2].toInt().coerceIn(start, bytes.size) else bytes.size
            if (start !in bytes.indices || end <= start) continue
            val record = bytes.copyOfRange(start, end.coerceAtMost(bytes.size))
            val decoded = if (compression == 1) record else palmDocDecompress(record)
            textBytes.write(decoded)
            if (textBytes.size() >= textLength.coerceAtLeast(1) + 4096) break
        }
        var rawText = textBytes.toByteArray()
        if (textLength in 1 until rawText.size) rawText = rawText.copyOf(textLength)
        val charset = runCatching { java.nio.charset.Charset.forName(encodingName) }.getOrDefault(Charsets.ISO_8859_1)
        val html = String(rawText, charset)
        val plain = HtmlPlainText.toText(html)
        if (plain.isBlank()) {
            throw ExtractionException("This MOBI e-book contains no readable text.")
        }
        val pdbName = String(bytes, 0, 32, Charsets.ISO_8859_1).trim { it <= ' ' || it == '\u0000' }
        val heading = exthTitle?.takeIf { it.isNotBlank() } ?: pdbName.takeIf { it.isNotBlank() }
        val raw = buildString {
            if (heading != null) append(heading).append("\n\n")
            append(plain)
        }
        val (text, cut) = TextSanitizer.normalize(raw)
        return ExtractedText(text = text, metaLabel = "MOBI · extracted text", truncated = cut)
    }

    /** PalmDOC LZ77 decompression (compression type 2). */
    fun palmDocDecompress(input: ByteArray): ByteArray {
        var buf = ByteArray(maxOf(64, input.size * 2))
        var len = 0
        fun ensure(extra: Int) {
            if (len + extra > buf.size) {
                var next = maxOf(buf.size * 2, len + extra)
                next = minOf(next, 64 * 1024 * 1024 + 1)
                buf = buf.copyOf(next)
            }
        }
        fun emit(b: Int) {
            if (len > 64 * 1024 * 1024) return
            ensure(1)
            buf[len++] = b.toByte()
        }
        var i = 0
        while (i < input.size && len <= 64 * 1024 * 1024) {
            val c = input[i++].toInt() and 0xFF
            when {
                c in 1..8 -> {
                    val n = minOf(c, input.size - i)
                    if (n <= 0) break
                    ensure(n)
                    // ensure() caps the buffer at 64 MB+1, so never write past its (possibly
                    // capped) size — a crafted MOBI with one huge literal run used to reach
                    // System.arraycopy with len + n beyond the buffer and crash.
                    val writable = minOf(n, buf.size - len)
                    if (writable > 0) {
                        System.arraycopy(input, i, buf, len, writable)
                        len += writable
                    }
                    i += n
                    if (writable < n) break // buffer hit the hard cap; stop decompressing
                }
                c in 0x09..0x7F -> emit(c)
                c in 0x80..0xBF -> {
                    if (i >= input.size) break
                    val c2 = input[i++].toInt() and 0xFF
                    val pair = (c shl 8) or c2
                    val distance = (pair shr 3) and 0x7FF
                    val length = (pair and 7) + 3
                    var src = len - distance
                    if (distance > 0 && src >= 0) {
                        repeat(length) {
                            if (src < len) emit(buf[src++].toInt() and 0xFF) else emit(' '.code)
                        }
                    } else {
                        repeat(length) { emit(' '.code) }
                    }
                }
                else -> { // 0xC0..0xFF
                    emit(' '.code)
                    emit(c xor 0x80)
                }
            }
        }
        return buf.copyOf(len)
    }
}
