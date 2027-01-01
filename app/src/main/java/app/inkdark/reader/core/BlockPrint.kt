package app.inkdark.reader.core

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import app.inkdark.reader.engines.markdown.InlineMarkdownParser
import app.inkdark.reader.engines.markdown.InlineRun
import app.inkdark.reader.engines.markdown.MdBlock
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.max

/**
 * Prints a structured document (the shared [MdBlock] model used by the rendered reader) through
 * Android's system print service. Headings are drawn bold and larger, paragraph emphasis
 * (**bold**, *italic*, `code`) is preserved, tables are drawn as real grids and lists keep their
 * bullets — so a printed Word/Markdown/HTML document looks like the document instead of a flat
 * text dump. Rendering is pure Android graphics; no network, no print SDK, no new permission.
 */
class BlockPrintAdapter(
    private val title: String,
    private val blocks: List<MdBlock>,
    private val fallbackText: String,
) : PrintDocumentAdapter() {

    private val pageW = 595f
    private val pageH = 842f
    private val margin = 48f
    private val usableW = pageW - margin * 2

    private val baseSize = 11f
    private val lineHeight = baseSize * 1.5f
    private val tableSize = 9.5f
    private val codeSize = 9.5f

    private fun serif(bold: Boolean = false, italic: Boolean = false): Typeface =
        Typeface.create(Typeface.SERIF, (if (bold && italic) Typeface.BOLD_ITALIC else if (bold) Typeface.BOLD else if (italic) Typeface.ITALIC else Typeface.NORMAL))

    private fun paint(size: Float, typeface: Typeface, color: Int = Color.BLACK): Paint = Paint().apply {
        isAntiAlias = true
        this.color = color
        textSize = size
        this.typeface = typeface
    }

    private val normalPaint = paint(baseSize, serif())
    private val boldPaint = paint(baseSize, serif(bold = true))
    private val italicPaint = paint(baseSize, serif(italic = true))
    private val boldItalicPaint = paint(baseSize, serif(bold = true, italic = true))
    private val codePaint = paint(codeSize, Typeface.MONOSPACE, Color.parseColor("#334155"))
    private val strikePaint = Paint().apply { isAntiAlias = true; textSize = baseSize; typeface = serif() }

    private fun headingPaint(level: Int): Paint {
        val size = when (level) {
            1 -> 22f; 2 -> 17f; 3 -> 14f; 4 -> 12.5f; 5 -> 11.5f; else -> 11f
        }
        return paint(size, serif(bold = true))
    }

    // ---------------------------------------------------------------------------------------
    // Layout estimate (page count is advisory; rendering in onWrite is authoritative)
    // ---------------------------------------------------------------------------------------

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val pages = estimatePages().coerceAtLeast(1)
        val info = PrintDocumentInfo.Builder(title.take(120).ifBlank { "InkDark document" })
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(pages)
            .build()
        callback.onLayoutFinished(info, true)
    }

    private fun estimatePages(): Int {
        val usableH = pageH - margin * 2
        var lines = 0.0
        for (b in blocks) {
            lines += when (b) {
                is MdBlock.Heading -> ceil(InlineMarkdownParser.plainText(InlineMarkdownParser.parse(b.text)).length / 40.0) + 1.0
                is MdBlock.Paragraph -> ceil(InlineMarkdownParser.plainText(InlineMarkdownParser.parse(b.text)).length / 90.0)
                is MdBlock.CodeBlock -> b.code.split('\n').size.toDouble()
                is MdBlock.ListBlock -> b.items.sumOf { ceil(InlineMarkdownParser.plainText(InlineMarkdownParser.parse(it)).length / 85.0) }
                is MdBlock.TaskList -> b.items.size.toDouble()
                is MdBlock.Quote -> ceil(InlineMarkdownParser.plainText(InlineMarkdownParser.parse(b.text)).length / 85.0)
                is MdBlock.Table -> {
                    val all = listOf(b.headers) + b.rows
                    all.sumOf { row -> row.maxOfOrNull { ceil(it.length / 22.0) } ?: 1.0 } + 1.0
                }
                MdBlock.Rule -> 0.5
            }
        }
        if (lines <= 0) lines = ceil(fallbackText.length / 90.0).toDouble().coerceAtLeast(1.0)
        return ceil(lines * lineHeight / usableH).toInt() + 1
    }

    // ---------------------------------------------------------------------------------------
    // Rendering
    // ---------------------------------------------------------------------------------------

    private var pdf: PdfDocument? = null
    private var canvas: Canvas? = null
    private var y = 0f
    private var pagesStarted = 0

    /** 1-based number of pages actually written (skipped pages don't count). */
    private var outputPages = 0

    /**
     * Which 0-based document pages go into the output. The flow layout must render every page
     * (page breaks depend on the full content), so pages outside the requested ranges are drawn
     * into a throwaway bitmap and dropped instead of being added to the PDF.
     */
    private var pageFilter: (Int) -> Boolean = { true }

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
        // Honor the requested page ranges instead of always printing everything.
        val requested = if (pages == null || pages.isEmpty()) {
            arrayOf(PageRange.ALL_PAGES)
        } else pages
        pageFilter = if (requested.any { it == PageRange.ALL_PAGES }) {
            { true }
        } else {
            val wanted = sortedSetOf<Int>()
            for (r in requested) {
                val from = r.start.coerceAtLeast(0)
                val to = r.end.coerceAtMost(1_000_000)
                for (p in from..to) wanted.add(p)
                if (wanted.size >= 100_000) break
            }
            { wanted.contains(it) }
        }
        val document = PdfDocument()
        pdf = document
        pagesStarted = 0
        outputPages = 0
        try {
            newPage()
            if (blocks.isEmpty()) {
                // No structured blocks: fall back to the flattened text, wrapped.
                drawPlainText(fallbackText)
            } else {
                for (b in blocks) {
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onWriteCancelled()
                        return
                    }
                    renderBlock(b)
                }
            }
            FileOutputStream(destination.fileDescriptor).use { document.writeTo(it); it.flush() }
            callback.onWriteFinished(requested)
        } catch (_: Exception) {
            callback.onWriteFailed("The document couldn't be prepared for printing.")
        } finally {
            runCatching { document.close() }
            pdf = null
            canvas = null
        }
    }

    private fun newPage() {
        val idx = pagesStarted
        pagesStarted += 1
        y = margin
        val document = pdf
        if (document == null) return
        if (pageFilter(idx)) {
            outputPages += 1
            val pageInfo = PdfDocument.PageInfo.Builder(pageW.toInt(), pageH.toInt(), outputPages).create()
            val page = document.startPage(pageInfo)
            canvas = page.canvas
            canvas!!.drawColor(Color.WHITE)
        } else {
            // Unrequested page: same layout pass, but into a bitmap that is dropped afterwards.
            val scratch = android.graphics.Bitmap.createBitmap(
                pageW.toInt(), pageH.toInt(), android.graphics.Bitmap.Config.ARGB_8888,
            )
            canvas = Canvas(scratch)
            canvas!!.drawColor(Color.WHITE)
        }
    }

    private fun ensureSpace(needed: Float) {
        val c = canvas ?: return
        if (y + needed > pageH - margin) newPage()
    }

    private fun paintFor(run: InlineRun, size: Float = baseSize): Paint = when {
        run.code -> codePaint
        run.bold && run.italic -> boldItalicPaint
        run.bold -> boldPaint
        run.italic -> italicPaint
        else -> normalPaint
    }

    private fun renderBlock(b: MdBlock) {
        when (b) {
            is MdBlock.Heading -> drawHeading(b.level, b.text)
            is MdBlock.Paragraph -> drawParagraph(InlineMarkdownParser.parse(b.text), indent = 0f, spaceBefore = 4f)
            is MdBlock.CodeBlock -> drawCode(b.code)
            is MdBlock.ListBlock -> b.items.forEachIndexed { i, item ->
                drawParagraph(InlineMarkdownParser.parse(item), indent = 18f, bullet = if (b.ordered) "${b.start + i}." else "•")
            }
            is MdBlock.TaskList -> b.items.forEach { (done, item) ->
                drawParagraph(InlineMarkdownParser.parse((if (done) "[x] " else "[ ] ") + item), indent = 18f)
            }
            is MdBlock.Quote -> drawQuote(b.text)
            is MdBlock.Table -> drawTable(b.headers, b.rows)
            MdBlock.Rule -> drawRule()
        }
    }

    private fun drawHeading(level: Int, text: String) {
        val p = headingPaint(level)
        val runs = InlineMarkdownParser.parse(text).map {
            if (it.bold) it else it.copy(bold = true)
        }
        ensureSpace(p.textSize * 1.4f + 10f)
        y += if (level <= 2) 10f else 6f
        y = drawWrappedRuns(runs, p, usableW, startX = margin, startY = y, lineGap = p.textSize * 0.35f)
        y += 6f
    }

    private fun drawParagraph(runs: List<InlineRun>, indent: Float, spaceBefore: Float = 3f, bullet: String? = null) {
        ensureSpace(lineHeight + spaceBefore)
        y += spaceBefore
        val textX = margin + indent
        if (bullet != null) {
            val c = canvas ?: return
            c.drawText(bullet, margin, y + baseSize, normalPaint)
        }
        y = drawWrappedRuns(runs, normalPaint, usableW - indent, startX = textX, startY = y, lineGap = lineHeight * 0.35f)
        y += 2f
    }

    private fun drawQuote(text: String) {
        ensureSpace(lineHeight + 6f)
        val c = canvas ?: return
        val runs = InlineMarkdownParser.parse(text)
        val top = y
        val newY = drawWrappedRuns(runs, italicPaint, usableW - 24f, startX = margin + 20f, startY = y, lineGap = lineHeight * 0.35f)
        c.drawRect(margin + 8f, top, margin + 11f, newY, Paint().apply { color = Color.parseColor("#94A3B8") })
        y = newY + 4f
    }

    private fun drawCode(code: String) {
        val lines = code.split('\n')
        val blockHeight = lines.size * codeSize * 1.4f + 12f
        ensureSpace(minOf(blockHeight, pageH - margin * 2))
        val c = canvas ?: return
        val top = y
        c.drawRect(margin, top, pageW - margin, top + blockHeight, Paint().apply { color = Color.parseColor("#F1F5F9") })
        var cy = top + 8f + codeSize
        val cp = codePaint
        for (line in lines) {
            if (cy > pageH - margin) {
                newPage()
                cy = margin + codeSize
            }
            c.drawText(line.take(120), margin + 8f, cy, cp)
            cy += codeSize * 1.4f
        }
        y = top + blockHeight + 4f
    }

    private fun drawRule() {
        ensureSpace(10f)
        val c = canvas ?: return
        y += 5f
        c.drawRect(margin, y, pageW - margin, y + 0.7f, Paint().apply { color = Color.parseColor("#CBD5E1") })
        y += 8f
    }

    private fun drawTable(headers: List<String>, rows: List<List<String>>) {
        val colCount = max(headers.size, rows.maxOfOrNull { it.size } ?: 0)
        if (colCount == 0) return
        // Column widths proportional to the longest cell, clamped.
        val weights = List(colCount) { c ->
            var longest = headers.getOrNull(c)?.length ?: 1
            for (r in rows.take(40)) longest = max(longest, r.getOrNull(c)?.length ?: 0)
            longest.coerceIn(4, 40).toDouble()
        }
        val weightSum = weights.sum().coerceAtLeast(1.0)
        // Proportional widths with a small floor, then scaled down uniformly so the table can
        // never overflow the printable width (a hard 46pt floor pushed wide tables off the page).
        val floored = weights.map { (((it / weightSum) * usableW).coerceAtLeast(24.0)) }
        val flooredSum = floored.sum()
        val scale = if (flooredSum > usableW && flooredSum > 0) usableW / flooredSum else 1.0
        val widths = floored.map { (it * scale).coerceIn(12.0, usableW.toDouble()).toFloat() }.toFloatArray()
        val totalW = widths.sum()
        val cp = paint(tableSize, serif())
        val headerPaint = paint(tableSize, serif(bold = true))
        val cellPad = 5f
        val gridColor = Color.parseColor("#94A3B8")

        fun rowHeight(cells: List<String>, p: Paint): Float {
            var maxLines = 1
            for (c in cells.indices) {
                val w = widths.getOrElse(c) { 60f } - cellPad * 2
                maxLines = max(maxLines, countLines(cells[c], w, p))
            }
            return maxLines * tableSize * 1.35f + cellPad * 2
        }

        fun drawRow(cells: List<String>, p: Paint, fill: Int?) {
            val h = rowHeight(cells, p)
            ensureSpace(h)
            val c = canvas ?: return
            if (fill != null) c.drawRect(margin, y, margin + totalW, y + h, Paint().apply { color = fill })
            var x = margin
            for (ci in cells.indices) {
                val w = widths.getOrElse(ci) { 60f }
                drawCellText(cells[ci], x + cellPad, y + cellPad, w - cellPad * 2, h, p)
                // vertical grid line
                c.drawRect(x + w, y, x + w + 0.6f, y + h, Paint().apply { color = gridColor })
                x += w
            }
            // outer border + bottom line
            c.drawRect(margin, y, margin + totalW, y + h, Paint().apply { style = Paint.Style.STROKE; strokeWidth = 0.6f; color = gridColor })
            y += h
        }

        if (headers.isNotEmpty()) drawRow(headers, headerPaint, Color.parseColor("#E2E8F0"))
        rows.forEachIndexed { i, row ->
            val normalized = row + List(colCount - row.size) { "" }
            drawRow(normalized, cp, if (i % 2 == 1) Color.parseColor("#F8FAFC") else null)
        }
        y += 6f
    }

    private fun countLines(text: String, width: Float, p: Paint): Int {
        if (text.isEmpty()) return 1
        var lines = 1
        var cur = 0f
        for (word in text.split(' ')) {
            val w = p.measureText(word) + p.measureText(" ")
            if (cur + w > width && cur > 0) {
                lines++
                cur = p.measureText(word)
            } else {
                cur += w
            }
        }
        return lines
    }

    private fun drawCellText(text: String, x: Float, y0: Float, width: Float, rowH: Float, p: Paint) {
        val c = canvas ?: return
        var cy = y0 + p.textSize
        var cx = x
        for (ch in text) {
            if (ch == '\n') {
                cy += p.textSize * 1.35f; cx = x; continue
            }
            val adv = p.measureText(ch.toString())
            if (cx + adv > x + width && ch == ' ') {
                cy += p.textSize * 1.35f; cx = x; continue
            }
            if (cx + adv > x + width) {
                cy += p.textSize * 1.35f; cx = x
            }
            if (cy > y0 + rowH) break
            c.drawText(ch.toString(), cx, cy, p)
            cx += adv
        }
    }

    /**
     * Draws [runs] word-wrapped into [maxWidth] starting at [startX]/[startY]. Returns the y
     * position after the last line. Handles inline emphasis by measuring each run with its own
     * paint, and explicit newlines by forcing a line break.
     */
    private fun drawWrappedRuns(
        runs: List<InlineRun>,
        basePaint: Paint,
        maxWidth: Float,
        startX: Float,
        startY: Float,
        lineGap: Float,
    ): Float {
        val c = canvas ?: return startY
        var x = startX
        var cursorY = startY
        val step = basePaint.textSize * 1.5f + lineGap
        val rightEdge = startX + maxWidth

        fun newLine() {
            if (cursorY + step > pageH - margin) {
                newPage()
                cursorY = margin
            } else {
                cursorY += step
            }
            x = startX
        }

        if (runs.isEmpty()) {
            c.drawText("", startX, cursorY + basePaint.textSize, basePaint)
            return cursorY
        }

        for (run in runs) {
            val p = paintFor(run)
            // Split into words keeping trailing spaces so wrapping looks natural.
            val tokens = run.text.split(' ').flatMap { listOf(it, " ") }.dropLast(1)
            for (token in tokens) {
                if (token == "\n" || token.contains('\n')) {
                    for (seg in token.split('\n')) {
                        if (seg.isNotEmpty()) {
                            if (x + p.measureText(seg) > rightEdge && x > startX) newLine()
                            c.drawText(seg, x, cursorY + p.textSize, p)
                            x += p.measureText(seg)
                        }
                        newLine()
                    }
                    continue
                }
                val w = p.measureText(token)
                if (x + w > rightEdge && x > startX && token != " ") {
                    newLine()
                    if (token == " ") continue
                }
                if (token == " " && x >= rightEdge) continue
                c.drawText(token, x, cursorY + p.textSize, p)
                if (run.strike) {
                    val sy = cursorY + p.textSize * 0.32f
                    c.drawRect(x, sy, x + w, sy + 0.8f, strikePaint)
                }
                x += w
            }
        }
        return cursorY
    }

    private fun drawPlainText(text: String) {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        for (line in normalized.split('\n')) {
            ensureSpace(lineHeight)
            val c = canvas ?: return
            if (line.isBlank()) {
                y += lineHeight
                continue
            }
            y = drawWrappedRuns(InlineMarkdownParser.parse(line), normalPaint, usableW, margin, y, lineHeight * 0.35f)
            y += 2f
        }
    }
}