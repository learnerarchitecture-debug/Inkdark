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
}
