package app.inkdark.reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import app.inkdark.reader.engines.json.JsonNode
import app.inkdark.reader.engines.json.isContainer
import app.inkdark.reader.engines.text.highlightQuery
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PagePalette
import app.inkdark.reader.ui.theme.syntaxPaletteFor
import kotlinx.coroutines.launch

private data class JsonRow(
    val path: String,
    val depth: Int,
    val key: String?,
    val node: JsonNode,
    val expandable: Boolean,
    val expanded: Boolean,
)

private fun escapeKey(key: String): String = key.replace("~", "~0").replace("/", "~1")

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

private fun jsonRowMatches(row: JsonRow, query: String): Boolean {
    if (row.key != null && row.key.contains(query, ignoreCase = true)) return true
    val scalar = jsonScalarText(row.node) ?: return false
    return scalar.contains(query, ignoreCase = true)
}

/**
 * Collapsible tree view for JSON / JSONC / JSONL. Numbers keep their raw literal,
 * containers show a compact summary while collapsed, and search auto-expands ancestors
 * of every match.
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
) {
    val offset = if (banner != null) 1 else 0
    var expanded by remember(root) { mutableStateOf(jsonInitialExpanded(root)) }
    val rows = remember(root, expanded) { buildJsonRows(root) { it in expanded } }
    val rowIndexByPath = remember(rows) { rows.withIndex().associate { (i, r) -> r.path to i } }

    val allRowsLazy = remember(root) { lazy(LazyThreadSafetyMode.NONE) { buildJsonRows(root) { true } } }
    val matches = remember(root, query) {
        if (query.isEmpty()) emptyList()
        else allRowsLazy.value.asSequence()
            .filter { jsonRowMatches(it, query) }
            .map { it.path }
            .take(5000)
            .toList()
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

    val currentPath = matches.getOrNull(current)
    val palette = remember(page.isLight) { syntaxPaletteFor(page) }
    val searchBg = if (page.isLight) InkColors.EmberDeep.copy(alpha = 0.42f) else InkColors.Ember.copy(alpha = 0.34f)

    Column(modifier = modifier.fillMaxSize()) {
        if (searchOpen) {
            ReaderSearchBar(
                query = query,
                onQueryChange = onQueryChange,
                matchCount = matches.size,
                currentIndex = current,
                onPrev = { jumpTo(current - 1) },
                onNext = { jumpTo(current + 1) },
                onClose = onCloseSearch,
                page = page,
            )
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
                itemsIndexed(rows, key = { _, r -> "json:${r.path}" }) { _, row ->
                    JsonRowItem(
                        row = row,
                        isCurrent = row.path == currentPath,
                        query = query,
                        searchBg = searchBg,
                        palette = palette,
                        page = page,
                        prefs = zp,
                        onToggle = {
                            expanded = if (row.path in expanded) expanded - row.path else expanded + row.path
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun JsonRowItem(
    row: JsonRow,
    isCurrent: Boolean,
    query: String,
    searchBg: Color,
    palette: app.inkdark.reader.engines.code.SyntaxPalette,
    page: PagePalette,
    prefs: ReaderPrefs,
    onToggle: () -> Unit,
) {
    val annotated: AnnotatedString = remember(row, query, palette, searchBg) {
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
        if (query.isEmpty()) built else built.highlightQuery(query, searchBg, null)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isCurrent) page.accent.copy(alpha = 0.13f) else Color.Transparent)
            .clickable(enabled = row.expandable, onClick = onToggle)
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
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f),
        )
    }
}
