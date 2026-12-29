package app.inkdark.reader.engines.json

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonDocumentTest {

    @Test
    fun `strict json parses into a typed tree`() {
        val doc = loadJsonDocument(
            """{"a": 1, "b": [true, null, "x"], "nested": {"k": -2.5e3}}""",
            lenient = false,
            linesMode = false,
        )
        assertTrue(doc is JsonDoc.Valid)
        val valid = doc as JsonDoc.Valid
        assertFalse(valid.isLines)
        val root = valid.root as JsonNode.Obj
        assertEquals(listOf("a", "b", "nested"), root.entries.map { it.first })
        assertEquals(JsonNode.Num("1"), root.entries[0].second)
        assertEquals(JsonNode.Num("-2.5e3"), (root.entries[2].second as JsonNode.Obj).entries[0].second)
        // 1 root + 1 a + (1 b + 1 true + 1 null + 1 "x") + (1 nested + 1 k) = 8
        assertEquals(8, valid.nodeCount)
        assertEquals(8, valid.root.nodeCount())
    }

    @Test
    fun `string escapes are decoded`() {
        val valid = loadJsonDocument("""{"s":"a\nb\t\"c\"\u0041\\"}""", false, false) as JsonDoc.Valid
        val value = (valid.root as JsonNode.Obj).entries[0].second as JsonNode.Str
        assertEquals("a\nb\t\"c\"A\\", value.value)
    }

    @Test
    fun `syntax error reports line and column and offending line`() {
        val doc = loadJsonDocument("{\n  \"a\": }\n", false, false)
        assertTrue(doc is JsonDoc.Invalid)
        val invalid = doc as JsonDoc.Invalid
        assertEquals(2, invalid.error.line)
        assertEquals(8, invalid.error.column)
        assertEquals("  \"a\": }", invalid.offendingLine())
    }

    @Test
    fun `trailing content is rejected`() {
        val doc = loadJsonDocument("{} {}", false, false)
        assertTrue(doc is JsonDoc.Invalid)
        val invalid = doc as JsonDoc.Invalid
        assertTrue(invalid.error.detail.contains("trailing", ignoreCase = true))
        assertEquals(1, invalid.error.line)
    }

    @Test
    fun `empty document is invalid with a clear message`() {
        val doc = loadJsonDocument("   \n ", false, false)
        assertTrue(doc is JsonDoc.Invalid)
        assertEquals("Document is empty", (doc as JsonDoc.Invalid).error.detail)
        assertEquals("", doc.offendingLine())
    }

    @Test
    fun `jsonc allows comments and trailing commas only in lenient mode`() {
        val source = "{\n  // a comment\n  \"a\": [1, 2,],\n  /* block */\n  \"b\": \"ok\",\n}"
        val strict = loadJsonDocument(source, lenient = false, linesMode = false)
        assertTrue(strict is JsonDoc.Invalid)

        val lenient = loadJsonDocument(source, lenient = true, linesMode = false)
        assertTrue(lenient is JsonDoc.Valid)
        val obj = (lenient as JsonDoc.Valid).root as JsonNode.Obj
        assertEquals(listOf("a", "b"), obj.entries.map { it.first })
        assertEquals(2, (obj.entries[0].second as JsonNode.Arr).items.size)
    }

    @Test
    fun `json lines wraps records in a virtual array`() {
        val doc = loadJsonDocument("{\"id\":1}\n\n{\"id\":2}\n", false, true)
        assertTrue(doc is JsonDoc.Valid)
        val valid = doc as JsonDoc.Valid
        assertTrue(valid.isLines)
        val arr = valid.root as JsonNode.Arr
        assertEquals(2, arr.items.size)
        // 1 virtual array + 2 objects + 2 numbers = 5
        assertEquals(5, valid.nodeCount)
    }

    @Test
    fun `json lines error uses the absolute line number`() {
        val doc = loadJsonDocument("{\"id\":1}\nnot json\n{\"id\":2}", false, true)
        assertTrue(doc is JsonDoc.Invalid)
        val invalid = doc as JsonDoc.Invalid
        assertEquals(2, invalid.error.line)
        assertEquals("not json", invalid.offendingLine())
    }

    @Test
    fun `numbers keep their original text`() {
        val valid = loadJsonDocument("[9007199254740993, 1.50, -0]", false, false) as JsonDoc.Valid
        val arr = valid.root as JsonNode.Arr
        assertEquals(JsonNode.Num("9007199254740993"), arr.items[0])
        assertEquals(JsonNode.Num("1.50"), arr.items[1])
        assertEquals(JsonNode.Num("-0"), arr.items[2])
        assertEquals("9007199254740993 1.50 -0", arr.items.joinToString(" ") { it.compactJson() })
    }

    @Test
    fun `compact and pretty printers round-trip`() {
        val source = """{"a":[1,2,{"b":"x\ny"}],"empty":{},"none":null}"""
        val valid = loadJsonDocument(source, false, false) as JsonDoc.Valid
        assertEquals(source, valid.root.compactJson())
        val reparsed = loadJsonDocument(valid.root.prettyJson(), false, false)
        assertTrue(reparsed is JsonDoc.Valid)
        assertEquals(source, (reparsed as JsonDoc.Valid).root.compactJson())
    }

    @Test
    fun `summaries and container detection`() {
        assertTrue(JsonNode.Obj(emptyList()).isContainer())
        assertTrue(JsonNode.Arr(emptyList()).isContainer())
        assertFalse(JsonNode.Null.isContainer())
        assertEquals("{}", JsonNode.Obj(emptyList()).summary())
        assertEquals("[ 2 items ]", JsonNode.Arr(listOf(JsonNode.Null, JsonNode.Bool(true))).summary())
        assertEquals("null", JsonNode.Null.summary())
    }
}
