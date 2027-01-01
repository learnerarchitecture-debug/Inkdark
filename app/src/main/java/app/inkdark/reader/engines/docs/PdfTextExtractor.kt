package app.inkdark.reader.engines.docs

import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

/**
 * Pure-Kotlin PDF text extractor.
 *
 * Supports classic and xref-stream PDFs (objects are located by scanning `N G obj` headers and
 * decompressed object streams), FlateDecode / ASCIIHex / ASCII85 / RunLength streams, page trees,
 * font ToUnicode CMaps (bfchar/bfrange/codespacerange), WinAnsi/Differences simple encodings and
 * the text-showing operators (Tj, TJ, ', ", Td/TD/Tm/T-star). It does not render pages, images or
 * scanned pixels — PDFs without a text layer produce a clear "no extractable text" message. The
 * rendered page view uses Android's PdfRenderer; this extractor supplies searchable text and the
 * plain-text view.
 */
object PdfTextExtractor {

    private const val MAX_STREAM_BYTES = 64 * 1024 * 1024

    /** Extracted text plus the raw text layer of each page, aligned to page index. */
    data class PdfExtraction(val extracted: ExtractedText, val pageTexts: List<String>)

    private class PdfObj(val num: Int, val body: String) {
        val dict: String
        val stream: ByteArray?

        init {
            // Locate the `stream` keyword outside of the dictionary header.
            val sIdx = findKeyword(body, "stream")
            if (sIdx >= 0) {
                dict = body.substring(0, sIdx)
                var start = sIdx + 6
                if (start < body.length && body[start] == '\r') {
                    start++
                    if (start < body.length && body[start] == '\n') start++
                } else if (start < body.length && body[start] == '\n') {
                    start++
                }
                var end = body.indexOf("endstream", start)
                if (end < 0) end = body.length
                var e = end
                while (e > start && (body[e - 1] == '\n' || body[e - 1] == '\r')) e--
                stream = body.substring(start, e).toByteArray(Charsets.ISO_8859_1)
            } else {
                dict = body
                stream = null
            }
        }
    }

    fun extract(bytes: ByteArray): ExtractedText = extractWithPages(bytes).extracted

    fun extractWithPages(bytes: ByteArray): PdfExtraction {
        val latin = String(bytes, Charsets.ISO_8859_1)
        val headerIdx = latin.indexOf("%PDF-")
        if (headerIdx < 0 || headerIdx > 1024) {
            throw ExtractionException("This doesn't look like a valid PDF file.")
        }
        if (Regex("/Encrypt\\s").containsMatchIn(latin)) {
            throw ExtractionException("This PDF is encrypted or password-protected, so its text can't be extracted on-device.")
        }

        val objects = HashMap<Int, PdfObj>()
        val headerRegex = Regex("(?:^|[\\s>])(\\d+)\\s+(\\d+)\\s+obj\\b")
        var searchFrom = 0
        var scanned = 0
        while (scanned < 600_000) {
            val m = headerRegex.find(latin, searchFrom) ?: break
            val start = m.range.last + 1
            var end = latin.indexOf("endobj", start)
            if (end < 0) end = latin.length
            val num = m.groupValues[1].toIntOrNull()
            if (num != null && num > 0 && !objects.containsKey(num)) {
                objects[num] = PdfObj(num, latin.substring(start, end))
            }
            scanned++
            searchFrom = if (end > start) end + 6 else start
        }
        if (objects.isEmpty()) {
            throw ExtractionException("This PDF is damaged or uses a structure InkDark couldn't parse.")
        }

        // Expand compressed object streams (/Type /ObjStm), at most a couple of passes.
        repeat(2) {
            val objStms = objects.values.filter { Regex("/Type\\s*/ObjStm\\b").containsMatchIn(it.dict) }.toList()
            var added = false
            for (stm in objStms) {
                val data = decodeStream(stm, objects) ?: continue
                val text = String(data, Charsets.ISO_8859_1)
                val count = intInDict(stm.dict, "N") ?: continue
                val first = intInDict(stm.dict, "First") ?: continue
                if (first <= 0 || first > text.length) continue
                val header = text.substring(0, first).trim().split(Regex("\\s+"))
                val pairs = ArrayList<Pair<Int, Int>>()
                for (i in 0 until minOf(count, header.size / 2)) {
                    val objNum = header[i * 2].toIntOrNull() ?: continue
                    val off = header[i * 2 + 1].toIntOrNull() ?: continue
                    if (off >= 0) pairs += objNum to off
                }
                // Per ISO 32000 the offsets are byte offsets from the start of the decoded stream,
                // so the first object lands at /First. A few writers store them relative to /First
                // instead; pick the base that places every object inside the data section.
                val base = if (pairs.isNotEmpty() && pairs[0].second >= first) 0 else first
                for (i in pairs.indices) {
                    val (objNum, off) = pairs[i]
                    if (objects.containsKey(objNum)) continue
                    val objStart = base + off
                    if (objStart < first || objStart >= text.length) continue
                    val objEnd = if (i + 1 < pairs.size) (base + pairs[i + 1].second).coerceIn(objStart, text.length) else text.length
                    val body = text.substring(objStart, objEnd)
                    objects[objNum] = PdfObj(objNum, body)
                    added = true
                }
            }
            if (!added) return@repeat
        }

        // Walk the page tree (fall back to scanning /Type /Page objects in number order).
        val catalog = objects.values.firstOrNull { Regex("/Type\\s*/Catalog\\b").containsMatchIn(it.body) }
        val pages = ArrayList<PdfObj>()
        if (catalog != null) {
            val pagesRef = refInDict(catalog.body, "Pages")
            if (pagesRef != null) collectPages(pagesRef, objects, HashSet(), pages, 0)
        }
        if (pages.isEmpty()) {
            objects.values.filter { Regex("/Type\\s*/Page\\b").containsMatchIn(it.dict) }
                .sortedBy { it.num }
                .forEach { pages += it }
        }
        if (pages.isEmpty()) {
            throw ExtractionException("This PDF has no pages InkDark could read.")
        }

        val fontCache = HashMap<Int, FontDecoder>()
        val out = StringBuilder()
        var truncated = false
        val pagesToRead = minOf(pages.size, 5000)
        val pageTexts = ArrayList<String>(pagesToRead)

        for (pi in 0 until pagesToRead) {
            if (out.length >= TextSanitizer.MAX_CHARS) { truncated = true; break }
            val page = pages[pi]
            val fonts = resolvePageFonts(page, objects, fontCache)
            val contents = resolveContents(page, objects)
            if (contents.isEmpty()) {
                pageTexts += ""
                continue
            }
            val pageStart = out.length
            for (content in contents) {
                if (out.length >= TextSanitizer.MAX_CHARS) { truncated = true; break }
                runContent(content, fonts, out)
            }
            if (out.isNotEmpty()) {
                while (out.isNotEmpty() && out.last() == ' ') out.setLength(out.length - 1)
                if (!out.endsWith("\n")) out.append('\n')
                if (!out.endsWith("\n\n")) out.append('\n')
            }
            pageTexts += out.substring(pageStart.coerceAtMost(out.length))
        }

        if (out.isBlank()) {
            throw ExtractionException("This PDF has no extractable text — it may be scanned images. InkDark doesn't do OCR.")
        }
        val (text, cut) = TextSanitizer.normalize(out.toString())
        if (text.isBlank()) {
            throw ExtractionException("This PDF has no extractable text — it may be scanned images. InkDark doesn't do OCR.")
        }
        val label = if (pages.size == 1) "PDF · 1 page · extracted text" else "PDF · ${pages.size} pages · extracted text"
        return PdfExtraction(
            extracted = ExtractedText(text = text, metaLabel = label, truncated = truncated || cut),
            pageTexts = pageTexts,
        )
    }

