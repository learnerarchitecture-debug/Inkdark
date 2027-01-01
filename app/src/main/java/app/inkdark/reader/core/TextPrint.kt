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
    private val pageWidth = 595f
    private val pageHeight = 842f
    private val lineHeight = 15f
    private val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    private val linesPerPage = (((pageHeight - margin * 2) / lineHeight).toInt()).coerceAtLeast(1)
    private val pageCount = (((lines.size + linesPerPage - 1) / linesPerPage)).coerceAtLeast(1)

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
        if (lines.isEmpty() || text.isBlank()) {
            callback.onLayoutFailed("There is no text to print.")
            return
        }
        val info = PrintDocumentInfo.Builder(title.take(120).ifBlank { "InkDark document" })
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(pageCount)
            .build()
        callback.onLayoutFinished(info, true)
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
            FileOutputStream(destination.fileDescriptor).use { stream ->
                val pdf = android.graphics.pdf.PdfDocument()
                try {
                    for (page in 0 until pageCount) {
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
                        val end = minOf(lines.size, start + linesPerPage)
                        var y = margin + paint.textSize
                        for (i in start until end) {
                            canvas.drawText(lines[i], margin, y, paint)
                            y += lineHeight
                        }
                        pdf.finishPage(pdfPage)
                    }
                    pdf.writeTo(stream)
                    stream.flush()
                } finally {
                    runCatching { pdf.close() }
                }
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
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