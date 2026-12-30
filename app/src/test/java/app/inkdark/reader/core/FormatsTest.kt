package app.inkdark.reader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatsTest {

    @Test
    fun `tier-1 text formats resolve by file name`() {
        val txt = Formats.fromName("notes.txt")
        assertNotNull(txt)
        assertEquals(FormatGroup.TEXT, txt!!.group)
        assertEquals("Plain text", txt.label)
        assertEquals("TXT", txt.badge)
        assertEquals(HomeCategory.TEXT, txt.category)

        val log = Formats.fromName("server.LOG")!!
        assertEquals(FormatGroup.LOG, log.group)
        assertEquals("LOG", log.badge)

        val md = Formats.fromName("README.md")!!
        assertEquals(FormatGroup.MARKDOWN, md.group)
        assertEquals("MD", md.badge)
        assertEquals(HomeCategory.MARKDOWN, md.category)

        val html = Formats.fromName("index.html")!!
        assertEquals(FormatGroup.HTML, html.group)
        assertEquals("<>", html.badge)
        assertEquals(HomeCategory.WEB, html.category)
        assertNotNull(html.codeLanguage)

        val xml = Formats.fromName("feed.xml")!!
        assertEquals(FormatGroup.XML, xml.group)
        assertEquals("</>", xml.badge)
        assertEquals(HomeCategory.DATA, xml.category)

        val csv = Formats.fromName("report.csv")!!
        assertEquals(FormatGroup.CSV, csv.group)
        assertEquals("CSV", csv.badge)

        val tsv = Formats.fromName("report.tsv")!!
        assertEquals(FormatGroup.CSV, tsv.group)
        assertEquals("TSV", tsv.label)
    }

    @Test
    fun `plain-text config extensions stay in the text tier`() {
        for (name in listOf("config.ini", "app.cfg", "local.properties", ".env", "settings.conf", "notes.nfo", "LICENSE", "CHANGELOG")) {
            val f = Formats.fromName(name)
            assertNotNull("expected $name to resolve", f)
            assertEquals("unexpected group for $name", FormatGroup.TEXT, f!!.group)
        }
    }

    @Test
    fun `json variants are distinguished`() {
        val json = Formats.fromName("package.json")!!
        assertEquals(FormatGroup.JSON, json.group)
        assertFalse(json.lenientJson)
        assertFalse(json.jsonLines)
        assertEquals("JSON", json.label)
        assertEquals("{ }", json.badge)

        val jsonc = Formats.fromName("tsconfig.jsonc")!!
        assertTrue(jsonc.lenientJson)
        assertFalse(jsonc.jsonLines)

        val jsonl = Formats.fromName("events.jsonl")!!
        assertTrue(jsonl.jsonLines)
        assertEquals("JSON Lines", jsonl.label)
        assertEquals(FormatGroup.JSON, jsonl.group)

        val ndjson = Formats.fromName("export.ndjson")!!
        assertTrue(ndjson.jsonLines)
    }

    @Test
    fun `code and config formats resolve with a code language`() {
        val kt = Formats.fromName("Main.kt")!!
        assertEquals(FormatGroup.CODE, kt.group)
        assertEquals("Kotlin", kt.codeLanguage?.name)
        assertEquals("KT", kt.badge)
        assertEquals(HomeCategory.CODE, kt.category)

        val py = Formats.fromName("script.py")!!
        assertEquals(FormatGroup.CODE, py.group)
        assertEquals("Python", py.codeLanguage?.name)

        val yaml = Formats.fromName("docker-compose.yaml")!!
        assertEquals(FormatGroup.CODE, yaml.group)
        assertNotNull(yaml.codeLanguage)

        val toml = Formats.fromName("Cargo.toml")!!
        assertEquals(FormatGroup.CODE, toml.group)

        val dockerfile = Formats.fromName("Dockerfile")!!
        assertEquals(FormatGroup.CODE, dockerfile.group)
        assertNotNull(dockerfile.codeLanguage)

        val makefile = Formats.fromName("Makefile")!!
        assertEquals(FormatGroup.CODE, makefile.group)
    }

    @Test
    fun `document image and archive formats resolve by extension`() {
        val pdf = Formats.fromName("book.pdf")!!
        assertEquals(FormatGroup.PDF, pdf.group)
        assertEquals("PDF", pdf.badge)
        assertEquals(HomeCategory.DOCUMENTS, pdf.category)
        assertTrue(pdf.isTextOutput)
        assertFalse(pdf.isRawText)

        val epub = Formats.fromName("novel.epub")!!
        assertEquals(FormatGroup.EPUB, epub.group)
        assertEquals("EPUB", epub.badge)

        val mobi = Formats.fromName("old.mobi")!!
        assertEquals(FormatGroup.MOBI, mobi.group)
        assertEquals("MOBI", mobi.badge)

        val docx = Formats.fromName("report.docx")!!
        assertEquals(FormatGroup.WORD, docx.group)
        assertEquals("DOCX", docx.badge)
        val doc = Formats.fromName("legacy.DOC")!!
        assertEquals("DOC", doc.badge)
        val odt = Formats.fromName("notes.odt")!!
        assertEquals(FormatGroup.WORD, odt.group)
        assertEquals("ODT", odt.badge)
        val rtf = Formats.fromName("memo.rtf")!!
        assertEquals(FormatGroup.WORD, rtf.group)
        assertEquals("RTF", rtf.badge)

        val xlsx = Formats.fromName("sheet.xlsx")!!
        assertEquals(FormatGroup.SPREADSHEET, xlsx.group)
        assertEquals("XLSX", xlsx.badge)
        val xls = Formats.fromName("old.xls")!!
        assertEquals("XLS", xls.badge)
        val pptx = Formats.fromName("slides.pptx")!!
        assertEquals(FormatGroup.PRESENTATION, pptx.group)
        assertEquals("PPTX", pptx.badge)
        val ppt = Formats.fromName("old.ppt")!!
        assertEquals("PPT", ppt.badge)

        val png = Formats.fromName("photo.png")!!
        assertEquals(FormatGroup.IMAGE, png.group)
        assertEquals("PNG", png.badge)
        assertEquals(HomeCategory.IMAGES, png.category)
        val jpeg = Formats.fromName("photo.jpeg")!!
        assertEquals("JPG", jpeg.badge)
        val webp = Formats.fromName("pic.webp")!!
        assertEquals("WEBP", webp.badge)

        val zip = Formats.fromName("archive.zip")!!
        assertEquals(FormatGroup.ARCHIVE, zip.group)
        assertEquals("ZIP", zip.badge)
        assertEquals(HomeCategory.ARCHIVES, zip.category)
        val tgz = Formats.fromName("backup.tgz")!!
        assertEquals("TGZ", tgz.badge)
        val sevenZip = Formats.fromName("bundle.7z")!!
        assertEquals("7Z", sevenZip.badge)
    }

    @Test
    fun `source and media formats remain out of scope`() {
        for (name in listOf("song.mp3", "video.mp4", "font.woff2", "program.exe", "unknown.xyz")) {
            assertNull("$name must not be accepted", Formats.fromName(name))
        }
    }

    @Test
    fun `mime types resolve for supported formats only`() {
        assertEquals(FormatGroup.JSON, Formats.fromMime("application/json")?.group)
        assertEquals(FormatGroup.JSON, Formats.fromMime("application/geo+json")?.group)
        assertEquals(FormatGroup.XML, Formats.fromMime("application/xml")?.group)
        assertEquals(FormatGroup.HTML, Formats.fromMime("text/html; charset=utf-8")?.group)
        assertEquals(FormatGroup.MARKDOWN, Formats.fromMime("text/markdown")?.group)
        assertEquals(FormatGroup.CSV, Formats.fromMime("text/csv")?.group)
        assertEquals(FormatGroup.TEXT, Formats.fromMime("text/plain")?.group)

        assertEquals(FormatGroup.PDF, Formats.fromMime("application/pdf")?.group)
        assertEquals(FormatGroup.EPUB, Formats.fromMime("application/epub+zip")?.group)
        assertEquals(FormatGroup.MOBI, Formats.fromMime("application/x-mobipocket-ebook")?.group)
        assertEquals(FormatGroup.IMAGE, Formats.fromMime("image/png")?.group)
        assertEquals(FormatGroup.ARCHIVE, Formats.fromMime("application/zip")?.group)
        assertEquals(
            FormatGroup.WORD,
            Formats.fromMime("application/vnd.openxmlformats-officedocument.wordprocessingml.document")?.group,
        )
        // SVG stays an XML text document, not a bitmap image.
        assertEquals(FormatGroup.XML, Formats.fromMime("image/svg+xml")?.group)
        assertNull(Formats.fromMime("audio/mpeg"))
        assertNull(Formats.fromMime("video/mp4"))
        assertNull(Formats.fromMime(null))
    }

    @Test
    fun `resolve falls back to plain text and name wins over mime`() {
        val fallback = Formats.resolve("mystery.bin", "application/octet-stream")
        assertEquals(FormatGroup.TEXT, fallback.group)

        // The real name decides even when a provider reports a generic MIME type.
        val markdown = Formats.resolve("notes.md", "text/plain")
        assertEquals(FormatGroup.MARKDOWN, markdown.group)

        // Unknown name + supported MIME uses the MIME type.
        val byMime = Formats.resolve("download", "application/json")
        assertEquals(FormatGroup.JSON, byMime.group)
    }
}
