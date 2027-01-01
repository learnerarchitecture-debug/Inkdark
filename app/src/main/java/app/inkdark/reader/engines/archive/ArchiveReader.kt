package app.inkdark.reader.engines.archive

import app.inkdark.reader.core.DocFormat
import app.inkdark.reader.engines.docs.ByteHelpers
import app.inkdark.reader.engines.docs.ExtractionException
import org.apache.commons.compress.PasswordRequiredException
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import java.util.zip.ZipInputStream

data class ArchiveEntry(val name: String, val size: Long, val encrypted: Boolean = false)

/** Thrown when a protected ZIP/7z needs the user's password. The password is never stored. */
class ArchivePasswordRequiredException(
    message: String,
    val format: String,
) : ExtractionException(message)

data class ArchiveListing(
    val entries: List<ArchiveEntry>,
    val note: String? = null,
    val totalEntries: Int = entries.size,
)

/**
 * Read-only archive listing and entry preview for ZIP, TAR, GZ, TGZ, BZ2, XZ and 7z files. RAR is
 * recognised by the format registry but reported as unsupported with a clear message. Reading 7z
 * needs a short-lived scratch file in the supplied cache directory (deleted right after); everything
 * is pure JVM and strictly size-capped.
 */
object ArchiveReader {

    const val MAX_ENTRIES = 5_000
    const val PREVIEW_CAP = 16 * 1024 * 1024
    private const val DECOMPRESS_CAP = 64 * 1024 * 1024

    fun list(
        bytes: ByteArray,
        format: DocFormat,
        fileName: String? = null,
        scratchDir: File? = null,
        password: String? = null,
    ): ArchiveListing {
        if (bytes.isEmpty()) throw ExtractionException("This archive is empty.")
        return when (format.badge.uppercase()) {
            "ZIP" -> listZip(bytes, password)
            "TAR" -> listTar(bytes)
            "GZ", "TGZ", "BZ2", "XZ" -> listSingleStream(bytes, format, fileName)
            "7Z" -> list7z(bytes, scratchDir, password)
            "RAR" -> throw unsupported()
            else -> when {
                isZip(bytes) -> listZip(bytes, password)
                looksLikeTar(bytes) -> listTar(bytes)
                isGzip(bytes) || isBz2(bytes) || isXz(bytes) -> listSingleStream(bytes, format, fileName)
                is7z(bytes) -> list7z(bytes, scratchDir, password)
                else -> throw ExtractionException("This doesn't look like a ZIP, TAR, GZ, BZ2, XZ or 7Z archive InkDark can read.")
            }
        }
    }

    fun readEntry(
        bytes: ByteArray,
        format: DocFormat,
        entryName: String,
        fileName: String? = null,
        cap: Int = PREVIEW_CAP,
        scratchDir: File? = null,
        password: String? = null,
    ): ByteArray {
        if (bytes.isEmpty()) throw ExtractionException("This archive is empty.")
        val badge = format.badge.uppercase()
        return when (badge) {
            "ZIP" -> readZipEntry(bytes, entryName, cap, password)
            "TAR" -> readTarEntry(bytes, entryName, cap)
            "GZ", "TGZ", "BZ2", "XZ" -> readSingleStreamEntry(bytes, format, fileName, entryName, cap)
            "7Z" -> read7zEntry(bytes, entryName, cap, scratchDir, password)
            "RAR" -> throw unsupported()
            else -> when {
                isZip(bytes) -> readZipEntry(bytes, entryName, cap, password)
                looksLikeTar(bytes) -> readTarEntry(bytes, entryName, cap)
                isGzip(bytes) || isBz2(bytes) || isXz(bytes) -> readSingleStreamEntry(bytes, format, fileName, entryName, cap)
                is7z(bytes) -> read7zEntry(bytes, entryName, cap, scratchDir, password)
                else -> throw ExtractionException("This doesn't look like a ZIP, TAR, GZ, BZ2, XZ or 7Z archive InkDark can read.")
            }
        }
    }

