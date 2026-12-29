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
}
