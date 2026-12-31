package app.inkdark.reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.engines.csv.CsvData
import app.inkdark.reader.engines.csv.CsvParser
import app.inkdark.reader.engines.text.highlightQuery
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PagePalette
import app.inkdark.reader.ui.theme.family
import kotlinx.coroutines.launch

private const val MAX_TABLE_COLS = 80

private fun cellAnnotated(text: String, query: String, searchBg: Color): AnnotatedString {
    val base = AnnotatedString(text)
    return if (query.isEmpty()) base else base.highlightQuery(query, searchBg, null)
}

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
) {
    val hasHeader = data.rows.size > 1
    val headers = if (hasHeader) data.rows.first() else emptyList()
    val body = remember(data) { if (hasHeader) data.rows.drop(1) else data.rows }
    val totalCols = remember(data) { maxOf(headers.size, body.maxOfOrNull { it.size } ?: 0) }
    val colCount = minOf(totalCols, MAX_TABLE_COLS)
    val shownCols = remember(colCount) { (0 until colCount).toList() }

    val searchBg = if (page.isLight) InkColors.EmberDeep.copy(alpha = 0.42f) else InkColors.Ember.copy(alpha = 0.34f)

    val matches = remember(body, query, colCount) {
        if (query.isEmpty()) emptyList()
        else body.indices.filter { rIdx ->
            val row = body[rIdx]
            val n = minOf(row.size, colCount)
            var hit = false
            for (c in 0 until n) {
                if (row[c].contains(query, ignoreCase = true)) {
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
            stateKey = data,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { zp ->
            val cellSize = zp.fontSize
            val widths = remember(data, cellSize) {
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
                    },
                    color = page.muted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                )

                if (data.rows.isEmpty()) {
                    Text(
                        text = "This file has no rows.",
                        color = page.muted,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(20.dp),
                    )
                } else {
                    if (hasHeader) {
                        Box(modifier = Modifier.fillMaxWidth().background(page.surface)) {
                            Row(modifier = Modifier.horizontalScroll(hScroll)) {
                                for (c in shownCols) {
                                    val text = headers.getOrNull(c) ?: ""
                                    Text(
                                        text = cellAnnotated(text, query, searchBg),
                                        color = page.fg,
                                        fontSize = (cellSize - 1f).coerceAtLeast(11f).sp,
                                        lineHeight = (cellSize * 1.35f).sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = zp.font.family,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.width(widths[c]).padding(horizontal = 10.dp, vertical = 9.dp),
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
                            val isCurrent = rIdx == currentRow
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        when {
                                            isCurrent -> page.accent.copy(alpha = 0.14f)
                                            rIdx % 2 == 1 -> page.fg.copy(alpha = 0.03f)
                                            else -> Color.Transparent
                                        },
                                    )
                                    .horizontalScroll(hScroll),
                            ) {
                                for (c in shownCols) {
                                    val text = row.getOrNull(c) ?: ""
                                    Text(
                                        text = cellAnnotated(text, query, searchBg),
                                        color = if (text.isEmpty()) page.muted.copy(alpha = 0.5f) else page.fg,
                                        fontSize = cellSize.sp,
                                        lineHeight = (cellSize * 1.4f).sp,
                                        fontFamily = zp.font.family,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.width(widths[c]).padding(horizontal = 10.dp, vertical = 8.dp),
                                    )
                                }
                            }
                            Box(Modifier.fillMaxWidth().height(1.dp).background(page.divider.copy(alpha = 0.55f)))
                        }
                    }
                }
            }
        }
    }
}
