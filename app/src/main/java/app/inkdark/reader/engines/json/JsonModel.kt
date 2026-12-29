package app.inkdark.reader.engines.json

sealed interface JsonNode {
    data class Obj(val entries: List<Pair<String, JsonNode>>) : JsonNode
    data class Arr(val items: List<JsonNode>) : JsonNode
    data class Str(val value: String) : JsonNode
    data class Num(val raw: String) : JsonNode
    data class Bool(val value: Boolean) : JsonNode
    data object Null : JsonNode
}

class JsonParseException(val detail: String, val line: Int, val column: Int) :
    Exception("$detail (line $line, column $column)")

/**
 * Strict RFC 8259 recursive-descent JSON parser with optional leniency for .jsonc/.json5
 * (comments and trailing commas). Reports precise line/column on errors and keeps numbers
 * as raw text so no precision is lost.
 */
class JsonParser(private val src: String, private val lenient: Boolean = false) {

    private var pos = 0
    private val n = src.length

    fun parse(): JsonNode {
        skipWs()
        val value = parseValue(0)
        skipWs()
        if (pos < n) fail("Unexpected trailing content")
        return value
    }

    private fun fail(message: String): Nothing {
        var line = 1
        var col = 1
        val limit = minOf(pos, n)
        for (i in 0 until limit) {
            if (src[i] == '\n') {
                line++
                col = 1
            } else col++
        }
        throw JsonParseException(message, line, col)
    }

    private fun skipWs() {
        while (pos < n) {
            val c = src[pos]
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                pos++
                continue
            }
            if (lenient && c == '/' && pos + 1 < n) {
                val next = src[pos + 1]
                if (next == '/') {
                    while (pos < n && src[pos] != '\n') pos++
                    continue
                }
                if (next == '*') {
                    pos += 2
                    while (pos + 1 < n && !(src[pos] == '*' && src[pos + 1] == '/')) pos++
                    if (pos + 1 >= n) fail("Unterminated comment")
                    pos += 2
                    continue
                }
            }
            break
        }
    }

    private fun parseValue(depth: Int): JsonNode {
        if (depth > 200) fail("Nesting too deep")
        if (pos >= n) fail("Unexpected end of input")
        return when (val c = src[pos]) {
            '{' -> parseObject(depth)
            '[' -> parseArray(depth)
            '"' -> JsonNode.Str(parseString())
            't' -> {
                expectWord("true"); JsonNode.Bool(true)
            }
            'f' -> {
                expectWord("false"); JsonNode.Bool(false)
            }
            'n' -> {
                expectWord("null"); JsonNode.Null
            }
            '-', in '0'..'9' -> JsonNode.Num(parseNumber())
            else -> fail("Unexpected character '$c'")
        }
    }

    private fun parseObject(depth: Int): JsonNode.Obj {
        pos++ // {
        skipWs()
        val entries = ArrayList<Pair<String, JsonNode>>()
        if (pos < n && src[pos] == '}') {
            pos++
            return JsonNode.Obj(entries)
        }
        while (true) {
            skipWs()
            if (pos >= n) fail("Unterminated object")
            if (src[pos] != '"') fail("Expected a string key")
            val key = parseString()
            skipWs()
            if (pos >= n || src[pos] != ':') fail("Expected ':' after key")
            pos++
            skipWs()
            val value = parseValue(depth + 1)
            entries.add(key to value)
            skipWs()
            if (pos >= n) fail("Unterminated object")
            when (src[pos]) {
                ',' -> {
                    pos++
                    skipWs()
                    if (lenient && pos < n && src[pos] == '}') {
                        pos++
                        break
                    }
                }
                '}' -> {
                    pos++
                    break
                }
                else -> fail("Expected ',' or '}'")
            }
        }
        return JsonNode.Obj(entries)
    }

    private fun parseArray(depth: Int): JsonNode.Arr {
        pos++ // [
        skipWs()
        val items = ArrayList<JsonNode>()
        if (pos < n && src[pos] == ']') {
            pos++
            return JsonNode.Arr(items)
        }
        while (true) {
            skipWs()
            items.add(parseValue(depth + 1))
            skipWs()
            if (pos >= n) fail("Unterminated array")
            when (src[pos]) {
                ',' -> {
                    pos++
                    skipWs()
                    if (lenient && pos < n && src[pos] == ']') {
                        pos++
                        break
                    }
                }
                ']' -> {
                    pos++
                    break
                }
                else -> fail("Expected ',' or ']'")
            }
        }
        return JsonNode.Arr(items)
    }

    private fun parseString(): String {
        pos++ // opening quote
        val sb = StringBuilder()
        while (true) {
            if (pos >= n) fail("Unterminated string")
            val c = src[pos++]
            when {
                c == '"' -> return sb.toString()
                c == '\\' -> {
                    if (pos >= n) fail("Unterminated escape")
                    when (val e = src[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > n) fail("Invalid unicode escape")
                            val hex = src.substring(pos, pos + 4)
                            val code = hex.toIntOrNull(16) ?: fail("Invalid unicode escape")
                            sb.append(code.toChar())
                            pos += 4
                        }
                        else -> if (lenient) sb.append(e) else fail("Invalid escape '\\$e'")
                    }
                }
                c == '\n' || c == '\r' -> fail("Unescaped newline in string")
                c < ' ' -> fail("Control character in string")
                else -> sb.append(c)
            }
        }
    }

    private fun parseNumber(): String {
        val start = pos
        if (src[pos] == '-') {
            pos++
            if (pos >= n || !src[pos].isDigit()) fail("Invalid number")
        }
        if (pos < n && src[pos] == '0') {
            pos++
        } else {
            while (pos < n && src[pos].isDigit()) pos++
        }
        if (pos < n && src[pos] == '.') {
            pos++
            if (pos >= n || !src[pos].isDigit()) fail("Invalid number")
            while (pos < n && src[pos].isDigit()) pos++
        }
        if (pos < n && (src[pos] == 'e' || src[pos] == 'E')) {
            pos++
            if (pos < n && (src[pos] == '+' || src[pos] == '-')) pos++
            if (pos >= n || !src[pos].isDigit()) fail("Invalid number")
            while (pos < n && src[pos].isDigit()) pos++
        }
        return src.substring(start, pos)
    }

    private fun expectWord(word: String) {
        if (!src.startsWith(word, pos)) fail("Unexpected token")
        pos += word.length
        if (pos < n && (src[pos].isLetterOrDigit() || src[pos] == '_')) fail("Unexpected token")
    }
}

