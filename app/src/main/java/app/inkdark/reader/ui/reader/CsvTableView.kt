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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.engines.csv.CsvData
import app.inkdark.reader.engines.csv.CsvParser
import app.inkdark.reader.engines.csv.CsvTools
import app.inkdark.reader.engines.text.SearchQuery
import app.inkdark.reader.engines.text.SearchQueryParser
import app.inkdark.reader.engines.text.findRanges
import app.inkdark.reader.engines.text.matches
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PagePalette
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val MAX_TABLE_COLS = 80

private fun cellAnnotated(text: String, searchQuery: SearchQuery?, searchBg: Color): AnnotatedString {
    val base = AnnotatedString(text)
    if (searchQuery == null) return base
    val ranges = searchQuery.findRanges(text)
    if (ranges.isEmpty()) return base
    val builder = AnnotatedString.Builder(base)
    val style = SpanStyle(background = searchBg)
    for (r in ranges) {
        val start = r.first.coerceIn(0, text.length)
        val end = (r.last + 1).coerceIn(0, text.length)
        if (end > start) builder.addStyle(style, start, end)
    }
    return builder.toAnnotatedString()
}

private fun fmtStat(v: Double?): String {
    if (v == null) return "–"
    if (v.isNaN() || v.isInfinite()) return v.toString()
    if (v % 1.0 == 0.0 && abs(v) < 9.0e15) return v.toLong().toString()
    return (Math.round(v * 10000.0) / 10000.0).toString()
}

