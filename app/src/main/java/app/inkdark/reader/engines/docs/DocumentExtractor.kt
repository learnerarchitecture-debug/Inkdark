package app.inkdark.reader.engines.docs

import app.inkdark.reader.core.DocFormat
import app.inkdark.reader.core.FormatGroup
import app.inkdark.reader.engines.markdown.MdBlock

/**
 * Dispatches binary document bytes to the matching on-device extractor. Every failure is
 * reported as an [ExtractionException] with a plain-language message that the reader shows.
 */
object DocumentExtractor {

    fun extract(format: DocFormat, bytes: ByteArray, inputTruncated: Boolean = false): ExtractedText {
        if (bytes.isEmpty()) {
            throw ExtractionException("This file is empty.")
        }
        val result = when (format.group) {
            FormatGroup.PDF -> PdfTextExtractor.extract(bytes)
            FormatGroup.EPUB -> EpubExtractor.extract(bytes)
            FormatGroup.MOBI -> MobiExtractor.extract(bytes)
            FormatGroup.WORD -> when (format.badge.uppercase()) {
                "DOCX" -> OfficeExtractor.extractDocx(bytes)
                "DOC" -> LegacyOffice.extractDoc(bytes)
                "ODT" -> OfficeExtractor.extractOdt(bytes)
                "RTF" -> OfficeExtractor.extractRtf(bytes)
                else -> extractWordByContent(bytes)
            }
            FormatGroup.SPREADSHEET -> when (format.badge.uppercase()) {
                "XLSX" -> OfficeExtractor.extractXlsx(bytes)
                "XLS" -> LegacyOffice.extractXls(bytes)
                else -> extractSpreadsheetByContent(bytes)
            }
            FormatGroup.PRESENTATION -> when (format.badge.uppercase()) {
                "PPTX" -> OfficeExtractor.extractPptx(bytes)
                "PPT" -> LegacyOffice.extractPpt(bytes)
                else -> extractPresentationByContent(bytes)
            }
            else -> throw ExtractionException("This format can't be extracted as text.")
        }
        return if (inputTruncated && !result.truncated) result.copy(truncated = true) else result
    }

    /**
     * Structured block extraction for formats that benefit from real layout — currently Word
     * documents (DOCX/ODT), so headings, lists and tables render instead of a flat text dump.
     * Returns null for formats without a block view; callers fall back to [extract].
     */
    fun extractBlocks(format: DocFormat, bytes: ByteArray): List<MdBlock>? = when (format.group) {
        FormatGroup.WORD -> when (format.badge.uppercase()) {
            "DOCX" -> OfficeExtractor.extractDocxBlocks(bytes)
            "ODT" -> OfficeExtractor.extractOdtBlocks(bytes)
            else -> null
        }
        else -> null
    }

    private fun extractWordByContent(bytes: ByteArray): ExtractedText {
        val sniffed = FormatSniffer.sniff(bytes)
        return when {
            sniffed?.badge == "DOCX" -> OfficeExtractor.extractDocx(bytes)
            sniffed?.badge == "ODT" -> OfficeExtractor.extractOdt(bytes)
            sniffed?.badge == "RTF" -> OfficeExtractor.extractRtf(bytes)
            sniffed?.badge == "DOC" -> LegacyOffice.extractDoc(bytes)
            bytes.size >= 5 && String(bytes, 0, 5, Charsets.ISO_8859_1) == "{\\rtf" -> OfficeExtractor.extractRtf(bytes)
            CfbFile.isCfb(bytes) -> LegacyOffice.extractDoc(bytes)
            else -> OfficeExtractor.extractDocx(bytes)
        }
    }

    private fun extractSpreadsheetByContent(bytes: ByteArray): ExtractedText {
        val sniffed = FormatSniffer.sniff(bytes)
        return when {
            sniffed?.badge == "XLSX" -> OfficeExtractor.extractXlsx(bytes)
            sniffed?.badge == "XLS" -> LegacyOffice.extractXls(bytes)
            else -> if (CfbFile.isCfb(bytes)) LegacyOffice.extractXls(bytes) else OfficeExtractor.extractXlsx(bytes)
        }
    }

    private fun extractPresentationByContent(bytes: ByteArray): ExtractedText {
        val sniffed = FormatSniffer.sniff(bytes)
        return when {
            sniffed?.badge == "PPTX" -> OfficeExtractor.extractPptx(bytes)
            sniffed?.badge == "PPT" -> LegacyOffice.extractPpt(bytes)
            else -> if (CfbFile.isCfb(bytes)) LegacyOffice.extractPpt(bytes) else OfficeExtractor.extractPptx(bytes)
        }
    }
}
