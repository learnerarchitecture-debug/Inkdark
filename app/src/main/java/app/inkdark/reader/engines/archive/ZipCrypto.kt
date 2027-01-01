package app.inkdark.reader.engines.archive

import java.io.FilterInputStream
import java.io.InputStream
import java.util.zip.CRC32

/**
 * Traditional ZIP encryption (ZipCrypto, the scheme used by classic "encrypted ZIP" writers).
 * This is intentionally a small, dependency-free implementation for read-only previews: InkDark
 * never writes archives and never attempts to bypass DRM. AES-added ZIP entries are detected and
 * refused with a clear message instead.
 */
internal class ZipCryptoInputStream(
    source: InputStream,
    password: String,
    private val expectedCrc: Long?,
    private val expectedSize: Int,
) : FilterInputStream(source) {

    private val keys = IntArray(3) { intArrayOf(0x12345678, 0x23456789, 0x34567890)[it] }
    private var produced = 0
    private val crc = CRC32()

    init {
        password.toByteArray(Charsets.UTF_8).forEach { updateKeys(it.toInt() and 0xFF) }
        // The first 12 bytes of an encrypted ZIP entry are the encryption header. They are
        // consumed and discarded before any payload byte is returned. readEncrypted() already
        // advances the key schedule with each plaintext byte, so no extra update happens here.
        repeat(12) {
            val plain = readEncrypted()
            if (plain < 0) throw ArchivePasswordRequiredException("This ZIP entry is damaged.", "ZIP")
        }
    }

    override fun read(): Int {
        val plain = readEncrypted()
        if (plain < 0) {
            verify()
            return -1
        }
        produced++
        crc.update(plain)
        return plain
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len <= 0) return 0
        var total = 0
        while (total < len) {
            val r = read()
            if (r < 0) break
            b[off + total] = r.toByte()
            total++
        }
        return if (total == 0) -1 else total
    }

    override fun available(): Int = `in`.available()

    private fun readEncrypted(): Int {
        val cipher = `in`.read()
        if (cipher < 0) return -1
        val plain = (cipher - decryptByte()) and 0xFF
        updateKeys(plain)
        return plain
    }

    private fun decryptByte(): Int {
        val temp = (keys[2] and 0xFFFF) or 2
        return ((temp * (temp xor 1)) and 0xFFFF) shr 8
    }

    private fun updateKeys(b: Int) {
        keys[0] = crc32(keys[0], b)
        keys[1] = keys[1] + keys[0]
        keys[1] = keys[1] * 134775813 + 1
        keys[2] = crc32(keys[2], (keys[1] shr 24) and 0xFF)
    }

    private fun crc32(crc: Int, b: Int): Int {
        val index = ((crc xor b) and 0xFF)
        return (CRC_TABLE[index] ushr 8) xor (crc ushr 8)
    }

    private fun verify() {
        if (produced != expectedSize) {
            throw ArchivePasswordRequiredException(
                "The password didn't match this ZIP entry, or the entry is damaged.",
                "ZIP",
            )
        }
        val expected = expectedCrc ?: return
        if (produced > 0 && crc.value != expected and 0xFFFFFFFFL) {
            throw ArchivePasswordRequiredException(
                "Wrong password or damaged ZIP entry — the checksum didn't match.",
                "ZIP",
            )
        }
    }

    private companion object {
        val CRC_TABLE: IntArray = IntArray(256).also { table ->
            for (i in 0 until 256) {
                var value = i
                repeat(8) {
                    value = if (value and 1 != 0) (value ushr 1) xor 0xEDB88320.toInt() else value ushr 1
                }
                table[i] = value
            }
        }
    }
}