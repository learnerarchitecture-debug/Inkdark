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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.engines.code.SyntaxPalette
import app.inkdark.reader.engines.text.SearchQuery
import app.inkdark.reader.engines.text.SearchQueryParser
import app.inkdark.reader.engines.text.findRanges
import app.inkdark.reader.engines.text.matches
import app.inkdark.reader.engines.xml.XmlContent
import app.inkdark.reader.engines.xml.XmlQuery
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PagePalette
import app.inkdark.reader.ui.theme.family
import app.inkdark.reader.ui.theme.syntaxPaletteFor
import java.util.IdentityHashMap

private sealed interface XmlRow {
    val path: String
    val depth: Int

    data class Open(
        override val path: String,
        override val depth: Int,
        val el: XmlContent.El,
        val expandable: Boolean,
        val expanded: Boolean,
    ) : XmlRow

    data class TextNode(
        override val path: String,
        override val depth: Int,
        val value: String,
    ) : XmlRow

    data class Close(
        override val path: String,
        override val depth: Int,
        val tag: String,
    ) : XmlRow
}

private fun buildXmlRows(root: XmlContent.El, isExpanded: (String) -> Boolean): List<XmlRow> {
    val out = ArrayList<XmlRow>()
    fun walk(el: XmlContent.El, path: String, depth: Int) {
        val hasChildren = el.children.isNotEmpty()
        val expanded = hasChildren && isExpanded(path)
        out.add(XmlRow.Open(path, depth, el, hasChildren, expanded))
        if (!expanded) return
        el.children.forEachIndexed { i, child ->
            when (child) {
                is XmlContent.El -> walk(child, "$path/$i", depth + 1)
                is XmlContent.Txt -> out.add(XmlRow.TextNode("$path/t$i", depth + 1, child.value))
            }
        }
        out.add(XmlRow.Close("$path#close", depth, el.tag))
    }
    walk(root, "", 0)
    return out
}

private fun xmlInitialExpanded(root: XmlContent.El): Set<String> {
    val set = HashSet<String>()
    set.add("")
    root.children.forEachIndexed { i, child ->
        if (child is XmlContent.El) set.add("/$i")
    }
    return set
}

private fun xmlAncestors(path: String): List<String> {
    val out = ArrayList<String>()
    var p = path
    while (p.isNotEmpty()) {
        val idx = p.lastIndexOf('/')
        p = if (idx <= 0) "" else p.substring(0, idx)
        out.add(p)
    }
    return out
}

private fun xmlRowText(row: XmlRow): String? = when (row) {
    is XmlRow.Open -> buildString {
        append(row.el.tag)
        for ((k, v) in row.el.attrs) {
            append(' ').append(k).append("=\"").append(v).append('"')
        }
    }
    is XmlRow.TextNode -> row.value
    is XmlRow.Close -> row.tag
}

/**
 * Highlights every range of this query in the annotated text; queries with compile errors
 * are left untouched.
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

// ---- XPath reconstruction / snippet helpers ----

/**
 * Rebuilds an XPath-style location (e.g. `/catalog/book[2]`) for [target] by walking [root].
 * Sibling occurrence suffixes follow the same convention as [XmlQuery] match paths. Returns
 * the root path when the target cannot be located (defensive fallback).
 */
private fun xmlPathForElement(root: XmlContent.El, target: XmlContent.El): String {
    if (root === target) return "/" + root.tag
    val rootPath = "/" + root.tag
    var result: String? = null
    fun walk(el: XmlContent.El, prefix: String) {
        if (result != null) return
        val children = el.children.filterIsInstance<XmlContent.El>()
        val totals = HashMap<String, Int>()
        for (c in children) totals[c.tag] = (totals[c.tag] ?: 0) + 1
        val seen = HashMap<String, Int>()
        for (child in children) {
            val occurrence = (seen[child.tag] ?: 0) + 1
            seen[child.tag] = occurrence
            val suffix = if ((totals[child.tag] ?: 0) > 1) "[$occurrence]" else ""
            val childPath = "$prefix/${child.tag}$suffix"
            if (child === target) {
                result = childPath
                return
            }
            walk(child, childPath)
            if (result != null) return
        }
    }
    walk(root, rootPath)
    return result ?: rootPath
}

