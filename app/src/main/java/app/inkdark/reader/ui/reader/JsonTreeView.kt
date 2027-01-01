@file:OptIn(ExperimentalFoundationApi::class)

package app.inkdark.reader.ui.reader

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.engines.code.SyntaxPalette
import app.inkdark.reader.engines.json.JsonNode
import app.inkdark.reader.engines.json.JsonQuery
import app.inkdark.reader.engines.json.compactJson
import app.inkdark.reader.engines.json.isContainer
import app.inkdark.reader.engines.json.jsonEscape
import app.inkdark.reader.engines.json.prettyJson
import app.inkdark.reader.engines.text.SearchQuery
import app.inkdark.reader.engines.text.SearchQueryParser
import app.inkdark.reader.engines.text.findRanges
import app.inkdark.reader.engines.text.matches
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PagePalette
import app.inkdark.reader.ui.theme.syntaxPaletteFor

private data class JsonRow(
    val path: String,
    val depth: Int,
    val key: String?,
    val node: JsonNode,
    val expandable: Boolean,
    val expanded: Boolean,
)

private fun escapeKey(key: String): String = key.replace("~", "~0").replace("/", "~1")

private fun unescapeKey(segment: String): String = segment.replace("~1", "/").replace("~0", "~")

private fun jsonChildPath(parent: String, key: String): String = "$parent/${escapeKey(key)}"

private fun buildJsonRows(root: JsonNode, isExpanded: (String) -> Boolean): List<JsonRow> {
    val out = ArrayList<JsonRow>()
    fun walk(node: JsonNode, path: String, depth: Int, key: String?) {
        val expandable = when (node) {
            is JsonNode.Obj -> node.entries.isNotEmpty()
            is JsonNode.Arr -> node.items.isNotEmpty()
            else -> false
        }
        val expanded = expandable && isExpanded(path)
        out.add(JsonRow(path, depth, key, node, expandable, expanded))
        if (!expanded) return
        when (node) {
            is JsonNode.Obj -> for ((k, v) in node.entries) {
                walk(v, jsonChildPath(path, k), depth + 1, k)
            }
            is JsonNode.Arr -> for ((i, v) in node.items.withIndex()) {
                walk(v, "$path/$i", depth + 1, "[$i]")
            }
            else -> Unit
        }
    }
    walk(root, "", 0, null)
    return out
}

private fun jsonInitialExpanded(root: JsonNode): Set<String> {
    val set = HashSet<String>()
    fun collect(node: JsonNode, path: String, depth: Int) {
        if (!node.isContainer()) return
        set.add(path)
        if (depth >= 1) return
        when (node) {
            is JsonNode.Obj -> for ((k, v) in node.entries) collect(v, jsonChildPath(path, k), depth + 1)
            is JsonNode.Arr -> for ((i, v) in node.items.withIndex()) collect(v, "$path/$i", depth + 1)
            else -> Unit
        }
    }
    collect(root, "", 0)
    return set
}

private fun jsonAncestors(path: String): List<String> {
    val out = ArrayList<String>()
    var p = path
    while (p.isNotEmpty()) {
        val idx = p.lastIndexOf('/')
        p = if (idx <= 0) "" else p.substring(0, idx)
        out.add(p)
    }
    return out
}

private fun jsonScalarText(node: JsonNode): String? = when (node) {
    is JsonNode.Str -> node.value
    is JsonNode.Num -> node.raw
    is JsonNode.Bool -> node.value.toString()
    JsonNode.Null -> "null"
    else -> null
}

private fun jsonRowMatches(row: JsonRow, q: SearchQuery): Boolean {
    val key = row.key
    if (key != null && q.matches(key)) return true
    val scalar = jsonScalarText(row.node) ?: return false
    return q.matches(scalar)
}

/**
 * Highlights every range of this query in the annotated text. Works for literal and regex
 * queries alike; queries with compile errors are left untouched.
 */
private fun AnnotatedString.highlightSearch(q: SearchQuery, bg: Color): AnnotatedString {
    if (q.error != null) return this
    val ranges = q.findRanges(text)
    if (ranges.isEmpty()) return this
    val builder = AnnotatedString.Builder(this)
    val style = SpanStyle(background = bg)
    for (r in ranges) {
        val start = r.first.coerceIn(0, text.length)
        val end = (r.last + 1).coerceIn(0, text.length)
        if (end > start) builder.addStyle(style, start, end)
    }
    return builder.toAnnotatedString()
}

