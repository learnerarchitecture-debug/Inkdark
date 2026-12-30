package app.inkdark.reader.engines.archive

import app.inkdark.reader.core.DocFormat
import app.inkdark.reader.engines.docs.ByteHelpers
import app.inkdark.reader.engines.docs.ExtractionException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

data class ArchiveEntry(val name: String, val size: Long)

data class ArchiveListing(
    val entries: List<ArchiveEntry>,
    val note: String? = null,
    val totalEntries: Int = entries.size,
)

/**
 * Read-only archive listing and entry preview for ZIP, TAR, GZ and TGZ files. RAR, 7z, BZ2
 * and XZ are recognised by the format registry but reported as unsupported with a clear
 * message. Everything is pure JVM and strictly size-capped.
 */
object ArchiveReader {

    const val MAX_ENTRIES = 5_000
    const val PREVIEW_CAP = 16 * 1024 * 1024
    private const val DECOMPRESS_CAP = 64 * 1024 * 1024

    fun list(bytes: ByteArray, format: DocFormat, fileName: String? = null): ArchiveListing {
        if (bytes.isEmpty()) throw ExtractionException("This archive is empty.")
        return when (format.badge.uppercase()) {
            "ZIP" -> listZip(bytes)
            "TAR" -> listTar(bytes)
            "GZ", "TGZ" -> listGzip(bytes, format, fileName)
            "RAR", "7Z", "BZ2", "XZ" -> throw unsupported(format.badge.uppercase())
            else -> when {
                isZip(bytes) -> listZip(bytes)
                looksLikeTar(bytes) -> listTar(bytes)
                isGzip(bytes) -> listGzip(bytes, format, fileName)
                else -> throw ExtractionException("This doesn't look like a ZIP, TAR or GZ archive InkDark can read.")
            }
        }
    }

    fun readEntry(
        bytes: ByteArray,
        format: DocFormat,
        entryName: String,
        fileName: String? = null,
        cap: Int = PREVIEW_CAP,
    ): ByteArray {
        if (bytes.isEmpty()) throw ExtractionException("This archive is empty.")
        val badge = format.badge.uppercase()
        return when (badge) {
            "ZIP" -> readZipEntry(bytes, entryName, cap)
            "TAR" -> readTarEntry(bytes, entryName, cap)
            "GZ", "TGZ" -> readGzipEntry(bytes, format, fileName, entryName, cap)
            "RAR", "7Z", "BZ2", "XZ" -> throw unsupported(badge)
            else -> when {
                isZip(bytes) -> readZipEntry(bytes, entryName, cap)
                looksLikeTar(bytes) -> readTarEntry(bytes, entryName, cap)
                isGzip(bytes) -> readGzipEntry(bytes, format, fileName, entryName, cap)
                else -> throw ExtractionException("This doesn't look like a ZIP, TAR or GZ archive InkDark can read.")
            }
        }
    }

    private fun unsupported(badge: String): ExtractionException = ExtractionException(
        when (badge) {
            "RAR" -> "RAR archives aren't supported yet. InkDark lists and previews ZIP, TAR, GZ and TGZ archives — extract this one with another app first."
            "7Z" -> "7Z archives aren't supported yet. InkDark lists and previews ZIP, TAR, GZ and TGZ archives — extract this one with another app first."
            "BZ2" -> "BZ2 files aren't supported yet. InkDark previews GZ, TGZ, ZIP and TAR archives."
            else -> "XZ files aren't supported yet. InkDark previews GZ, TGZ, ZIP and TAR archives."
        },
    )