private fun xmlEscapeText(s: String): String =
    s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

private fun xmlEscapeAttr(s: String): String =
    s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** Reconstructs a reasonably formatted, re-escaped XML snippet for [el]. */
private fun xmlSnippet(el: XmlContent.El, indent: Int = 0): String {
    val pad = "  ".repeat(indent)
    val attrs = if (el.attrs.isEmpty()) "" else el.attrs.joinToString("") { (k, v) -> " $k=\"${xmlEscapeAttr(v)}\"" }
    val hasElements = el.children.any { it is XmlContent.El }
    val text = el.children.filterIsInstance<XmlContent.Txt>().joinToString("") { it.value }.trim()
    return when {
        !hasElements && text.isEmpty() -> "$pad<${el.tag}$attrs />"
        !hasElements -> "$pad<${el.tag}$attrs>${xmlEscapeText(text)}</${el.tag}>"
        else -> buildString {
            append("$pad<${el.tag}$attrs>\n")
            for (child in el.children) {
                when (child) {
                    is XmlContent.El -> append(xmlSnippet(child, indent + 1)).append('\n')
                    is XmlContent.Txt -> {
                        val t = child.value.trim()
                        if (t.isNotEmpty()) {
                            append("  ".repeat(indent + 1)).append(xmlEscapeText(t)).append('\n')
                        }
                    }
                }
            }
            append("$pad</${el.tag}>")
        }
    }
}

private fun xmlDirectText(el: XmlContent.El): String =
    el.children.filterIsInstance<XmlContent.Txt>().joinToString("") { it.value }.trim()

private fun buildXmlOpenAnnotated(
    row: XmlRow.Open,
    palette: SyntaxPalette,
    muted: Color,
): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(color = palette.punctuation)) { append("<") }
    withStyle(SpanStyle(color = palette.keyword, fontWeight = FontWeight.SemiBold)) { append(row.el.tag) }
    for ((k, v) in row.el.attrs) {
        append(" ")
        withStyle(SpanStyle(color = palette.type)) { append(k) }
        withStyle(SpanStyle(color = palette.punctuation)) { append("=") }
        withStyle(SpanStyle(color = palette.string)) { append("\"" + v + "\"") }
    }
    when {
        !row.expandable -> {
            append(" ")
            withStyle(SpanStyle(color = palette.punctuation)) { append("/>") }
        }
        row.expanded -> {
            withStyle(SpanStyle(color = palette.punctuation)) { append(">") }
        }
        else -> {
            withStyle(SpanStyle(color = palette.punctuation)) { append("> … </") }
            withStyle(SpanStyle(color = palette.keyword, fontWeight = FontWeight.SemiBold)) { append(row.el.tag) }
            withStyle(SpanStyle(color = palette.punctuation)) { append(">") }
            withStyle(SpanStyle(color = muted)) {
                val n = row.el.children.size
                append("  $n ${if (n == 1) "node" else "nodes"}")
            }
        }
    }
}

