package app.inkdark.reader.engines.docs

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater

/**
 * Focused tests for the pure-Kotlin PDF text extractor across the structures real-world PDFs
 * use: Flate-compressed content streams, object streams (ObjStm), /Contents arrays, inherited
 * page resources, Type0 fonts with ToUnicode CMaps, TJ kerning arrays and multi-page documents.
 *
 * The extractor locates objects by scanning `N G obj` headers (it does not parse the xref
 * table), so these fixtures omit a valid xref/trailer on purpose — that mirrors damaged or
 * linearized files as well.
 */
class PdfTextExtractorTest {

    private fun latin(s: String): ByteArray = s.toByteArray(Charsets.ISO_8859_1)

    private fun deflate(data: ByteArray): ByteArray {
        val d = Deflater()
        d.setInput(data)
        d.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16384)
        while (!d.finished()) {
            val n = d.deflate(buf)
            if (n > 0) out.write(buf, 0, n)
        }
        d.end()
        return out.toByteArray()
    }

    /** Tiny byte-accurate PDF assembler: writes `%PDF-1.4` plus the objects we add. */
    private inner class Pdf {
        val out = ByteArrayOutputStream()
        init { out.write(latin("%PDF-1.4\n")) }
        fun obj(num: Int, dict: String): Pdf {
            out.write(latin("$num 0 obj\n$dict\nendobj\n"))
            return this
        }
        fun stream(num: Int, dict: String, data: ByteArray, compress: Boolean): Pdf {
            val payload = if (compress) deflate(data) else data
            val filter = if (compress) " /Filter /FlateDecode" else ""
            out.write(latin("$num 0 obj\n<< /Length ${payload.size}$filter $dict >>\nstream\n"))
            out.write(payload)
            out.write(latin("\nendstream\nendobj\n"))
            return this
        }
        fun bytes(): ByteArray = out.toByteArray()
    }

    private val simpleFont = "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"

    private fun showText(text: String) = "BT /F1 12 Tf 72 720 Td ($text) Tj ET"

    // -------------------------------------------------------------------------------------------

    @Test
    fun `flate-compressed content stream is extracted`() {
        val pdf = Pdf()
            .obj(1, "<< /Type /Catalog /Pages 2 0 R >>")
            .obj(2, "<< /Type /Pages /Kids [3 0 R] /Count 1 >>")
            .obj(3, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>")
            .stream(4, "", latin(showText("Hello compressed PDF")), compress = true)
            .obj(5, simpleFont)
            .bytes()
        val out = PdfTextExtractor.extract(pdf)
        assertTrue(out.text.contains("Hello compressed PDF"))
    }

    @Test
    fun `contents given as an array of streams is extracted in order`() {
        val pdf = Pdf()
            .obj(1, "<< /Type /Catalog /Pages 2 0 R >>")
            .obj(2, "<< /Type /Pages /Kids [3 0 R] /Count 1 >>")
            .obj(3, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 5 0 R >> >> /Contents [4 0 R 6 0 R] >>")
            .stream(4, "", latin("BT /F1 12 Tf 72 720 Td (First part) Tj ET"), compress = false)
            .stream(6, "", latin("BT /F1 12 Tf 72 700 Td (Second part) Tj ET"), compress = false)
            .obj(5, simpleFont)
            .bytes()
        val out = PdfTextExtractor.extract(pdf)
        assertTrue(out.text.contains("First part"))
        assertTrue(out.text.contains("Second part"))
    }

    @Test
    fun `page resources inherited from the pages node are used`() {
        val pdf = Pdf()
            .obj(1, "<< /Type /Catalog /Pages 2 0 R >>")
            .obj(2, "<< /Type /Pages /Kids [3 0 R] /Count 1 /Resources << /Font << /F1 5 0 R >> >> >>")
            .obj(3, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R >>")
            .stream(4, "", latin(showText("Inherited resources work")), compress = false)
            .obj(5, simpleFont)
            .bytes()
        val out = PdfTextExtractor.extract(pdf)
        assertTrue(out.text.contains("Inherited resources work"))
    }

    @Test
    fun `type0 font with tounicode cmap is extracted`() {
        val cmap = latin(
            buildString {
                append("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n/CMapType 2 def\n")
                append("1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n")
                append("8 beginbfchar\n")
                for ((src, dst) in listOf("0048" to "0048", "0065" to "0065", "006C" to "006C", "006F" to "006F", "0020" to "0020", "0057" to "0057", "0072" to "0072", "0064" to "0064")) {
                    append("<$src> <$dst>\n")
                }
                append("endbfchar\nendcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n")
            },
        )
        // 2-byte CIDs spelling "Hello World".
        val hex = "00480065006C006C006F00200057006F0072006C0064"
        val pdf = Pdf()
            .obj(1, "<< /Type /Catalog /Pages 2 0 R >>")
            .obj(2, "<< /Type /Pages /Kids [3 0 R] /Count 1 >>")
            .obj(3, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>")
            .stream(4, "", latin("BT /F1 12 Tf 72 720 Td <$hex> Tj ET"), compress = false)
            .obj(5, "<< /Type /Font /Subtype /Type0 /BaseFont /AAAAAA+Arial /Encoding /UniKS-UCS2-H /DescendantFonts [6 0 R] /ToUnicode 7 0 R >>")
            .obj(6, "<< /Type /Font /Subtype /CIDFontType0 /BaseFont /AAAAAA+Arial /DW 1000 >>")
            .stream(7, "", cmap, compress = false)
            .bytes()
        val out = PdfTextExtractor.extract(pdf)
        assertTrue(out.text.contains("Hello World"))
    }

    @Test
    fun `tj kerning arrays and multiple pages are extracted`() {
        val pdf = Pdf()
            .obj(1, "<< /Type /Catalog /Pages 2 0 R >>")
            .obj(2, "<< /Type /Pages /Kids [3 0 R 8 0 R] /Count 2 >>")
            .obj(3, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>")
            .stream(4, "", latin("BT /F1 12 Tf 72 720 Td [(Kerned) -220 (Text)] TJ ET"), compress = false)
            .obj(5, simpleFont)
            .obj(8, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 5 0 R >> >> /Contents 9 0 R >>")
            .stream(9, "", latin(showText("Second page here")), compress = false)
            .bytes()
        val out = PdfTextExtractor.extract(pdf)
        assertTrue(out.text.contains("Kerned"))
        assertTrue(out.text.contains("Text"))
        assertTrue(out.text.contains("Second page here"))
        assertTrue(out.metaLabel.contains("2 pages"))
    }

    @Test
    fun `page texts are returned per page for rendered-view search`() {
        val pdf = Pdf()
            .obj(1, "<< /Type /Catalog /Pages 2 0 R >>")
            .obj(2, "<< /Type /Pages /Kids [3 0 R 8 0 R 10 0 R] /Count 3 >>")
            .obj(3, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>")
            .stream(4, "", latin(showText("First page needle")), compress = false)
            .obj(5, simpleFont)
            .obj(8, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 5 0 R >> >> >>")
            .obj(10, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 5 0 R >> >> /Contents 11 0 R >>")
            .stream(11, "", latin(showText("Third page needle")), compress = true)
            .bytes()
        val result = PdfTextExtractor.extractWithPages(pdf)
        assertTrue(result.extracted.text.contains("First page needle"))
        assertTrue(result.pageTexts.size == 3)
        assertTrue(result.pageTexts[0].contains("First page needle"))
        assertTrue(result.pageTexts[1].isBlank())
        assertTrue(result.pageTexts[2].contains("Third page needle"))
    }

    // -------------------------------------------------------------------------------------------
    // Object streams (ObjStm). PDF object-stream offsets are absolute from the start of the
    // decoded stream, so the first pair's offset equals /First. Some writers instead store them
    // relative to /First; both layouts must decode.
    // -------------------------------------------------------------------------------------------

    /** Builds a (raw, deflated) ObjStm payload plus its /First value. */
    private fun objStm(objects: List<Pair<Int, String>>, absoluteOffsets: Boolean): Pair<ByteArray, Int> {
        val bodies = objects.map { latin(it.second) }
        val rel = IntArray(bodies.size)
        var acc = 0
        for (i in bodies.indices) { rel[i] = acc; acc += bodies[i].size }
        var first = 0
        var header = ByteArray(0)
        repeat(24) {
            val sb = StringBuilder()
            for (i in objects.indices) {
                if (i > 0) sb.append(' ')
                val off = if (absoluteOffsets) first + rel[i] else rel[i]
                sb.append(objects[i].first).append(' ').append(off)
            }
            header = latin(sb.toString())
            val newFirst = header.size
            if (newFirst == first) return@repeat
            first = newFirst
        }
        val full = ByteArray(header.size + acc)
        header.copyInto(full, 0)
        for (i in bodies.indices) bodies[i].copyInto(full, header.size + rel[i])
        return full to first
    }

    @Test
    fun `objects stored in a compressed object stream are extracted`() {
        val (stmData, first) = objStm(
            listOf(
                1 to "<< /Type /Catalog /Pages 2 0 R >>",
                2 to "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                3 to "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>",
                5 to simpleFont,
            ),
            absoluteOffsets = true,
        )
        val pdf = Pdf()
            .stream(6, "/Type /ObjStm /N 4 /First $first", stmData, compress = true)
            .stream(4, "", latin(showText("Object stream text")), compress = true)
            .bytes()
        val out = PdfTextExtractor.extract(pdf)
        assertTrue(out.text.contains("Object stream text"))
    }

    @Test
    fun `object stream with offsets relative to First is also extracted`() {
        val (stmData, first) = objStm(
            listOf(
                1 to "<< /Type /Catalog /Pages 2 0 R >>",
                2 to "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                3 to "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>",
                5 to simpleFont,
            ),
            absoluteOffsets = false,
        )
        val pdf = Pdf()
            .stream(6, "/Type /ObjStm /N 4 /First $first", stmData, compress = true)
            .stream(4, "", latin(showText("Relative offset text")), compress = false)
            .bytes()
        val out = PdfTextExtractor.extract(pdf)
        assertTrue(out.text.contains("Relative offset text"))
    }
}