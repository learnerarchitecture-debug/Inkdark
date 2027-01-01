package app.inkdark.reader.engines.json

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonQueryTest {

    private val doc: JsonNode = JsonParser(
        """
        {
          "a": { "b": [ { "c": 1 }, { "c": 2 } ] },
          "items": [ { "name": "x" }, { "name": "y" } ],
          "my key": 42
        }
        """.trimIndent()
    ).parse()

    @Test
    fun `root query returns the document itself`() {
        val result = JsonQuery.query(doc, "$")
        assertNull(result.error)
        assertEquals(1, result.matches.size)
        assertEquals("$", result.matches[0].path)
        assertEquals(doc, result.matches[0].node)
    }

    @Test
    fun `dotted chain with index`() {
        val result = JsonQuery.query(doc, "$.a.b[0].c")
        assertNull(result.error)
        assertEquals(1, result.matches.size)
        assertEquals("$.a.b[0].c", result.matches[0].path)
        assertEquals(JsonNode.Num("1"), result.matches[0].node)

        val second = JsonQuery.query(doc, "$.a.b[1].c")
        assertEquals(JsonNode.Num("2"), second.matches[0].node)

        val missing = JsonQuery.query(doc, "$.a.b[9].c")
        assertNull(missing.error)
        assertTrue(missing.matches.isEmpty())
    }

    @Test
    fun `negative index counts from the end`() {
        val result = JsonQuery.query(doc, "$.a.b[-1].c")
        assertEquals(1, result.matches.size)
        assertEquals("$.a.b[1].c", result.matches[0].path)
        assertEquals(JsonNode.Num("2"), result.matches[0].node)
    }

    @Test
    fun `recursive descent finds nested keys`() {
        val result = JsonQuery.query(doc, "$..name")
        assertNull(result.error)
        assertEquals(2, result.matches.size)
        assertEquals(listOf("x", "y"), result.matches.map { (it.node as JsonNode.Str).value })
    }

    @Test
    fun `recursive descent combined with wildcard and key`() {
        val result = JsonQuery.query(doc, "$..items[*].name")
        assertNull(result.error)
        assertEquals(2, result.matches.size)
        assertEquals(listOf("x", "y"), result.matches.map { (it.node as JsonNode.Str).value })
        assertTrue(result.matches.all { it.path.endsWith(".name") })
    }

    @Test
    fun `wildcards expand objects and arrays`() {
        val all = JsonQuery.query(doc, "$.*")
        assertEquals(3, all.matches.size)

        val arrayItems = JsonQuery.query(doc, "$.items[*]")
        assertEquals(2, arrayItems.matches.size)
        assertEquals(listOf("$.items[0]", "$.items[1]"), arrayItems.matches.map { it.path })
    }

    @Test
    fun `bracket-quoted keys support spaces`() {
        val result = JsonQuery.query(doc, "$[\"my key\"]")
        assertNull(result.error)
        assertEquals(1, result.matches.size)
        assertEquals(JsonNode.Num("42"), result.matches[0].node)

        val single = JsonQuery.query(doc, "$['my key']")
        assertEquals(1, single.matches.size)
    }

    @Test
    fun `recursive wildcard visits every node`() {
        val small = JsonParser("""{"a":1,"b":{"c":2}}""").parse()
        val result = JsonQuery.query(small, "$..*")
        assertNull(result.error)
        // root, a, b-object, c => 4 nodes
        assertEquals(4, result.matches.size)
    }

    @Test
    fun `unsupported expressions report clear errors`() {
        val noRoot = JsonQuery.query(doc, "a.b")
        assertNotNull(noRoot.error)
        assertTrue(noRoot.matches.isEmpty())

        val filter = JsonQuery.query(doc, "$.items[?(@.name=='x')]")
        assertNotNull(filter.error)
        assertTrue(filter.error!!.contains("Unsupported"))

        val unclosed = JsonQuery.query(doc, "$.a[")
        assertNotNull(unclosed.error)

        val empty = JsonQuery.query(doc, "")
        assertNotNull(empty.error)
    }

    @Test
    fun `results are capped at 5000 with truncated flag`() {
        val big = JsonNode.Arr(List(6000) { i -> JsonNode.Num(i.toString()) })
        val result = JsonQuery.query(big, "$[*]")
        assertNull(result.error)
        assertEquals(5000, result.matches.size)
        assertTrue(result.truncated)
    }

    @Test
    fun `small results are not truncated`() {
        val result = JsonQuery.query(doc, "$..name")
        assertEquals(2, result.matches.size)
        assertEquals(false, result.truncated)
    }
}