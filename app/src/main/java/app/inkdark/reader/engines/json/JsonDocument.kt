package app.inkdark.reader.engines.json

sealed interface JsonDoc {
    data class Valid(
        val root: JsonNode,
        val nodeCount: Int,
        val isLines: Boolean,
    ) : JsonDoc

    data class Invalid(
        val error: JsonParseException,
        val sourceLines: List<String>,
    ) : JsonDoc
}

/**
 * Parses a JSON / JSONC / JSONL document into either a tree or a positioned error.
 * JSON Lines gets a virtual array root; the first malformed line invalidates the tree
 * so the reader can show the error card and the highlighted raw text instead.
 */
fun loadJsonDocument(text: String, lenient: Boolean, linesMode: Boolean): JsonDoc {
    if (text.isBlank()) {
        return JsonDoc.Invalid(JsonParseException("Document is empty", 1, 1), listOf(""))
    }
    if (linesMode) {
        val res = parseJsonLines(text, lenient)
        val err = res.error
        if (err != null) {
            val absolute = JsonParseException(err.detail, res.errorLine ?: err.line, err.column)
            return JsonDoc.Invalid(absolute, text.split('\n'))
        }
        val root = JsonNode.Arr(res.items)
        return JsonDoc.Valid(root, root.nodeCount(), isLines = true)
    }
    return try {
        val root = JsonParser(text, lenient).parse()
        JsonDoc.Valid(root, root.nodeCount(), isLines = false)
    } catch (e: JsonParseException) {
        JsonDoc.Invalid(e, text.split('\n'))
    }
}

/** Returns the offending source line (1-based index) trimmed for display. */
fun JsonDoc.Invalid.offendingLine(): String {
    val idx = (error.line - 1).coerceIn(0, (sourceLines.size - 1).coerceAtLeast(0))
    return sourceLines.getOrElse(idx) { "" }
}

fun JsonNode.isContainer(): Boolean = this is JsonNode.Obj || this is JsonNode.Arr
