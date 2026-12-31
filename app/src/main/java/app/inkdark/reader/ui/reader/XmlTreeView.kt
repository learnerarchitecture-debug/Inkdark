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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.engines.code.SyntaxPalette
import app.inkdark.reader.engines.text.highlightQuery
import app.inkdark.reader.engines.xml.XmlContent
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PagePalette
import app.inkdark.reader.ui.theme.family
import app.inkdark.reader.ui.theme.syntaxPaletteFor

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
 * an open row, indented children (elements + coalesced text), and a closing tag row.
 */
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
) {
    val offset = if (banner != null) 1 else 0
    var expanded by remember(root) { mutableStateOf(xmlInitialExpanded(root)) }
    val rows = remember(root, expanded) { buildXmlRows(root) { it in expanded } }
    val rowIndexByPath = remember(rows) { rows.withIndex().associate { (i, r) -> r.path to i } }

    val allRowsLazy = remember(root) { lazy(LazyThreadSafetyMode.NONE) { buildXmlRows(root) { true } } }
    val matches = remember(root, query) {
        if (query.isEmpty()) emptyList()
        else allRowsLazy.value.asSequence()
            .filter { row -> row !is XmlRow.Close && xmlRowText(row)?.contains(query, ignoreCase = true) == true }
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
                itemsIndexed(rows, key = { _, r -> "xml:${r.path}" }) { _, row ->
                    val annotated: AnnotatedString = remember(row, palette, query, searchBg) {
                        val base = when (row) {
                            is XmlRow.Open -> buildXmlOpenAnnotated(row, palette, page.muted)
                            is XmlRow.TextNode -> AnnotatedString(row.value)
                            is XmlRow.Close -> buildAnnotatedString {
                                withStyle(SpanStyle(color = palette.punctuation)) { append("</") }
                                withStyle(SpanStyle(color = palette.keyword, fontWeight = FontWeight.SemiBold)) { append(row.tag) }
                                withStyle(SpanStyle(color = palette.punctuation)) { append(">") }
                            }
                        }
                        if (query.isEmpty() || row is XmlRow.Close) base else base.highlightQuery(query, searchBg, null)
                    }
                    val isCurrent = row.path == currentPath
                    val rowModifier = Modifier
                        .fillMaxWidth()
                        .background(if (isCurrent) page.accent.copy(alpha = 0.13f) else Color.Transparent)
                        .then(
                            if (row is XmlRow.Open && row.expandable) {
                                Modifier.clickable {
                                    expanded = if (row.path in expanded) expanded - row.path else expanded + row.path
                                }
                            } else Modifier,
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
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}
