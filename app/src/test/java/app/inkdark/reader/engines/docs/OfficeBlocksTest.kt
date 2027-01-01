package app.inkdark.reader.engines.docs

import app.inkdark.reader.core.Formats
import app.inkdark.reader.core.FormatGroup
import app.inkdark.reader.engines.markdown.MdBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OfficeBlocksTest {

    private fun zipText(entries: List<Pair<String, String>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun docx(body: String): ByteArray = zipText(
        listOf(
            "[Content_Types].xml" to
                """<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""",
            "word/document.xml" to
                """<?xml version="1.0"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body</w:body></w:document>""",
        ),
    )

    private fun para(text: String, style: String? = null, list: Boolean = false): String {
        val pPr = buildString {
            if (style != null) append("""<w:pPr><w:pStyle w:val="$style"/></w:pPr>""")
            if (list) append("""<w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr>""")
        }
        return "<w:p>$pPr<w:r><w:t>$text</w:t></w:r></w:p>"
    }

    private fun table(rows: List<List<String>>): String = buildString {
        append("<w:tbl>")
        for (row in rows) {
            append("<w:tr>")
            for (cell in row) append("<w:tc><w:p><w:r><w:t>$cell</w:t></w:r></w:p></w:tc>")
            append("</w:tr>")
        }
        append("</w:tbl>")
    }

    @Test
    fun `docx blocks keep headings paragraphs and real tables`() {
        val bytes = docx(
            para("Title Here", style = "Heading1") +
                para("Body paragraph") +
                table(listOf(listOf("H1", "H2"), listOf("a", "b"))),
        )
        val blocks = OfficeExtractor.extractDocxBlocks(bytes)
        assertTrue(blocks[0] is MdBlock.Heading)
        assertEquals(1, (blocks[0] as MdBlock.Heading).level)
        assertEquals("Title Here", (blocks[0] as MdBlock.Heading).text)
        assertTrue(blocks[1] is MdBlock.Paragraph)
        assertEquals("Body paragraph", (blocks[1] as MdBlock.Paragraph).text)
        val table = blocks[2] as MdBlock.Table
        assertEquals(listOf("H1", "H2"), table.headers)
        assertEquals(listOf(listOf("a", "b")), table.rows)
    }

    @Test
    fun `docx list paragraphs are grouped into a list block`() {
        val bytes = docx(para("One", list = true) + para("Two", list = true) + para("Plain"))
        val blocks = OfficeExtractor.extractDocxBlocks(bytes)
        val list = blocks.firstOrNull { it is MdBlock.ListBlock } as MdBlock.ListBlock
        assertEquals(listOf("One", "Two"), list.items)
        assertTrue(blocks.any { it is MdBlock.Paragraph && (it as MdBlock.Paragraph).text == "Plain" })
    }

    @Test
    fun `docx outline level and title style become headings`() {
        val outline = docx(
            """<w:p><w:pPr><w:outlineLvl w:val="2"/></w:pPr><w:r><w:t>Outlined</w:t></w:r></w:p>""" +
                para("Titled", style = "Title"),
        )
        val blocks = OfficeExtractor.extractDocxBlocks(outline)
        assertEquals(3, (blocks[0] as MdBlock.Heading).level)
        assertEquals(1, (blocks[1] as MdBlock.Heading).level)
    }

    @Test
    fun `odt blocks keep headings paragraphs and tables`() {
        val content =
            """<?xml version="1.0"?><office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0" xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0"><office:body><office:text>""" +
                """<text:h text:outline-level="1">Title</text:h><text:p>Para</text:p>""" +
                """<table:table><table:table-row><table:table-cell><text:p>c1</text:p></table:table-cell><table:table-cell><text:p>c2</text:p></table:table-cell></table:table-row><table:table-row><table:table-cell><text:p>c3</text:p></table:table-cell><table:table-cell><text:p>c4</text:p></table:table-cell></table:table-row></table:table>""" +
                """</office:text></office:body></office:document-content>"""
        val bytes = zipText(listOf("mimetype" to "application/vnd.oasis.opendocument.text", "content.xml" to content))
        val blocks = OfficeExtractor.extractOdtBlocks(bytes)
        assertEquals(1, (blocks[0] as MdBlock.Heading).level)
        assertEquals("Title", (blocks[0] as MdBlock.Heading).text)
        assertEquals("Para", (blocks[1] as MdBlock.Paragraph).text)
        val table = blocks[2] as MdBlock.Table
        assertEquals(listOf("c1", "c2"), table.headers)
        assertEquals(listOf(listOf("c3", "c4")), table.rows)
    }

    @Test
    fun `extractBlocks dispatches only for word documents`() {
        val docxBytes = docx(para("Hello"))
        val docxFormat = Formats.fromName("report.docx")!!
        assertEquals(FormatGroup.WORD, docxFormat.group)
        assertTrue(DocumentExtractor.extractBlocks(docxFormat, docxBytes)?.isNotEmpty() == true)

        val pdfFormat = Formats.fromName("hello.pdf")!!
        assertNull(DocumentExtractor.extractBlocks(pdfFormat, docxBytes))

        val textFormat = Formats.fromName("note.txt")!!
        assertNull(DocumentExtractor.extractBlocks(textFormat, docxBytes))
    }

    @Test
    fun `text extraction still works alongside blocks`() {
        val bytes = docx(para("Title Here", style = "Heading1") + table(listOf(listOf("a", "b"))))
        val out = DocumentExtractor.extract(Formats.fromName("report.docx")!!, bytes)
        assertTrue(out.text.contains("Title Here"))
        assertTrue(out.text.contains("a | b"))
    }
}