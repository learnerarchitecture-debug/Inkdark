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
    fun `out-of-scope binary and office formats are rejected`() {
        for (name in listOf("book.pdf", "novel.epub", "old.mobi", "report.docx", "sheet.xlsx", "slides.pptx", "photo.png", "archive.zip", "song.mp3", "video.mp4")) {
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

        assertNull(Formats.fromMime("application/pdf"))
        assertNull(Formats.fromMime("image/png"))
        assertNull(Formats.fromMime("application/zip"))
        assertNull(Formats.fromMime("application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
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