// ---- JSONPath <-> tree path mapping ----

private sealed interface JsonPathSeg {
    data class Key(val name: String) : JsonPathSeg
    data class Index(val value: Int) : JsonPathSeg
}

/**
 * Splits a JsonQuery location such as `$.items[0].name` into segments. Returns null when the
 * syntax is not understood (match locations reported by [JsonQuery] are always concrete, so
 * this never fails for engine output).
 */
private fun parseJsonQuerySegments(queryPath: String): List<JsonPathSeg>? {
    if (!queryPath.startsWith("$")) return null
    val segs = ArrayList<JsonPathSeg>()
    var i = 1
    val n = queryPath.length
    while (i < n) {
        when (queryPath[i]) {
            '.' -> {
                i++
                if (i >= n) return null
                val start = i
                while (i < n && queryPath[i] != '.' && queryPath[i] != '[') i++
                if (i == start) return null
                segs.add(JsonPathSeg.Key(queryPath.substring(start, i)))
            }
            '[' -> {
                var close = -1
                var quote = '\u0000'
                var j = i + 1
                while (j < n) {
                    val c = queryPath[j]
                    when {
                        quote != '\u0000' -> if (c == quote) quote = '\u0000'
                        c == '"' || c == '\'' -> quote = c
                        c == ']' -> {
                            close = j
                            break
                        }
                    }
                    j++
                }
                if (close < 0) return null
                val inner = queryPath.substring(i + 1, close)
                i = close + 1
                val idx = inner.toIntOrNull()
                when {
                    idx != null -> segs.add(JsonPathSeg.Index(idx))
                    inner.length >= 2 && (inner.startsWith("\"") || inner.startsWith("'")) &&
                        inner.last() == inner[0] ->
                        segs.add(JsonPathSeg.Key(unescapeJsonLiteral(inner.substring(1, inner.length - 1))))
                    else -> return null
                }
            }
            else -> return null
        }
    }
    return segs
}

/** Unescapes a JSON string literal body (the content between quotes). */
private fun unescapeJsonLiteral(body: String): String {
    if (!body.contains('\\')) return body
    val sb = StringBuilder(body.length)
    var i = 0
    while (i < body.length) {
        val c = body[i]
        if (c != '\\' || i + 1 >= body.length) {
            sb.append(c)
            i++
            continue
        }
        val e = body[i + 1]
        i += 2
        when (e) {
            '"' -> sb.append('"')
            '\\' -> sb.append('\\')
            '/' -> sb.append('/')
            'b' -> sb.append('\b')
            'f' -> sb.append('\u000C')
            'n' -> sb.append('\n')
            'r' -> sb.append('\r')
            't' -> sb.append('\t')
            'u' -> {
                if (i + 4 <= body.length) {
                    val code = body.substring(i, i + 4).toIntOrNull(16)
                    if (code != null) {
                        sb.append(code.toChar())
                        i += 4
                    } else {
                        sb.append('u')
                    }
                } else {
                    sb.append('u')
                }
            }
            else -> sb.append(e)
        }
    }
    return sb.toString()
}

/**
 * Walks parsed query segments against [root] and returns the tree's internal pointer path for
 * the deepest node that actually exists. When a segment cannot be resolved the path built so
 * far is returned, so jumping degrades to the deepest matching ancestor instead of failing.
 */
private fun treePathForSegments(root: JsonNode, segs: List<JsonPathSeg>): String? {
    var node = root
    val sb = StringBuilder()
    for (seg in segs) {
        val child = when (node) {
            is JsonNode.Obj -> when (seg) {
                is JsonPathSeg.Key -> node.entries.firstOrNull { it.first == seg.name }?.second
                is JsonPathSeg.Index -> null
            }
            is JsonNode.Arr -> when (seg) {
                is JsonPathSeg.Index -> node.items.getOrNull(seg.value)
                is JsonPathSeg.Key -> null
            }
            else -> null
        } ?: return sb.toString()
        sb.append('/')
        sb.append(
            when (seg) {
                is JsonPathSeg.Key -> escapeKey(seg.name)
                is JsonPathSeg.Index -> seg.value.toString()
            },
        )
        node = child
    }
    return sb.toString()
}

private fun resolveJsonTreePath(root: JsonNode, queryPath: String): String? {
    val segs = parseJsonQuerySegments(queryPath) ?: return null
    return treePathForSegments(root, segs)
}

