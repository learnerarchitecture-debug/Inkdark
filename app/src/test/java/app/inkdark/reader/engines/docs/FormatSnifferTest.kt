package app.inkdark.reader.engines.docs

import app.inkdark.reader.core.FormatGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FormatSnifferTest {

    private fun zipText(entries: List<Pair<String, String>>): ByteArray {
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

    @Test
    fun `pdf rtf and mobi signatures are sniffed`() {
        assertEquals(FormatGroup.PDF, FormatSniffer.sniff("%PDF-1.4\n".toByteArray(Charsets.ISO_8859_1))?.group)
        assertEquals("RTF", FormatSniffer.sniff("{\\rtf1\\ansi hi}".toByteArray(Charsets.ISO_8859_1))?.badge)

        val mobi = ByteArray(100)
        "BOOKMOBI".toByteArray(Charsets.ISO_8859_1).copyInto(mobi, 60)
        assertEquals(FormatGroup.MOBI, FormatSniffer.sniff(mobi)?.group)
    }

    @Test
    fun `zip container metadata identifies office and epub formats`() {
        val docx = zipText(
            listOf(
                "[Content_Types].xml" to
                    """<Types><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""",
                "word/document.xml" to "<w:document/>",
            ),
        )
        assertEquals("DOCX", FormatSniffer.sniff(docx)?.badge)

        val xlsx = zipText(
            listOf(
                "[Content_Types].xml" to
                    """<Types><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/></Types>""",
            ),
        )
        assertEquals("XLSX", FormatSniffer.sniff(xlsx)?.badge)

        val pptx = zipText(
            listOf(
                "[Content_Types].xml" to
                    """<Types><Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/></Types>""",
            ),
        )
        assertEquals("PPTX", FormatSniffer.sniff(pptx)?.badge)

        val epub = zipText(
            listOf(
                "mimetype" to "application/epub+zip",
                "META-INF/container.xml" to "<container/>",
            ),
        )
        assertEquals(FormatGroup.EPUB, FormatSniffer.sniff(epub)?.group)

        val odt = zipText(listOf("mimetype" to "application/vnd.oasis.opendocument.text", "content.xml" to "<x/>"))
        assertEquals("ODT", FormatSniffer.sniff(odt)?.badge)

        val plainZip = zipText(listOf("hello.txt" to "hi"))
        assertEquals("ZIP", FormatSniffer.sniff(plainZip)?.badge)
    }

    @Test
    fun `images and archives are sniffed by magic bytes`() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertEquals(FormatGroup.IMAGE, FormatSniffer.sniff(png)?.group)
        assertEquals("PNG", FormatSniffer.sniff(png)?.badge)

        val jpg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        assertEquals("JPG", FormatSniffer.sniff(jpg)?.badge)

        val gif = "GIF89a....".toByteArray(Charsets.ISO_8859_1)
        assertEquals("GIF", FormatSniffer.sniff(gif)?.badge)

        val gz = byteArrayOf(0x1F, 0x8B.toByte(), 0x08, 0x00)
        assertEquals("GZ", FormatSniffer.sniff(gz)?.badge)

        val rar = "Rar!\u001A\u0007\u0000".toByteArray(Charsets.ISO_8859_1)
        assertEquals("RAR", FormatSniffer.sniff(rar)?.badge)

        val sevenZ = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)
        assertEquals("7Z", FormatSniffer.sniff(sevenZ)?.badge)

        val xz = byteArrayOf(0xFD.toByte(), 0x37, 0x7A, 0x58, 0x5A, 0x00)
        assertEquals("XZ", FormatSniffer.sniff(xz)?.badge)

        val bz2 = "BZh91AY".toByteArray(Charsets.ISO_8859_1)
        assertEquals("BZ2", FormatSniffer.sniff(bz2)?.badge)

        val tar = ByteArray(512)
        "ustar".toByteArray(Charsets.ISO_8859_1).copyInto(tar, 257)
        assertEquals("TAR", FormatSniffer.sniff(tar)?.badge)
    }

    @Test
    fun `plain text is not sniffed as a binary format`() {
        assertNull(FormatSniffer.sniff("Hello world".toByteArray(Charsets.UTF_8)))
        assertNull(FormatSniffer.sniff(ByteArray(0)))
        val short = "PK".toByteArray(Charsets.US_ASCII)
        assertNull(FormatSniffer.sniff(short))
    }

    @Test
    fun `cfb streams identify legacy office documents`() {
        // Minimal CFB directory with a single stream name, enough for sniffCfb.
        fun cfbWith(streamName: String): ByteArray {
            val stream = ByteArray(4096)
            val out = ByteArray(512 + 10 * 512)
            val sig = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
            sig.copyInto(out, 0)
            fun u16(off: Int, v: Int) {
                out[off] = (v and 0xFF).toByte()
                out[off + 1] = ((v shr 8) and 0xFF).toByte()
            }
            fun u32(off: Int, v: Int) {
                out[off] = (v and 0xFF).toByte()
                out[off + 1] = ((v shr 8) and 0xFF).toByte()
                out[off + 2] = ((v shr 16) and 0xFF).toByte()
                out[off + 3] = ((v shr 24) and 0xFF).toByte()
            }
            u16(0x1E, 9)
            u16(0x20, 6)
            u32(0x2C, 1)
            u32(0x30, 1)
            u32(0x38, 4096)
            u32(0x3C, 0xFFFFFFFE.toInt())
            u32(0x44, 0xFFFFFFFE.toInt())
            u32(0x4C, 0)
            for (i in 1 until 109) u32(0x4C + i * 4, 0xFFFFFFFF.toInt())
            val fat = 512
            for (i in 0 until 128) u32(fat + i * 4, 0xFFFFFFFF.toInt())
            u32(fat, 0xFFFFFFFD.toInt())
            u32(fat + 4, 0xFFFFFFFE.toInt())
            for (s in 2..8) u32(fat + s * 4, s + 1)
            u32(fat + 9 * 4, 0xFFFFFFFE.toInt())
            val dir = 1024
            fun entry(idx: Int, name: String, type: Int, start: Int, size: Long) {
                val p = dir + idx * 128
                for (i in name.indices) u16(p + i * 2, name[i].code)
                u16(p + 64, (name.length + 1) * 2)
                out[p + 66] = type.toByte()
                u32(p + 116, start)
                for (i in 0 until 8) out[p + 120 + i] = ((size ushr (8 * i)) and 0xFF).toByte()
            }
            entry(0, "Root Entry", 5, 0xFFFFFFFE.toInt(), 0)
            entry(1, streamName, 2, 2, 4096)
            stream.copyInto(out, 512 + 2 * 512)
            return out
        }
        assertEquals("DOC", FormatSniffer.sniff(cfbWith("WordDocument"))?.badge)
        assertEquals("XLS", FormatSniffer.sniff(cfbWith("Workbook"))?.badge)
        assertEquals("PPT", FormatSniffer.sniff(cfbWith("PowerPoint Document"))?.badge)
        assertNull(FormatSniffer.sniff(cfbWith("UnknownStream")))
    }
}
