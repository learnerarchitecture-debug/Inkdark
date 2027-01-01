package app.inkdark.reader.engines.docs

import java.security.MessageDigest

/**
 * Static facts about an opened document, shown in the "Info" sheet.
 *
 * @param name file name as opened.
 * @param sizeBytes on-disk size in bytes (may differ from the extracted text length).
 * @param formatLabel human label such as "EPUB" or "PDF".
 * @param encoding charset label used when decoding, when known.
 * @param characters length of the extracted text.
 * @param lines number of lines after newline normalization.
 * @param words whitespace-separated word count.
 * @param paragraphs blank-line separated chunks.
 * @param readingMinutes estimated reading time at 220 wpm, minimum 1 when there is text.
 * @param truncated true when extraction stopped early (size limits).
 * @param sha256 lowercase hex SHA-256 of the UTF-8 bytes of [text].
 * @param extraLines format-specific key/value lines appended to the info sheet.
 */
data class DocumentFacts(
    val name: String,
    val sizeBytes: Long,
    val formatLabel: String,
    val encoding: String,
    val characters: Int,
    val lines: Int,
    val words: Int,
    val paragraphs: Int,
    val readingMinutes: Int,
    val truncated: Boolean,
    val sha256: String,
    val extraLines: List<Pair<String, String>> = emptyList(),
)

/** Words per minute used for the reading-time estimate. */
private const val WORDS_PER_MINUTE = 220

object DocumentInspector {

    fun inspect(
        name: String,
        sizeBytes: Long,
        formatLabel: String,
        encoding: String,
        text: String,
        truncated: Boolean,
        extras: List<Pair<String, String>> = emptyList(),
    ): DocumentFacts {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val lines = if (normalized.isEmpty()) 0 else normalized.split('\n').size
        val words = if (normalized.isEmpty()) {
            0
        } else {
            normalized.split(Regex("\\s+")).count { it.isNotEmpty() }
        }
        // Paragraphs: chunks separated by one or more blank lines.
        val paragraphs = if (normalized.isBlank()) {
            0
        } else {
            normalized.split(Regex("\n\\s*\n")).count { it.isNotBlank() }
        }
        val readingMinutes = when {
            normalized.isEmpty() -> 0
            words == 0 -> 1
            else -> ((words + WORDS_PER_MINUTE - 1) / WORDS_PER_MINUTE).coerceAtLeast(1)
        }
        return DocumentFacts(
            name = name,
            sizeBytes = sizeBytes,
            formatLabel = formatLabel,
            encoding = encoding,
            characters = text.length,
            lines = lines,
            words = words,
            paragraphs = paragraphs,
            readingMinutes = readingMinutes,
            truncated = truncated,
            sha256 = sha256Hex(text),
            extraLines = extras,
        )
    }

    /** SHA-256 of the UTF-8 bytes of [text] as 64 lowercase hex characters. */
    fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(64)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            if (v < 0x10) sb.append('0')
            sb.append(Integer.toString(v, 16))
        }
        return sb.toString()
    }
}