    // ---------------------------------------------------------------------------------------
    // Object / dictionary helpers
    // ---------------------------------------------------------------------------------------

    private fun findKeyword(text: String, keyword: String): Int {
        var from = 0
        while (true) {
            val idx = text.indexOf(keyword, from)
            if (idx < 0) return -1
            val before = if (idx == 0) '\n' else text[idx - 1]
            val afterIdx = idx + keyword.length
            val after = if (afterIdx >= text.length) '\n' else text[afterIdx]
            val beforeOk = before.isWhitespace() || before == '>' || before == ']' || before == ')'
            val afterOk = after.isWhitespace() || after == '<' || after == '['
            // The idx >= 6 guard matters: regionMatches throws on a negative offset, and a
            // "stream" keyword found at index 1..5 would otherwise crash extraction.
            if (beforeOk && afterOk && !(keyword == "stream" && idx >= 6 && text[idx - 1] == 'd' && text.regionMatches(idx - 6, "endstream", 0, 9))) {
                return idx
            }
            from = idx + 1
        }
    }

    /**
     * Guarded charset lookup. Some names PDF fonts use ("x-MacRoman") are not present on every
     * runtime, and an unguarded Charset.forName would turn one legacy font into a wholesale
     * "format error reading" for the whole document.
     */
    private fun safeCharset(name: String): java.nio.charset.Charset =
        runCatching { java.nio.charset.Charset.forName(name) }.getOrElse {
            runCatching { java.nio.charset.Charset.forName("windows-1252") }
                .getOrElse { java.nio.charset.StandardCharsets.UTF_8 }
        }

    private fun intInDict(dict: String, key: String): Int? =
        Regex("/$key\\s+(\\d+)(?!\\s+\\d+\\s+R)").find(dict)?.groupValues?.get(1)?.toIntOrNull()

    private fun refInDict(dict: String, key: String): Int? =
        Regex("/$key\\s+(\\d+)\\s+\\d+\\s+R").find(dict)?.groupValues?.get(1)?.toIntOrNull()

    private fun resolveDictText(target: String, objects: Map<Int, PdfObj>): String {
        val ref = Regex("^\\s*(\\d+)\\s+\\d+\\s+R\\s*$").find(target)
        if (ref != null) {
            val obj = objects[ref.groupValues[1].toIntOrNull()] ?: return ""
            return obj.body
        }
        return target
    }

    private fun decodeStream(obj: PdfObj, objects: Map<Int, PdfObj>): ByteArray? {
        var data = obj.stream ?: return null
        // Trim to /Length when it is a sane value (repairs content containing "endstream").
        var declared = intInDict(obj.dict, "Length")
        if (declared == null) {
            val ref = Regex("/Length\\s+(\\d+)\\s+\\d+\\s+R").find(obj.dict)?.groupValues?.get(1)?.toIntOrNull()
            if (ref != null) declared = objects[ref]?.body?.trim()?.toIntOrNull()
        }
        if (declared != null && declared >= 0 && declared < data.size) {
            data = data.copyOf(declared)
        }
        val filterMatch = Regex("/Filter\\s*(\\[[^\\]]*\\]|/[A-Za-z0-9]+)").find(obj.dict) ?: return data
        val names = Regex("/([A-Za-z0-9]+)").findAll(filterMatch.groupValues[1]).map { it.groupValues[1] }.toList()
        for (name in names) {
            data = when (name) {
                "FlateDecode", "Fl" -> inflate(data) ?: return null
                "ASCIIHexDecode", "AHx" -> asciiHex(data)
                "ASCII85Decode", "A85" -> ascii85(data)
                "RunLengthDecode", "RL" -> runLength(data)
                else -> return null
            }
        }
        return data
    }

