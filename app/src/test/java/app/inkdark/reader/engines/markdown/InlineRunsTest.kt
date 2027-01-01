package app.inkdark.reader.engines.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineRunsTest {

    @Test
    fun `bold and italic spans become runs`() {
        val runs = InlineMarkdownParser.parse("Hello **bold** and *italic* world")
        assertEquals("Hello ", runs[0].text)
        assertFalse(runs[0].bold)
        assertEquals("bold", runs[1].text)
        assertTrue(runs[1].bold)
        assertEquals(" and ", runs[2].text)
        assertEquals("italic", runs[3].text)
        assertTrue(runs[3].italic)
        assertEquals(" world", runs[4].text)
    }

    @Test
    fun `strike and code spans are recognised`() {
        val strike = InlineMarkdownParser.parse("~~gone~~")
        assertEquals(1, strike.size)
        assertTrue(strike[0].strike)
        assertEquals("gone", strike[0].text)

        val code = InlineMarkdownParser.parse("use `printf` now")
        val codeRun = code.first { it.code }
        assertEquals("printf", codeRun.text)
        assertTrue(codeRun.code)
    }

    @Test
    fun `plain text has no emphasis`() {
        val runs = InlineMarkdownParser.parse("just plain words")
        assertEquals(1, runs.size)
        assertEquals("just plain words", runs[0].text)
        assertFalse(runs[0].bold || runs[0].italic || runs[0].strike || runs[0].code)
    }

    @Test
    fun `plainText concatenates run text`() {
        val runs = InlineMarkdownParser.parse("a **b** _c_")
        assertEquals("a b c", InlineMarkdownParser.plainText(runs))
    }

    @Test
    fun `unclosed markers stay literal and input never loops`() {
        val runs = InlineMarkdownParser.parse("2 * 3 = 6 and a_b_c")
        // No closing marker, so the asterisk/underscore stay as ordinary text.
        assertTrue(InlineMarkdownParser.plainText(runs).contains("2 * 3"))
        assertTrue(runs.none { it.bold && it.text.length > 3 })
    }

    @Test
    fun `empty input yields no runs`() {
        assertTrue(InlineMarkdownParser.parse("").isEmpty())
    }
}