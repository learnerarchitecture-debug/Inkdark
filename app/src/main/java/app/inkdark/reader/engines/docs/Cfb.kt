package app.inkdark.reader.engines.docs

import java.io.ByteArrayOutputStream

/**
 * Minimal read-only reader for OLE Compound File Binary (CFB) containers — the wrapper used by
 * legacy Office formats (.doc, .xls, .ppt). Supports 512- and 4096-byte sectors, FAT chains,
 * mini-FAT mini streams and directory entries. Purely defensive against malformed input.
 */
class CfbFile private constructor(
    private val bytes: ByteArray,
    private val sectorSize: Int,
    private val miniSectorSize: Int,
    private val miniCutoff: Int,
    private val fat: IntArray,
    private val miniFat: IntArray,
    private val entries: List<DirEntry>,
    private val miniStream: ByteArray,
) {

    data class DirEntry(
        val name: String,
        val type: Int,
        val startSector: Int,
        val size: Long,
    )

    fun streamNames(): List<String> = entries.filter { it.type == 2 && it.name.isNotEmpty() }.map { it.name }

    fun stream(name: String): ByteArray? {
        val entry = entries.firstOrNull { it.type == 2 && it.name.equals(name, ignoreCase = true) } ?: return null
        if (entry.size <= 0L) return ByteArray(0)
        val size = entry.size.coerceAtMost(MAX_STREAM_BYTES.toLong()).toInt()
        if (size < miniCutoff) {
            return readMiniChain(entry.startSector, size)
        }
        return readChain(entry.startSector, size)
    }

    private fun readChain(start: Int, size: Int): ByteArray {
        val out = ByteArrayOutputStream(minOf(size, 1 shl 20))
        var sector = start
        var remaining = size
        var guard = 0
        val maxSteps = fat.size + 4
        while (remaining > 0 && sector >= 0 && guard++ < maxSteps) {
            val chunk = readSector(sector) ?: throw ExtractionException("This document container is damaged or truncated.")
            val take = minOf(remaining, chunk.size)
            out.write(chunk, 0, take)
            remaining -= take
            if (sector >= fat.size) break
            sector = fat[sector]
            if (sector == END_OF_CHAIN || sector == FREE_SECT) break
        }
        if (remaining > 0) throw ExtractionException("This document container is damaged or truncated.")
        return out.toByteArray()
    }

    private fun readMiniChain(start: Int, size: Int): ByteArray {
        val out = ByteArrayOutputStream(minOf(size, 1 shl 16))
        var miniSector = start
        var remaining = size
        var guard = 0
        val maxSteps = miniFat.size + 4
        while (remaining > 0 && miniSector >= 0 && guard++ < maxSteps) {
            val offset = miniSector * miniSectorSize
            if (offset < 0 || offset >= miniStream.size) {
                throw ExtractionException("This document container is damaged or truncated.")
            }
            val take = minOf(remaining, miniSectorSize, miniStream.size - offset)
            out.write(miniStream, offset, take)
            remaining -= take
            if (miniSector >= miniFat.size) break
            miniSector = miniFat[miniSector]
            if (miniSector == END_OF_CHAIN || miniSector == FREE_SECT) break
        }
        if (remaining > 0) throw ExtractionException("This document container is damaged or truncated.")
        return out.toByteArray()
    }

    private fun readSector(id: Int): ByteArray? {
        if (id < 0) return null
        val offset = (id.toLong() + 1L) * sectorSize.toLong()
        if (offset < 0 || offset + sectorSize > bytes.size) return null
        return bytes.copyOfRange(offset.toInt(), offset.toInt() + sectorSize)
    }

    companion object {

        private const val END_OF_CHAIN = -2
        private const val FREE_SECT = -1
        private const val MAX_STREAM_BYTES = 256 * 1024 * 1024

        private val SIGNATURE = byteArrayOf(
            0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(),
            0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte(),
        )

        fun isCfb(bytes: ByteArray): Boolean {
            if (bytes.size < 8) return false
            for (i in SIGNATURE.indices) if (bytes[i] != SIGNATURE[i]) return false
            return true
        }

        fun openOrThrow(bytes: ByteArray): CfbFile {
            if (!isCfb(bytes)) {
                throw ExtractionException("This file isn't a valid legacy Office document.")
            }
            if (bytes.size < 512) throw ExtractionException("This document container is damaged or truncated.")
            val sectorShift = ByteHelpers.u16le(bytes, 0x1E)
            if (sectorShift != 9 && sectorShift != 12) {
                throw ExtractionException("This document container uses an unsupported sector size.")
            }
            val sectorSize = 1 shl sectorShift
            val miniShift = ByteHelpers.u16le(bytes, 0x20)
            val miniSectorSize = 1 shl miniShift.coerceIn(3, 9)
            val numFatSectors = ByteHelpers.u32le(bytes, 0x2C)
            val firstDirSector = ByteHelpers.u32le(bytes, 0x30)
            val miniCutoff = ByteHelpers.u32le(bytes, 0x38)
            val firstMiniFatSector = ByteHelpers.u32le(bytes, 0x3C)
            val numMiniFatSectors = ByteHelpers.u32le(bytes, 0x40)
            val firstDifatSector = ByteHelpers.u32le(bytes, 0x44)
            val numDifatSectors = ByteHelpers.u32le(bytes, 0x48)

            fun sector(id: Int): ByteArray? {
                val off = (id.toLong() + 1L) * sectorSize.toLong()
                if (id < 0 || off < 0 || off + sectorSize > bytes.size) return null
                return bytes.copyOfRange(off.toInt(), off.toInt() + sectorSize)
            }

            // DIFAT: 109 entries in header + linked DIFAT sectors.
            val fatSectorIds = ArrayList<Int>()
            for (i in 0 until 109) {
                val v = ByteHelpers.u32le(bytes, 0x4C + i * 4)
                if (v >= 0) fatSectorIds += v
            }
            var difat = firstDifatSector
            var difatGuard = 0
            val perDifat = sectorSize / 4 - 1
            while (difat >= 0 && difatGuard < 4096 && difatGuard < numDifatSectors + 8) {
                val s = sector(difat) ?: break
                for (i in 0 until perDifat) {
                    val v = ByteHelpers.u32le(s, i * 4)
                    if (v >= 0) fatSectorIds += v
                }
                difat = ByteHelpers.u32le(s, perDifat * 4)
                difatGuard++
            }
            val fatList = ArrayList<Int>()
            for (sid in fatSectorIds) {
                if (numFatSectors > 0 && fatList.size >= numFatSectors * (sectorSize / 4)) break
                val s = sector(sid) ?: continue
                for (i in 0 until sectorSize / 4) {
                    fatList += ByteHelpers.u32le(s, i * 4)
                    if (fatList.size > 4_000_000) break
                }
                if (fatList.size > 4_000_000) break
            }
            if (fatList.isEmpty()) throw ExtractionException("This document container has no allocation table.")
            val fat = fatList.toIntArray()

            fun readAllChain(start: Int): ByteArray {
                val out = ByteArrayOutputStream()
                var cur = start
                var guard = 0
                while (cur >= 0 && guard++ < fat.size + 4) {
                    val chunk = sector(cur) ?: break
                    out.write(chunk)
                    if (out.size() > MAX_STREAM_BYTES) break
                    if (cur >= fat.size) break
                    cur = fat[cur]
                    if (cur == END_OF_CHAIN || cur == FREE_SECT) break
                }
                return out.toByteArray()
            }

            fun readChain(start: Int, size: Int): ByteArray {
                val all = readAllChain(start)
                if (all.size < size) throw ExtractionException("This document container is damaged or truncated.")
                return if (all.size == size) all else all.copyOf(size)
            }

            // Directory stream.
            val dirData = readAllChain(firstDirSector)
            val entries = ArrayList<DirEntry>()
            var p = 0
            while (p + 128 <= dirData.size && entries.size < 100_000) {
                val nameLen = ByteHelpers.u16le(dirData, p + 64)
                val type = dirData[p + 66].toInt() and 0xFF
                if (type == 0) break
                val chars = (nameLen / 2).coerceIn(0, 32)
                val name = if (chars > 0) {
                    val sb = StringBuilder(chars)
                    for (i in 0 until chars) {
                        val c = ByteHelpers.u16le(dirData, p + i * 2)
                        if (c == 0) break
                        sb.append(c.toChar())
                    }
                    sb.toString()
                } else ""
                val start = ByteHelpers.u32le(dirData, p + 116)
                var size = ByteHelpers.u64le(dirData, p + 120)
                if (sectorShift == 9 && size > 0xFFFFFFFFL) size = size and 0xFFFFFFFFL
                entries += DirEntry(name, type, start, size)
                p += 128
            }
            if (entries.isEmpty()) throw ExtractionException("This document container has no directory entries.")

            // Mini FAT.
            val miniFatList = ArrayList<Int>()
            if (numMiniFatSectors > 0 && firstMiniFatSector >= 0) {
                var mf = firstMiniFatSector
                var guard = 0
                while (mf >= 0 && guard++ < numMiniFatSectors.coerceAtMost(4096) + 4) {
                    val s = sector(mf) ?: break
                    for (i in 0 until sectorSize / 4) miniFatList += ByteHelpers.u32le(s, i * 4)
                    if (mf >= fat.size) break
                    mf = fat[mf]
                    if (mf == END_OF_CHAIN || mf == FREE_SECT) break
                }
            }
            val miniFat = miniFatList.toIntArray()

            // Mini stream lives in the root entry's regular FAT chain.
            val root = entries.firstOrNull { it.type == 5 }
            var miniStream = ByteArray(0)
            if (root != null && root.size > 0) {
                val size = root.size.coerceAtMost(MAX_STREAM_BYTES.toLong()).toInt()
                val out = ByteArrayOutputStream(minOf(size, 1 shl 20))
                var cur = root.startSector
                var remaining = size
                var guard = 0
                while (remaining > 0 && cur >= 0 && guard++ < fat.size + 4) {
                    val chunk = sector(cur) ?: break
                    val take = minOf(remaining, chunk.size)
                    out.write(chunk, 0, take)
                    remaining -= take
                    if (cur >= fat.size) break
                    cur = fat[cur]
                    if (cur == END_OF_CHAIN || cur == FREE_SECT) break
                }
                miniStream = out.toByteArray()
            }
            return CfbFile(bytes, sectorSize, miniSectorSize, if (miniCutoff <= 0) 4096 else miniCutoff, fat, miniFat, entries, miniStream)
        }
    }
}
