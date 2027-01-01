package app.inkdark.reader.engines.json

/** One node matched by a [JsonQuery], with its JSONPath location. */
data class JsonQueryMatch(val path: String, val node: JsonNode)

/** Result of [JsonQuery.query]; [error] is non-null when the expression could not be parsed. */
data class QueryResult(
    val matches: List<JsonQueryMatch>,
    val error: String?,
    val truncated: Boolean,
)

/**
 * A practical JSONPath subset for the JSON viewer's find bar:
 *
 * - `$` root, `.key` child, `.*` wildcard, `..key` recursive descent
 * - `[n]` index (negative indexes allowed), `[*]` wildcard, `["my key"]` bracket-quoted key
 * - combinations such as `$.a.b[0].c` and `$..items[*].name`
 *
 * Filter expressions (`[?(...)]`, slices, unions) are rejected with a clear error.
 * Results are capped at [MAX_MATCHES]; beyond that [QueryResult.truncated] is true.
 * Match paths are the node's real location (e.g. a `$..name` hit reports
 * `$.items[0].name`), which is what the viewer needs for highlighting.
 */
object JsonQuery {

    const val MAX_MATCHES = 5000

    /** Safety valve for pathological documents: stops after this many visited nodes. */
    private const val MAX_VISITED = 200_000

    fun query(root: JsonNode, expression: String): QueryResult {
        val steps = try {
            parse(expression)
        } catch (e: JsonQuerySyntaxException) {
            return QueryResult(emptyList(), e.message, false)
        }
        // The query result is the final step's matches; a bare '$' (no steps) yields the root.
        var current: List<JsonQueryMatch> = listOf(JsonQueryMatch("$", root))
        var visited = 0
        for (step in steps) {
            val next = ArrayList<JsonQueryMatch>()
            var hitLimit = false
            for (match in current) {
                visited++
                if (visited > MAX_VISITED) {
                    return QueryResult(current, null, true)
                }
                when (step) {
                    is Step.Key -> {
                        val node = match.node
                        if (node is JsonNode.Obj) {
                            for ((k, v) in node.entries) {
                                if (k == step.name) {
                                    next.add(JsonQueryMatch(match.path + keySuffix(k), v))
                                    if (next.size >= MAX_MATCHES) break
                                }
                            }
                        }
                    }
                    is Step.Wildcard -> {
                        when (val node = match.node) {
                            is JsonNode.Obj -> for ((k, v) in node.entries) {
                                next.add(JsonQueryMatch(match.path + keySuffix(k), v))
                                if (next.size >= MAX_MATCHES) break
                            }
                            is JsonNode.Arr -> for ((i, v) in node.items.withIndex()) {
                                next.add(JsonQueryMatch("${match.path}[$i]", v))
                                if (next.size >= MAX_MATCHES) break
                            }
                            else -> Unit
                        }
                    }
                    is Step.Index -> {
                        val node = match.node
                        if (node is JsonNode.Arr) {
                            val idx = if (step.value < 0) node.items.size + step.value else step.value
                            if (idx in node.items.indices) {
                                next.add(JsonQueryMatch("${match.path}[$idx]", node.items[idx]))
                            }
                        }
                    }
                    is Step.Recursive -> {
                        val node = match.node
                        val collected = ArrayList<JsonQueryMatch>()
                        if (step.name == null) {
                            // `..*` matches every node at or below the current one.
                            collectAll(match.path, node, collected)
                        } else {
                            collectKey(match.path, node, step.name, collected)
                        }
                        next.addAll(collected)
                    }
                }
                if (next.size >= MAX_MATCHES) {
                    hitLimit = true
                    break
                }
            }
            if (hitLimit) {
                val capped = if (next.size > MAX_MATCHES) next.subList(0, MAX_MATCHES) else next
                return QueryResult(capped, null, true)
            }
            current = next
            if (current.isEmpty()) break
        }
        return QueryResult(current, null, false)
    }

    private fun collectAll(path: String, node: JsonNode, out: MutableList<JsonQueryMatch>) {
        if (out.size >= MAX_MATCHES) return
        out.add(JsonQueryMatch(path, node))
        when (node) {
            is JsonNode.Obj -> for ((k, v) in node.entries) {
                collectAll(path + keySuffix(k), v, out)
                if (out.size >= MAX_MATCHES) return
            }
            is JsonNode.Arr -> for ((i, v) in node.items.withIndex()) {
                collectAll("$path[$i]", v, out)
                if (out.size >= MAX_MATCHES) return
            }
            else -> Unit
        }
    }

    private fun collectKey(path: String, node: JsonNode, key: String, out: MutableList<JsonQueryMatch>) {
        if (out.size >= MAX_MATCHES) return
        if (node is JsonNode.Obj) {
            for ((k, v) in node.entries) {
                if (k == key) {
                    out.add(JsonQueryMatch(path + keySuffix(k), v))
                    if (out.size >= MAX_MATCHES) return
                }
                collectKey(path + keySuffix(k), v, key, out)
                if (out.size >= MAX_MATCHES) return
            }
        } else if (node is JsonNode.Arr) {
            for ((i, v) in node.items.withIndex()) {
                collectKey("$path[$i]", v, key, out)
                if (out.size >= MAX_MATCHES) return
            }
        }
    }