/** Rebuilds a user-facing JSONPath location (e.g. `$.items[0].name`) from a tree pointer path. */
private fun jsonPathForTreePath(root: JsonNode, treePath: String): String {
    if (treePath.isEmpty()) return "$"
    val segs = treePath.split('/').filter { it.isNotEmpty() }
    var node = root
    val sb = StringBuilder("$")
    for (raw in segs) {
        val key = unescapeKey(raw)
        when (node) {
            is JsonNode.Arr -> {
                val idx = raw.toIntOrNull() ?: return sb.toString()
                sb.append('[').append(idx).append(']')
                node = node.items.getOrNull(idx) ?: return sb.toString()
            }
            is JsonNode.Obj -> {
                val plain = key.isNotEmpty() &&
                    key.all { it.isLetterOrDigit() || it == '_' || it == '$' } &&
                    !key[0].isDigit()
                if (plain) sb.append('.').append(key) else sb.append(jsonEscape(key))
                val child = node.entries.firstOrNull { it.first == key }?.second ?: return sb.toString()
                node = child
            }
            else -> return sb.toString()
        }
    }
    return sb.toString()
}

/**
 * Collapsible tree view for JSON / JSONC / JSONL. Numbers keep their raw literal,
 * containers show a compact summary while collapsed, and search auto-expands ancestors
 * of every match. A compact tool row adds Search / Path query modes (JsonQuery),
 * collapse-all / expand-all / depth controls, and long-press copy actions.
 */
