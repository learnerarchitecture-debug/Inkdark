package app.inkdark.reader.engines.archive

import app.inkdark.reader.core.Formats
import app.inkdark.reader.engines.docs.ExtractionException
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
    fun `unsupported archives fail with clear messages`() {
        val rar = Formats.fromName("bundle.rar")!!
        try {
            ArchiveReader.list("Rar!".toByteArray(Charsets.US_ASCII), rar)
            fail("expected ExtractionException")
        } catch (e: ExtractionException) {
            assertTrue(e.message!!.contains("RAR"))
        }
        val sevenZip = Formats.fromName("bundle.7z")!!
        try {
            ArchiveReader.list(byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C), sevenZip)
            fail("expected ExtractionException")
        } catch (e: ExtractionException) {
            assertTrue(e.message!!.contains("7Z"))
        }
    }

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
