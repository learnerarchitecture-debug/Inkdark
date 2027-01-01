package app.inkdark.reader.core

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import app.inkdark.reader.engines.docs.ExtractionException
import java.io.FileOutputStream

/**
 * Prints already-extracted text through Android's system print service. InkDark renders simple
 * monospaced pages itself and hands them to the framework, so no print permission, no network
 * and no third-party print SDK is involved. The system print dialog is the only UI shown.
 *
 * The adapter honors the requested [PageRange]s, wraps long lines to the printable width (they
 * used to be clipped at the page edge) and picks the paper geometry from the print attributes
 * (A4/Letter/Legal/A3) instead of always assuming A4.
 */
class TextPrintAdapter(
    private val title: String,
    private val text: String,
    private val monospace: Boolean = false,
) : PrintDocumentAdapter() {

    private val paint = Paint().apply {
        isAntiAlias = true
        color = Color.BLACK
        textSize = 11f
        typeface = if (monospace) Typeface.MONOSPACE else Typeface.SERIF
    }
    private val margin = 48f
    private val lineHeight = 15f
    private val rawLines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')

    // Page geometry comes from the print dialog's attributes in onLayout (which always runs
    // before onWrite); A4 is only the fallback.
    @Volatile private var pageWidth = 595f
    @Volatile private var pageHeight = 842f
    @Volatile private var wrappedLines: List<String> = emptyList()
    @Volatile private var computedPages = 1

    private val linesPerPage: Int
        get() = (((pageHeight - margin * 2) / lineHeight).toInt()).coerceAtLeast(1)

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: android.os.Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        if (rawLines.isEmpty() || text.isBlank()) {
            callback.onLayoutFailed("There is no text to print.")
            return
        }
        applyPaperSize(newAttributes.mediaSize)
        recomputeLayout()
        val info = PrintDocumentInfo.Builder(title.take(120).ifBlank { "InkDark document" })
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(computedPages)
            .build()
        callback.onLayoutFinished(info, true)
    }

    /** Maps the requested paper to point dimensions; anything unknown falls back to A4. */
    private fun applyPaperSize(mediaSize: PrintAttributes.MediaSize?) {
        when (mediaSize) {
            PrintAttributes.MediaSize.NA_LETTER -> { pageWidth = 612f; pageHeight = 792f }
            PrintAttributes.MediaSize.NA_LEGAL -> { pageWidth = 612f; pageHeight = 1008f }
            PrintAttributes.MediaSize.ISO_A3 -> { pageWidth = 842f; pageHeight = 1191f }
            else -> { pageWidth = 595f; pageHeight = 842f } // ISO_A4 and unknown
        }
    }

    private fun recomputeLayout() {
        val maxWidth = pageWidth - margin * 2
        val out = ArrayList<String>(rawLines.size)
        for (line in rawLines) out += wrapLine(line, maxWidth)
        wrappedLines = out
        computedPages = (((out.size + linesPerPage - 1) / linesPerPage)).coerceAtLeast(1)
    }

    /**
     * Greedy word wrap: breaks at the last space that fits, hard-breaks words longer than the
     * printable width, and always advances (a zero-width fit still consumes one character) so
     * pathological input can never loop.
     */
    private fun wrapLine(line: String, maxWidth: Float): List<String> {
        if (line.isEmpty()) return listOf("")
        val out = ArrayList<String>()
        var rest = line
        while (rest.isNotEmpty()) {
            val widths = FloatArray(1)
            var fit = paint.breakText(rest, 0, rest.length, true, maxWidth, widths)
            if (fit <= 0) fit = 1
            if (fit >= rest.length) {
                out.add(rest)
                break
            }
            var cut = fit
            val space = rest.lastIndexOf(' ', cut - 1)
            if (space > 0) cut = space
            out.add(rest.substring(0, cut).trimEnd())
            rest = rest.substring(cut).trimStart()
        }
        return out
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onWriteCancelled()
            return
        }
        try {
            if (wrappedLines.isEmpty()) recomputeLayout() // defensive: onLayout always runs first
            val requested = if (pages == null || pages.isEmpty()) {
                arrayOf(PageRange.ALL_PAGES)
            } else pages
            FileOutputStream(destination.fileDescriptor).use { stream ->
                val pdf = android.graphics.pdf.PdfDocument()
                try {
                    // Honor the requested page ranges instead of always printing everything.
                    for (range in requested) {
                        val from = if (range == PageRange.ALL_PAGES) 0 else range.start
                        val to = if (range == PageRange.ALL_PAGES) {
                            computedPages - 1
                        } else range.end
                        for (page in from..minOf(to, computedPages - 1)) {
                            if (page < 0) continue
                            if (cancellationSignal?.isCanceled == true) {
                                callback.onWriteCancelled()
                                return
                            }
                            val pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(
                                pageWidth.toInt(),
                                pageHeight.toInt(),
                                page + 1,
                            ).create()
                            val pdfPage = pdf.startPage(pageInfo)
                            val canvas = pdfPage.canvas
                            canvas.drawColor(Color.WHITE)
                            val start = page * linesPerPage
                            val end = minOf(wrappedLines.size, start + linesPerPage)
                            var y = margin + paint.textSize
                            for (i in start until end) {
                                canvas.drawText(wrappedLines[i], margin, y, paint)
                                y += lineHeight
                            }
                            pdf.finishPage(pdfPage)
                        }
                    }
                    pdf.writeTo(stream)
                    stream.flush()
                } finally {
                    runCatching { pdf.close() }
                }
            }
            callback.onWriteFinished(requested)
        } catch (_: Exception) {
            callback.onWriteFailed("The document couldn't be prepared for printing.")
        }
    }

    companion object {
        const val MAX_PRINT_CHARS = 500_000

        fun supported(text: String): Boolean = text.isNotBlank() && text.length <= MAX_PRINT_CHARS

        fun requirePrintable(text: String) {
            if (text.isBlank()) throw ExtractionException("There is no extracted text to print.")
            if (text.length > MAX_PRINT_CHARS) {
                throw ExtractionException("This document is too large to print in one job (limit: ${MAX_PRINT_CHARS / 1000}k characters).")
            }
        }
    }
}