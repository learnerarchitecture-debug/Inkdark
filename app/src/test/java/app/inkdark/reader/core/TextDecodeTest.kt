package app.inkdark.reader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextDecodeTest {

    @Test
    fun `utf-8 text decodes as UTF-8`() {
        val r = TextDecode.decode("Hello, InkDark — read anything".toByteArray(Charsets.UTF_8))
        assertEquals("Hello, InkDark — read anything", r.text)
        assertEquals("UTF-8", r.charsetLabel)
        assertFalse(r.binary)
        assertFalse(r.truncated)
    }

    @Test
    fun `utf-8 bom is stripped and labelled`() {
        val body = "BOM text".toByteArray(Charsets.UTF_8)
        val withBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + body
        val r = TextDecode.decode(withBom)
        assertEquals("BOM text", r.text)
        assertEquals("UTF-8 (BOM)", r.charsetLabel)
        assertFalse(r.binary)
    }

    @Test
    fun `utf-16 little endian bom decodes`() {
        val body = "Hi".toByteArray(Charsets.UTF_16LE)
        val withBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + body
        val r = TextDecode.decode(withBom)
        assertEquals("Hi", r.text)
        assertEquals("UTF-16 LE (BOM)", r.charsetLabel)
        assertFalse(r.binary)
    }

    @Test
    fun `utf-16 big endian bom decodes`() {
        val body = "Hi".toByteArray(Charsets.UTF_16BE)
        val withBom = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + body
        val r = TextDecode.decode(withBom)
        assertEquals("Hi", r.text)
        assertEquals("UTF-16 BE (BOM)", r.charsetLabel)
        assertFalse(r.binary)
    }

    @Test
    fun `invalid utf-8 falls back to windows-1252`() {
        // 0xE9 is "é" in Windows-1252 but an invalid standalone UTF-8 sequence.
        val bytes = "caf".toByteArray(Charsets.UTF_8) + byteArrayOf(0xE9.toByte())
        val r = TextDecode.decode(bytes)
        assertEquals("café", r.text)
        assertEquals("Windows-1252", r.charsetLabel)
        assertFalse(r.binary)
    }

    @Test
    fun `explicit encoding override is honoured`() {
        val bytes = byteArrayOf(0xE9.toByte())
        val r = TextDecode.decode(bytes, override = "ISO-8859-1")
        assertEquals("é", r.text)
        assertEquals("ISO-8859-1", r.charsetLabel)
        assertFalse(r.binary)
    }

    @Test
    fun `nul bytes in auto mode are treated as binary`() {
        val bytes = ByteArray(512) { i -> if (i % 4 == 0) 0 else 'a'.code.toByte() }
        val r = TextDecode.decode(bytes)
        assertTrue(r.binary)
        assertEquals("binary", r.charsetLabel)
        assertEquals("", r.text)
    }

    @Test
    fun `pdf magic is refused as binary even without nul bytes`() {
        val pdf = "%PDF-1.7\n1 0 obj\n<< /Type /Catalog >>\nendobj\n".toByteArray(Charsets.US_ASCII)
        val r = TextDecode.decode(pdf)
        assertTrue(r.binary)
        assertEquals("binary", r.charsetLabel)
        assertEquals("", r.text)
        assertTrue(TextDecode.decode(pdf, override = "Windows-1252").binary)
    }

    @Test
    fun `zip image and office magic are refused as binary`() {
        val zip = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00) // EPUB/DOCX/XLSX/PPTX
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val ole = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
        assertTrue(TextDecode.decode(zip).binary)
        assertTrue(TextDecode.decode(png).binary)
        assertTrue(TextDecode.decode(ole).binary)
    }

    @Test
    fun `text that merely starts with letters is not mistaken for binary magic`() {
        assertFalse(TextDecode.decode("BMW repair notes".toByteArray()).binary)
        assertFalse(TextDecode.decode("PK notes about packing".toByteArray()).binary)
        assertFalse(TextDecode.decode("Rar! is not a real archive".toByteArray()).binary)
    }

    @Test
    fun `empty input decodes to empty text`() {
        val r = TextDecode.decode(ByteArray(0))
        assertEquals("", r.text)
        assertFalse(r.binary)
        assertFalse(r.truncated)
    }

    @Test
    fun `decode cap truncates very large text`() {
        val big = "a".repeat(TextDecode.MAX_CHARS + 25)
        val r = TextDecode.decode(big.toByteArray(Charsets.UTF_8))
        assertEquals(TextDecode.MAX_CHARS, r.text.length)
        assertTrue(r.truncated)
        assertFalse(r.binary)
    }

    @Test
    fun `byte truncation flag is carried through`() {
        val r = TextDecode.decode("short".toByteArray(), truncatedBytes = true)
        assertTrue(r.truncated)
        assertEquals("short", r.text)
    }

    @Test
    fun `bom-less utf-16 le text is decoded instead of refused`() {
        val body = "Hello InkDark\nSecond line\n".toByteArray(Charsets.UTF_16LE)
        val r = TextDecode.decode(body)
        assertFalse(r.binary)
        assertEquals("Hello InkDark\nSecond line\n", r.text)
        assertEquals("UTF-16 LE (no BOM)", r.charsetLabel)
    }

    @Test
    fun `bom-less utf-16 be text is decoded instead of refused`() {
        val body = "Hello InkDark\nSecond line\n".toByteArray(Charsets.UTF_16BE)
        val r = TextDecode.decode(body)
        assertFalse(r.binary)
        assertEquals("Hello InkDark\nSecond line\n", r.text)
        assertEquals("UTF-16 BE (no BOM)", r.charsetLabel)
    }

    @Test
    fun `bom-less utf-16 larger than the detection sample is fully decoded`() {
        // Regression: byte-order detection only samples the first 8 KB. The old code returned
        // that sample as the whole document, silently truncating any BOM-less UTF-16 file
        // over ~4096 characters. The sample must only pick LE vs BE; the full file decodes.
        val body = buildString {
            repeat(600) { append("Line $it with some padding text. ") }
        }.toByteArray(Charsets.UTF_16LE)
        assertTrue(body.size > 8192)
        val r = TextDecode.decode(body)
        assertFalse(r.binary)
        assertEquals("UTF-16 LE (no BOM)", r.charsetLabel)
        assertEquals(String(body, Charsets.UTF_16LE), r.text)
        assertFalse(r.truncated)
    }

    @Test
    fun `nul-heavy binary data is still refused`() {
        val binary = ByteArray(512) { i -> if (i % 4 == 0) 0 else 0x9A.toByte() }
        val r = TextDecode.decode(binary)
        assertTrue(r.binary)
        assertEquals("binary", r.charsetLabel)
    }
}