data class JsonLinesResult(
    val items: List<JsonNode>,
    val error: JsonParseException?,
    val errorLine: Int?,
)

fun parseJsonLines(text: String, lenient: Boolean = false): JsonLinesResult {
    val items = ArrayList<JsonNode>()
    var error: JsonParseException? = null
    var errorLine: Int? = null
    val lines = text.split('\n')
    for ((idx, rawLine) in lines.withIndex()) {
        val line = rawLine.trim()
        if (line.isEmpty()) continue
        try {
            items.add(JsonParser(line, lenient).parse())
        } catch (e: JsonParseException) {
            error = e
            errorLine = idx + 1
            break
        }
    }
    return JsonLinesResult(items, error, errorLine)
}

fun jsonEscape(s: String): String = buildString(s.length + 2) {
    append('"')
    for (c in s) {
        when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            else -> if (c < ' ') append(String.format("\\u%04x", c.code)) else append(c)
        }
    }
    append('"')
}

fun JsonNode.compactJson(): String = when (this) {
    is JsonNode.Obj -> entries.joinToString(",", "{", "}") { (k, v) -> "${jsonEscape(k)}:${v.compactJson()}" }
    is JsonNode.Arr -> items.joinToString(",", "[", "]") { it.compactJson() }
    is JsonNode.Str -> jsonEscape(value)
    is JsonNode.Num -> raw
    is JsonNode.Bool -> value.toString()
    JsonNode.Null -> "null"
}

fun JsonNode.prettyJson(indent: Int = 2): String {
    val sb = StringBuilder()
    fun pad(depth: Int) = " ".repeat(depth * indent)
    fun write(node: JsonNode, depth: Int) {
        when (node) {
            is JsonNode.Obj -> if (node.entries.isEmpty()) sb.append("{}") else {
                sb.append("{\n")
                node.entries.forEachIndexed { i, (k, v) ->
                    sb.append(pad(depth + 1)).append(jsonEscape(k)).append(": ")
                    write(v, depth + 1)
                    if (i < node.entries.lastIndex) sb.append(',')
                    sb.append('\n')
                }
                sb.append(pad(depth)).append('}')
            }
            is JsonNode.Arr -> if (node.items.isEmpty()) sb.append("[]") else {
                sb.append("[\n")
                node.items.forEachIndexed { i, v ->
                    sb.append(pad(depth + 1))
                    write(v, depth + 1)
                    if (i < node.items.lastIndex) sb.append(',')
                    sb.append('\n')
                }
                sb.append(pad(depth)).append(']')
            }
            is JsonNode.Str -> sb.append(jsonEscape(node.value))
            is JsonNode.Num -> sb.append(node.raw)
            is JsonNode.Bool -> sb.append(node.value)
            JsonNode.Null -> sb.append("null")
        }
    }
    write(this, 0)
    return sb.toString()
}

fun JsonNode.nodeCount(): Int = when (this) {
    is JsonNode.Obj -> 1 + entries.sumOf { it.second.nodeCount() }
    is JsonNode.Arr -> 1 + items.sumOf { it.nodeCount() }
    else -> 1
}

/** Short single-line preview used when a container is collapsed. */
fun JsonNode.summary(): String = when (this) {
    is JsonNode.Obj -> if (entries.isEmpty()) "{}" else "{ ${entries.size} ${if (entries.size == 1) "key" else "keys"} }"
    is JsonNode.Arr -> if (items.isEmpty()) "[]" else "[ ${items.size} ${if (items.size == 1) "item" else "items"} ]"
    is JsonNode.Str -> jsonEscape(value.take(80) + if (value.length > 80) "…" else "")
    is JsonNode.Num -> raw
    is JsonNode.Bool -> value.toString()
    JsonNode.Null -> "null"
}
