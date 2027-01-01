package app.inkdark.reader.engines.docs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocxHtmlConverterTest {

    private fun body(inner: String): String =
        "<?xml version=\"1.0\"?><w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>$inner</w:body></w:document>"

    private fun para(runs: String, style: String? = null): String {
        val pPr = if (style != null) "<w:pPr><w:pStyle w:val=\"$style\"/></w:pPr>" else ""
        return "<w:p>$pPr$runs</w:p>"
    }

    private fun run(text: String, bold: Boolean = false, italic: Boolean = false): String {
        val rPr = buildString {
            append("<w:rPr>")
            if (bold) append("<w:b/>")
            if (italic) append("<w:i/>")
            append("</w:rPr>")
        }
        return "<w:r>$rPr<w:t>$text</w:t></w:r>"
    }

    @Test
    fun `title and heading styles become headings`() {
        val html = DocxHtmlConverter.fromDocumentXml(
            body(
                para(run("Main Title"), style = "Title") +
                    para(run("Section One"), style = "Heading1") +
                    para(run("Sub"), style = "Heading2"),
            ),
        )
        assertTrue(html.contains("<h1>Main Title</h1>"))
        assertTrue(html.contains("<h1>Section One</h1>"))
        assertTrue(html.contains("<h2>Sub</h2>"))
    }

    @Test
    fun `paragraphs and inline bold italic are preserved`() {
        val html = DocxHtmlConverter.fromDocumentXml(
            body(para(run("Hello ") + run("bold", bold = true) + run(" and ") + run("it", italic = true))),
        )
        assertTrue(html.contains("<p>"))
        assertTrue(html.contains("<strong>bold</strong>"))
        assertTrue(html.contains("<em>it</em>"))
    }

    @Test
    fun `bullet and numbered list styles become ul and ol`() {
        val html = DocxHtmlConverter.fromDocumentXml(
            body(
                para(run("Alpha"), style = "ListBullet") +
                    para(run("Beta"), style = "ListBullet"),
            ),
        )
        assertTrue(html.contains("<ul>"))
        assertTrue(html.contains("<li>Alpha</li>"))
        assertTrue(html.contains("<li>Beta</li>"))

        val numbered = DocxHtmlConverter.fromDocumentXml(
            body(
                para(run("1. First"), style = "ListNumber") +
                    para(run("2. Second"), style = "ListNumber"),
            ),
        )
        assertTrue(numbered.contains("<ol>"))
        // Literal numbers are stripped so the ordered list re-numbers cleanly.
        assertTrue(numbered.contains("<li>First</li>"))
        assertTrue(numbered.contains("<li>Second</li>"))
        assertFalse(numbered.contains("1. First"))
    }

    @Test
    fun `tables render with a header row and cells`() {
        val table = "<w:tbl>" +
            "<w:tr><w:tc><w:p><w:r><w:t>Parameter</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>Norm</w:t></w:r></w:p></w:tc></w:tr>" +
            "<w:tr><w:tc><w:p><w:r><w:t>FAR</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>3.75:1</w:t></w:r></w:p></w:tc></w:tr>" +
            "</w:tbl>"
        val html = DocxHtmlConverter.fromDocumentXml(body(table))
        assertTrue(html.contains("<table>"))
        assertTrue(html.contains("<th>Parameter</th>"))
        assertTrue(html.contains("<th>Norm</th>"))
        assertTrue(html.contains("<td>FAR</td>"))
        assertTrue(html.contains("<td>3.75:1</td>"))
    }

    @Test
    fun `text is html-escaped`() {
        // The DOCX xml carries escaped entities; Jsoup decodes them and the converter must
        // re-escape them so the fragment is safe inside the WebView.
        val html = DocxHtmlConverter.fromDocumentXml(body(para(run("A &amp; B &lt;tag&gt;"))))
        assertTrue(html.contains("A &amp; B &lt;tag&gt;"))
        assertFalse(html.contains("<tag>"))
    }

    @Test
    fun `fromBytes reads document xml from a docx package`() {
        val bytes = buildDocx(
            body(para(run("From bytes"), style = "Heading1")),
        )
        val html = DocxHtmlConverter.fromBytes(bytes)
        assertTrue(html != null && html.contains("<h1>From bytes</h1>"))
    }

    @Test
    fun `fromBytes returns null for a non-docx input`() {
        assertEquals(null, DocxHtmlConverter.fromBytes("not a zip".toByteArray()))
    }

    private fun buildDocx(documentXml: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("word/document.xml"))
            zos.write(documentXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return out.toByteArray()
    }
}