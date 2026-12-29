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
            // Binary heuristic: NUL bytes in a non-UTF-16 file mean it is not text.
            if (looksBinary(bytes)) {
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

    private fun looksBinary(bytes: ByteArray): Boolean {
        val n = minOf(bytes.size, 8192)
        if (n == 0) return false
        var nul = 0
        for (i in 0 until n) if (bytes[i] == 0.toByte()) nul++
        return nul > 0 && nul * 100 / n > 2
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
