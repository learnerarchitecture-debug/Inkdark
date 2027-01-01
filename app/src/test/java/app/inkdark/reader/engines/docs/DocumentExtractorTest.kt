package app.inkdark.reader.engines.docs

import app.inkdark.reader.core.Formats
import app.inkdark.reader.core.FormatGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocumentExtractorTest {

    // ---------------------------------------------------------------------------------------
    // Fixture helpers
    // ---------------------------------------------------------------------------------------

    private fun zip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun zipText(entries: List<Pair<String, String>>): ByteArray =
        zip(entries.map { it.first to it.second.toByteArray(Charsets.UTF_8) })

    private fun ByteArray.putU16le(off: Int, v: Int) {
        this[off] = (v and 0xFF).toByte()
        this[off + 1] = ((v shr 8) and 0xFF).toByte()
    }

    private fun ByteArray.putU32le(off: Int, v: Int) {
        this[off] = (v and 0xFF).toByte()
        this[off + 1] = ((v shr 8) and 0xFF).toByte()
        this[off + 2] = ((v shr 16) and 0xFF).toByte()
        this[off + 3] = ((v shr 24) and 0xFF).toByte()
    }

    private fun ByteArray.putU64le(off: Int, v: Long) {
        for (i in 0 until 8) this[off + i] = ((v ushr (8 * i)) and 0xFF).toByte()
    }

    /** Minimal CFB container with every stream padded to a regular (non-mini) sector chain. */
    private fun cfb(streams: List<Pair<String, ByteArray>>): ByteArray {
        val padded = streams.map { (name, data) ->
            var size = maxOf(4096, ((data.size + 511) / 512) * 512)
            if (size % 512 != 0) size += 512
            val buf = ByteArray(size)
            data.copyInto(buf)
            name to buf
        }
        val totalStreamSectors = padded.sumOf { it.second.size / 512 }
        val sectorCount = 2 + totalStreamSectors // FAT, dir, streams
        val out = ByteArray(512 + sectorCount * 512)

        // Header
        val sig = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
        sig.copyInto(out, 0)
        out.putU16le(0x18, 0x003E)
        out.putU16le(0x1A, 3)
        out.putU16le(0x1C, 0xFFFE)
        out.putU16le(0x1E, 9)
        out.putU16le(0x20, 6)
        out.putU32le(0x2C, 1) // one FAT sector
        out.putU32le(0x30, 1) // directory at sector 1
        out.putU32le(0x38, 4096)
        out.putU32le(0x3C, 0xFFFFFFFE.toInt())
        out.putU32le(0x40, 0)
        out.putU32le(0x44, 0xFFFFFFFE.toInt())
        out.putU32le(0x48, 0)
        out.putU32le(0x4C, 0)
        for (i in 1 until 109) out.putU32le(0x4C + i * 4, 0xFFFFFFFF.toInt())

        // FAT sector 0 lives right after the header (offset 512).
        val fatOff = 512
        for (i in 0 until 128) out.putU32le(fatOff + i * 4, 0xFFFFFFFF.toInt())
        out.putU32le(fatOff + 0, 0xFFFFFFFD.toInt()) // FATSECT marker
        out.putU32le(fatOff + 1 * 4, 0xFFFFFFFE.toInt()) // dir chain end

        // Directory sector 1 (offset 1024): root + streams.
        val dirOff = 1024
        fun writeDirEntry(idx: Int, name: String, type: Int, start: Int, size: Long) {
            val p = dirOff + idx * 128
            for (i in name.indices) out.putU16le(p + i * 2, name[i].code)
            out.putU16le(p + 64, (name.length + 1) * 2)
            out[p + 66] = type.toByte()
            out[p + 67] = 1 // black
            out.putU32le(p + 68, 0xFFFFFFFF.toInt())
            out.putU32le(p + 72, 0xFFFFFFFF.toInt())
            out.putU32le(p + 76, 0xFFFFFFFF.toInt())
            out.putU32le(p + 116, start)
            out.putU64le(p + 120, size)
        }
        writeDirEntry(0, "Root Entry", 5, 0xFFFFFFFE.toInt(), 0)
        var nextSector = 2
        padded.forEachIndexed { idx, (name, data) ->
            val sectors = data.size / 512
            writeDirEntry(idx + 1, name, 2, nextSector, data.size.toLong())
            for (s in 0 until sectors) {
                val sector = nextSector + s
                data.copyInto(out, 512 + sector * 512, s * 512, (s + 1) * 512)
                val next = if (s == sectors - 1) 0xFFFFFFFE.toInt() else sector + 1
                out.putU32le(fatOff + sector * 4, next)
            }
            nextSector += sectors
        }
        return out
    }

    private fun minimalPdf(text: String): ByteArray {
        val content = "BT /F1 12 Tf 72 720 Td ($text) Tj ET"
        val pdf = buildString {
            append("%PDF-1.4\n")
            append("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
            append("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
            append("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] ")
            append("/Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>\nendobj\n")
            append("4 0 obj\n<< /Length ${content.length} >>\nstream\n")
            append(content)
            append("\nendstream\nendobj\n")
            append("5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>\nendobj\n")
            append("trailer\n<< /Root 1 0 R >>\n%%EOF\n")
        }
        return pdf.toByteArray(Charsets.ISO_8859_1)
    }

    private fun epubFixture(): ByteArray = zipText(
        listOf(
            "mimetype" to "application/epub+zip",
            "META-INF/container.xml" to
                """<?xml version="1.0"?><container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""",
            "OEBPS/content.opf" to
                """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="2.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Test Book</dc:title></metadata><manifest><item id="c1" href="chapter1.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="c1"/></spine></package>""",
            "OEBPS/chapter1.xhtml" to
                """<html xmlns="http://www.w3.org/1999/xhtml"><body><h1>Chapter One</h1><p>Hello EPUB reader.</p></body></html>""",
        ),
    )

    private fun mobiFixture(text: String): ByteArray {
        val textBytes = text.toByteArray(Charsets.ISO_8859_1)
        val headerLen = 78 + 2 * 8
        val rec0Len = 16
        val rec0Start = headerLen
        val rec1Start = rec0Start + rec0Len
        val out = ByteArray(rec1Start + textBytes.size)
        "Test MOBI".toByteArray(Charsets.ISO_8859_1).copyInto(out, 0)
        "BOOKMOBI".toByteArray(Charsets.ISO_8859_1).copyInto(out, 60)
        fun putU16be(off: Int, v: Int) {
            out[off] = ((v shr 8) and 0xFF).toByte()
            out[off + 1] = (v and 0xFF).toByte()
        }
        fun putU32be(off: Int, v: Int) {
            out[off] = ((v shr 24) and 0xFF).toByte()
            out[off + 1] = ((v shr 16) and 0xFF).toByte()
            out[off + 2] = ((v shr 8) and 0xFF).toByte()
            out[off + 3] = (v and 0xFF).toByte()
        }
        putU16be(76, 2)
        putU32be(78, rec0Start)
        putU32be(78 + 8, rec1Start)
        // PalmDOC header in record 0
        putU16be(rec0Start, 1) // no compression
        putU32be(rec0Start + 4, textBytes.size)
        putU16be(rec0Start + 8, 1) // one text record
        putU16be(rec0Start + 10, 4096)
        putU16be(rec0Start + 12, 0) // no encryption
        textBytes.copyInto(out, rec1Start)
        return out
    }

    private fun docFixture(): ByteArray {
        val text = "Hello legacy DOC"
        val textOff = 512
        val word = ByteArray(4608)
        word.putU16le(0, 0xA5EC)
        word.putU16le(0x0A, 0x0200) // fWhichTblStm = 1Table
        word.putU16le(32, 14) // csw
        word.putU16le(62, 22) // cslw
        word.putU16le(152, 93) // cbRgFcLcb
        text.toByteArray(Charsets.ISO_8859_1).copyInto(word, textOff)

        val clx = ByteArray(21)
        clx[0] = 0x02
        clx.putU32le(1, 16) // lcb
        clx.putU32le(5, 0) // cp[0]
        clx.putU32le(9, text.length) // cp[1]
        // PCD: 2 bytes flags, 4 bytes fc (compressed = UTF-16 offset / 2), 2 bytes prm
        clx.putU32le(15, (textOff * 2) or 0x40000000)
        word.putU32le(418, 0) // fcClx
        word.putU32le(422, clx.size) // lcbClx

        val table = ByteArray(4096)
        clx.copyInto(table, 0)
        return cfb(listOf("WordDocument" to word, "1Table" to table))
    }

    private fun xlsFixture(): ByteArray {
        val wb = ByteArray(4096)
        fun rec(off: Int, id: Int, data: ByteArray): Int {
            wb.putU16le(off, id)
            wb.putU16le(off + 2, data.size)
            data.copyInto(wb, off + 4)
            return off + 4 + data.size
        }
        var p = 0
        // Globals BOF (16 bytes data, version 0x0600, dt 0x0005)
        val bofGlobal = ByteArray(16)
        bofGlobal.putU16le(0, 0x0600)
        bofGlobal.putU16le(2, 0x0005)
        p = rec(p, 0x0809, bofGlobal)

        // SST with one string "Hello"
        val sst = ByteArray(16)
        sst.putU32le(0, 1)
        sst.putU32le(4, 1)
        sst.putU16le(8, 5)
        sst[10] = 0
        "Hello".toByteArray(Charsets.ISO_8859_1).copyInto(sst, 11)
        p = rec(p, 0x00FC, sst)

        // BOUNDSHEET "Data" -> sheet BOF at offset after globals EOF
        val boundsheet = ByteArray(12)
        val boundsheetOffset = p + 4 + boundsheet.size + 4
        boundsheet.putU32le(0, boundsheetOffset)
        boundsheet[4] = 0
        boundsheet[5] = 0
        boundsheet[6] = 4
        boundsheet[7] = 0
        "Data".toByteArray(Charsets.ISO_8859_1).copyInto(boundsheet, 8)
        p = rec(p, 0x0085, boundsheet)
        p = rec(p, 0x000A, ByteArray(0)) // globals EOF

        // Sheet BOF
        val bofSheet = ByteArray(16)
        bofSheet.putU16le(0, 0x0600)
        bofSheet.putU16le(2, 0x0010)
        p = rec(p, 0x0809, bofSheet)

        // LABELSST row 0 col 0 sst index 0
        val label = ByteArray(10)
        label.putU32le(6, 0)
        p = rec(p, 0x00FD, label)
        rec(p, 0x000A, ByteArray(0))
        return cfb(listOf("Workbook" to wb))
    }

    private fun pptFixture(): ByteArray {
        val stream = ByteArray(4096)
        var p = 0
        fun writeRecord(type: Int, len: Int, data: ByteArray, verInst: Int = 0) {
            stream.putU16le(p, verInst)
            stream.putU16le(p + 2, type)
            stream.putU32le(p + 4, len)
            data.copyInto(stream, p + 8)
            p += 8 + len
        }
        writeRecord(0x0F9F, 4, ByteArray(4))
        writeRecord(0x0FA8, 9, "Hello PPT".toByteArray(Charsets.ISO_8859_1))
        // Real PowerPoint 97-2003 files nest all text inside OfficeArt container records,
        // identified by RecInstance == 0xF (verInst 0x00F0) — not by the RecVersion nibble.
        val inner = ByteArray(64)
        var ip = 0
        fun writeInner(type: Int, data: ByteArray) {
            inner.putU16le(ip, 0)
            inner.putU16le(ip + 2, type)
            inner.putU32le(ip + 4, data.size)
            data.copyInto(inner, ip + 8)
            ip += 8 + data.size
        }
        writeInner(0x0F9F, ByteArray(4))
        writeInner(0x0FA8, "Nested slide text".toByteArray(Charsets.ISO_8859_1))
        writeRecord(0xF122, ip, inner.copyOf(ip), verInst = 0x00F0)
        return cfb(listOf("PowerPoint Document" to stream))
    }

    // ---------------------------------------------------------------------------------------
    // Tests
    // ---------------------------------------------------------------------------------------

    @Test
    fun `pdf text layer is extracted`() {
        val fmt = Formats.fromName("hello.pdf")!!
        val out = DocumentExtractor.extract(fmt, minimalPdf("Hello PDF world"))
        assertTrue(out.text.contains("Hello PDF world"))
        assertEquals("PDF \u00B7 1 page \u00B7 extracted text", out.metaLabel)
    }

    @Test
    fun `scanned pdf without text reports a clear message`() {
        val bytes = minimalPdf("")
        val fmt = Formats.fromName("scan.pdf")!!
        try {
            DocumentExtractor.extract(fmt, bytes)
            fail("expected ExtractionException")
        } catch (e: ExtractionException) {
            assertTrue(e.message!!.contains("no extractable text", ignoreCase = true))
            assertTrue(e.message!!.contains("OCR", ignoreCase = true))
        }
    }

    @Test
    fun `epub spine chapters are extracted`() {
        val fmt = Formats.fromName("book.epub")!!
        val out = DocumentExtractor.extract(fmt, epubFixture())
        assertTrue(out.text.contains("Test Book"))
        assertTrue(out.text.contains("Hello EPUB reader."))
        assertTrue(out.metaLabel.contains("EPUB"))
    }

    @Test
    fun `mobi uncompressed text records are extracted`() {
        val fmt = Formats.fromName("book.mobi")!!
        val out = DocumentExtractor.extract(fmt, mobiFixture("<html><body><p>Hello MOBI reader.</p></body></html>"))
        assertTrue(out.text.contains("Hello MOBI reader."))
        assertTrue(out.metaLabel.contains("MOBI"))
    }

    @Test
    fun `encrypted mobi is refused with a clear message`() {
        val bytes = mobiFixture("secret")
        // PalmDOC encryption field is at rec0 + 12 = 94 + 12 = 106 (big-endian u16)
        bytes[106] = 0
        bytes[107] = 1
        try {
            DocumentExtractor.extract(Formats.fromName("book.mobi")!!, bytes)
            fail("expected ExtractionException")
        } catch (e: ExtractionException) {
            assertTrue(e.message!!.contains("DRM", ignoreCase = true))
        }
    }

    @Test
    fun `docx paragraphs are extracted`() {
        val bytes = zipText(
            listOf(
                "[Content_Types].xml" to
                    """<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""",
                "word/document.xml" to
                    """<?xml version="1.0"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:p><w:r><w:t>Hello DOCX</w:t></w:r></w:p><w:p><w:r><w:t>Second paragraph</w:t></w:r></w:p></w:body></w:document>""",
            ),
        )
        val out = DocumentExtractor.extract(Formats.fromName("report.docx")!!, bytes)
        assertTrue(out.text.contains("Hello DOCX"))
        assertTrue(out.text.contains("Second paragraph"))
        assertEquals("DOCX \u00B7 extracted text", out.metaLabel)
    }

    @Test
    fun `docx text box content is extracted`() {
        val doc =
            """<?xml version="1.0"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:v="urn:schemas-microsoft-com:vml"><w:body><w:p><w:r><w:t>Before box</w:t></w:r></w:p><w:p><w:r><w:pict><v:shape><v:textbox><w:txbxContent><w:p><w:r><w:t>Text box content</w:t></w:r></w:p></w:txbxContent></v:textbox></v:shape></w:pict></w:r></w:p></w:body></w:document>"""
        val bytes = zipText(
            listOf(
                "[Content_Types].xml" to
                    """<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""",
                "word/document.xml" to doc,
            ),
        )
        val out = DocumentExtractor.extract(Formats.fromName("doc.docx")!!, bytes)
        assertTrue(out.text.contains("Before box"))
        assertTrue(out.text.contains("Text box content"))
    }

    @Test
    fun `xlsx sheets cells are extracted tab separated`() {
        val bytes = zipText(
            listOf(
                "[Content_Types].xml" to
                    """<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/></Types>""",
                "xl/workbook.xml" to
                    """<?xml version="1.0"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Data" sheetId="1" r:id="rId1"/></sheets></workbook>""",
                "xl/_rels/workbook.xml.rels" to
                    """<?xml version="1.0"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""",
                "xl/sharedStrings.xml" to
                    """<?xml version="1.0"?><sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="1" uniqueCount="1"><si><t>Hello</t></si></sst>""",
                "xl/worksheets/sheet1.xml" to
                    """<?xml version="1.0"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData><row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1"><v>7</v></c></row><row r="2"><c r="A2" t="inlineStr"><is><t>World</t></is></c></row></sheetData></worksheet>""",
            ),
        )
        val out = DocumentExtractor.extract(Formats.fromName("sheet.xlsx")!!, bytes)
        assertTrue(out.text.contains("## Sheet: Data"))
        assertTrue(out.text.contains("Hello\t7"))
        assertTrue(out.text.contains("World"))
        assertTrue(out.metaLabel.contains("XLSX"))
    }

    @Test
    fun `pptx slides are extracted in order`() {
        val bytes = zipText(
            listOf(
                "[Content_Types].xml" to
                    """<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/></Types>""",
                "ppt/presentation.xml" to
                    """<?xml version="1.0"?><p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><p:sldIdLst><p:sldId id="256" r:id="rId1"/></p:sldIdLst></p:presentation>""",
                "ppt/_rels/presentation.xml.rels" to
                    """<?xml version="1.0"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide1.xml"/></Relationships>""",
                "ppt/slides/slide1.xml" to
                    """<?xml version="1.0"?><p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"><p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>Hello Slide</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld></p:sld>""",
            ),
        )
        val out = DocumentExtractor.extract(Formats.fromName("slides.pptx")!!, bytes)
        assertTrue(out.text.contains("## Slide 1"))
        assertTrue(out.text.contains("Hello Slide"))
    }

    @Test
    fun `odt paragraphs are extracted`() {
        val bytes = zipText(
            listOf(
                "mimetype" to "application/vnd.oasis.opendocument.text",
                "content.xml" to
                    """<?xml version="1.0"?><office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0"><office:body><office:text><text:h>Heading</text:h><text:p>Hello ODT</text:p></office:text></office:body></office:document-content>""",
            ),
        )
        val out = DocumentExtractor.extract(Formats.fromName("notes.odt")!!, bytes)
        assertTrue(out.text.contains("Heading"))
        assertTrue(out.text.contains("Hello ODT"))
    }

    @Test
    fun `rtf text is extracted`() {
        val rtf = "{\\rtf1\\ansi\\deff0 Hello RTF\\par Second line}".toByteArray(Charsets.ISO_8859_1)
        val out = DocumentExtractor.extract(Formats.fromName("memo.rtf")!!, rtf)
        assertTrue(out.text.contains("Hello RTF"))
        assertTrue(out.text.contains("Second line"))
    }

    @Test
    fun `legacy doc xls ppt are extracted from cfb containers`() {
        val docOut = DocumentExtractor.extract(Formats.fromName("old.doc")!!, docFixture())
        assertTrue(docOut.text.contains("Hello legacy DOC"))
        assertEquals("DOC \u00B7 extracted text", docOut.metaLabel)

        val xlsOut = DocumentExtractor.extract(Formats.fromName("old.xls")!!, xlsFixture())
        assertTrue(xlsOut.text.contains("## Sheet: Data"))
        assertTrue(xlsOut.text.contains("Hello"))
        assertTrue(xlsOut.metaLabel.contains("XLS"))

        val pptOut = DocumentExtractor.extract(Formats.fromName("old.ppt")!!, pptFixture())
        assertTrue(pptOut.text.contains("Hello PPT"))
        // Text nested in an OfficeArt container record must be found too (real .ppt layout).
        assertTrue(pptOut.text.contains("Nested slide text"))
    }

    @Test
    fun `content sniffing dispatches misnamed docx`() {
        val bytes = zipText(
            listOf(
                "[Content_Types].xml" to
                    """<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""",
                "word/document.xml" to
                    """<?xml version="1.0"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:p><w:r><w:t>Sniffed DOCX</w:t></w:r></w:p></w:body></w:document>""",
            ),
        )
        val fmt = Formats.resolve("mystery.bin", "application/octet-stream")
        assertEquals(FormatGroup.TEXT, fmt.group)
        // The reader's sniffing fallback resolves the real container, and extraction follows it.
        val sniffed = FormatSniffer.sniff(bytes)!!
        assertEquals("DOCX", sniffed.badge)
        val out = DocumentExtractor.extract(sniffed, bytes)
        assertTrue(out.text.contains("Sniffed DOCX"))
    }

    @Test
    fun `empty input is refused`() {
        try {
            DocumentExtractor.extract(Formats.fromName("empty.pdf")!!, ByteArray(0))
            fail("expected ExtractionException")
        } catch (e: ExtractionException) {
            assertTrue(e.message!!.contains("empty", ignoreCase = true))
        }
    }
}
