package app.inkdark.reader.engines.html

import app.inkdark.reader.engines.markdown.MdBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlExtractorTest {

    @Test
    fun `article mode extracts headings paragraphs lists code quotes and tables`() {
        val html = """
            <!DOCTYPE html>
            <html>
              <head>
                <title>Sample Page</title>
                <style>body { color: red; }</style>
                <script>alert('head')</script>
              </head>
              <body>
                <header><nav>Home | About</nav></header>
                <article>
                  <h1>Hello world</h1>
                  <p>First <b>paragraph</b>.</p>
                  <script>evil()</script>
                  <p>First <b>paragraph</b>.</p>
                  <p>Second paragraph with <a href="https://example.com">a link</a>.</p>
                  <ul><li>One</li><li>Two</li></ul>
                  <ol start="4"><li>Four</li><li>Five</li></ol>
                  <pre>fun main() = Unit</pre>
                  <blockquote>Quoted wisdom</blockquote>
                  <table>
                    <tr><th>Name</th><th>Value</th></tr>
                    <tr><td>a</td><td>1</td></tr>
                  </table>
                  <hr>
                </article>
                <footer>Copyright</footer>
              </body>
            </html>
        """.trimIndent()

        val article = HtmlExtractor.extract(html)
        assertEquals("Sample Page", article.title)
        assertEquals(
            listOf(
                MdBlock.Heading(1, "Hello world"),
                MdBlock.Paragraph("First paragraph."),
                MdBlock.Paragraph("Second paragraph with a link."),
                MdBlock.ListBlock(listOf("One", "Two")),
                MdBlock.ListBlock(listOf("Four", "Five"), ordered = true, start = 4),
                MdBlock.CodeBlock(null, "fun main() = Unit"),
                MdBlock.Quote("Quoted wisdom"),
                MdBlock.Table(listOf("Name", "Value"), listOf(listOf("a", "1"))),
                MdBlock.Rule,
            ),
            article.blocks,
        )
        assertTrue(article.plainText.contains("Hello world"))
        assertFalse(article.plainText.contains("alert"))
        assertFalse(article.plainText.contains("evil()"))
        assertFalse(article.plainText.contains("Home | About"))
        assertFalse(article.plainText.contains("Copyright"))
        assertTrue(article.plainText.contains("Quoted wisdom"))
        assertTrue(article.wordCount > 10)
    }

    @Test
    fun `title falls back to the first h1`() {
        val article = HtmlExtractor.extract("<body><main><h1>Only Heading</h1><p>Body text.</p></main></body>")
        assertEquals("Only Heading", article.title)
        assertEquals(2, article.blocks.size)
        assertEquals(MdBlock.Paragraph("Body text."), article.blocks[1])
    }

    @Test
    fun `loose body text becomes a paragraph and empty documents stay empty`() {
        val loose = HtmlExtractor.extract("<body><div>Just some text</div></body>")
        assertNull(loose.title)
        assertEquals(listOf<MdBlock>(MdBlock.Paragraph("Just some text")), loose.blocks)

        val empty = HtmlExtractor.extract("")
        assertNull(empty.title)
        assertTrue(empty.blocks.isEmpty())
        assertEquals(0, empty.wordCount)
    }
}