@Composable
fun JsonTreeView(
    root: JsonNode,
    prefs: ReaderPrefs,
    page: PagePalette,
    listState: LazyListState,
    searchOpen: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
    modifier: Modifier = Modifier,
    banner: (@Composable () -> Unit)? = null,
    fontFamily: FontFamily = FontFamily.Monospace,
    onCopy: (String) -> Unit = {},
    highlightAnchors: Set<Int> = emptySet(),
    searchRegex: Boolean = false,
    onToggleSearchRegex: () -> Unit = {},
) {
    val offset = if (banner != null) 1 else 0
    var expanded by remember(root) { mutableStateOf(jsonInitialExpanded(root)) }
    val rows = remember(root, expanded) { buildJsonRows(root) { it in expanded } }
    val rowIndexByPath = remember(rows) { rows.withIndex().associate { (i, r) -> r.path to i } }

    val allRowsLazy = remember(root) { lazy(LazyThreadSafetyMode.NONE) { buildJsonRows(root) { true } } }

    // Search mode: literal/regex text search (default) or JSONPath query mode.
    var pathMode by remember(root) { mutableStateOf(false) }
    var localSearchOpen by remember(root) { mutableStateOf(false) }

    val searchQuery = remember(query, searchRegex) { SearchQueryParser.parse(query, searchRegex) }
    val queryResult = remember(root, query, pathMode) {
        if (pathMode && query.isNotBlank()) JsonQuery.query(root, query) else null
    }
    // Null when rows should not be highlighted: path-query mode, empty query, or broken regex.
    val effectiveQuery = if (pathMode || query.isEmpty() || searchQuery.error != null) null else searchQuery
    val matches: List<String> = remember(root, query, searchRegex, searchQuery, pathMode, queryResult) {
        if (pathMode) {
            queryResult?.matches?.mapNotNull { resolveJsonTreePath(root, it.path) } ?: emptyList()
        } else if (query.isEmpty() || searchQuery.error != null) {
            emptyList()
        } else {
            allRowsLazy.value.asSequence()
                .filter { jsonRowMatches(it, searchQuery) }
                .map { it.path }
                .take(5000)
                .toList()
        }
    }
    var current by remember(matches) { mutableIntStateOf(0) }
    var pendingScroll by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(matches) {
        current = 0
        if (matches.isNotEmpty()) {
            val target = matches[0]
            expanded = expanded + jsonAncestors(target)
            pendingScroll = target
        }
    }
    LaunchedEffect(rows, pendingScroll) {
        val target = pendingScroll ?: return@LaunchedEffect
        val idx = rowIndexByPath[target] ?: return@LaunchedEffect
        runCatching { listState.animateScrollToItem(idx + offset) }
        pendingScroll = null
    }

    fun jumpTo(matchIndex: Int) {
        if (matches.isEmpty()) return
        val next = ((matchIndex % matches.size) + matches.size) % matches.size
        current = next
        val target = matches[next]
        expanded = expanded + jsonAncestors(target)
        pendingScroll = target
    }

    fun collapseAll() {
        expanded = emptySet()
    }

    fun expandAll() {
        val all = allRowsLazy.value
        expanded = expanded + all.filter { it.expandable }.map { it.path }
    }

    fun expandToDepth(depth: Int) {
        val all = allRowsLazy.value
        expanded = expanded + all.filter { it.expandable && it.depth < depth }.map { it.path }
    }

    var longPressRow by remember(root) { mutableStateOf<JsonRow?>(null) }

    val currentPath = matches.getOrNull(current)
    val palette = remember(page.isLight) { syntaxPaletteFor(page) }
    val searchBg = if (page.isLight) InkColors.EmberDeep.copy(alpha = 0.42f) else InkColors.Ember.copy(alpha = 0.34f)
    val errorColor = if (page.isLight) Color(0xFFB4462A) else InkColors.Danger
    val showBar = searchOpen || localSearchOpen

    Column(modifier = modifier.fillMaxSize()) {
        if (showBar) {
            ReaderSearchBar(
                query = query,
                onQueryChange = onQueryChange,
                matchCount = matches.size,
                currentIndex = current,
                onPrev = { jumpTo(current - 1) },
                onNext = { jumpTo(current + 1) },
                onClose = {
                    if (searchOpen) onCloseSearch() else localSearchOpen = false
                },
                page = page,
                hint = if (pathMode) "JSONPath, e.g. \$..name" else "Find in JSON",
                regex = if (pathMode) false else searchRegex,
                onToggleRegex = if (pathMode) null else onToggleSearchRegex,
                regexError = if (pathMode) null else searchQuery.error,
            )
            if (pathMode) {
                val pathError = queryResult?.error
                val truncated = queryResult?.truncated == true
                if (pathError != null || truncated) {
                    Text(
                        text = pathError ?: "showing first ${matches.size} matches (truncated)",
                        color = errorColor,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 2.dp),
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            JsonToolChip(
                label = "Search",
                selected = !pathMode,
                page = page,
                onClick = {
                    pathMode = false
                    if (!searchOpen) localSearchOpen = true
                },
            )
            JsonToolChip(
                label = "Path query",
                selected = pathMode,
                page = page,
                onClick = {
                    pathMode = true
                    localSearchOpen = true
                },
            )
            Box(
                Modifier
                    .width(1.dp)
                    .height(14.dp)
                    .background(page.divider),
            )
            JsonToolChip(label = "Collapse all", selected = false, page = page, onClick = { collapseAll() })
            JsonToolChip(label = "Expand all", selected = false, page = page, onClick = { expandAll() })
            for (d in 1..5) {
                JsonToolChip(label = d.toString(), selected = false, page = page, onClick = { expandToDepth(d) })
            }
        }

        ZoomableTextReader(
            prefs = prefs,
            page = page,
            stateKey = root,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { zp ->
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 116.dp),
            ) {
                if (banner != null) {
                    item(key = "tree-banner") { banner() }
                }
                itemsIndexed(rows, key = { _, r -> "json:${r.path}" }) { index, row ->
                    JsonRowItem(
                        row = row,
                        isCurrent = row.path == currentPath,
                        // Saved anchors are raw list indices (banner item included), while
                        // `index` here excludes the banner — compare in the same space.
                        isAnchor = (index + offset) in highlightAnchors,
                        searchQuery = effectiveQuery,
                        searchBg = searchBg,
                        palette = palette,
                        page = page,
                        prefs = zp,
                        fontFamily = fontFamily,
                        onToggle = {
                            expanded = if (row.path in expanded) expanded - row.path else expanded + row.path
                        },
                        onLongPress = { longPressRow = row },
                    )
                }
            }
        }
    }

    longPressRow?.let { target ->
        JsonCopyDialog(
            target = target,
            root = root,
            page = page,
            onDismiss = { longPressRow = null },
            onCopy = onCopy,
        )
    }
}

@Composable
private fun JsonToolChip(
    label: String,
    selected: Boolean,
    page: PagePalette,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        color = if (selected) page.accent else page.muted,
        fontSize = 11.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) page.accent.copy(alpha = 0.14f) else Color.Transparent)
            .border(
                1.dp,
                if (selected) page.accent.copy(alpha = 0.45f) else page.divider,
                RoundedCornerShape(7.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun JsonRowItem(
    row: JsonRow,
    isCurrent: Boolean,
    isAnchor: Boolean,
    searchQuery: SearchQuery?,
    searchBg: Color,
    palette: SyntaxPalette,
    page: PagePalette,
    prefs: ReaderPrefs,
    fontFamily: FontFamily,
    onToggle: () -> Unit,
    onLongPress: () -> Unit,
) {
    val annotated: AnnotatedString = remember(row, searchQuery, palette, searchBg) {
        val built = buildAnnotatedString {
            row.key?.let { key ->
                val isIndex = key.startsWith("[")
                withStyle(
                    SpanStyle(
                        color = if (isIndex) palette.comment else palette.key,
                        fontWeight = if (isIndex) FontWeight.Normal else FontWeight.Medium,
                    ),
                ) { append(key) }
                withStyle(SpanStyle(color = palette.punctuation)) { append(": ") }
            }
            when (val node = row.node) {
                is JsonNode.Obj -> when {
                    node.entries.isEmpty() -> withStyle(SpanStyle(color = palette.comment)) { append("{}") }
                    row.expanded -> withStyle(SpanStyle(color = palette.punctuation)) { append("{") }
                    else -> {
                        withStyle(SpanStyle(color = palette.punctuation)) { append("{ … }") }
                        withStyle(SpanStyle(color = palette.comment)) {
                            append("  ${node.entries.size} ${if (node.entries.size == 1) "key" else "keys"}")
                        }
                    }
                }
                is JsonNode.Arr -> when {
                    node.items.isEmpty() -> withStyle(SpanStyle(color = palette.comment)) { append("[]") }
                    row.expanded -> withStyle(SpanStyle(color = palette.punctuation)) { append("[") }
                    else -> {
                        withStyle(SpanStyle(color = palette.punctuation)) { append("[ … ]") }
                        withStyle(SpanStyle(color = palette.comment)) {
                            append("  ${node.items.size} ${if (node.items.size == 1) "item" else "items"}")
                        }
                    }
                }
                is JsonNode.Str -> withStyle(SpanStyle(color = palette.string)) { append("\"${node.value}\"") }
                is JsonNode.Num -> withStyle(SpanStyle(color = palette.number)) { append(node.raw) }
                is JsonNode.Bool -> withStyle(SpanStyle(color = palette.keyword)) { append(node.value.toString()) }
                JsonNode.Null -> withStyle(SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic)) { append("null") }
            }
        }
        if (searchQuery == null) built else built.highlightSearch(searchQuery, searchBg)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                when {
                    isCurrent -> page.accent.copy(alpha = 0.13f)
                    isAnchor -> page.accent.copy(alpha = 0.09f)
                    else -> Color.Transparent
                },
            )
            .combinedClickable(
                onClick = if (row.expandable) onToggle else ({}),
                onLongClick = onLongPress,
            )
            .padding(start = (4 + row.depth * 14).dp, end = 12.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            if (row.expandable) {
                Icon(
                    imageVector = if (row.expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                    contentDescription = if (row.expanded) "Collapse" else "Expand",
                    tint = page.muted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Text(
            text = annotated,
            color = page.fg,
            fontSize = prefs.fontSize.sp,
            lineHeight = (prefs.fontSize * 1.55f).sp,
            fontFamily = fontFamily,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun JsonCopyDialog(
    target: JsonRow,
    root: JsonNode,
    page: PagePalette,
    onDismiss: () -> Unit,
    onCopy: (String) -> Unit,
) {
    val pathLabel = remember(target, root) { jsonPathForTreePath(root, target.path) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = page.surface,
        title = {
            Text(
                text = pathLabel.take(160) + if (pathLabel.length > 160) "…" else "",
                color = page.fg,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                JsonCopyAction(label = "Copy path", page = page) {
                    onCopy(pathLabel)
                    onDismiss()
                }
                JsonCopyAction(label = "Copy value", page = page) {
                    val scalar = jsonScalarText(target.node)
                    onCopy(scalar ?: target.node.compactJson())
                    onDismiss()
                }
                JsonCopyAction(label = "Copy node", page = page) {
                    val pretty = runCatching { target.node.prettyJson() }.getOrNull()
                    onCopy(pretty ?: target.node.compactJson())
                    onDismiss()
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = page.muted, fontSize = 13.sp)
            }
        },
    )
}

@Composable
private fun JsonCopyAction(label: String, page: PagePalette, onClick: () -> Unit) {
    Text(
        text = label,
        color = page.accent,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 9.dp),
    )
}