    // ---------------------------------------------------------------------------------------
    // ZIP
    // ---------------------------------------------------------------------------------------

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte() || bytes[2] == 0x07.toByte())

    private fun listZip(bytes: ByteArray): ArchiveListing {
        val eocd = findEocd(bytes)
        if (eocd >= 0) {
            val parsed = parseCentralDirectory(bytes, eocd)
            if (parsed != null) return parsed
        }
        return fallbackZipStream(bytes)
    }

    private fun findEocd(bytes: ByteArray): Int {
        if (bytes.size < 22) return -1
        val minPos = maxOf(0, bytes.size - 22 - 65_535)
        for (i in bytes.size - 22 downTo minPos) {
            if (bytes[i] == 0x50.toByte() && bytes[i + 1] == 0x4B.toByte() &&
                bytes[i + 2] == 0x05.toByte() && bytes[i + 3] == 0x06.toByte()
            ) {
                val commentLen = ByteHelpers.u16le(bytes, i + 20)
                if (i + 22 + commentLen <= bytes.size) return i
            }
        }
        return -1
    }

    private fun readU64(bytes: ByteArray, off: Int): Long {
        if (off < 0 || off + 8 > bytes.size) return -1L
        var v = 0L
        for (i in 7 downTo 0) {
            v = (v shl 8) or (bytes[off + i].toLong() and 0xFF)
            if (v < 0) return -1L
        }
        return v
    }

    private fun parseCentralDirectory(bytes: ByteArray, eocd: Int): ArchiveListing? {
        var reportedTotal: Long = ByteHelpers.u16le(bytes, eocd + 10).toLong()
        var cdSize: Long = ByteHelpers.u32le(bytes, eocd + 12).toLong() and 0xFFFFFFFFL
        var cdOffset: Long = ByteHelpers.u32le(bytes, eocd + 16).toLong() and 0xFFFFFFFFL
        if (reportedTotal == 0xFFFFL || cdSize == 0xFFFFFFFFL || cdOffset == 0xFFFFFFFFL) {
            val locPos = eocd - 20
            if (locPos >= 0 && ByteHelpers.u32le(bytes, locPos) == 0x07064B50) {
                val z64 = readU64(bytes, locPos + 8)
                if (z64 >= 0 && z64 + 56 <= bytes.size && ByteHelpers.u32le(bytes, z64.toInt()) == 0x06064B50) {
                    val p = z64.toInt()
                    reportedTotal = readU64(bytes, p + 32)
                    cdSize = readU64(bytes, p + 40)
                    cdOffset = readU64(bytes, p + 48)
                }
            }
        }
        if (cdOffset < 0 || cdSize < 0 || cdOffset + cdSize > bytes.size || cdOffset > Int.MAX_VALUE) return null
        val entries = ArrayList<ArchiveEntry>()
        var p = cdOffset.toInt()
        val end = (cdOffset + cdSize).toInt()
        var totalFiles = 0
        var parsedAny = false
        while (p + 46 <= end && entries.size < MAX_ENTRIES) {
            if (ByteHelpers.u32le(bytes, p) != 0x02014B50) break
            val method = ByteHelpers.u16le(bytes, p + 10)
            var compSize = ByteHelpers.u32le(bytes, p + 20).toLong() and 0xFFFFFFFFL
            var uncompSize = ByteHelpers.u32le(bytes, p + 24).toLong() and 0xFFFFFFFFL
            val nameLen = ByteHelpers.u16le(bytes, p + 28)
            val extraLen = ByteHelpers.u16le(bytes, p + 30)
            val commentLen = ByteHelpers.u16le(bytes, p + 32)
            val nameStart = p + 46
            if (nameStart + nameLen + extraLen + commentLen > end) break
            val name = String(bytes, nameStart, nameLen, Charsets.UTF_8).replace('\\', '/')
            if (uncompSize == 0xFFFFFFFFL || compSize == 0xFFFFFFFFL || method == 0xFFFF) {
                var ep = nameStart + nameLen
                val extraEnd = ep + extraLen
                while (ep + 4 <= extraEnd) {
                    val id = ByteHelpers.u16le(bytes, ep)
                    val sz = ByteHelpers.u16le(bytes, ep + 2)
                    if (ep + 4 + sz > extraEnd) break
                    if (id == 0x0001) {
                        var q = ep + 4
                        val limit = ep + 4 + sz
                        if (uncompSize == 0xFFFFFFFFL && q + 8 <= limit) {
                            uncompSize = readU64(bytes, q)
                            q += 8
                        }
                        if (compSize == 0xFFFFFFFFL && q + 8 <= limit) {
                            compSize = readU64(bytes, q)
                            q += 8
                        }
                    }
                    ep += 4 + sz
                }
            }
            parsedAny = true
            if (!name.endsWith("/")) {
                totalFiles++
                if (entries.size < MAX_ENTRIES) {
                    entries += ArchiveEntry(name, uncompSize.coerceAtLeast(0L))
                }
            }
            p = nameStart + nameLen + extraLen + commentLen
        }
        if (!parsedAny && reportedTotal > 0) return null
        val notes = ArrayList<String>()
        if (totalFiles > entries.size) {
            notes += "Showing the first ${entries.size} of $totalFiles files"
        }
        val note = notes.joinToString(" · ").takeIf { it.isNotEmpty() }
        return ArchiveListing(entries, note, totalFiles)
    }

    private fun fallbackZipStream(bytes: ByteArray): ArchiveListing {
        val entries = ArrayList<ArchiveEntry>()
        var failed = false
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                while (entries.size < MAX_ENTRIES) {
                    val e = zis.nextEntry ?: break
                    val name = e.name.replace('\\', '/')
                    if (!e.isDirectory && !name.endsWith("/")) {
                        entries += ArchiveEntry(name, if (e.size >= 0) e.size else -1L)
                    }
                    zis.closeEntry()
                }
            }
        } catch (_: Exception) {
            failed = true
        }
        if (entries.isEmpty() && failed) {
            throw ExtractionException("This ZIP archive is damaged or uses an unsupported compression method.")
        }
        val note = if (entries.any { it.size < 0 }) "Some entry sizes couldn't be read" else null
        return ArchiveListing(entries, note, entries.size)
    }

    private fun readZipEntry(bytes: ByteArray, entryName: String, cap: Int): ByteArray {
        val wanted = entryName.replace('\\', '/')
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                while (true) {
                    val e = zis.nextEntry ?: break
                    val name = e.name.replace('\\', '/')
                    if (name == wanted) {
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(32 * 1024)
                        var total = 0
                        while (true) {
                            val r = zis.read(buf)
                            if (r < 0) break
                            if (total + r > cap) {
                                throw ExtractionException(tooBigMessage(cap))
                            }
                            out.write(buf, 0, r)
                            total += r
                        }
                        return out.toByteArray()
                    }
                    zis.closeEntry()
                }
            }
        } catch (e: ExtractionException) {
            throw e
        } catch (_: Exception) {
            throw ExtractionException("This archive entry couldn't be read — the ZIP file may be damaged.")
        }
        throw ExtractionException("That entry couldn't be found inside this archive.")
    }

    // ---------------------------------------------------------------------------------------
    // TAR
    // ---------------------------------------------------------------------------------------

    private class TarItem(val entry: ArchiveEntry, val dataStart: Int, val dataEnd: Int)

    private fun looksLikeTar(bytes: ByteArray): Boolean =
        bytes.size >= 512 && String(bytes, 257, 5, Charsets.ISO_8859_1) == "ustar"

    private fun cString(bytes: ByteArray, off: Int, maxLen: Int): String {
        var end = off
        val limit = minOf(bytes.size, off + maxLen)
        while (end < limit && bytes[end] != 0.toByte()) end++
        return String(bytes, off, end - off, Charsets.UTF_8)
    }

    private fun parseTarSize(bytes: ByteArray, off: Int): Long {
        if (off + 12 > bytes.size) return -1
        val first = bytes[off].toInt() and 0xFF
        if (first and 0x80 != 0) {
            if (first == 0xFF) return -1
            var v = 0L
            for (i in 1 until 12) {
                v = (v shl 8) or (bytes[off + i].toLong() and 0xFF)
                if (v < 0 || v > Int.MAX_VALUE) return -1
            }
            return v
        }
        var v = 0L
        var any = false
        for (i in 0 until 12) {
            val c = bytes[off + i].toInt() and 0xFF
            if (c == 0 || c == ' '.code) {
                if (any) break else continue
            }
            if (c < '0'.code || c > '7'.code) return -1
            v = (v shl 3) + (c - '0'.code)
            if (v > (1L shl 50)) return -1
            any = true
        }
        return if (any) v else 0L
    }

    private fun parsePaxPath(bytes: ByteArray, start: Int, len: Int): String? {
        val end = minOf(bytes.size, start + len)
        var p = start
        var path: String? = null
        while (p < end) {
            var q = p
            var recLen = 0
            while (q < end && bytes[q] != ' '.code.toByte() && bytes[q] != '\n'.code.toByte() && recLen < 10_000) {
                val c = bytes[q].toInt() and 0xFF
                if (c < '0'.code || c > '9'.code) break
                recLen = recLen * 10 + (c - '0'.code)
                q++
            }
            if (recLen <= 0 || p + recLen > end) break
            val recEnd = p + recLen
            if (q < recEnd && bytes[q] == ' '.code.toByte()) {
                val record = String(bytes, q + 1, recEnd - q - 1, Charsets.UTF_8).trimEnd('\n')
                val eq = record.indexOf('=')
                if (eq > 0 && record.substring(0, eq) == "path") {
                    path = record.substring(eq + 1)
                }
            }
            p = recEnd
        }
        return path
    }

    private fun scanTar(bytes: ByteArray, cap: Int = MAX_ENTRIES): Pair<List<TarItem>, Int> {
        val items = ArrayList<TarItem>()
        var totalFiles = 0
        var p = 0
        var guard = 0
        var pendingLongName: String? = null
        var pendingPaxPath: String? = null
        var sawHeader = false
        while (p + 512 <= bytes.size && guard++ < 200_000) {
            var allZero = true
            for (i in 0 until 512) {
                if (bytes[p + i] != 0.toByte()) {
                    allZero = false
                    break
                }
            }
            if (allZero) break
            val nameField = cString(bytes, p, 100)
            val size = parseTarSize(bytes, p + 124)
            if (size < 0) break
            val type = (bytes[p + 156].toInt() and 0xFF).toChar()
            val prefix = if (String(bytes, p + 257, 5, Charsets.ISO_8859_1) == "ustar") cString(bytes, p + 345, 155) else ""
            if (nameField.isEmpty() && prefix.isEmpty()) break
            val dataStart = p + 512
            if (size > Int.MAX_VALUE - 512) break
            val dataEnd = dataStart + size.toInt()
            if (dataEnd > bytes.size) break
            sawHeader = true
            when (type) {
                'L' -> {
                    val n = minOf(size.toInt(), 8192)
                    var e = 0
                    while (e < n && bytes[dataStart + e] != 0.toByte()) e++
                    pendingLongName = String(bytes, dataStart, e, Charsets.UTF_8)
                }
                'x', 'X' -> {
                    parsePaxPath(bytes, dataStart, size.toInt())?.let { pendingPaxPath = it }
                }
                'g' -> Unit
                '0', '\u0000', '7' -> {
                    val rawName = pendingPaxPath ?: pendingLongName ?: nameField
                    val name = if (pendingPaxPath == null && pendingLongName == null && prefix.isNotEmpty()) {
                        "$prefix/$nameField"
                    } else rawName
                    pendingLongName = null
                    pendingPaxPath = null
                    totalFiles++
                    if (items.size < cap) {
                        items += TarItem(ArchiveEntry(name.replace('\\', '/'), size), dataStart, dataEnd)
                    }
                }
                else -> {
                    pendingLongName = null
                    pendingPaxPath = null
                }
            }
            val next = dataStart.toLong() + ((size + 511L) / 512L) * 512L
            if (next > bytes.size) break
            p = next.toInt()
        }
        if (!sawHeader) {
            throw ExtractionException("This TAR archive is damaged, empty, or uses an unsupported extension.")
        }
        return items to totalFiles
    }

    private fun listTar(bytes: ByteArray): ArchiveListing {
        val (items, total) = scanTar(bytes)
        val entries = items.map { it.entry }
        val note = if (total > entries.size) "Showing the first ${entries.size} of $total files" else null
        return ArchiveListing(entries, note, total)
    }

    private fun readTarEntry(bytes: ByteArray, entryName: String, cap: Int): ByteArray {
        val (items, _) = scanTar(bytes)
        val target = items.firstOrNull { it.entry.name == entryName }
            ?: throw ExtractionException("That entry couldn't be found inside this archive.")
        val size = target.dataEnd - target.dataStart
        if (size > cap) throw ExtractionException(tooBigMessage(cap))
        return bytes.copyOfRange(target.dataStart, target.dataEnd)
    }

    // ---------------------------------------------------------------------------------------
    // GZ / TGZ
    // ---------------------------------------------------------------------------------------

    private fun isGzip(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()

    private fun gunzip(bytes: ByteArray, cap: Int): ByteArray {
        if (!isGzip(bytes)) throw ExtractionException("This doesn't look like a valid GZIP stream.")
        try {
            GZIPInputStream(ByteArrayInputStream(bytes)).use { gz ->
                return readBudgeted(gz, cap)
            }
        } catch (e: ExtractionException) {
            throw e
        } catch (_: Exception) {
            throw ExtractionException("This GZ file is damaged or isn't a valid GZIP stream.")
        }
    }

    private fun readBudgeted(input: InputStream, cap: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(32 * 1024)
        var total = 0
        while (true) {
            val r = input.read(buf)
            if (r < 0) break
            if (total + r > cap) throw ExtractionException(tooBigMessage(cap))
            out.write(buf, 0, r)
            total += r
        }
        return out.toByteArray()
    }

    private fun isTarGz(format: DocFormat, fileName: String?, decompressed: ByteArray?): Boolean {
        if (format.badge.uppercase() == "TGZ") return true
        val lower = fileName?.lowercase().orEmpty()
        if (lower.endsWith(".tar.gz") || lower.endsWith(".tgz")) return true
        return decompressed != null && looksLikeTar(decompressed)
    }

    private fun gzipInnerName(fileName: String?, format: DocFormat): String {
        val base = fileName?.substringAfterLast('/')?.substringAfterLast('\\')
        if (!base.isNullOrBlank()) {
            val lower = base.lowercase()
            if (lower.endsWith(".tar.gz")) return base.dropLast(7) + ".tar"
            if (lower.endsWith(".tgz")) return base.dropLast(4) + ".tar"
            if (lower.endsWith(".gz")) return base.dropLast(3).ifBlank { "decompressed" }
            if (lower.endsWith(".gzip")) return base.dropLast(5).ifBlank { "decompressed" }
        }
        return if (format.badge.uppercase() == "TGZ") "archive.tar" else "decompressed"
    }

    private fun listGzip(bytes: ByteArray, format: DocFormat, fileName: String?): ArchiveListing {
        if (!isGzip(bytes)) {
            throw ExtractionException("This doesn't look like a valid GZIP stream.")
        }
        // Fast path: .tgz / .tar.gz known from the name.
        val knownTar = format.badge.uppercase() == "TGZ" ||
            fileName?.lowercase()?.let { it.endsWith(".tar.gz") || it.endsWith(".tgz") } == true
        if (!knownTar) {
            // Peek at the start of the decompressed stream to see whether it is a TAR.
            val decompressed = gunzip(bytes, DECOMPRESS_CAP)
            if (looksLikeTar(decompressed)) {
                val (items, total) = scanTar(decompressed)
                val entries = items.map { it.entry }
                val note = if (total > entries.size) {
                    "Showing the first ${entries.size} of $total files"
                } else null
                return ArchiveListing(entries, note, total)
            }
            val name = gzipInnerName(fileName, format)
            val note = "GZIP-compressed file · ${decompressed.size} bytes decompressed · tap to preview"
            return ArchiveListing(listOf(ArchiveEntry(name, decompressed.size.toLong())), note, 1)
        }
        val tar = gunzip(bytes, DECOMPRESS_CAP)
        if (!looksLikeTar(tar)) {
            throw ExtractionException("This TAR.GZ file doesn't contain a TAR archive — it may be damaged.")
        }
        val (items, total) = scanTar(tar)
        val entries = items.map { it.entry }
        val note = if (total > entries.size) "Showing the first ${entries.size} of $total files" else null
        return ArchiveListing(entries, note, total)
    }

    private fun readGzipEntry(
        bytes: ByteArray,
        format: DocFormat,
        fileName: String?,
        entryName: String,
        cap: Int,
    ): ByteArray {
        val knownTar = format.badge.uppercase() == "TGZ" ||
            fileName?.lowercase()?.let { it.endsWith(".tar.gz") || it.endsWith(".tgz") } == true
        if (!knownTar) {
            // Decompress once and re-check whether it is actually a TAR in disguise.
            val decompressed = gunzip(bytes, cap.coerceAtLeast(PREVIEW_CAP))
            if (!looksLikeTar(decompressed)) {
                return decompressed
            }
            val (items, _) = scanTar(decompressed)
            val target = items.firstOrNull { it.entry.name == entryName }
                ?: throw ExtractionException("That entry couldn't be found inside this archive.")
            val size = target.dataEnd - target.dataStart
            if (size > cap) throw ExtractionException(tooBigMessage(cap))
            return decompressed.copyOfRange(target.dataStart, target.dataEnd)
        }
        val tar = gunzip(bytes, DECOMPRESS_CAP)
        if (!looksLikeTar(tar)) {
            throw ExtractionException("This TAR.GZ file doesn't contain a TAR archive — it may be damaged.")
        }
        return readTarEntry(tar, entryName, cap)
    }

    private fun tooBigMessage(cap: Int): String {
        val mb = (cap / (1024 * 1024)).coerceAtLeast(1)
        return "This file is over $mb MB, too large to preview inside InkDark."
    }
}
