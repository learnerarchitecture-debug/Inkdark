package app.inkdark.reader.engines.xml

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

sealed interface XmlContent {
    data class El(val tag: String, val attrs: List<Pair<String, String>>, val children: List<XmlContent>) : XmlContent
    data class Txt(val value: String) : XmlContent
}

data class XmlParseError(val message: String, val line: Int, val column: Int)

data class XmlResult(
    val root: XmlContent.El?,
    val error: XmlParseError?,
    val nodeCount: Int,
    val attributeCount: Int,
)

/** Offline XML parser built on Android's XmlPullParser, with line/column error reporting. */
object XmlParser {

    /** Maximum element nesting depth accepted (matches the spirit of the JSON parser's cap). */
    const val MAX_XML_DEPTH = 500

    fun parse(text: String): XmlResult {
        val parser = Xml.newPullParser()
        return try {
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(text))
            val stack = ArrayDeque<MutableEl>()
            var root: MutableEl? = null
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        // Depth guard: freeze()/count() recurse per nesting level, and an
                        // uncatchable StackOverflowError on pathological input (tens of
                        // thousands of nested elements) is worse than a clear parse error.
                        // The JSON parser caps depth the same way.
                        if (stack.size >= MAX_XML_DEPTH) {
                            throw IllegalStateException(
                                "This XML document nests elements more than $MAX_XML_DEPTH levels deep",
                            )
                        }
                        val el = MutableEl(
                            parser.name ?: "",
                            (0 until parser.attributeCount).map { i ->
                                parser.getAttributeName(i) to (parser.getAttributeValue(i) ?: "")
                            },
                        )
                        if (stack.isEmpty()) {
                            if (root == null) root = el
                        } else {
                            stack.last().children.add(el)
                        }
                        stack.addLast(el)
                    }
                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                        val t = parser.text?.trim()
                        if (!t.isNullOrEmpty() && stack.isNotEmpty()) {
                            stack.last().children.add(t.replace(Regex("\\s+"), " "))
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (stack.isNotEmpty()) stack.removeLast()
                    }
                }
                event = parser.next()
            }
            val r = root
            if (r == null) {
                XmlResult(null, XmlParseError("No root element found", 1, 1), 0, 0)
            } else {
                val frozen = r.freeze()
                var nodes = 0
                var attrs = 0
                fun count(el: XmlContent.El) {
                    nodes++
                    attrs += el.attrs.size
                    for (c in el.children) if (c is XmlContent.El) count(c)
                }
                count(frozen)
                XmlResult(frozen, null, nodes, attrs)
            }
        } catch (e: Exception) {
            val line = runCatching { parser.lineNumber }.getOrDefault(1).coerceAtLeast(1)
            val col = runCatching { parser.columnNumber }.getOrDefault(1).coerceAtLeast(1)
            val msg = (e.message ?: "Malformed XML")
                .lineSequence().firstOrNull()?.trim().orEmpty().ifEmpty { "Malformed XML" }
            XmlResult(null, XmlParseError(msg, line, col), 0, 0)
        }
    }

    private class MutableEl(val tag: String, val attrs: List<Pair<String, String>>) {
        val children = mutableListOf<Any>()
        fun freeze(): XmlContent.El = XmlContent.El(
            tag, attrs,
            children.map { if (it is MutableEl) it.freeze() else XmlContent.Txt(it as String) },
        )
    }
}