    private fun unsupported(): ExtractionException = ExtractionException(
        "RAR archives aren't supported yet — RAR is a proprietary format. InkDark lists and previews ZIP, TAR, GZ, TGZ, BZ2, XZ and 7Z archives; extract this RAR with another app first.",
    )

    // ---------------------------------------------------------------------------------------
    // ZIP
    // ---------------------------------------------------------------------------------------

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte() || bytes[2] == 0x07.toByte())

    private fun listZip(bytes: ByteArray, password: String?): ArchiveListing {
        val eocd = findEocd(bytes)
        if (eocd >= 0) {
            val parsed = parseCentralDirectory(bytes, eocd)
            if (parsed != null) {
                if (parsed.entries.any { it.encrypted } && password.isNullOrBlank()) {
                    throw ArchivePasswordRequiredException(
                        "This ZIP archive is password-protected. Enter its password to list and preview files.",
                        "ZIP",
                    )
                }
                return parsed
            }
        }
        return fallbackZipStream(bytes, password)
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

    private class ZipEntryInfo(
        val entry: ArchiveEntry,
        val method: Int,
        val crc: Long,
        val compressedSize: Long,
        val localOffset: Int,
        val aes: Boolean = false,
    )

    private fun parseCentralDirectory(bytes: ByteArray, eocd: Int): ArchiveListing? {
        val infos = parseZipCentrals(bytes, eocd) ?: return null
        val files = infos.filter { !it.entry.name.endsWith("/") }
        val entries = files.take(MAX_ENTRIES).map { it.entry }
        val totalFiles = files.size
        val note = if (totalFiles > entries.size) "Showing the first ${entries.size} of $totalFiles files" else null
        return ArchiveListing(entries, note, totalFiles)
    }

    private fun parseZipCentrals(bytes: ByteArray, eocd: Int): List<ZipEntryInfo>? {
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
        val infos = ArrayList<ZipEntryInfo>()
        var p = cdOffset.toInt()
        val end = (cdOffset + cdSize).toInt()
        var parsedAny = false
        while (p + 46 <= end && infos.size < MAX_ENTRIES) {
            if (ByteHelpers.u32le(bytes, p) != 0x02014B50) break
            val flags = ByteHelpers.u16le(bytes, p + 8)
            val method = ByteHelpers.u16le(bytes, p + 10)
            val crc = ByteHelpers.u32le(bytes, p + 16).toLong() and 0xFFFFFFFFL
            var compSize = ByteHelpers.u32le(bytes, p + 20).toLong() and 0xFFFFFFFFL
            var uncompSize = ByteHelpers.u32le(bytes, p + 24).toLong() and 0xFFFFFFFFL
            val nameLen = ByteHelpers.u16le(bytes, p + 28)
            val extraLen = ByteHelpers.u16le(bytes, p + 30)
            val commentLen = ByteHelpers.u16le(bytes, p + 32)
            val localOffset = ByteHelpers.u32le(bytes, p + 42)
            val nameStart = p + 46
            if (nameStart + nameLen + extraLen + commentLen > end) break
            val name = String(bytes, nameStart, nameLen, Charsets.UTF_8).replace('\\', '/')
            var aes = false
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
                    } else if (id == 0x9901) {
                        aes = true
                    }
                    ep += 4 + sz
                }
            }
            parsedAny = true
            if (!name.endsWith("/")) {
                infos += ZipEntryInfo(
                    entry = ArchiveEntry(
                        name = name,
                        size = uncompSize.coerceAtLeast(0L),
                        encrypted = flags and 0x1 != 0 || aes,
                    ),
                    method = method,
                    crc = crc,
                    compressedSize = compSize,
                    localOffset = localOffset,
                    aes = aes,
                )
            }
            p = nameStart + nameLen + extraLen + commentLen
        }
        if (!parsedAny && reportedTotal > 0) return null
        return infos
    }

    private fun fallbackZipStream(bytes: ByteArray, password: String?): ArchiveListing {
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
        } catch (e: Exception) {
            if (password.isNullOrBlank() && e.message?.contains("encrypt", ignoreCase = true) == true) {
                throw ArchivePasswordRequiredException(
                    "This ZIP archive is password-protected. Enter its password to list and preview files.",
                    "ZIP",
                )
            }
            failed = true
        }
        if (entries.isEmpty() && failed) {
            throw ExtractionException("This ZIP archive is damaged or uses an unsupported compression method.")
        }
        val note = if (entries.any { it.size < 0 }) "Some entry sizes couldn't be read" else null
        return ArchiveListing(entries, note, entries.size)
    }

    private fun readZipEntry(bytes: ByteArray, entryName: String, cap: Int, password: String?): ByteArray {
        val wanted = entryName.replace('\\', '/')
        val eocd = findEocd(bytes)
        if (eocd >= 0) {
            val infos = parseZipCentrals(bytes, eocd)
            if (infos != null) {
                val info = infos.firstOrNull { it.entry.name == wanted }
                if (info != null) {
                    if (info.entry.encrypted && password.isNullOrBlank()) {
                        throw ArchivePasswordRequiredException(
                            "This ZIP entry is password-protected. Enter the archive password to preview it.",
                            "ZIP",
                        )
                    }
                    return readZipEntryInfo(bytes, info, cap, password)
                }
            }
        }
        // Stream fallback for archives without a usable central directory.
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
        } catch (e: Exception) {
            if (password.isNullOrBlank() && e.message?.contains("encrypt", ignoreCase = true) == true) {
                throw ArchivePasswordRequiredException(
                    "This ZIP entry is password-protected. InkDark couldn't locate its central directory to decrypt it.",
                    "ZIP",
                )
            }
            throw ExtractionException("This archive entry couldn't be read — the ZIP file may be damaged.")
        }
        throw ExtractionException("That entry couldn't be found inside this archive.")
    }

    private fun readZipEntryInfo(bytes: ByteArray, info: ZipEntryInfo, cap: Int, password: String?): ByteArray {
        val offset = info.localOffset
        if (offset < 0 || offset + 30 > bytes.size || ByteHelpers.u32le(bytes, offset) != 0x04034B50) {
            throw ExtractionException("This ZIP entry's local header couldn't be read.")
        }
        val flags = ByteHelpers.u16le(bytes, offset + 6)
        val method = ByteHelpers.u16le(bytes, offset + 8)
        val nameLen = ByteHelpers.u16le(bytes, offset + 26)
        val extraLen = ByteHelpers.u16le(bytes, offset + 28)
        val dataStart = offset + 30 + nameLen + extraLen
        // 0 is valid: a stored empty entry (or an empty deflate stream) legitimately has a
        // zero compressed size, so the lower bound must be 0, not 1.
        val compSize = if (info.compressedSize in 0..Int.MAX_VALUE.toLong()) info.compressedSize.toInt() else -1
        if (compSize < 0 || dataStart + compSize > bytes.size) {
            throw ExtractionException("This ZIP entry's compressed size couldn't be read.")
        }
        if (info.aes || method == 99) {
            throw ExtractionException("This ZIP entry uses AES encryption, which InkDark can't decrypt yet. Traditional ZipCrypto-protected ZIP files are supported.")
        }
        val raw = bytes.copyOfRange(dataStart, dataStart + compSize)
        val decrypted = if (info.entry.encrypted) {
            if (password.isNullOrBlank()) {
                throw ArchivePasswordRequiredException("This ZIP entry is password-protected.", "ZIP")
            }
            ZipCryptoInputStream(ByteArrayInputStream(raw), password, info.crc, info.entry.size.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                .use { it.readBytes() }
        } else {
            raw
        }
        if (decrypted.size > cap) throw ExtractionException(tooBigMessage(cap))
        return if (method == 8) {
            // ZIP DEFLATE is raw deflate without a zlib header, so use a raw Inflater.
            InflaterInputStream(ByteArrayInputStream(decrypted), Inflater(true)).use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val r = input.read(buf)
                    if (r < 0) break
                    if (out.size() + r > cap) throw ExtractionException(tooBigMessage(cap))
                    out.write(buf, 0, r)
                }
                out.toByteArray()
            }
        } else if (method == 0) {
            decrypted
        } else {
            throw ExtractionException("This ZIP entry uses compression method $method, which InkDark can't read.")
        }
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
    // GZ / BZ2 / XZ single-stream decompression (and the TAR-inside variants)
    // ---------------------------------------------------------------------------------------

    private fun isGzip(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()

    private fun isBz2(bytes: ByteArray): Boolean =
        bytes.size >= 3 && bytes[0] == 'B'.code.toByte() && bytes[1] == 'Z'.code.toByte() && bytes[2] == 'h'.code.toByte()

    private fun isXz(bytes: ByteArray): Boolean =
        bytes.size >= 6 && bytes[0] == 0xFD.toByte() && bytes[1] == 0x37.toByte() && bytes[2] == 0x7A.toByte() &&
            bytes[3] == 0x58.toByte() && bytes[4] == 0x5A.toByte() && bytes[5] == 0x00.toByte()

    private fun codecName(bytes: ByteArray): String = when {
        isGzip(bytes) -> "GZIP"
        isBz2(bytes) -> "BZIP2"
        isXz(bytes) -> "XZ"
        else -> "compressed"
    }

    private fun decompress(bytes: ByteArray, cap: Int): ByteArray {
        val input = ByteArrayInputStream(bytes)
        val stream = when {
            isGzip(bytes) -> GZIPInputStream(input)
            isBz2(bytes) -> BZip2CompressorInputStream(input)
            isXz(bytes) -> XZCompressorInputStream(input)
            else -> throw ExtractionException("This doesn't look like a valid GZ, BZ2 or XZ stream.")
        }
        return stream.use {
            try {
                readBudgeted(it, cap)
            } catch (e: ExtractionException) {
                throw e
            } catch (_: Exception) {
                throw ExtractionException("This ${codecName(bytes)} file is damaged or isn't a valid stream.")
            }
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

    private fun tarHints(format: DocFormat, fileName: String?): Boolean {
        if (format.badge.uppercase() == "TGZ") return true
        val lower = fileName?.lowercase().orEmpty()
        return lower.endsWith(".tar.gz") || lower.endsWith(".tgz") ||
            lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") || lower.endsWith(".tbz") ||
            lower.endsWith(".tar.xz") || lower.endsWith(".txz")
    }

    private fun innerName(fileName: String?, format: DocFormat): String {
        val base = fileName?.substringAfterLast('/')?.substringAfterLast('\\')
        if (!base.isNullOrBlank()) {
            val lower = base.lowercase()
            for (ext in listOf(".tar.gz", ".tar.bz2", ".tar.xz", ".tgz", ".tbz2", ".tbz", ".txz")) {
                if (lower.endsWith(ext)) return base.dropLast(ext.length) + ".tar"
            }
            for (ext in listOf(".gz", ".gzip", ".bz2", ".xz")) {
                if (lower.endsWith(ext)) return base.dropLast(ext.length).ifBlank { "decompressed" }
            }
        }
        return "decompressed"
    }

    private fun listSingleStream(bytes: ByteArray, format: DocFormat, fileName: String?): ArchiveListing {
        val decompressed = decompress(bytes, DECOMPRESS_CAP)
        if (tarHints(format, fileName) || looksLikeTar(decompressed)) {
            val (items, total) = scanTar(decompressed)
            val entries = items.map { it.entry }
            val note = if (total > entries.size) "Showing the first ${entries.size} of $total files" else null
            return ArchiveListing(entries, note, total)
        }
        val name = innerName(fileName, format)
        val note = "${codecName(bytes)}-compressed file · ${decompressed.size} bytes decompressed · tap to preview"
        return ArchiveListing(listOf(ArchiveEntry(name, decompressed.size.toLong())), note, 1)
    }

    private fun readSingleStreamEntry(
        bytes: ByteArray,
        format: DocFormat,
        fileName: String?,
        entryName: String,
        cap: Int,
    ): ByteArray {
        val knownTar = tarHints(format, fileName)
        val decompressed = decompress(bytes, if (knownTar) DECOMPRESS_CAP else cap.coerceAtLeast(PREVIEW_CAP))
        if (knownTar || looksLikeTar(decompressed)) {
            val (items, _) = scanTar(decompressed)
            val target = items.firstOrNull { it.entry.name == entryName }
                ?: throw ExtractionException("That entry couldn't be found inside this archive.")
            val size = target.dataEnd - target.dataStart
            if (size > cap) throw ExtractionException(tooBigMessage(cap))
            return decompressed.copyOfRange(target.dataStart, target.dataEnd)
        }
        return decompressed
    }

    // ---------------------------------------------------------------------------------------
    // 7Z (the 7z library reads from a File, so a short-lived scratch file is required)
    // ---------------------------------------------------------------------------------------

    private fun is7z(bytes: ByteArray): Boolean =
        bytes.size >= 6 && bytes[0] == 0x37.toByte() && bytes[1] == 0x7A.toByte() && bytes[2] == 0xBC.toByte() &&
            bytes[3] == 0xAF.toByte() && bytes[4] == 0x27.toByte() && bytes[5] == 0x1C.toByte()

    private fun writeScratch(bytes: ByteArray, scratchDir: File?): File {
        val dir = scratchDir
            ?: throw ExtractionException("7z archives need a temporary working directory, which isn't available right now.")
        val f = File.createTempFile("inkdark-7z-", ".7z", dir)
        f.writeBytes(bytes)
        return f
    }

    private fun list7z(bytes: ByteArray, scratchDir: File?, password: String?): ArchiveListing {
        val file = writeScratch(bytes, scratchDir)
        try {
            val entries = ArrayList<ArchiveEntry>()
            var total = 0
            open7z(file, password).use { sevenZ ->
                var entry = sevenZ.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        total++
                        if (entries.size < MAX_ENTRIES) {
                            entries += ArchiveEntry(entry.name.replace('\\', '/'), entry.getSize())
                        }
                    }
                    entry = sevenZ.nextEntry
                }
            }
            val note = if (total > entries.size) "Showing the first ${entries.size} of $total files" else null
            return ArchiveListing(entries, note, total)
        } catch (e: ExtractionException) {
            throw e
        } catch (_: PasswordRequiredException) {
            throw ArchivePasswordRequiredException(
                "This 7Z archive is password-protected. Enter its password to list and preview files.",
                "7Z",
            )
        } catch (_: Exception) {
            throw ExtractionException("This 7Z archive is damaged, uses a compression method InkDark can't read, or needs a different password.")
        } finally {
            file.delete()
        }
    }

    private fun read7zEntry(bytes: ByteArray, entryName: String, cap: Int, scratchDir: File?, password: String?): ByteArray {
        val file = writeScratch(bytes, scratchDir)
        try {
            open7z(file, password).use { sevenZ ->
                var entry = sevenZ.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.replace('\\', '/') == entryName) {
                        return sevenZ.getInputStream(entry).use { input -> readBudgeted(input, cap) }
                    }
                    entry = sevenZ.nextEntry
                }
            }
        } catch (e: ExtractionException) {
            throw e
        } catch (_: PasswordRequiredException) {
            throw ArchivePasswordRequiredException(
                "This 7Z entry is password-protected. Enter the archive password to preview it.",
                "7Z",
            )
        } catch (_: Exception) {
            throw ExtractionException("This 7Z archive entry couldn't be read — the file may be damaged or the password is wrong.")
        } finally {
            file.delete()
        }
        throw ExtractionException("That entry couldn't be found inside this archive.")
    }

    private fun open7z(file: File, password: String?): SevenZFile =
        if (password.isNullOrBlank()) SevenZFile(file) else SevenZFile(file, password.toCharArray())

    private fun tooBigMessage(cap: Int): String {
        val mb = (cap / (1024 * 1024)).coerceAtLeast(1)
        return "This file is over $mb MB, too large to preview inside InkDark."
    }
}