    private fun inflate(data: ByteArray): ByteArray? {
        fun run(nowrap: Boolean): ByteArray? {
            return try {
                val inflater = Inflater(nowrap)
                inflater.setInput(data)
                val out = ByteArrayOutputStream(data.size.coerceAtMost(1 shl 20).coerceAtLeast(64))
                val buf = ByteArray(16 * 1024)
                while (!inflater.finished()) {
                    val n = inflater.inflate(buf)
                    if (n > 0) {
                        out.write(buf, 0, n)
                        if (out.size() > MAX_STREAM_BYTES) return null
                    } else if (inflater.needsInput() || inflater.needsDictionary()) {
                        break
                    }
                }
                inflater.end()
                if (out.size() == 0 && data.isNotEmpty()) null else out.toByteArray()
            } catch (_: Exception) {
                null
            }
        }
        return run(false) ?: run(true)
    }

    private fun asciiHex(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var hi = -1
        for (b in data) {
            val c = b.toInt() and 0xFF
            if (c == '>'.code) break
            val v = when (c) {
                in '0'.code..'9'.code -> c - '0'.code
                in 'a'.code..'f'.code -> c - 'a'.code + 10
                in 'A'.code..'F'.code -> c - 'A'.code + 10
                else -> -1
            }
            if (v < 0) continue
            if (hi < 0) hi = v else {
                out.write((hi shl 4) or v)
                hi = -1
            }
        }
        if (hi >= 0) out.write(hi shl 4)
        return out.toByteArray()
    }

    private fun ascii85(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val group = IntArray(5)
        var count = 0
        var i = 0
        if (data.size >= 2 && data[0] == '<'.code.toByte() && data[1] == '~'.code.toByte()) i = 2
        while (i < data.size) {
            val c = data[i++].toInt() and 0xFF
            if (c <= ' '.code) continue
            if (c == '~'.code) break
            if (c == 'z'.code && count == 0) {
                repeat(4) { out.write(0) }
                continue
            }
            if (c < 33 || c > 117) continue
            group[count++] = c - 33
            if (count == 5) {
                var v = 0L
                for (g in group) v = v * 85 + g
                out.write((v shr 24).toInt())
                out.write((v shr 16).toInt())
                out.write((v shr 8).toInt())
                out.write(v.toInt())
                count = 0
            }
        }
        if (count > 1) {
            for (j in count until 5) group[j] = 84
            var v = 0L
            for (g in group) v = v * 85 + g
            for (j in 0 until count - 1) out.write((v shr (24 - 8 * j)).toInt())
        }
        return out.toByteArray()
    }

