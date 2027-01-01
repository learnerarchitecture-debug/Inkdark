package app.inkdark.reader.core

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * 100% offline text decoding: BOM sniffing, strict UTF-8 validation with a Windows-1252
 * fallback, manual override, binary detection and a memory-safe size cap.
 */
object TextDecode {

    const val MAX_CHARS = 2_500_000
    const val MAX_BYTES = 12 * 1024 * 1024

    val encodingOptions = listOf(
        "Auto", "UTF-8", "UTF-16", "UTF-16LE", "UTF-16BE", "Windows-1252", "ISO-8859-1",
    )

    data class Result(
        val text: String,
        val charsetLabel: String,
        val truncated: Boolean,
        val binary: Boolean,
    )

    fun decode(bytes: ByteArray, override: String = "Auto", truncatedBytes: Boolean = false): Result {
        val auto = override == "Auto" || override.isBlank()

        // Unambiguous binary formats (PDF, ZIP/EPUB/Office, images, archives, media) are
        // refused by magic bytes even when a provider supplied no extension or a generic MIME.
        // This check is not bypassed by an explicit encoding override.
        if (BinarySignatures.isKnownBinary(bytes)) {
            return Result("", "binary", truncatedBytes, binary = true)
        }

        // BOM
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            if (!auto && override != "UTF-8") {
                // explicit override wins over BOM
            } else {
                return finish(decodeWith(bytes, 3, charset("UTF-8"), strict = false), "UTF-8 (BOM)", truncatedBytes)
            }
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            if (auto || override == "UTF-16" || override == "UTF-16LE") {
                return finish(decodeWith(bytes, 2, charset("UTF-16LE"), strict = false), "UTF-16 LE (BOM)", truncatedBytes)
            }
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            if (auto || override == "UTF-16" || override == "UTF-16BE") {
                return finish(decodeWith(bytes, 2, charset("UTF-16BE"), strict = false), "UTF-16 BE (BOM)", truncatedBytes)
            }
        }

        if (auto) {
            // Binary heuristic: NUL bytes in a non-UTF-16 file mean it is not text. BOM-less
            // UTF-16 is also NUL-heavy, so it gets a second chance before being refused.
            if (isNulHeavy(bytes)) {
                val utf16 = utf16Text(bytes)
                if (utf16 != null) return finish(utf16.first, utf16.second, truncatedBytes)
                return Result("", "binary", truncatedBytes, binary = true)
            }
            // 1) strict UTF-8
            val utf8 = decodeStrict(bytes)
            if (utf8 != null) return finish(utf8, "UTF-8", truncatedBytes)
            // 2) Windows-1252 fallback
            val cp = decodeWith(bytes, 0, charset("windows-1252"), strict = false)
            return finish(cp, "Windows-1252", truncatedBytes)
        }

        val cs = when (override) {
            "UTF-8" -> charset("UTF-8")
            "UTF-16" -> charset("UTF-16")
            "UTF-16LE" -> charset("UTF-16LE")
            "UTF-16BE" -> charset("UTF-16BE")
            "Windows-1252" -> charset("windows-1252")
            "ISO-8859-1" -> charset("ISO-8859-1")
            else -> charset("UTF-8")
        }
        val decoded = decodeWith(bytes, 0, cs, strict = false)
        return finish(decoded, override, truncatedBytes)
    }

    private fun finish(text: String, label: String, truncatedBytes: Boolean): Result {
        val cut = if (text.length > MAX_CHARS) text.substring(0, MAX_CHARS) else text
        return Result(cut, label, truncatedBytes || text.length > MAX_CHARS, binary = false)
    }

    private fun isNulHeavy(bytes: ByteArray): Boolean {
        val n = minOf(bytes.size, 8192)
        if (n == 0) return false
        var nul = 0
        for (i in 0 until n) if (bytes[i] == 0.toByte()) nul++
        return nul > 0 && nul * 100 / n > 2
    }

    /**
     * Decodes BOM-less UTF-16 text. Only the better byte order is kept, and only when it
     * decodes to mostly ordinary text; random binary data scores far below the threshold.
     */
    private fun utf16Text(bytes: ByteArray): Pair<String, String>? {
        val n = minOf(bytes.size, 8192)
        if (n < 4) return null
        // Score the byte orders on an even-length sample, then decode the WHOLE file with the
        // winner — returning the sample itself would silently truncate any BOM-less UTF-16
        // document larger than ~8 KB.
        val sampleLen = if (n % 2 == 0) n else n - 1
        val sample = if (sampleLen == bytes.size) bytes else bytes.copyOf(sampleLen)
        val le = decodeWith(sample, 0, charset("UTF-16LE"), strict = false)
        val be = decodeWith(sample, 0, charset("UTF-16BE"), strict = false)
        val leScore = textScore(le)
        val beScore = textScore(be)
        return when {
            leScore >= beScore && leScore >= 0.8f ->
                decodeWith(bytes, 0, charset("UTF-16LE"), strict = false) to "UTF-16 LE (no BOM)"
            beScore > leScore && beScore >= 0.8f ->
                decodeWith(bytes, 0, charset("UTF-16BE"), strict = false) to "UTF-16 BE (no BOM)"
            else -> null
        }
    }

    /** Fraction of characters that are ordinary text (ASCII, Latin-1 and common punctuation). */
    private fun textScore(s: String): Float {
        if (s.isEmpty()) return 0f
        var good = 0
        for (c in s) {
            if (c == '\t' || c == '\n' || c == '\r' ||
                (c >= ' ' && c <= '\u007E') ||
                (c >= '\u00A0' && c <= '\u00FF') ||
                c == '\u2013' || c == '\u2014' || c == '\u2018' || c == '\u2019' ||
                c == '\u201C' || c == '\u201D' || c == '\u2026'
            ) good++
        }
        return good.toFloat() / s.length
    }

    private fun decodeStrict(bytes: ByteArray): String? = runCatching {
        val decoder = Charset.forName("UTF-8").newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        decoder.decode(ByteBuffer.wrap(bytes)).toString()
    }.getOrNull()

    private fun decodeWith(bytes: ByteArray, offset: Int, cs: Charset, strict: Boolean): String {
        val decoder = cs.newDecoder()
        if (strict) {
            decoder.onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        } else {
            decoder.onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE)
        }
        return decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
    }

    private fun charset(name: String): Charset = runCatching { Charset.forName(name) }.getOrElse { Charsets.UTF_8 }
}