/**
 * CSV/TSV table. A compact toolbar under the info line offers row filtering (all columns or
 * the selected column, literal or regex), column stats, and a freeze-first-column toggle.
 * Tapping a header sorts ascending → descending → cleared (numeric-aware via [CsvTools]).
 * Long-press a cell to copy the cell, row or column; search highlights run over the visible
 * (sorted/filtered) rows.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CsvTableView(
    data: CsvData,
    prefs: ReaderPrefs,
    page: PagePalette,
    listState: LazyListState,
    searchOpen: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
    modifier: Modifier = Modifier,
    fontFamily: FontFamily = FontFamily.SansSerif,
    onCopy: (String) -> Unit = {},
    highlightAnchors: Set<Int> = emptySet(),
    searchRegex: Boolean = false,
    /** Hands the currently visible (filtered + sorted) rows back for CSV export. */
    onExportVisible: ((CsvData) -> Unit)? = null,
    onToggleSearchRegex: () -> Unit = {},
) {
    val hasHeader = data.rows.size > 1

    // Toolbar state.
    var filterText by remember(data) { mutableStateOf("") }
    var filterColOnly by remember(data) { mutableStateOf(false) }
    var filterRegex by remember(data) { mutableStateOf(false) }
    var sortColumn by remember(data) { mutableStateOf<Int?>(null) }
    var sortAsc by remember(data) { mutableStateOf(true) }
    var selectedColumn by remember(data) { mutableIntStateOf(0) }
    var showStats by remember(data) { mutableStateOf(false) }
    var freezeFirst by remember(data) { mutableStateOf(false) }
    var longPressCell by remember(data) { mutableStateOf<Pair<Int, Int>?>(null) }

    val filterRegexInvalid = filterRegex && filterText.isNotEmpty() &&
        runCatching { Regex(filterText) }.isFailure

    val totalCols = remember(data) { data.rows.maxOfOrNull { it.size } ?: 0 }
    val colCount = minOf(totalCols, MAX_TABLE_COLS)

    // Visible data: filter first (header always preserved), then sort.
    val displayData = remember(data, hasHeader, filterText, filterColOnly, filterRegex, selectedColumn, sortColumn, sortAsc) {
        var d = data
        if (filterText.isNotEmpty()) {
            val scope = if (filterColOnly) selectedColumn else null
            d = CsvTools.filter(d, CsvTools.FilterSpec(filterText, scope, filterRegex), hasHeader)
        }
        val col = sortColumn
        if (col != null) {
            d = CsvTools.sort(d, CsvTools.SortSpec(col, sortAsc, numeric = true), hasHeader)
        }
        d
    }

    val headers = if (hasHeader) displayData.rows.firstOrNull() ?: emptyList() else emptyList()
    val body = remember(displayData, hasHeader) {
        if (hasHeader) displayData.rows.drop(1) else displayData.rows
    }
    val shownCols = remember(colCount) { (0 until colCount).toList() }
    val pinned = freezeFirst && colCount >= 1
    val scrollCols = remember(freezeFirst, colCount, shownCols) {
        if (freezeFirst) (1 until colCount).toList() else shownCols
    }

    val searchBg = if (page.isLight) InkColors.EmberDeep.copy(alpha = 0.42f) else InkColors.Ember.copy(alpha = 0.34f)
    val errorColor = if (page.isLight) Color(0xFFB4462A) else InkColors.Danger

    val searchQuery = remember(query, searchRegex) { SearchQueryParser.parse(query, searchRegex) }
    val effectiveQuery = if (query.isEmpty() || searchQuery.error != null) null else searchQuery

    val matches = remember(body, query, searchQuery, colCount) {
        if (query.isEmpty() || searchQuery.error != null) emptyList()
        else body.indices.filter { rIdx ->
            val row = body[rIdx]
            val n = minOf(row.size, colCount)
            var hit = false
            for (c in 0 until n) {
                if (searchQuery.matches(row[c])) {
                    hit = true
                    break
                }
            }
            hit
        }
    }
    var current by remember(matches) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(matches) {
        current = 0
        if (matches.isNotEmpty()) {
            runCatching { listState.scrollToItem(matches[0]) }
        }
    }

    fun jumpTo(index: Int) {
        if (matches.isEmpty()) return
        val next = ((index % matches.size) + matches.size) % matches.size
        current = next
        scope.launch { runCatching { listState.animateScrollToItem(matches[next]) } }
    }

    val currentRow = matches.getOrNull(current) ?: -1
    val hScroll = rememberScrollState()

    fun tapHeader(col: Int) {
        selectedColumn = col
        val cur = sortColumn
        when {
            cur != col -> {
                sortColumn = col
                sortAsc = true
            }
            sortAsc -> sortAsc = false
            else -> sortColumn = null
        }
    }

    fun rowBackground(rIdx: Int): Color = when {
        rIdx == currentRow -> page.accent.copy(alpha = 0.14f)
        rIdx in highlightAnchors -> page.accent.copy(alpha = 0.10f)
        rIdx % 2 == 1 -> page.fg.copy(alpha = 0.03f)
        else -> Color.Transparent
    }

    val statsColumn = selectedColumn.coerceIn(0, maxOf(colCount - 1, 0))
    val stats = remember(displayData, statsColumn, hasHeader, colCount) {
        if (colCount == 0) null else CsvTools.columnStats(displayData, statsColumn, hasHeader)
    }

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
                regex = searchRegex,
                onToggleRegex = onToggleSearchRegex,
                regexError = searchQuery.error,
            )
        }

        ZoomableTextReader(
            prefs = prefs,
            page = page,
            stateKey = data,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { zp ->
            val cellSize = zp.fontSize
            val widths = remember(body, headers, cellSize) {
                List(colCount) { c ->
                    var maxLen = headers.getOrNull(c)?.length ?: 0
                    val sample = body.take(80)
                    for (r in sample) {
                        val len = r.getOrNull(c)?.length ?: 0
                        if (len > maxLen) maxLen = len
                    }
                    (maxLen.coerceIn(4, 38) * cellSize * 0.62f + 24f).coerceIn(74f, 260f).dp
                }
            }
            Column(modifier = Modifier.fillMaxSize()) {
                Text(
                    text = buildString {
                        append("${body.size} ${if (body.size == 1) "row" else "rows"} · $colCount ${if (colCount == 1) "column" else "columns"}")
                        if (totalCols > colCount) append(" (${totalCols - colCount} more hidden)")
                        append(" · delimiter: ${CsvParser.delimiterLabel(data.delimiter)}")
                        if (data.truncated) append(" · truncated at ${CsvParser.MAX_ROWS} rows")
                        if (filterText.isNotEmpty()) append(" · filtered")
                        val sc = sortColumn
                        if (sc != null) append(" · sorted ${if (sortAsc) "asc" else "desc"} col ${sc + 1}")
                    },
                    color = page.muted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp),
                )

                // Table toolbar: filter field, scope chip, regex toggle, stats, freeze toggle.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(page.surface)
                            .border(
                                1.dp,
                                if (filterText.isEmpty()) page.divider else page.accent.copy(alpha = 0.5f),
                                RoundedCornerShape(9.dp),
                            )
                            .padding(start = 9.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicTextField(
                            value = filterText,
                            onValueChange = { filterText = it },
                            singleLine = true,
                            textStyle = TextStyle(color = page.fg, fontSize = 12.sp),
                            cursorBrush = SolidColor(page.accent),
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 7.dp),
                            decorationBox = { inner ->
                                Box {
                                    if (filterText.isEmpty()) {
                                        Text(
                                            text = "Filter rows…",
                                            color = page.muted.copy(alpha = 0.85f),
                                            fontSize = 12.sp,
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                        if (filterText.isNotEmpty()) {
                            Text(
                                text = "×",
                                color = page.muted,
                                fontSize = 14.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { filterText = "" }
                                    .padding(horizontal = 7.dp, vertical = 4.dp),
                            )
                        }
                    }
                    CsvToolChip(
                        label = if (filterColOnly) "Col ${statsColumn + 1}" else "All cols",
                        selected = filterColOnly,
                        page = page,
                        onClick = { filterColOnly = !filterColOnly },
                    )
                    CsvToolChip(
                        label = ".*",
                        selected = filterRegex,
                        error = filterRegexInvalid,
                        page = page,
                        onClick = { filterRegex = !filterRegex },
                    )
                    CsvToolChip(
                        label = "Stats",
                        selected = showStats,
                        page = page,
                        onClick = { showStats = !showStats },
                    )
                    CsvToolChip(
                        label = "Freeze 1st",
                        selected = freezeFirst,
                        page = page,
                        onClick = { freezeFirst = !freezeFirst },
                    )
                    if (onExportVisible != null) {
                        CsvToolChip(
                            label = "Export",
                            selected = false,
                            page = page,
                            onClick = { onExportVisible.invoke(displayData) },
                        )
                    }
                }

                if (showStats && stats != null) {
                    val s = stats
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 6.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(page.surface)
                            .border(1.dp, page.divider, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = buildString {
                                    append("Column ${s.column + 1}")
                                    s.name?.let { append(" · $it") }
                                },
                                color = page.fg,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "×",
                                color = page.muted,
                                fontSize = 14.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { showStats = false }
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                        Text(
                            text = buildString {
                                append("rows ${s.count} · numeric ${s.numericCount} · distinct ${s.distinct}")
                                append("\nblank ${s.blank} · longest ${s.longest}")
                                if (s.numericCount > 0) {
                                    append("\nmin ${fmtStat(s.min)} · max ${fmtStat(s.max)}")
                                    append("\nsum ${fmtStat(s.sum)} · avg ${fmtStat(s.average)}")
                                }
                            },
                            color = page.muted,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }

                if (data.rows.isEmpty()) {
                    Text(
                        text = "This file has no rows.",
                        color = page.muted,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(20.dp),
                    )
                } else {
                    if (hasHeader) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(page.surface),
                        ) {
                            if (pinned) {
                                CsvHeaderCell(
                                    text = headers.getOrNull(0) ?: "",
                                    searchQuery = effectiveQuery,
                                    searchBg = searchBg,
                                    cellSize = cellSize,
                                    fontFamily = fontFamily,
                                    page = page,
                                    sortArrow = if (sortColumn == 0) if (sortAsc) " ↑" else " ↓" else "",
                                    onClick = { tapHeader(0) },
                                    modifier = Modifier.width(widths[0]),
                                )
                            }
                            Row(modifier = Modifier.horizontalScroll(hScroll)) {
                                for (c in scrollCols) {
                                    CsvHeaderCell(
                                        text = headers.getOrNull(c) ?: "",
                                        searchQuery = effectiveQuery,
                                        searchBg = searchBg,
                                        cellSize = cellSize,
                                        fontFamily = fontFamily,
                                        page = page,
                                        sortArrow = if (sortColumn == c) if (sortAsc) " ↑" else " ↓" else "",
                                        onClick = { tapHeader(c) },
                                        modifier = Modifier.width(widths[c]),
                                    )
                                }
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(page.divider))
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(bottom = 112.dp),
                    ) {
                        itemsIndexed(body, key = { idx, _ -> "csv-row-$idx" }) { rIdx, row ->
                            val bg = rowBackground(rIdx)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(bg),
                            ) {
                                if (pinned) {
                                    CsvBodyCell(
                                        text = row.getOrNull(0) ?: "",
                                        searchQuery = effectiveQuery,
                                        searchBg = searchBg,
                                        cellSize = cellSize,
                                        fontFamily = fontFamily,
                                        page = page,
                                        modifier = Modifier
                                            .width(widths[0])
                                            .combinedClickable(
                                                onClick = {},
                                                onLongClick = { longPressCell = rIdx to 0 },
                                            ),
                                    )
                                }
                                Row(modifier = Modifier.horizontalScroll(hScroll)) {
                                    for (c in scrollCols) {
                                        CsvBodyCell(
                                            text = row.getOrNull(c) ?: "",
                                            searchQuery = effectiveQuery,
                                            searchBg = searchBg,
                                            cellSize = cellSize,
                                            fontFamily = fontFamily,
                                            page = page,
                                            modifier = Modifier
                                                .width(widths[c])
                                                .combinedClickable(
                                                    onClick = {},
                                                    onLongClick = { longPressCell = rIdx to c },
                                                ),
                                        )
                                    }
                                }
                            }
                            Box(Modifier.fillMaxWidth().height(1.dp).background(page.divider.copy(alpha = 0.55f)))
                        }
                    }
                }
            }
        }
    }

    longPressCell?.let { (rIdx, cIdx) ->
        val row = body.getOrNull(rIdx)
        if (row != null) {
            CsvCopyDialog(
                cellText = row.getOrNull(cIdx) ?: "",
                rowText = CsvTools.rowToText(row, data.delimiter),
                columnText = CsvTools.columnToText(displayData, cIdx, hasHeader, data.delimiter),
                columnLabel = (headers.getOrNull(cIdx) ?: "Column ${cIdx + 1}").take(24),
                page = page,
                onDismiss = { longPressCell = null },
                onCopy = onCopy,
            )
        }
    }
}

@Composable
private fun CsvToolChip(
    label: String,
    selected: Boolean,
    page: PagePalette,
    onClick: () -> Unit,
    error: Boolean = false,
) {
    Text(
        text = label,
        color = when {
            error -> InkColors.Danger
            selected -> page.accent
            else -> page.muted
        },
        fontSize = 11.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) page.accent.copy(alpha = 0.14f) else Color.Transparent)
            .border(
                1.dp,
                when {
                    error -> InkColors.Danger.copy(alpha = 0.6f)
                    selected -> page.accent.copy(alpha = 0.45f)
                    else -> page.divider
                },
                RoundedCornerShape(7.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CsvHeaderCell(
    text: String,
    searchQuery: SearchQuery?,
    searchBg: Color,
    cellSize: Float,
    fontFamily: FontFamily,
    page: PagePalette,
    sortArrow: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Text(
        text = cellAnnotated(text + sortArrow, searchQuery, searchBg),
        color = page.fg,
        fontSize = (cellSize - 1f).coerceAtLeast(11f).sp,
        lineHeight = (cellSize * 1.35f).sp,
        fontWeight = FontWeight.Bold,
        fontFamily = fontFamily,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    )
}

@Composable
private fun CsvBodyCell(
    text: String,
    searchQuery: SearchQuery?,
    searchBg: Color,
    cellSize: Float,
    fontFamily: FontFamily,
    page: PagePalette,
    modifier: Modifier = Modifier,
) {
    Text(
        text = cellAnnotated(text, searchQuery, searchBg),
        color = if (text.isEmpty()) page.muted.copy(alpha = 0.5f) else page.fg,
        fontSize = cellSize.sp,
        lineHeight = (cellSize * 1.4f).sp,
        fontFamily = fontFamily,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

@Composable
private fun CsvCopyDialog(
    cellText: String,
    rowText: String,
    columnText: String,
    columnLabel: String,
    page: PagePalette,
    onDismiss: () -> Unit,
    onCopy: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = page.surface,
        title = {
            Text(
                text = cellText.take(80).ifEmpty { "(empty cell)" },
                color = page.fg,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                CsvCopyAction(label = "Copy cell", page = page) {
                    onCopy(cellText)
                    onDismiss()
                }
                CsvCopyAction(label = "Copy row", page = page) {
                    onCopy(rowText)
                    onDismiss()
                }
                CsvCopyAction(label = "Copy column ($columnLabel)", page = page) {
                    onCopy(columnText)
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
private fun CsvCopyAction(label: String, page: PagePalette, onClick: () -> Unit) {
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