    /** Renders a child key as `.name`, or `["my key"]` when it is not a plain identifier. */
    private fun keySuffix(key: String): String {
        val plain = key.isNotEmpty() && key.all { it.isLetterOrDigit() || it == '_' || it == '$' } &&
            !key[0].isDigit()
        return if (plain) ".$key" else "[${jsonEscape(key)}]"
    }

    // ---- expression parsing ----

    private class JsonQuerySyntaxException(message: String) : Exception(message)

    private sealed interface Step {
        class Key(val name: String) : Step
        class Wildcard : Step
        class Index(val value: Int) : Step
        class Recursive(val name: String?) : Step
    }

    private fun parse(expression: String): List<Step> {
        val expr = expression.trim()
        if (expr.isEmpty()) throw JsonQuerySyntaxException("Empty query")
        if (expr[0] != '$') throw JsonQuerySyntaxException("Query must start with '\$'")
        val steps = ArrayList<Step>()
        var i = 1
        val n = expr.length
        while (i < n) {
            when (expr[i]) {
                '.' -> {
                    if (i + 1 < n && expr[i + 1] == '.') {
                        // Recursive descent: ..key or ..*
                        i += 2
                        if (i >= n) throw JsonQuerySyntaxException("Unexpected end of query after '..'")
                        if (expr[i] == '*') {
                            steps.add(Step.Recursive(null))
                            i++
                        } else {
                            val key = readPlainKey(expr, i)
                            steps.add(Step.Recursive(key))
                            i += key.length
                        }
                    } else {
                        i++
                        if (i >= n) throw JsonQuerySyntaxException("Unexpected end of query after '.'")
                        if (expr[i] == '*') {
                            steps.add(Step.Wildcard())
                            i++
                        } else {
                            val key = readPlainKey(expr, i)
                            steps.add(Step.Key(key))
                            i += key.length
                        }
                    }
                }
                '[' -> {
                    val close = findClosingBracket(expr, i)
                    if (close < 0) throw JsonQuerySyntaxException("Unclosed '[' in query")
                    val inner = expr.substring(i + 1, close).trim()
                    if (inner.isEmpty()) throw JsonQuerySyntaxException("Empty '[]' in query")
                    when {
                        inner == "*" -> steps.add(Step.Wildcard())
                        inner.startsWith("'") || inner.startsWith("\"") -> {
                            if (inner.length < 2 || inner.last() != inner[0]) {
                                throw JsonQuerySyntaxException("Unterminated quoted key in query")
                            }
                            val key = unescape(inner.substring(1, inner.length - 1), inner[0])
                            steps.add(Step.Key(key))
                        }
                        else -> {
                            val idx = inner.toIntOrNull()
                                ?: throw JsonQuerySyntaxException(
                                    "Unsupported bracket expression '[$inner]' " +
                                        "(only indexes, '*', and quoted keys are supported)"
                                )
                            steps.add(Step.Index(idx))
                        }
                    }
                    i = close + 1
                }
                else -> {
                    // Bare key at the start (e.g. "$key") or after whitespace; accept as .key.
                    if (steps.isEmpty() && i == 1 && expr[i].isLetter()) {
                        val key = readPlainKey(expr, i)
                        steps.add(Step.Key(key))
                        i += key.length
                    } else {
                        throw JsonQuerySyntaxException(
                            "Unsupported character '${expr[i]}' at position $i " +
                                "(filters, slices and unions are not supported)"
                        )
                    }
                }
            }
        }
        // A bare '$' yields no steps and selects the root itself.
        return steps
    }

    private fun readPlainKey(expr: String, from: Int): String {
        val sb = StringBuilder()
        var i = from
        while (i < expr.length) {
            val c = expr[i]
            if (c == '.' || c == '[' || c == ']' || c.isWhitespace()) break
            if (c < ' ' ) throw JsonQuerySyntaxException("Control character in query")
            sb.append(c)
            i++
        }
        if (sb.isEmpty()) throw JsonQuerySyntaxException("Expected a key after '.'")
        return sb.toString()
    }

    /** Finds the ']' closing the bracket at [open], respecting quoted strings. */
    private fun findClosingBracket(expr: String, open: Int): Int {
        var quote = '\u0000'
        var i = open + 1
        while (i < expr.length) {
            val c = expr[i]
            when {
                quote != '\u0000' -> {
                    if (c == '\\' && i + 1 < expr.length) i++
                    else if (c == quote) quote = '\u0000'
                }
                c == '\'' || c == '"' -> quote = c
                c == ']' -> return i
            }
            i++
        }
        return -1
    }

    private fun unescape(body: String, quote: Char): String {
        val sb = StringBuilder(body.length)
        var i = 0
        while (i < body.length) {
            val c = body[i]
            if (c == '\\' && i + 1 < body.length) {
                sb.append(body[i + 1])
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }
}