package app.inkdark.reader.engines.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun `blank input produces no blocks`() {
        assertTrue(MdParser.parse("").isEmpty())
        assertTrue(MdParser.parse("\n\n   \n").isEmpty())
    }

    @Test
    fun `atx and setext headings`() {
        val blocks = MdParser.parse("# Title\n\n## Sub ##\n\nBig\n===\n\nSmall\n---")
        assertEquals(
            listOf(
                MdBlock.Heading(1, "Title"),
                MdBlock.Heading(2, "Sub"),
                MdBlock.Heading(1, "Big"),
                MdBlock.Heading(2, "Small"),
            ),
            blocks,
        )
    }

    @Test
    fun `fenced code blocks keep language and content`() {
        val blocks = MdParser.parse("Intro\n\n```kotlin\nval x = 1\nfun f() = x\n```\n\nOutro")
        assertEquals(3, blocks.size)
        assertEquals(MdBlock.Paragraph("Intro"), blocks[0])
        assertEquals(MdBlock.CodeBlock("kotlin", "val x = 1\nfun f() = x"), blocks[1])
        assertEquals(MdBlock.Paragraph("Outro"), blocks[2])

        val untagged = MdParser.parse("~~~\nplain\n~~~")
        assertEquals(listOf<MdBlock>(MdBlock.CodeBlock(null, "plain")), untagged)
    }

    @Test
    fun `unordered ordered and task lists`() {
        val bullets = MdParser.parse("- one\n- two\n* three")
        assertEquals(listOf<MdBlock>(MdBlock.ListBlock(listOf("one", "two", "three"))), bullets)

        val ordered = MdParser.parse("3. three\n4. four")
        assertEquals(listOf<MdBlock>(MdBlock.ListBlock(listOf("three", "four"), ordered = true, start = 3)), ordered)

        val tasks = MdParser.parse("- [x] done\n- [ ] todo\n- [X] also done")
        assertEquals(
            listOf<MdBlock>(
                MdBlock.TaskList(listOf(true to "done", false to "todo", true to "also done")),
            ),
            tasks,
        )

        // A task marker only on some items keeps the whole list as a plain list.
        val mixed = MdParser.parse("- [x] done\n- plain")
        assertEquals(listOf<MdBlock>(MdBlock.ListBlock(listOf("[x] done", "plain"))), mixed)
    }

    @Test
    fun `table quote rule and paragraph joining`() {
        val table = MdParser.parse("| Name | Value |\n| --- | :---: |\n| a | 1 |\n| b | 2 |")
        assertEquals(
            listOf<MdBlock>(MdBlock.Table(listOf("Name", "Value"), listOf(listOf("a", "1"), listOf("b", "2")))),
            table,
        )

        val quote = MdParser.parse("> first line\n> second line\n>\n> third")
        assertEquals(listOf<MdBlock>(MdBlock.Quote("first line\nsecond line\n\nthird")), quote)

        val rule = MdParser.parse("text\n\n***\n\nmore")
        assertEquals(listOf<MdBlock>(MdBlock.Paragraph("text"), MdBlock.Rule, MdBlock.Paragraph("more")), rule)

        val para = MdParser.parse("line one\nline two\n\nsecond para")
        assertEquals(listOf<MdBlock>(MdBlock.Paragraph("line one line two"), MdBlock.Paragraph("second para")), para)
    }

    @Test
    fun `plain text projection strips inline markup`() {
        assertEquals("Title", blockPlainText(MdBlock.Heading(1, "**Title**")))
        assertEquals("see link now", blockPlainText(MdBlock.Paragraph("see [link](https://example.com) `now`")))
        assertEquals("one\ntwo", blockPlainText(MdBlock.ListBlock(listOf("**one**", "two"))))
        assertEquals("[x] done\n[ ] todo", blockPlainText(MdBlock.TaskList(listOf(true to "done", false to "todo"))))
        assertEquals("A | B\n1 | 2", blockPlainText(MdBlock.Table(listOf("A", "B"), listOf(listOf("1", "2")))))
        assertEquals("", blockPlainText(MdBlock.Rule))

        assertTrue(stripInlineMarkdown("~~gone~~ and **bold**").contains("gone"))
        assertFalse(stripInlineMarkdown("![alt](img.png)").contains("img.png"))
    }

    @Test
    fun `inline markdown keeps text and applies styles without crashing`() {
        val base = Color.White
        val styled = inlineMarkdown(
            text = "Hello **bold** _italic_ ~~strike~~ `code` [link](https://example.com) ![alt](pic.png) \\*escape",
            baseColor = base,
            linkColor = Color.Blue,
            codeColor = Color.Green,
            codeBg = Color.DarkGray,
            mono = FontFamily.Monospace,
        )
        assertEquals("Hello bold italic strike code link image: alt *escape", styled.text)
        // Bold span exists.
        assertTrue(styled.spanStyles.any { it.item.fontWeight != null })
        // Link label is present without the URL leaking into the text.
        assertFalse(styled.text.contains("example.com"))
        assertFalse(styled.text.contains("pic.png"))
    }

    @Test
    fun `word count is derived from rendered blocks`() {
        val blocks = MdParser.parse("# Hello world\n\nThis is **InkDark**.")
        assertEquals(5, blocksWordCount(blocks))
        assertNull(MdParser.parse("plain paragraph").firstOrNull { it !is MdBlock.Paragraph })
    }
}
