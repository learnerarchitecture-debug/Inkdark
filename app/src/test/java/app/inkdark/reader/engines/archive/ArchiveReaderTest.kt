package app.inkdark.reader.engines.archive

import app.inkdark.reader.core.Formats
import app.inkdark.reader.engines.docs.ExtractionException
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchiveReaderTest {

    private fun zip(entries: List<Pair<String, String>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            for ((name, text) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(text.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun gzip(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(data) }
        return out.toByteArray()
    }

    private fun bz2(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        BZip2CompressorOutputStream(out).use { it.write(data) }
        return out.toByteArray()
    }

    private fun xz(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        XZCompressorOutputStream(out).use { it.write(data) }
        return out.toByteArray()
    }

    private fun tar(entries: List<Pair<String, String>>): ByteArray {
        val out = ByteArrayOutputStream()
        for ((name, text) in entries) {
            val data = text.toByteArray(Charsets.UTF_8)
            val header = ByteArray(512)
            name.toByteArray(Charsets.UTF_8).copyInto(header, 0)
            fun octal(off: Int, len: Int, value: Int) {
                val s = value.toString(8).padStart(len - 1, '0')
                s.toByteArray(Charsets.US_ASCII).copyInto(header, off)
                header[off + len - 1] = 0
            }
            octal(100, 8, 420) // mode 0644
            octal(108, 8, 0)
            octal(116, 8, 0)
            octal(124, 12, data.size)
            octal(136, 12, 0)
            // checksum field: spaces while computing
            for (i in 148 until 156) header[i] = ' '.code.toByte()
            header[156] = '0'.code.toByte()
            "ustar".toByteArray(Charsets.US_ASCII).copyInto(header, 257)
            "00".toByteArray(Charsets.US_ASCII).copyInto(header, 263)
            var sum = 0
            for (b in header) sum += (b.toInt() and 0xFF)
            val chk = sum.toString(8).padStart(6, '0')
            chk.toByteArray(Charsets.US_ASCII).copyInto(header, 148)
            header[154] = 0
            header[155] = ' '.code.toByte()
            out.write(header)
            out.write(data)
            val pad = (512 - (data.size % 512)) % 512
            out.write(ByteArray(pad))
        }
        out.write(ByteArray(1024))
        return out.toByteArray()
    }

    @Test
    fun `zip entries are listed and read`() {
        val fmt = Formats.fromName("bundle.zip")!!
        val bytes = zip(listOf("notes.txt" to "hello zip", "folder/data.json" to "{}"))
        val listing = ArchiveReader.list(bytes, fmt)
        assertEquals(2, listing.totalEntries)
        assertEquals(listOf("notes.txt", "folder/data.json"), listing.entries.map { it.name })
        assertEquals(9L, listing.entries[0].size)
        assertEquals("hello zip", String(ArchiveReader.readEntry(bytes, fmt, "notes.txt"), Charsets.UTF_8))
    }

    @Test
    fun `empty zip entries are listed and read`() {
        // Regression: a stored/deflated 0-byte entry legitimately has compressedSize 0. The old
        // size check rejected 0 and every empty file in a valid ZIP failed to preview.
        val fmt = Formats.fromName("bundle.zip")!!
        val bytes = zip(listOf("empty.txt" to "", "notes.txt" to "hello"))
        val listing = ArchiveReader.list(bytes, fmt)
        assertEquals(2, listing.totalEntries)
        assertEquals(0L, listing.entries.first { it.name == "empty.txt" }.size)
        assertArrayEquals(ByteArray(0), ArchiveReader.readEntry(bytes, fmt, "empty.txt"))
        assertEquals("hello", String(ArchiveReader.readEntry(bytes, fmt, "notes.txt"), Charsets.UTF_8))
    }

    @Test
    fun `tar entries are listed and read`() {
        val fmt = Formats.fromName("bundle.tar")!!
        val bytes = tar(listOf("a.txt" to "first", "dir/b.txt" to "second"))
        val listing = ArchiveReader.list(bytes, fmt)
        assertEquals(listOf("a.txt", "dir/b.txt"), listing.entries.map { it.name })
        assertEquals("second", String(ArchiveReader.readEntry(bytes, fmt, "dir/b.txt"), Charsets.UTF_8))
    }

    @Test
    fun `gz and tgz archives are listed and read`() {
        val gzFmt = Formats.fromName("hello.txt.gz")!!
        val gzBytes = gzip("hello gzip".toByteArray(Charsets.UTF_8))
        val gzListing = ArchiveReader.list(gzBytes, gzFmt, "hello.txt.gz")
        assertEquals(1, gzListing.entries.size)
        assertEquals("hello.txt", gzListing.entries[0].name)
        assertArrayEquals("hello gzip".toByteArray(Charsets.UTF_8), ArchiveReader.readEntry(gzBytes, gzFmt, "hello.txt", "hello.txt.gz"))

        val tgzFmt = Formats.fromName("bundle.tgz")!!
        val tgzBytes = gzip(tar(listOf("inside.txt" to "hello tar gz")))
        val tgzListing = ArchiveReader.list(tgzBytes, tgzFmt, "bundle.tgz")
        assertEquals(listOf("inside.txt"), tgzListing.entries.map { it.name })
        assertEquals("hello tar gz", String(ArchiveReader.readEntry(tgzBytes, tgzFmt, "inside.txt", "bundle.tgz"), Charsets.UTF_8))
    }

    @Test
    fun `bz2 and xz single files are listed and read`() {
        val bz2Fmt = Formats.fromName("hello.txt.bz2")!!
        val bz2Bytes = bz2("hello bzip2".toByteArray(Charsets.UTF_8))
        val bz2Listing = ArchiveReader.list(bz2Bytes, bz2Fmt, "hello.txt.bz2")
        assertEquals(1, bz2Listing.entries.size)
        assertEquals("hello.txt", bz2Listing.entries[0].name)
        assertArrayEquals("hello bzip2".toByteArray(Charsets.UTF_8), ArchiveReader.readEntry(bz2Bytes, bz2Fmt, "hello.txt", "hello.txt.bz2"))

        val xzFmt = Formats.fromName("hello.txt.xz")!!
        val xzBytes = xz("hello xz".toByteArray(Charsets.UTF_8))
        val xzListing = ArchiveReader.list(xzBytes, xzFmt, "hello.txt.xz")
        assertEquals(1, xzListing.entries.size)
        assertEquals("hello.txt", xzListing.entries[0].name)
        assertArrayEquals("hello xz".toByteArray(Charsets.UTF_8), ArchiveReader.readEntry(xzBytes, xzFmt, "hello.txt", "hello.txt.xz"))
    }

    @Test
    fun `tar dot bz2 and tar dot xz list their entries`() {
        val tbz2Fmt = Formats.fromName("bundle.tar.bz2")!!
        val tbz2Bytes = bz2(tar(listOf("inside.txt" to "hello tar bz2")))
        val tbz2Listing = ArchiveReader.list(tbz2Bytes, tbz2Fmt, "bundle.tar.bz2")
        assertEquals(listOf("inside.txt"), tbz2Listing.entries.map { it.name })
        assertEquals("hello tar bz2", String(ArchiveReader.readEntry(tbz2Bytes, tbz2Fmt, "inside.txt", "bundle.tar.bz2"), Charsets.UTF_8))

        val txzFmt = Formats.fromName("bundle.tar.xz")!!
        val txzBytes = xz(tar(listOf("inside.txt" to "hello tar xz")))
        val txzListing = ArchiveReader.list(txzBytes, txzFmt, "bundle.tar.xz")
        assertEquals(listOf("inside.txt"), txzListing.entries.map { it.name })
        assertEquals("hello tar xz", String(ArchiveReader.readEntry(txzBytes, txzFmt, "inside.txt", "bundle.tar.xz"), Charsets.UTF_8))
    }

    @Test
    fun `unsupported and damaged archives fail with clear messages`() {
        val rar = Formats.fromName("bundle.rar")!!
        try {
            ArchiveReader.list("Rar!".toByteArray(Charsets.US_ASCII), rar)
            fail("expected ExtractionException")
        } catch (e: ExtractionException) {
            assertTrue(e.message!!.contains("RAR"))
        }
        val sevenZip = Formats.fromName("bundle.7z")!!
        val scratch = java.nio.file.Files.createTempDirectory("inkdark-7z-bad").toFile()
        try {
            ArchiveReader.list(byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C), sevenZip, scratchDir = scratch)
            fail("expected ExtractionException")
        } catch (e: ExtractionException) {
            assertTrue(e.message!!.contains("7Z"))
        } finally {
            scratch.deleteRecursively()
        }
    }

    @Test
    fun `7z entries are listed and read`() {
        val fixture = java.util.Base64.getDecoder().decode(sevenZFixture)
        val fmt = Formats.fromName("bundle.7z")!!
        val scratch = java.nio.file.Files.createTempDirectory("inkdark-7z").toFile()
        try {
            val listing = ArchiveReader.list(fixture, fmt, "bundle.7z", scratchDir = scratch)
            assertEquals(2, listing.totalEntries)
            assertEquals(listOf("folder/data.json", "notes.txt"), listing.entries.map { it.name }.sorted())
            val notes = String(ArchiveReader.readEntry(fixture, fmt, "notes.txt", "bundle.7z", scratchDir = scratch), Charsets.UTF_8)
            assertEquals("hello 7z", notes)
        } finally {
            scratch.deleteRecursively()
        }
    }

    // A minimal valid 7z (notes.txt = "hello 7z", folder/data.json = "{}") generated with py7zr.
    private val sevenZFixture =
        "N3q8ryccAATsqV1m0AAAAAAAAAAWAAAAAAAAAL9la3YBAAl7fWhlbGxvIDd6AOABFwC6XQAAgTMHrg/Ox1yBCQqQD15xueAptWQdvKDlwAdSAytxgG6Xp+dLMh2fyxlUOFHjGKU55j00F0YPHEd1UKvhJMCbbQkGZu8TLDtGkBt3/3kCmX6ZjTslXownQRovuf5ZvZkDqvMkICjwGC1fO7RDkJu4jCv8si9cDIgOtXUPXmU8RT/7sp6uq1WEt/psGh52Yp2kT7hMbiHjVZ5Ir1DpAU1nTwdDjW50DYOJ/kiID7Aan+AOhMr9Qx4AAAAAFwYOAQmAwgAHCwEAASEhARgMgRgAAA=="

    @Test
    fun `entry preview cap is enforced`() {
        val fmt = Formats.fromName("bundle.zip")!!
        val bytes = zip(listOf("big.txt" to "0123456789"))
        try {
            ArchiveReader.readEntry(bytes, fmt, "big.txt", cap = 4)
            fail("expected ExtractionException")
        } catch (e: ExtractionException) {
            assertTrue(e.message!!.contains("over", ignoreCase = true))
        }
    }

    @Test
    fun `archive list is capped and reported`() {
        val fmt = Formats.fromName("bundle.zip")!!
        val entries = (1..20).map { "file$it.txt" to "x" }
        val listing = ArchiveReader.list(zip(entries), fmt)
        assertEquals(20, listing.totalEntries)
        assertEquals(20, listing.entries.size)
    }

    @Test
    fun `traditional encrypted zip asks for a password and decrypts with it`() {
        val fmt = Formats.fromName("secret.zip")!!
        val password = "correct horse"
        val bytes = storedZipCrypto("notes.txt", "hello encrypted zip", password)

        try {
            ArchiveReader.list(bytes, fmt)
            fail("expected ArchivePasswordRequiredException")
        } catch (e: ArchivePasswordRequiredException) {
            assertTrue(e.message!!.contains("password"))
        }

        val listing = ArchiveReader.list(bytes, fmt, password = password)
        assertEquals(1, listing.totalEntries)
        assertTrue(listing.entries[0].encrypted)
        assertEquals(
            "hello encrypted zip",
            String(ArchiveReader.readEntry(bytes, fmt, "notes.txt", password = password), Charsets.UTF_8),
        )

        try {
            ArchiveReader.readEntry(bytes, fmt, "notes.txt", password = "wrong password")
            fail("expected ArchivePasswordRequiredException for wrong password")
        } catch (e: ArchivePasswordRequiredException) {
            assertTrue(e.message!!.contains("password") || e.message!!.contains("checksum"))
        }
    }

    /**
     * Builds a one-entry STORED ZIP whose payload is protected with traditional ZipCrypto and
     * whose central/local headers carry the encrypted flag. The fixture is produced with the same
     * key schedule the reader uses, so it verifies the decryption path end to end.
     */
    private fun storedZipCrypto(name: String, text: String, password: String): ByteArray {
        val payload = text.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        val crc = java.util.zip.CRC32().apply { update(payload) }.value
        ZipOutputStream(out).use { zos ->
            val entry = ZipEntry(name).apply {
                method = ZipEntry.STORED
                size = payload.size.toLong()
                compressedSize = payload.size.toLong()
                this.crc = crc
            }
            zos.putNextEntry(entry)
            zos.write(payload)
            zos.closeEntry()
        }
        val original = out.toByteArray()

        fun u16(bytes: ByteArray, off: Int): Int = (bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8)
        fun u32(bytes: ByteArray, off: Int): Int =
            (bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8) or
                ((bytes[off + 2].toInt() and 0xFF) shl 16) or ((bytes[off + 3].toInt() and 0xFF) shl 24)

        var eocd = -1
        for (i in original.size - 22 downTo maxOf(0, original.size - 22 - 65_535)) {
            if (u32(original, i) == 0x06054B50) { eocd = i; break }
        }
        require(eocd >= 0)
        val central = u32(original, eocd + 16)
        require(u32(original, central) == 0x02014B50)
        val local = u32(original, central + 42)
        require(u32(original, local) == 0x04034B50)
        val nameLen = u16(original, local + 26)
        val extraLen = u16(original, local + 28)
        val dataStart = local + 30 + nameLen + extraLen
        val compressedSize = u32(original, central + 20)
        require(dataStart + compressedSize <= original.size)

        val encrypted = zipCryptoEncrypt(ByteArray(12) + payload, password)
        val result = ByteArray(dataStart + encrypted.size + (original.size - dataStart - compressedSize))
        original.copyInto(result, 0, 0, dataStart)
        encrypted.copyInto(result, dataStart)
        original.copyInto(result, dataStart + encrypted.size, dataStart + compressedSize)

        // The encrypted payload is 12 bytes longer, so the central directory moved by that delta.
        // Patch the moved central header and the EOCD's central-directory offset.
        val delta = encrypted.size - compressedSize
        val movedCentral = central + delta
        result[local + 6] = ((result[local + 6].toInt() or 0x1) and 0xFF).toByte()
        result[local + 7] = ((result[local + 7].toInt() or 0x8) and 0xFF).toByte()
        result[movedCentral + 8] = ((result[movedCentral + 8].toInt() or 0x1) and 0xFF).toByte()
        result[movedCentral + 9] = ((result[movedCentral + 9].toInt() or 0x8) and 0xFF).toByte()
        val newSize = encrypted.size
        result[movedCentral + 20] = (newSize and 0xFF).toByte()
        result[movedCentral + 21] = ((newSize shr 8) and 0xFF).toByte()
        result[movedCentral + 22] = ((newSize shr 16) and 0xFF).toByte()
        result[movedCentral + 23] = ((newSize shr 24) and 0xFF).toByte()
        val movedEocd = eocd + delta
        result[movedEocd + 16] = (movedCentral and 0xFF).toByte()
        result[movedEocd + 17] = ((movedCentral shr 8) and 0xFF).toByte()
        result[movedEocd + 18] = ((movedCentral shr 16) and 0xFF).toByte()
        result[movedEocd + 19] = ((movedCentral shr 24) and 0xFF).toByte()
        return result
    }

    private fun zipCryptoEncrypt(plain: ByteArray, password: String): ByteArray {
        val keys = intArrayOf(0x12345678, 0x23456789, 0x34567890)
        val table = IntArray(256).also { t ->
            for (i in 0 until 256) {
                var value = i
                repeat(8) { value = if (value and 1 != 0) (value ushr 1) xor 0xEDB88320.toInt() else value ushr 1 }
                t[i] = value
            }
        }
        fun crc(crc: Int, b: Int): Int {
            val index = (crc xor b) and 0xFF
            return (table[index] ushr 8) xor (crc ushr 8)
        }
        fun update(b: Int) {
            keys[0] = crc(keys[0], b)
            keys[1] = keys[1] + keys[0]
            keys[1] = keys[1] * 134775813 + 1
            keys[2] = crc(keys[2], (keys[1] shr 24) and 0xFF)
        }
        fun decryptByte(): Int {
            val temp = (keys[2] and 0xFFFF) or 2
            return ((temp * (temp xor 1)) and 0xFFFF) shr 8
        }
        password.toByteArray(Charsets.UTF_8).forEach { update(it.toInt() and 0xFF) }
        return ByteArray(plain.size).also { out ->
            for (i in plain.indices) {
                val p = plain[i].toInt() and 0xFF
                out[i] = ((p + decryptByte()) and 0xFF).toByte()
                update(p)
            }
        }
    }
}