    private fun runLength(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < data.size) {
            val len = data[i++].toInt() and 0xFF
            if (len == 128) break
            if (len < 128) {
                val n = len + 1
                val end = minOf(i + n, data.size)
                out.write(data, i, end - i)
                i = end
            } else {
                if (i >= data.size) break
                val b = data[i++].toInt() and 0xFF
                repeat(257 - len) { out.write(b) }
            }
            if (out.size() > MAX_STREAM_BYTES) break
        }
        return out.toByteArray()
    }

    // ---------------------------------------------------------------------------------------
    // Page tree / resources
    // ---------------------------------------------------------------------------------------

    private fun collectPages(
        num: Int,
        objects: Map<Int, PdfObj>,
        visited: MutableSet<Int>,
        out: MutableList<PdfObj>,
        depth: Int,
    ) {
        if (depth > 64 || !visited.add(num)) return
        val obj = objects[num] ?: return
        val body = obj.body
        if (Regex("/Type\\s*/Pages\\b").containsMatchIn(body)) {
            val kidsIdx = body.indexOf("/Kids")
            if (kidsIdx >= 0) {
                val open = body.indexOf('[', kidsIdx)
                if (open >= 0) {
                    val close = body.indexOf(']', open)
                    val kids = body.substring(open + 1, if (close > open) close else body.length)
                    for (m in Regex("(\\d+)\\s+\\d+\\s+R").findAll(kids)) {
                        m.groupValues[1].toIntOrNull()?.let { collectPages(it, objects, visited, out, depth + 1) }
                    }
                }
            }
        } else if (Regex("/Type\\s*/Page\\b").containsMatchIn(body)) {
            out += obj
        }
    }

    private fun resolveContents(page: PdfObj, objects: Map<Int, PdfObj>): List<String> {
        val out = ArrayList<String>()
        val body = page.body
        val cIdx = body.indexOf("/Contents")
        if (cIdx < 0) return out
        var seg = body.substring(cIdx + 9, minOf(body.length, cIdx + 400))
        // Stop at the next dictionary key to avoid stealing references from other entries.
        val nextKey = Regex("\\s/[A-Za-z]").find(seg)
        if (nextKey != null) seg = seg.substring(0, nextKey.range.first)
        val refs = Regex("(\\d+)\\s+\\d+\\s+R").findAll(seg).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
        for (ref in refs) {
            val obj = objects[ref] ?: continue
            val data = decodeStream(obj, objects) ?: continue
            out += String(data, Charsets.ISO_8859_1)
        }
        return out
    }

    private fun resolvePageFonts(
        page: PdfObj,
        objects: Map<Int, PdfObj>,
        cache: MutableMap<Int, FontDecoder>,
    ): Map<String, FontDecoder> {
        val out = HashMap<String, FontDecoder>()
        val resourcesText = extractDictValue(page.body, "Resources", objects) ?: return out
        val fontDict = extractDictValue(resourcesText, "Font", objects) ?: return out
        for (m in Regex("/([A-Za-z0-9_.+-]+)\\s+(\\d+)\\s+\\d+\\s+R").findAll(fontDict)) {
            val name = decodeName(m.groupValues[1])
            val objNum = m.groupValues[2].toIntOrNull() ?: continue
            val decoder = cache.getOrPut(objNum) {
                val fontObj = objects[objNum]
                if (fontObj == null) FontDecoder.simple() else buildFontDecoder(fontObj, objects)
            }
            out[name] = decoder
        }
        return out
    }

    private fun extractDictValue(text: String, key: String, objects: Map<Int, PdfObj>, depth: Int = 0): String? {
        if (depth > 4) return null
        val m = Regex("/$key\\b").find(text) ?: return null
        var i = m.range.last + 1
        while (i < text.length && text[i].isWhitespace()) i++
        if (i >= text.length) return null
        if (text[i] == '<' && i + 1 < text.length && text[i + 1] == '<') {
            var level = 0
            val start = i
            while (i < text.length - 1) {
                if (text[i] == '<' && text[i + 1] == '<') { level++; i += 2; continue }
                if (text[i] == '>' && text[i + 1] == '>') {
                    level--
                    i += 2
                    if (level == 0) return text.substring(start, i)
                    continue
                }
                i++
            }
            return null
        }
        val ref = Regex("(\\d+)\\s+\\d+\\s+R").find(text, i) ?: return null
        if (ref.range.first != i) return null
        val obj = objects[ref.groupValues[1].toIntOrNull()] ?: return null
        return if (obj.stream != null) obj.dict else obj.body
    }

    // ---------------------------------------------------------------------------------------
    // Fonts / CMaps
    // ---------------------------------------------------------------------------------------

    private fun buildFontDecoder(fontObj: PdfObj, objects: Map<Int, PdfObj>): FontDecoder {
        val dict = fontObj.dict
        val subtype = Regex("/Subtype\\s*/([A-Za-z0-9]+)").find(dict)?.groupValues?.get(1)
        if (subtype == "Type0" && !Regex("/ToUnicode\\s+\\d+\\s+\\d+\\s+R").containsMatchIn(dict)) {
            // CID font without a ToUnicode map cannot be decoded reliably.
            return FontDecoder.empty()
        }
        var cmap: Map<Int, String>? = null
        var sizes: List<Int> = emptyList()
        val toUniRef = refInDict(dict, "ToUnicode")
        if (toUniRef != null) {
            val streamObj = objects[toUniRef]
            val data = streamObj?.let { decodeStream(it, objects) }
            if (data != null) {
                val parsed = parseCMap(String(data, Charsets.ISO_8859_1))
                cmap = parsed.first
                sizes = parsed.second
            }
        }
        val differences = HashMap<Int, String>()
        val enc = Regex("/Encoding\\s*(<<.*?>>|/[A-Za-z0-9]+)", RegexOption.DOT_MATCHES_ALL).find(dict)?.groupValues?.get(1)
        if (enc != null && enc.contains("Differences")) {
            val arr = enc.substringAfter("Differences").substringAfter('[').substringBefore(']')
            var code = 0
            for (tok in Regex("(\\d+)|/([^\\s/\\[\\]<>()]+)").findAll(arr)) {
                val num = tok.groupValues[1]
                val glyph = tok.groupValues[2]
                if (num.isNotEmpty()) {
                    code = num.toIntOrNull() ?: code
                } else if (glyph.isNotEmpty()) {
                    glyphToText(glyph)?.let { differences[code] = it }
                    code++
                }
            }
        }
        val base = when {
            enc != null && enc.contains("MacRomanEncoding") -> safeCharset("x-MacRoman")
            else -> safeCharset("windows-1252")
        }
        return FontDecoder(cmap, sizes, differences, base)
    }

    private class FontDecoder(
        private val cmap: Map<Int, String>?,
        private val sizes: List<Int>,
        private val differences: Map<Int, String>,
        private val base: java.nio.charset.Charset,
    ) {
        fun decode(bytes: ByteArray): String {
            if (bytes.isEmpty()) return ""
            if (cmap != null && cmap.isNotEmpty() && sizes.isNotEmpty()) {
                val sb = StringBuilder()
                var i = 0
                while (i < bytes.size) {
                    var matched = false
                    for (len in sizes) {
                        if (i + len > bytes.size) continue
                        var code = 0
                        for (k in 0 until len) code = (code shl 8) or (bytes[i + k].toInt() and 0xFF)
                        val mapped = cmap[code]
                        if (mapped != null) {
                            sb.append(mapped)
                            i += len
                            matched = true
                            break
                        }
                    }
                    if (!matched) {
                        if (sizes.firstOrNull() == 1) {
                            sb.append(decodeByte(bytes[i].toInt() and 0xFF))
                            i++
                        } else {
                            // Unknown 2-byte CID: skip one byte rather than losing the rest.
                            i++
                        }
                    }
                }
                return sb.toString()
            }
            val sb = StringBuilder(bytes.size)
            for (b in bytes) sb.append(decodeByte(b.toInt() and 0xFF))
            return sb.toString()
        }

        private fun decodeByte(code: Int): String {
            differences[code]?.let { return it }
            return String(byteArrayOf(code.toByte()), base)
        }

        companion object {
            fun empty(): FontDecoder = FontDecoder(null, emptyList(), emptyMap(), safeCharset("windows-1252"))
            fun simple(): FontDecoder = FontDecoder(null, emptyList(), emptyMap(), safeCharset("windows-1252"))
        }
    }

    private fun parseCMap(text: String): Pair<Map<Int, String>, List<Int>> {
        val map = HashMap<Int, String>()
        val sizeSet = LinkedHashSet<Int>()
        Regex("begincodespacerange(.*?)endcodespacerange", RegexOption.DOT_MATCHES_ALL).findAll(text).forEach { block ->
            for (m in Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>").findAll(block.groupValues[1])) {
                val loLen = m.groupValues[1].length
                val hiLen = m.groupValues[2].length
                if (loLen > 0 && loLen % 2 == 0) sizeSet += (loLen / 2).coerceIn(1, 4)
                if (hiLen > 0 && hiLen % 2 == 0) sizeSet += (hiLen / 2).coerceIn(1, 4)
            }
        }
        Regex("beginbfchar(.*?)endbfchar", RegexOption.DOT_MATCHES_ALL).findAll(text).forEach { block ->
            for (m in Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>").findAll(block.groupValues[1])) {
                val src = m.groupValues[1]
                val code = src.toIntOrNull(16) ?: continue
                map[code] = decodeCmapDest(m.groupValues[2])
                if (src.length % 2 == 0) sizeSet += (src.length / 2).coerceIn(1, 4)
            }
        }
        Regex("beginbfrange(.*?)endbfrange", RegexOption.DOT_MATCHES_ALL).findAll(text).forEach { block ->
            val tokens = Regex("<([0-9A-Fa-f]+)>|\\[|\\]").findAll(block.groupValues[1]).map { it.value }.toList()
            var i = 0
            while (i + 2 < tokens.size) {
                val loTok = tokens[i]
                val hiTok = tokens[i + 1]
                if (!loTok.startsWith("<") || !hiTok.startsWith("<")) { i++; continue }
                val loHex = loTok.trim('<', '>')
                val hiHex = hiTok.trim('<', '>')
                val lo = loHex.toIntOrNull(16)
                val hi = hiHex.toIntOrNull(16)
                if (lo == null || hi == null) { i++; continue }
                i += 2
                if (hi < lo || hi - lo > 65_536) continue
                if (loHex.length % 2 == 0) sizeSet += (loHex.length / 2).coerceIn(1, 4)
                val next = tokens.getOrNull(i)
                if (next == "[") {
                    i++
                    var code = lo
                    while (i < tokens.size && tokens[i] != "]" && code <= hi) {
                        val d = tokens[i]
                        if (d.startsWith("<")) {
                            map[code] = decodeCmapDest(d.trim('<', '>'))
                            code++
                        }
                        i++
                    }
                    if (i < tokens.size && tokens[i] == "]") i++
                } else if (next != null && next.startsWith("<")) {
                    val dstHex = next.trim('<', '>')
                    val baseStr = decodeCmapDest(dstHex)
                    if (baseStr.isNotEmpty()) {
                        for (code in lo..hi) {
                            val delta = code - lo
                            map[code] = if (delta == 0) baseStr else incrementLastChar(baseStr, delta)
                        }
                    }
                    i++
                }
            }
        }
        if (sizeSet.isEmpty()) {
            // Infer code length from the largest mapped key.
            val max = map.keys.maxOrNull() ?: 0
            sizeSet += when {
                max <= 0xFF -> 1
                max <= 0xFFFF -> 2
                max <= 0xFFFFFF -> 3
                else -> 4
            }
        }
        return map to sizeSet.sorted()
    }

    private fun incrementLastChar(s: String, delta: Int): String {
        if (s.isEmpty()) return s
        val chars = s.toCharArray()
        val last = chars[chars.size - 1].code
        val next = last + delta
        if (next <= 0xFFFF) chars[chars.size - 1] = next.toChar()
        return String(chars)
    }

    private fun decodeCmapDest(hex: String): String {
        val h = if (hex.length % 2 == 1) "0$hex" else hex
        if (h.length <= 2) {
            val code = h.toIntOrNull(16) ?: return ""
            return code.toChar().toString()
        }
        val bytes = ByteArray(h.length / 2)
        for (i in bytes.indices) {
            bytes[i] = h.substring(i * 2, i * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
        }
        val chars = CharArray(bytes.size / 2)
        for (i in chars.indices) {
            chars[i] = (((bytes[i * 2].toInt() and 0xFF) shl 8) or (bytes[i * 2 + 1].toInt() and 0xFF)).toChar()
        }
        return String(chars)
    }

    private fun decodeName(name: String): String {
        if (!name.contains('#')) return name
        val out = StringBuilder()
        var i = 0
        while (i < name.length) {
            if (name[i] == '#' && i + 2 < name.length) {
                val v = name.substring(i + 1, i + 3).toIntOrNull(16)
                if (v != null) { out.append(v.toChar()); i += 3; continue }
            }
            out.append(name[i]); i++
        }
        return out.toString()
    }

    private fun glyphToText(name: String): String? {
        if (name.length == 1) return name
        Regex("^uni([0-9A-Fa-f]{4,})$").find(name)?.let { m ->
            val hex = m.groupValues[1]
            val sb = StringBuilder()
            var i = 0
            while (i + 4 <= hex.length) {
                hex.substring(i, i + 4).toIntOrNull(16)?.let { sb.append(it.toChar()) }
                i += 4
            }
            if (sb.isNotEmpty()) return sb.toString()
        }
        Regex("^u([0-9A-Fa-f]{4,6})$").find(name)?.let { m ->
            m.groupValues[1].toIntOrNull(16)?.let { cp ->
                // Reject surrogates and out-of-range code points: Character.toChars throws
                // IllegalArgumentException for those, and one bad glyph name in a malformed
                // font's Differences array must not crash the whole extraction.
                if (cp in 0..0x10FFFF && cp !in 0xD800..0xDFFF) return String(Character.toChars(cp))
            }
        }
        return GLYPHS[name]
    }

    private val GLYPHS: Map<String, String> = buildMap {
        val basic = listOf(
            "space" to " ", "exclam" to "!", "quotedbl" to "\"", "numbersign" to "#", "dollar" to "$",
            "percent" to "%", "ampersand" to "&", "quotesingle" to "'", "parenleft" to "(", "parenright" to ")",
            "asterisk" to "*", "plus" to "+", "comma" to ",", "hyphen" to "-", "period" to ".",
            "slash" to "/", "zero" to "0", "one" to "1", "two" to "2", "three" to "3", "four" to "4",
            "five" to "5", "six" to "6", "seven" to "7", "eight" to "8", "nine" to "9", "colon" to ":",
            "semicolon" to ";", "less" to "<", "equal" to "=", "greater" to ">", "question" to "?",
            "at" to "@", "bracketleft" to "[", "backslash" to "\\", "bracketright" to "]",
            "asciicircum" to "^", "underscore" to "_", "grave" to "`", "braceleft" to "{", "bar" to "|",
            "braceright" to "}", "asciitilde" to "~",
            "quoteleft" to "\u2018", "quoteright" to "\u2019", "quotedblleft" to "\u201C",
            "quotedblright" to "\u201D", "quotesinglbase" to "\u201A", "quotedblbase" to "\u201E",
            "endash" to "\u2013", "emdash" to "\u2014", "bullet" to "\u2022", "ellipsis" to "\u2026",
            "dagger" to "\u2020", "daggerdbl" to "\u2021", "perthousand" to "\u2030",
            "guilsinglleft" to "\u2039", "guilsinglright" to "\u203A", "euro" to "\u20AC",
            "trademark" to "\u2122", "minus" to "\u2212", "florin" to "\u0192", "circumflex" to "\u02C6",
            "tilde" to "\u02DC", "scaron" to "\u0161", "Scaron" to "\u0160", "OE" to "\u0152",
            "oe" to "\u0153", "zcaron" to "\u017E", "Zcaron" to "\u017D", "Ydieresis" to "\u0178",
            "fi" to "fi", "fl" to "fl", "ff" to "ff", "ffi" to "ffi", "ffl" to "ffl",
            "nbspace" to " ", "sfthyphen" to "-", "periodcentered" to "\u00B7",
        )
        for ((k, v) in basic) put(k, v)
        val accents = mapOf(
            "acute" to "A", "grave" to "A", "circumflex" to "A", "dieresis" to "A", "ring" to "A", "cedilla" to "C",
            "ntilde" to "N", "otilde" to "O", "oslash" to "O", "ugrave" to "U", "uacute" to "U", "ucircumflex" to "U",
            "udieresis" to "U", "yacute" to "Y", "yodieresis" to "Y", "scaron" to "S", "zcaron" to "Z",
        )
        put("eacute", "\u00E9"); put("egrave", "\u00E8"); put("ecircumflex", "\u00EA"); put("edieresis", "\u00EB")
        put("aacute", "\u00E1"); put("agrave", "\u00E0"); put("acircumflex", "\u00E2"); put("adieresis", "\u00E4")
        put("aring", "\u00E5"); put("atilde", "\u00E3"); put("ccedilla", "\u00E7")
        put("iacute", "\u00ED"); put("igrave", "\u00EC"); put("icircumflex", "\u00EE"); put("idieresis", "\u00EF")
        put("oacute", "\u00F3"); put("ograve", "\u00F2"); put("ocircumflex", "\u00F4"); put("odieresis", "\u00F6")
        put("otilde", "\u00F5"); put("oslash", "\u00F8"); put("uacute", "\u00FA"); put("ugrave", "\u00F9")
        put("ucircumflex", "\u00FB"); put("udieresis", "\u00FC"); put("ntilde", "\u00F1")
        put("Eacute", "\u00C9"); put("Egrave", "\u00C8"); put("Aacute", "\u00C1"); put("Agrave", "\u00C0")
        put("Ccedilla", "\u00C7"); put("Ntilde", "\u00D1"); put("Oacute", "\u00D3"); put("Uacute", "\u00DA")
        accents.keys.forEach { /* keep map reference used */ }
    }

    // ---------------------------------------------------------------------------------------
    // Content stream interpretation
    // ---------------------------------------------------------------------------------------

    private sealed interface Value {
        data class Num(val v: Double) : Value
        data class Name(val v: String) : Value
        data class Str(val v: ByteArray) : Value
        data class Arr(val items: List<Value>) : Value
        data class Op(val v: String) : Value
    }

    private class Lexer(private val s: String) {
        var pos = 0

        fun next(): Value? {
            while (pos < s.length) {
                val c = s[pos]
                if (c.isWhitespace()) { pos++; continue }
                if (c == '%') {
                    while (pos < s.length && s[pos] != '\n' && s[pos] != '\r') pos++
                    continue
                }
                // Skipped iteratively on purpose: recursing once per character would blow the
                // stack on long runs of junk delimiters inside a damaged content stream.
                if (c == '{' || c == '}') { pos++; continue }
                if (c == '>' && !(pos + 1 < s.length && s[pos + 1] == '>')) { pos++; continue }
                return when (c) {
                    '/' -> readName()
                    '(' -> readLiteralString()
                    '<' -> {
                        if (pos + 1 < s.length && s[pos + 1] == '<') {
                            pos += 2
                            // Skip dictionary token as an operator-ish marker; content streams don't need nested dicts.
                            skipDict()
                            Value.Op("<<>>")
                        } else readHexString()
                    }
                    '[' -> { pos++; Value.Op("[") }
                    ']' -> { pos++; Value.Op("]") }
                    '>' -> { pos += 2; Value.Op(">>") }
                    else -> readRegular()
                }
            }
            return null
        }

        private fun readRegular(): Value {
            val start = pos
            while (pos < s.length) {
                val ch = s[pos]
                if (ch.isWhitespace() || ch in "/()<>[]{}%") break
                pos++
            }
            val tok = s.substring(start, pos)
            val d = tok.toDoubleOrNull()
            if (d != null) return Value.Num(d)
            return Value.Op(tok)
        }

        private fun readName(): Value {
            pos++ // skip '/'
            val sb = StringBuilder()
            while (pos < s.length) {
                val ch = s[pos]
                if (ch.isWhitespace() || ch in "/()<>[]{}%") break
                if (ch == '#') {
                    val hex = s.substring(pos + 1, minOf(s.length, pos + 3))
                    val v = hex.toIntOrNull(16)
                    if (v != null && hex.length == 2) { sb.append(v.toChar()); pos += 3; continue }
                }
                sb.append(ch)
                pos++
            }
            return Value.Name(sb.toString())
        }

        private fun readLiteralString(): Value {
            pos++ // '('
            val out = ByteArrayOutputStream()
            var depth = 1
            while (pos < s.length && depth > 0) {
                val ch = s[pos++]
                when (ch) {
                    '(' -> { depth++; out.write('('.code) }
                    ')' -> {
                        depth--
                        if (depth > 0) out.write(')'.code)
                    }
                    '\\' -> {
                        if (pos >= s.length) break
                        val e = s[pos++]
                        when (e) {
                            'n' -> out.write('\n'.code)
                            'r' -> out.write('\r'.code)
                            't' -> out.write('\t'.code)
                            'b' -> out.write('\b'.code)
                            'f' -> out.write(12)
                            '(' -> out.write('('.code)
                            ')' -> out.write(')'.code)
                            '\\' -> out.write('\\'.code)
                            '\r' -> { if (pos < s.length && s[pos] == '\n') pos++ }
                            '\n' -> Unit
                            in '0'..'7' -> {
                                var value = e - '0'
                                var digits = 1
                                while (digits < 3 && pos < s.length && s[pos] in '0'..'7') {
                                    value = value * 8 + (s[pos++] - '0')
                                    digits++
                                }
                                out.write(value and 0xFF)
                            }
                            else -> out.write(e.code and 0xFF)
                        }
                    }
                    else -> out.write(ch.code and 0xFF)
                }
            }
            return Value.Str(out.toByteArray())
        }

        private fun readHexString(): Value {
            pos++ // '<'
            val out = ByteArrayOutputStream()
            var hi = -1
            while (pos < s.length) {
                val ch = s[pos++]
                if (ch == '>') break
                val v = when (ch) {
                    in '0'..'9' -> ch - '0'
                    in 'a'..'f' -> ch - 'a' + 10
                    in 'A'..'F' -> ch - 'A' + 10
                    else -> -1
                }
                if (v < 0) continue
                if (hi < 0) hi = v else { out.write((hi shl 4) or v); hi = -1 }
            }
            if (hi >= 0) out.write(hi shl 4)
            return Value.Str(out.toByteArray())
        }

        private fun skipDict() {
            var depth = 1
            while (pos < s.length && depth > 0) {
                if (s[pos] == '<' && pos + 1 < s.length && s[pos + 1] == '<') { depth++; pos += 2 }
                else if (s[pos] == '>' && pos + 1 < s.length && s[pos + 1] == '>') { depth--; pos += 2 }
                else pos++
            }
        }

        fun skipInlineImage() {
            // Move past the `ID` keyword then skip binary data up to a whitespace-delimited `EI`.
            val idIdx = s.indexOf("ID", pos)
            if (idIdx < 0) { pos = s.length; return }
            var scan = idIdx + 2
            if (scan < s.length && s[scan].isWhitespace()) scan++
            while (scan + 2 < s.length) {
                if (s[scan] == 'E' && s[scan + 1] == 'I' && s[scan - 1].isWhitespace() && s[scan + 2].isWhitespace()) {
                    pos = scan + 2
                    return
                }
                scan++
            }
            pos = s.length
        }
    }

    private fun runContent(content: String, fonts: Map<String, FontDecoder>, out: StringBuilder) {
        val lexer = Lexer(content)
        val operands = ArrayList<Value>()
        var currentFont: FontDecoder = fonts.values.firstOrNull() ?: FontDecoder.simple()
        var fontSize = 12.0
        var leading = 0.0
        var tmX = 0.0
        var tmY: Double? = null
        var lastTmY: Double? = null
        var approxEndX = 0.0
        var lastShown = false

        fun newline() {
            if (out.isEmpty()) return
            while (out.isNotEmpty() && out.last() == ' ') out.setLength(out.length - 1)
            if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
        }

        fun space() {
            if (out.isEmpty()) return
            val last = out.last()
            if (last != ' ' && last != '\n' && last != '\t') out.append(' ')
        }

        fun show(value: Value.Str?, addText: String) {
            if (value == null || out.length >= TextSanitizer.MAX_CHARS) return
            if (addText.isEmpty()) return
            // Add spacing heuristics based on the current text matrix.
            if (lastShown) {
                val y = tmY
                val prevY = lastTmY
                if (y != null && prevY != null && kotlin.math.abs(y - prevY) > fontSize * 0.5) {
                    newline()
                } else if (tmX > approxEndX + fontSize * 0.18) {
                    space()
                }
            }
            out.append(addText)
            lastShown = true
            approxEndX = tmX + addText.length * fontSize * 0.5
            lastTmY = tmY
        }

        while (true) {
            val v = lexer.next() ?: break
            if (v is Value.Op) {
                when (v.v) {
                    "[" -> { operands.add(v); continue }
                    "]" -> {
                        val arr = ArrayList<Value>()
                        while (operands.isNotEmpty() && !(operands.last() is Value.Op && (operands.last() as Value.Op).v == "[")) {
                            arr.add(operands.removeAt(operands.size - 1))
                        }
                        if (operands.isNotEmpty()) operands.removeAt(operands.size - 1)
                        arr.reverse()
                        operands.add(Value.Arr(arr))
                        continue
                    }
                    "BI" -> { lexer.skipInlineImage(); operands.clear(); continue }
                    "Tf" -> {
                        val num = operands.lastOrNull() as? Value.Num
                        if (num != null) fontSize = num.v.coerceAtLeast(1.0)
                        val name = operands.getOrNull(operands.size - 2) as? Value.Name
                        if (name != null) fonts[name.v]?.let { currentFont = it }
                        operands.clear()
                        continue
                    }
                    "Td", "TD" -> {
                        val ty = (operands.getOrNull(operands.size - 1) as? Value.Num)?.v ?: 0.0
                        val tx = (operands.getOrNull(operands.size - 2) as? Value.Num)?.v ?: 0.0
                        if (v.v == "TD") leading = -ty
                        if (kotlin.math.abs(ty) > 0.01) {
                            newline()
                            tmX = 0.0
                            tmY = if (tmY != null) tmY!! + ty else ty
                            lastShown = false
                        } else {
                            if (tx > fontSize * 0.15) space()
                            tmX += tx
                        }
                        operands.clear()
                        continue
                    }
                    "T*" -> {
                        newline()
                        tmY = (tmY ?: 0.0) - leading
                        lastShown = false
                        operands.clear()
                        continue
                    }
                    "Tm" -> {
                        if (operands.size >= 6) {
                            val e = (operands[operands.size - 2] as? Value.Num)?.v ?: 0.0
                            val f = (operands[operands.size - 1] as? Value.Num)?.v ?: 0.0
                            tmX = e
                            tmY = f
                        }
                        operands.clear()
                        continue
                    }
                    "BT" -> {
                        operands.clear()
                        continue
                    }
                    "Tj" -> {
                        val str = operands.lastOrNull() as? Value.Str
                        if (str != null) show(str, currentFont.decode(str.v))
                        operands.clear()
                        continue
                    }
                    "TJ" -> {
                        val arr = operands.lastOrNull() as? Value.Arr
                        if (arr != null) {
                            for (item in arr.items) {
                                when (item) {
                                    is Value.Str -> show(item, currentFont.decode(item.v))
                                    is Value.Num -> if (item.v < -180) space()
                                    else -> Unit
                                }
                            }
                        }
                        operands.clear()
                        continue
                    }
                    "'" -> {
                        newline()
                        val str = operands.lastOrNull() as? Value.Str
                        if (str != null) show(str, currentFont.decode(str.v))
                        operands.clear()
                        continue
                    }
                    "\"" -> {
                        newline()
                        val str = operands.lastOrNull() as? Value.Str
                        if (str != null) show(str, currentFont.decode(str.v))
                        operands.clear()
                        continue
                    }
                    "ET", "q", "Q", "cm", "w", "J", "j", "M", "d", "ri", "i", "gs", "Tc", "Tw", "Tz", "TL", "Ts", "Tr", "rg", "RG", "g", "G", "k", "K", "cs", "CS", "sc", "SC", "scn", "SCN", "Do", "BDC", "EMC", "BMC", "MP", "DP", "sh", "re", "m", "l", "c", "v", "y", "h", "S", "s", "f", "F", "f*", "B", "B*", "b", "b*", "n", "W", "W*", "<<>>", ">>" -> {
                        operands.clear()
                        continue
                    }
                    else -> { operands.clear(); continue }
                }
            }
            operands.add(v)
            if (operands.size > 512) operands.removeAt(0)
        }
        newline()
    }
}
