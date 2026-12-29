package app.inkdark.reader.update

import java.io.File
import java.security.MessageDigest
import java.util.Locale

/** A downloadable update package described by the release channel. */
data class ReleaseAsset(
    val name: String,
    val url: String,
    val size: Long,
    val digest: String?,
)

/** Latest available release: only the fields the app actually needs. */
data class ReleaseInfo(
    val version: String,
    val tagName: String,
    val notes: String,
    val publishedAt: String,
    val asset: ReleaseAsset,
)

enum class UpdatePhase { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, VERIFYING, READY, ERROR }

data class UpdateUiState(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val release: ReleaseInfo? = null,
    val progress: Float? = null,
    val message: String? = null,
    val lastCheckedAt: Long = 0L,
    val manual: Boolean = false,
    val retryDownload: Boolean = false,
)

/** Numeric version comparison: "v1.10.0" > "1.9.3". Suffixes after "-" or "+" are ignored. */
fun parseVersionParts(version: String): List<Int>? {
    val cleaned = version.trim().removePrefix("v").removePrefix("V")
        .substringBefore('-').substringBefore('+').substringBefore(' ')
    if (cleaned.isEmpty()) return null
    val parts = cleaned.split('.').map { it.toIntOrNull() ?: return null }
    if (parts.any { it < 0 }) return null
    return parts
}

/** Positive when [a] is newer than [b], negative when older, zero when equal or unparseable. */
fun compareVersions(a: String, b: String): Int {
    val pa = parseVersionParts(a) ?: return 0
    val pb = parseVersionParts(b) ?: return 0
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val diff = pa.getOrElse(i) { 0 } - pb.getOrElse(i) { 0 }
        if (diff != 0) return diff
    }
    return 0
}

/** Returns the 64-char lowercase hex digest from a "sha256:<hex>" value, or null if absent/malformed. */
fun parseSha256Digest(digest: String?): String? {
    if (digest == null) return null
    val trimmed = digest.trim()
    if (!trimmed.startsWith("sha256:", ignoreCase = true)) return null
    val hex = trimmed.substringAfter(':')
    if (hex.length != 64) return null
    if (hex.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return null
    return hex.lowercase()
}

private fun ByteArray.toHexString(): String =
    joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

fun sha256Hex(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buf = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buf)
            if (read < 0) break
            md.update(buf, 0, read)
        }
    }
    return md.digest().toHexString()
}

fun formatUpdateSize(bytes: Long): String = when {
    bytes <= 0L -> ""
    bytes < 1024 * 1024 -> "${(bytes + 1023) / 1024} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
