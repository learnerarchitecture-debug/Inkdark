package app.inkdark.reader.engines.xml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XmlQueryTest {

    private val root = XmlContent.El(
        tag = "root",
        attrs = emptyList(),
        children = listOf(
            XmlContent.El(
                tag = "book",
                attrs = listOf("id" to "b1", "lang" to "en"),
                children = listOf(
                    XmlContent.Txt("Book One"),
                    XmlContent.El("title", emptyList(), listOf(XmlContent.Txt("Title A"))),
                    XmlContent.El("meta", emptyList(), listOf(XmlContent.Txt("m"))),
                ),
            ),
            XmlContent.El(
                tag = "book",
                attrs = listOf("id" to "b2"),
                children = listOf(
                    XmlContent.El("title", emptyList(), listOf(XmlContent.Txt("Title B"))),
                ),
            ),
        ),
    )

    @Test
    fun `double slash finds every element with the tag`() {
        val result = XmlQuery.query(root, "//title")
        assertNull(result.error)
        assertEquals(2, result.matches.size)
        assertEquals(listOf("/root/book[1]/title", "/root/book[2]/title"), result.matches.map { it.path })
        assertTrue(result.matches.all { it.context == "element" })
    }

    @Test
    fun `absolute chain from the root`() {
        val result = XmlQuery.query(root, "/root/book")
        assertNull(result.error)
        assertEquals(2, result.matches.size)

        val wrongRoot = XmlQuery.query(root, "/other/book")
        assertTrue(wrongRoot.matches.isEmpty())
    }

    @Test
    fun `relative descent behaves like double slash`() {
        val result = XmlQuery.query(root, ".//title")
        assertEquals(2, result.matches.size)
    }

    @Test
    fun `attribute presence and equality predicates`() {
        val any = XmlQuery.query(root, "//book[@id]")
        assertEquals(2, any.matches.size)

        val single = XmlQuery.query(root, "//book[@id='b1']")
        assertEquals(1, single.matches.size)
        assertEquals("b1", single.matches[0].element.attrs[0].second)

        val doubleQuoted = XmlQuery.query(root, "//book[@id=\"b2\"]")
        assertEquals(1, doubleQuoted.matches.size)

        val missing = XmlQuery.query(root, "//book[@id='b9']")
        assertTrue(missing.matches.isEmpty())
    }

    @Test
    fun `text predicate compares concatenated direct text`() {
        val result = XmlQuery.query(root, "//book[text()='Book One']")
        assertNull(result.error)
        assertEquals(1, result.matches.size)

        val none = XmlQuery.query(root, "//book[text()='Nope']")
        assertTrue(none.matches.isEmpty())
    }

    @Test
    fun `contains predicate on attributes`() {
        val result = XmlQuery.query(root, "//book[contains(@lang,'e')]")
        assertNull(result.error)
        assertEquals(1, result.matches.size)
        assertEquals("b1", result.matches[0].element.attrs.first { it.first == "id" }.second)
    }

    @Test
    fun `attribute selection uses attribute context`() {
        val result = XmlQuery.query(root, "//@lang")
        assertNull(result.error)
        assertEquals(1, result.matches.size)
        assertEquals("attribute", result.matches[0].context)
        assertEquals("/root/book[1]/@lang", result.matches[0].path)
    }

    @Test
    fun `recursive query can match the root itself`() {
        val result = XmlQuery.query(root, "//root")
        assertEquals(1, result.matches.size)
        assertEquals("/root", result.matches[0].path)
    }

    @Test
    fun `wildcard tag matches all elements including the root`() {
        val result = XmlQuery.query(root, "//*")
        assertNull(result.error)
        // root + 2 books + 2 titles + 1 meta
        assertEquals(6, result.matches.size)
    }

    @Test
    fun `unsupported expressions report clear errors`() {
        val positional = XmlQuery.query(root, "//book[1]")
        assertNotNull(positional.error)
        assertTrue(positional.matches.isEmpty())

        val chained = XmlQuery.query(root, "//book/title")
        assertNotNull(chained.error)

        val empty = XmlQuery.query(root, "")
        assertNotNull(empty.error)

        val weird = XmlQuery.query(root, "//book[(@id > 3)]")
        assertNotNull(weird.error)
    }

    @Test
    fun `results are capped at 5000 with truncated flag`() {
        val wide = XmlContent.El(
            tag = "root",
            attrs = emptyList(),
            children = List(6001) { XmlContent.El("item", emptyList(), emptyList()) },
        )
        val result = XmlQuery.query(wide, "//item")
        assertNull(result.error)
        assertEquals(5000, result.matches.size)
        assertTrue(result.truncated)
    }
}