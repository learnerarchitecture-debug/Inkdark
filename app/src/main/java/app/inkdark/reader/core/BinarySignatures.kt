package app.inkdark.reader.core

/**
 * Pure JVM magic-byte check for formats InkDark deliberately does not open (PDF, EPUB/MOBI,
 * Office documents, images, archives, media and compiled binaries). It backs up the
 * extension/MIME filter when a provider reports only a generic MIME type or an opaque name.
 */
object BinarySignatures {

    fun isKnownBinary(bytes: ByteArray): Boolean {
        if (bytes.size < 3) return false

        // Documents and archives
        if (startsWith(bytes, "%PDF-")) return true
        if (isZip(bytes)) return true                      // EPUB, DOCX, XLSX, PPTX, APK, ZIP
        if (startsWith(bytes, "\u00D0\u00CF\u0011\u00E0\u00A1\u00B1\u001A\u00E1")) return true // OLE (DOC/XLS/PPT)
        if (matchesAt(bytes, 60, "BOOKMOBI") || matchesAt(bytes, 60, "TEXtREAd")) return true // MOBI/PalmDOC
        if (startsWith(bytes, "\u001F\u008B\u0008")) return true // gzip
        if (startsWith(bytes, "7z\u00BC\u00AF\u0027\u001C")) return true // 7z
        if (startsWith(bytes, "Rar!\u001A\u0007")) return true // RAR
        if (startsWith(bytes, "\u00FD7zXZ\u0000")) return true // xz
        if (matchesAt(bytes, 0, "BZh") && bytes.size >= 4 && bytes[3] in '1'.code.toByte()..'9'.code.toByte()) return true

        // Images
        if (startsWith(bytes, "\u0089PNG\r\n\u001A\n")) return true
        if (startsWith(bytes, "\u00FF\u00D8\u00FF")) return true // JPEG
        if (startsWith(bytes, "GIF87a") || startsWith(bytes, "GIF89a")) return true
        if (startsWith(bytes, "RIFF") && (matchesAt(bytes, 8, "WEBP") || matchesAt(bytes, 8, "WAVE") || matchesAt(bytes, 8, "AVI "))) return true
        if (startsWith(bytes, "II\u002A\u0000") || startsWith(bytes, "MM\u0000\u002A")) return true // TIFF

        // Compiled / executable formats
        if (startsWith(bytes, "\u007FELF")) return true
        if (startsWith(bytes, "\u00CA\u00FE\u00BA\u00BE")) return true // Java class
        if (matchesAt(bytes, 4, "ftyp")) return true // MP4/MOV/HEIF

        return false
    }

    private fun isZip(bytes: ByteArray): Boolean {
        if (bytes.size < 4 || bytes[0] != 0x50.toByte() || bytes[1] != 0x4B.toByte()) return false
        val a = bytes[2].toInt() and 0xFF
        val b = bytes[3].toInt() and 0xFF
        return (a == 0x03 && b == 0x04) || (a == 0x05 && b == 0x06) || (a == 0x07 && b == 0x08)
    }

    private fun startsWith(bytes: ByteArray, text: String): Boolean = matchesAt(bytes, 0, text)

    private fun matchesAt(bytes: ByteArray, offset: Int, text: String): Boolean {
        val expected = text.toByteArray(Charsets.ISO_8859_1)
        if (offset < 0 || offset + expected.size > bytes.size) return false
        for (i in expected.indices) {
            if (bytes[offset + i] != expected[i]) return false
        }
        return true
    }
}
