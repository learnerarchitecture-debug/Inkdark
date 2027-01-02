package app.inkdark.reader.engines.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownSerializerTest {

    @Test
    fun `headings paragraphs and rules serialize back to markdown`() {
        val md = blocksToMarkdown(
            listOf(
                MdBlock.Heading(2, "Chapter"),
                MdBlock.Paragraph("Some **text**."),
                MdBlock.Rule,
            ),
        )
        assertTrue(md.contains("## Chapter"))
        assertTrue(md.contains("Some **text**."))
        assertTrue(md.contains("---"))
    }

    @Test
    fun `lists tasks quotes code and tables keep their structure`() {
        val md = blocksToMarkdown(
            listOf(
                MdBlock.ListBlock(listOf("one", "two"), ordered = true, start = 3),
                MdBlock.TaskList(listOf(true to "done", false to "todo")),
                MdBlock.Quote("wise words"),
                MdBlock.CodeBlock("kt", "val x = 1"),
                MdBlock.Table(listOf("a", "b"), listOf(listOf("1", "2"))),
            ),
        )
        assertTrue(md.contains("3. one"))
        assertTrue(md.contains("4. two"))
        assertTrue(md.contains("- [x] done"))
        assertTrue(md.contains("- [ ] todo"))
        assertTrue(md.contains("> wise words"))
        assertTrue(md.contains("```kt"))
        assertTrue(md.contains("val x = 1"))
        assertTrue(md.contains("| a | b |"))
        assertTrue(md.contains("| --- | --- |"))
        assertTrue(md.contains("| 1 | 2 |"))
    }

    @Test
    fun `empty blocks produce empty markdown`() {
        assertEquals("\n", blocksToMarkdown(emptyList()))
    }
}