/**
 * Collapsible XML tree built from the offline XmlPullParser result. Expanded elements render
 * an open row, indented children (elements + coalesced text), and a closing tag row. A compact
 * tool row adds Search / XPath query modes (XmlQuery), collapse-all / expand-all / depth
 * controls, and long-press copy actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun XmlTreeView(
    root: XmlContent.El,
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
    var expanded by remember(root) { mutableStateOf(xmlInitialExpanded(root)) }
    val rows = remember(root, expanded) { buildXmlRows(root) { it in expanded } }
    val rowIndexByPath = remember(rows) { rows.withIndex().associate { (i, r) -> r.path to i } }

    val allRowsLazy = remember(root) { lazy(LazyThreadSafetyMode.NONE) { buildXmlRows(root) { true } } }

    // Element instance -> tree row path, built once per document. XmlQuery hands back the very
    // instances of this tree, so identity lookup maps matches (including //@attr attribute
    // matches, which carry their owning element) onto scrollable rows.
    val elementPathIndex = remember(root, allRowsLazy) {
        lazy(LazyThreadSafetyMode.NONE) {
            val map = IdentityHashMap<XmlContent.El, String>()
            for (row in allRowsLazy.value) {
                if (row is XmlRow.Open) map.putIfAbsent(row.el, row.path)
            }
            map
        }
    }

    // Search mode: literal/regex text search (default) or XPath query mode.
    var pathMode by remember(root) { mutableStateOf(false) }
    var localSearchOpen by remember(root) { mutableStateOf(false) }

    val searchQuery = remember(query, searchRegex) { SearchQueryParser.parse(query, searchRegex) }
    val queryResult = remember(root, query, pathMode) {
        if (pathMode && query.isNotBlank()) XmlQuery.query(root, query) else null
    }
    // Null when rows should not be highlighted: path-query mode, empty query, or broken regex.
    val effectiveQuery = if (pathMode || query.isEmpty() || searchQuery.error != null) null else searchQuery
    val matches: List<String> = remember(root, allRowsLazy, queryResult, elementPathIndex, query, searchRegex, searchQuery, pathMode) {
        if (pathMode) {
            val result = queryResult ?: return@remember emptyList()
            val index = elementPathIndex.value
            result.matches.mapNotNull { index[it.element] }
        } else if (query.isEmpty() || searchQuery.error != null) {
            emptyList()
        } else {
            allRowsLazy.value.asSequence()
                .filter { row -> row !is XmlRow.Close && xmlRowText(row)?.let { searchQuery.matches(it) } == true }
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
            expanded = expanded + xmlAncestors(target)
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
        expanded = expanded + xmlAncestors(target)
        pendingScroll = target
    }

    fun collapseAll() {
        expanded = emptySet()
    }

    fun expandAll() {
        val all = allRowsLazy.value
        expanded = expanded + all.filterIsInstance<XmlRow.Open>().filter { it.expandable }.map { it.path }
    }

    fun expandToDepth(depth: Int) {
        val all = allRowsLazy.value
        expanded = expanded + all.filterIsInstance<XmlRow.Open>()
            .filter { it.expandable && it.depth < depth }
            .map { it.path }
    }

    var longPressRow by remember(root) { mutableStateOf<XmlRow?>(null) }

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
                hint = if (pathMode) "XPath, e.g. //item[@id]" else "Find in XML",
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
            XmlToolChip(
                label = "Search",
                selected = !pathMode,
                page = page,
                onClick = {
                    pathMode = false
                    if (!searchOpen) localSearchOpen = true
                },
            )
            XmlToolChip(
                label = "XPath query",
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
            XmlToolChip(label = "Collapse all", selected = false, page = page, onClick = { collapseAll() })
            XmlToolChip(label = "Expand all", selected = false, page = page, onClick = { expandAll() })
            for (d in 1..5) {
                XmlToolChip(label = d.toString(), selected = false, page = page, onClick = { expandToDepth(d) })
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
                itemsIndexed(rows, key = { _, r -> "xml:${r.path}" }) { index, row ->
                    val annotated: AnnotatedString = remember(row, palette, effectiveQuery, searchBg) {
                        val base = when (row) {
                            is XmlRow.Open -> buildXmlOpenAnnotated(row, palette, page.muted)
                            is XmlRow.TextNode -> AnnotatedString(row.value)
                            is XmlRow.Close -> buildAnnotatedString {
                                withStyle(SpanStyle(color = palette.punctuation)) { append("</") }
                                withStyle(SpanStyle(color = palette.keyword, fontWeight = FontWeight.SemiBold)) { append(row.tag) }
                                withStyle(SpanStyle(color = palette.punctuation)) { append(">") }
                            }
                        }
                        if (effectiveQuery == null || row is XmlRow.Close) base else base.highlightSearch(effectiveQuery, searchBg)
                    }
                    val isCurrent = row.path == currentPath
                    // Saved anchors are raw list indices (banner item included), while `index`
                    // here excludes the banner — compare in the same space.
                    val isAnchor = (index + offset) in highlightAnchors
                    val rowModifier = Modifier
                        .fillMaxWidth()
                        .background(
                            when {
                                isCurrent -> page.accent.copy(alpha = 0.13f)
                                isAnchor -> page.accent.copy(alpha = 0.09f)
                                else -> Color.Transparent
                            },
                        )
                        .then(
                            when (row) {
                                is XmlRow.Open -> Modifier.combinedClickable(
                                    onClick = if (row.expandable) {
                                        {
                                            expanded = if (row.path in expanded) expanded - row.path else expanded + row.path
                                        }
                                    } else ({}),
                                    onLongClick = { longPressRow = row },
                                )
                                is XmlRow.TextNode -> Modifier.combinedClickable(
                                    onClick = {},
                                    onLongClick = { longPressRow = row },
                                )
                                is XmlRow.Close -> Modifier
                            },
                        )
                        .padding(start = (4 + row.depth * 14).dp, end = 12.dp, top = 3.dp, bottom = 3.dp)
                    Row(modifier = rowModifier, verticalAlignment = Alignment.Top) {
                        Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                            if (row is XmlRow.Open && row.expandable) {
                                Icon(
                                    imageVector = if (row.expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                                    contentDescription = if (row.expanded) "Collapse" else "Expand",
                                    tint = page.muted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        when (row) {
                            is XmlRow.TextNode -> Text(
                                text = annotated,
                                color = page.fg.copy(alpha = 0.92f),
                                fontSize = zp.fontSize.sp,
                                lineHeight = (zp.fontSize * zp.lineHeight * 0.92f).sp,
                                fontFamily = zp.font.family,
                                modifier = Modifier.weight(1f),
                            )
                            else -> Text(
                                text = annotated,
                                color = page.fg,
                                fontSize = zp.fontSize.sp,
                                lineHeight = (zp.fontSize * 1.6f).sp,
                                fontFamily = fontFamily,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }

    longPressRow?.let { target ->
        XmlCopyDialog(
            target = target,
            root = root,
            page = page,
            onDismiss = { longPressRow = null },
            onCopy = onCopy,
        )
    }
}

@Composable
private fun XmlToolChip(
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

@Composable
private fun XmlCopyDialog(
    target: XmlRow,
    root: XmlContent.El,
    page: PagePalette,
    onDismiss: () -> Unit,
    onCopy: (String) -> Unit,
) {
    when (target) {
        is XmlRow.Open -> {
            val el = target.el
            val xpath = remember(target, root) { xmlPathForElement(root, el) }
            val attrs = el.attrs
            val directText = remember(el) { xmlDirectText(el) }
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = page.surface,
                title = {
                    Text(
                        text = xpath.take(160) + if (xpath.length > 160) "…" else "",
                        color = page.fg,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        XmlCopyAction(label = "Copy path", page = page) {
                            onCopy(xpath)
                            onDismiss()
                        }
                        XmlCopyAction(label = "Copy element", page = page) {
                            onCopy(xmlSnippet(el))
                            onDismiss()
                        }
                        if (directText.isNotEmpty()) {
                            XmlCopyAction(label = "Copy value", page = page) {
                                onCopy(directText)
                                onDismiss()
                            }
                        }
                        if (attrs.size <= 3) {
                            for ((k, v) in attrs) {
                                XmlCopyAction(label = "Copy @$k", page = page) {
                                    onCopy("$k=\"$v\"")
                                    onDismiss()
                                }
                            }
                        } else if (attrs.isNotEmpty()) {
                            XmlCopyAction(label = "Copy all attributes", page = page) {
                                onCopy(attrs.joinToString("\n") { (k, v) -> "$k=\"$v\"" })
                                onDismiss()
                            }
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
        is XmlRow.TextNode -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = page.surface,
            title = {
                Text(
                    text = "Text node · ${target.path}",
                    color = page.fg,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    XmlCopyAction(label = "Copy value", page = page) {
                        onCopy(target.value)
                        onDismiss()
                    }
                    XmlCopyAction(label = "Copy path", page = page) {
                        onCopy(target.path)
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
        is XmlRow.Close -> Unit
    }
}

@Composable
private fun XmlCopyAction(label: String, page: PagePalette, onClick: () -> Unit) {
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