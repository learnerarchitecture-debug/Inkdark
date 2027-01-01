package app.inkdark.reader.engines.outline

import app.inkdark.reader.engines.markdown.MdBlock

/**
 * One entry of a document outline (bookmarks sidebar).
 *
 * @param level 1-based heading depth.
 * @param text heading text as shown in the sidebar.
 * @param anchor meaning depends on the source: a block index for [OutlineBuilder.fromMarkdown],
 *   a line index for [OutlineBuilder.fromLines], or a page index for [OutlineBuilder.fromPdfPages].
 */
data class OutlineItem(val level: Int, val text: String, val anchor: Int)

/**
 * Builds outlines from the various document surfaces InkDark renders. Everything here is
 * heuristic and best-effort: a missing outline never blocks reading.
 */
object OutlineBuilder {

    private val ATX = Regex("^(#{1,6})\\s+(.*?)\\s*#*\\s*$")
    private val CHAPTER = Regex(
        "^(Chapter|Part|Section)\\s+([0-9]{1,4}|[IVXLCDMivxlcdm]{1,7})\\b\\s*(.*)$",
        RegexOption.IGNORE_CASE
    )

    /** Heading blocks become outline entries; the block index is the anchor. */
    fun fromMarkdown(blocks: List<MdBlock>): List<OutlineItem> {
        val out = ArrayList<OutlineItem>()
        for ((index, block) in blocks.withIndex()) {
            if (block is MdBlock.Heading) {
                out.add(OutlineItem(block.level.coerceIn(1, 6), block.text, index))
            }
        }
        return out
    }

    /**
     * Scans plain lines for likely headings, up to [max] entries:
     * ATX markdown headings, "Chapter/Part/Section N" lines (Part = 1, Chapter = 2,
     * Section = 3) and short all-caps lines followed by a blank line (level 1).
     * Fenced code blocks are skipped.
     */
    fun fromLines(lines: List<String>, max: Int = 500): List<OutlineItem> {
        val out = ArrayList<OutlineItem>()
        if (max <= 0) return out
        var inFence = false
        var fenceMarker = ""
        for ((index, raw) in lines.withIndex()) {
            val line = raw.trim()
            if (inFence) {
                if (line.startsWith(fenceMarker)) inFence = false
                continue
            }
            if (line.startsWith("```") || line.startsWith("~~~")) {
                inFence = true
                fenceMarker = if (line.startsWith("```")) "```" else "~~~"
                continue
            }
            if (line.isEmpty()) continue
            if (out.size >= max) break

            val atx = ATX.matchEntire(line)
            if (atx != null) {
                out.add(OutlineItem(atx.groupValues[1].length, atx.groupValues[2], index))
                continue
            }
            val chapter = CHAPTER.matchEntire(line)
            if (chapter != null) {
                val level = when (chapter.groupValues[1].lowercase()) {
                    "part" -> 1
                    "chapter" -> 2
                    else -> 3
                }
                out.add(OutlineItem(level, line, index))
                continue
            }
            if (isAllCapsHeading(line) && index + 1 < lines.size && lines[index + 1].isBlank()) {
                out.add(OutlineItem(1, line, index))
            }
        }
        return out
    }

    /**
     * One "Page N" entry per page that carries text, anchored at the page index. Pages whose
     * content is entirely blank are skipped.
     */
    fun fromPdfPages(pageTexts: List<String>): List<OutlineItem> {
        val out = ArrayList<OutlineItem>(pageTexts.size)
        for ((index, page) in pageTexts.withIndex()) {
            if (page.lineSequence().any { it.isNotBlank() }) {
                out.add(OutlineItem(1, "Page ${index + 1}", index))
            }
        }
        return out
    }

    /** Short lines whose cased characters are all uppercase read as display headings. */
    private fun isAllCapsHeading(line: String): Boolean {
        if (line.length > 60) return false
        var hasLetter = false
        var hasCased = false
        for (c in line) {
            if (c.isLetter()) {
                hasLetter = true
                if (c.isLetterOrDigit()) {
                    if (c.isLowerCase()) return false
                    hasCased = true
                }
            }
        }
        return hasLetter && hasCased
    }
}