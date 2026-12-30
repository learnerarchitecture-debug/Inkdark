package app.inkdark.reader.engines.docs

import app.inkdark.reader.core.DocFormat
import app.inkdark.reader.core.FormatGroup
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * Content-based format detection for files whose name or MIME type is missing or generic.
 * Only reads magic bytes and small ZIP / OLE container metadata; never touches the network.
 */
object FormatSniffer {

    private fun startsWith(bytes: ByteArray, prefix: ByteArray): Boolean {
        if (bytes.size < prefix.size) return false
        for (i in prefix.indices) if (bytes[i] != prefix[i]) return false
        return true
    }

    private fun text(s: String) = s.toByteArray(Charsets.ISO_8859_1)

    private fun doc(group: FormatGroup, label: String, badge: String) =
        DocFormat(group, label, badgeOverride = badge)

    fun sniff(bytes: ByteArray): DocFormat? {
        if (bytes.size < 4) return null

        if (startsWith(bytes, text("%PDF-"))) {
            return doc(FormatGroup.PDF, "PDF document", "PDF")
        }
        if (startsWith(bytes, byteArrayOf(0x50, 0x4B, 0x03, 0x04)) ||
            startsWith(bytes, byteArrayOf(0x50, 0x4B, 0x05, 0x06)) ||
            startsWith(bytes, byteArrayOf(0x50, 0x4B, 0x07, 0x08))
        ) {
            return sniffZip(bytes) ?: doc(FormatGroup.ARCHIVE, "ZIP archive", "ZIP")
        }
        if (CfbFile.isCfb(bytes)) {
            sniffCfb(bytes)?.let { return it }
        }
        if (bytes.size >= 68) {
            val type = String(bytes, 60, 8, Charsets.ISO_8859_1)
            if (type == "BOOKMOBI" || type == "TEXtREAd") {
                return doc(FormatGroup.MOBI, "MOBI e-book", "MOBI")
            }
        }
        if (startsWith(bytes, text("{\\rtf"))) {
            return doc(FormatGroup.WORD, "Rich text (RTF)", "RTF")
        }

        // Images
        if (startsWith(bytes, byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))) {
            return doc(FormatGroup.IMAGE, "PNG image", "PNG")
        }
        if (startsWith(bytes, byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))) {
            return doc(FormatGroup.IMAGE, "JPEG image", "JPG")
        }
        if (startsWith(bytes, text("GIF87a")) || startsWith(bytes, text("GIF89a"))) {
            return doc(FormatGroup.IMAGE, "GIF image", "GIF")
        }
        if (bytes.size >= 12 && startsWith(bytes, text("RIFF")) && String(bytes, 8, 4, Charsets.ISO_8859_1) == "WEBP") {
            return doc(FormatGroup.IMAGE, "WebP image", "WEBP")
        }
        if (bytes.size >= 26 && startsWith(bytes, text("BM"))) {
            return doc(FormatGroup.IMAGE, "BMP image", "BMP")
        }
        if (bytes.size >= 12 && String(bytes, 4, 4, Charsets.ISO_8859_1) == "ftyp") {
            val brand = String(bytes, 8, 4, Charsets.ISO_8859_1).lowercase()
            if (brand.startsWith("heic") || brand.startsWith("heix") || brand.startsWith("heim") ||
                brand.startsWith("heis") || brand == "mif1" || brand == "msf1" || brand == "hevc" || brand == "hevx"
            ) {
                return doc(FormatGroup.IMAGE, "HEIC image", "HEIC")
            }
        }

        // Archives and compressed streams
        if (startsWith(bytes, byteArrayOf(0x1F, 0x8B.toByte()))) {
            return doc(FormatGroup.ARCHIVE, "GZ archive", "GZ")
        }
        if (startsWith(bytes, text("BZh"))) {
            return doc(FormatGroup.ARCHIVE, "BZ2 archive", "BZ2")
        }
        if (startsWith(bytes, byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C))) {
            return doc(FormatGroup.ARCHIVE, "7Z archive", "7Z")
        }
        if (startsWith(bytes, text("Rar!"))) {
            return doc(FormatGroup.ARCHIVE, "RAR archive", "RAR")
        }
        if (startsWith(bytes, byteArrayOf(0xFD.toByte(), 0x37, 0x7A, 0x58, 0x5A, 0x00))) {
            return doc(FormatGroup.ARCHIVE, "XZ archive", "XZ")
        }
        if (bytes.size >= 262 && String(bytes, 257, 5, Charsets.ISO_8859_1) == "ustar") {
            return doc(FormatGroup.ARCHIVE, "TAR archive", "TAR")
        }
        return null
    }

    private fun sniffZip(bytes: ByteArray): DocFormat? {
        var mimetype: String? = null
        var contentTypes: String? = null
        var readLimit = 400
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                while (readLimit-- > 0) {
                    val entry = zis.nextEntry ?: break
                    val name = entry.name.replace('\\', '/')
                    when (name) {
                        "mimetype" -> {
                            ZipBytes.readLimited(zis, 512)?.let {
                                mimetype = String(it, Charsets.ISO_8859_1).trim()
                            }
                        }
                        "[Content_Types].xml" -> {
                            ZipBytes.readLimited(zis, 64 * 1024)?.let {
                                contentTypes = String(it, Charsets.ISO_8859_1)
                            }
                        }
                    }
                    zis.closeEntry()
                    if (mimetype != null || contentTypes != null) break
                }
            }
        } catch (_: Exception) {
            // Fall through with whatever was readable.
        }
        val mime = mimetype.orEmpty()
        if (mime == "application/epub+zip") {
            return doc(FormatGroup.EPUB, "EPUB e-book", "EPUB")
        }
        if (mime == "application/vnd.oasis.opendocument.text") {
            return doc(FormatGroup.WORD, "OpenDocument text (ODT)", "ODT")
        }
        val ct = contentTypes.orEmpty()
        if (ct.contains("wordprocessingml.document.main+xml") || ct.contains("wordprocessingml.template.main+xml") ||
            ct.contains("/word/document.xml") || ct.contains("ms-word.document.macroEnabled")
        ) {
            return doc(FormatGroup.WORD, "Word document (DOCX)", "DOCX")
        }
        if (ct.contains("spreadsheetml.sheet.main+xml") || ct.contains("spreadsheetml.template.main+xml") ||
            ct.contains("ms-excel.sheet.macroEnabled")
        ) {
            return doc(FormatGroup.SPREADSHEET, "Excel workbook (XLSX)", "XLSX")
        }
        if (ct.contains("presentationml.presentation.main+xml") || ct.contains("presentationml.slideshow.main+xml") ||
            ct.contains("ms-powerpoint.presentation.macroEnabled")
        ) {
            return doc(FormatGroup.PRESENTATION, "PowerPoint slides (PPTX)", "PPTX")
        }
        return null
    }

    private fun sniffCfb(bytes: ByteArray): DocFormat? {
        return try {
            val cfb = CfbFile.openOrThrow(bytes)
            val names = cfb.streamNames()
            when {
                names.any { it.equals("WordDocument", ignoreCase = true) } ->
                    doc(FormatGroup.WORD, "Word document (DOC)", "DOC")
                names.any { it.equals("Workbook", ignoreCase = true) || it.equals("Book", ignoreCase = true) } ->
                    doc(FormatGroup.SPREADSHEET, "Excel workbook (XLS)", "XLS")
                names.any { it.equals("PowerPoint Document", ignoreCase = true) } ->
                    doc(FormatGroup.PRESENTATION, "PowerPoint slides (PPT)", "PPT")
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }
}
