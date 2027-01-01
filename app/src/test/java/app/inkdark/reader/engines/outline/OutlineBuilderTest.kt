package app.inkdark.reader.engines.outline

import app.inkdark.reader.engines.markdown.MdParser
import org.junit.Assert.assertEquals
import org.junit.Test

class OutlineBuilderTest {

    @Test
    fun `fromMarkdown uses heading blocks with block-index anchors`() {
        val blocks = MdParser.parse("# Title\n\nSome text.\n\n## Sub\n\n### Deep\n")
        val outline = OutlineBuilder.fromMarkdown(blocks)
        assertEquals(3, outline.size)
        assertEquals(OutlineItem(1, "Title", blocks.indexOfFirst { it is app.inkdark.reader.engines.markdown.MdBlock.Heading && it.text == "Title" }), outline[0])
        assertEquals(listOf(1, 2, 3), outline.map { it.level })
        assertEquals(listOf("Title", "Sub", "Deep"), outline.map { it.text })
        // Anchors are the block indexes of the headings, in order.
        val headingIndexes = blocks.withIndex().filter { it.value is app.inkdark.reader.engines.markdown.MdBlock.Heading }.map { it.index }
        assertEquals(headingIndexes, outline.map { it.anchor })
    }

    @Test
    fun `fromMarkdown ignores non-heading blocks`() {
        val blocks = MdParser.parse("plain paragraph\n\n- item\n\n```\ncode\n```\n")
        assertEquals(emptyList<OutlineItem>(), OutlineBuilder.fromMarkdown(blocks))
    }

    @Test
    fun `fromLines detects ATX chapter part and section headings`() {
        val lines = listOf(
            "# ATX One",          // 0
            "body text",          // 1
            "Chapter 3: Quest",   // 2
            "Part II",            // 3
            "Section 1.1 intro",  // 4
            "## ATX Two",         // 5
        )
        val outline = OutlineBuilder.fromLines(lines)
        assertEquals(
            listOf(
                OutlineItem(1, "ATX One", 0),
                OutlineItem(2, "Chapter 3: Quest", 2),
                OutlineItem(1, "Part II", 3),
                OutlineItem(3, "Section 1.1 intro", 4),
                OutlineItem(2, "ATX Two", 5),
            ),
            outline,
        )
    }

    @Test
    fun `fromLines detects short all-caps lines followed by a blank line`() {
        val lines = listOf(
            "INTRODUCTION", // 0, followed by blank
            "",             // 1
            "body text",    // 2
            "NOT A HEADING", // 3, followed by text, not blank
            "body",         // 4
            "a very long lowercase sentence that should never be a heading at all here", // 5
            "",             // 6
        )
        val outline = OutlineBuilder.fromLines(lines)
        assertEquals(listOf(OutlineItem(1, "INTRODUCTION", 0)), outline)
    }

    @Test
    fun `fromLines skips fenced code blocks`() {
        val lines = listOf(
            "```\n# not a heading",
            "## also not",
            "```",
            "# real heading",
        )
        // Note: first element intentionally contains a newline to exercise trimming.
        val flat = lines.flatMap { it.split('\n') }
        // flat = ["```"(0), "# not a heading"(1), "## also not"(2), "```"(3), "# real heading"(4)]
        val outline = OutlineBuilder.fromLines(flat)
        assertEquals(listOf(OutlineItem(1, "real heading", 4)), outline)
    }

    @Test
    fun `fromLines respects the max cap`() {
        val lines = List(600) { "# heading $it" }
        val outline = OutlineBuilder.fromLines(lines, max = 50)
        assertEquals(50, outline.size)
        assertEquals(emptyList<OutlineItem>(), OutlineBuilder.fromLines(lines, max = 0))
    }

    @Test
    fun `fromPdfPages emits one entry per page with text`() {
        val pages = listOf(
            "First page text",
            "",
            "   ",
            "Fourth page starts here",
        )
        val outline = OutlineBuilder.fromPdfPages(pages)
        assertEquals(
            listOf(
                OutlineItem(1, "Page 1", 0),
                OutlineItem(1, "Page 4", 3),
            ),
            outline,
        )
        assertEquals(emptyList<OutlineItem>(), OutlineBuilder.fromPdfPages(emptyList()))
    }
}