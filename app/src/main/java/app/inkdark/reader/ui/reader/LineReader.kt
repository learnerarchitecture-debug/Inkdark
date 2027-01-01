package app.inkdark.reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.core.FormatGroup
import app.inkdark.reader.core.ReaderFont
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.engines.code.CodeHighlighter
import app.inkdark.reader.engines.code.CodeLanguage
import app.inkdark.reader.engines.log.LogTools
import app.inkdark.reader.engines.text.SearchQuery
import app.inkdark.reader.engines.text.SearchQueryParser
import app.inkdark.reader.engines.text.findLineMatches
import app.inkdark.reader.engines.text.findRanges
import app.inkdark.reader.engines.text.highlightQuery
import app.inkdark.reader.engines.text.matches
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PagePalette
import app.inkdark.reader.ui.theme.family
import app.inkdark.reader.ui.theme.syntaxPaletteFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun AnnotatedString.highlightSearch(
    search: app.inkdark.reader.engines.text.SearchQuery,
    bg: Color,
): AnnotatedString {
    if (search.error != null) return this
    val ranges = search.findRanges(text)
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

private fun logLineColor(line: String, page: PagePalette): Color {
    if (line.isBlank()) return page.fg
    val head = line.take(240).uppercase()
    return when {
        head.contains("FATAL") || head.contains("ERROR") || head.contains("SEVERE") ||
            head.contains(" E/") || head.startsWith("E/") || head.contains("[E]") ||
            head.contains("EXCEPTION") -> if (page.isLight) Color(0xFFB42318) else Color(0xFFFF8080)
        head.contains("WARN") || head.contains(" W/") || head.startsWith("W/") || head.contains("[W]") ->
            if (page.isLight) Color(0xFF9A5B00) else InkColors.Ember
        head.contains("INFO") || head.contains(" I/") || head.startsWith("I/") || head.contains("[I]") ->
            if (page.isLight) Color(0xFF1D4ED8) else InkColors.InkBlueSoft
        head.contains("DEBUG") || head.contains("TRACE") || head.contains(" D/") || head.startsWith("D/") || head.contains("[D]") ->
            page.muted
        else -> page.fg
    }
}

/**
 * Shared line-based reader used for plain text, logs, code, raw source (JSON/XML/HTML/CSV)
 * and Markdown source. Supports wrap on/off (horizontal scroll), line numbers, log-level
 * tinting, syntax highlighting and in-document search.
 */
@Composable
fun LineReader(
    lines: List<String>,
    group: FormatGroup,
    lang: CodeLanguage?,
    prefs: ReaderPrefs,
    page: PagePalette,
    listState: LazyListState,
    searchOpen: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    fontFamily: androidx.compose.ui.text.font.FontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
    highlightAnchors: Set<Int> = emptySet(),
    searchRegex: Boolean = false,
    onToggleSearchRegex: () -> Unit = {},
    logLevelFilter: Set<String>? = null,
    onLineLongPress: ((Int, String) -> Unit)? = null,
    enableSelection: Boolean = false,
) {
    val palette = remember(page.isLight) { syntaxPaletteFor(page) }
    val toHighlight = if (lang != null) lang else null

    val highlighted by produceState<List<AnnotatedString>?>(
        initialValue = null,
        lines, toHighlight, palette,
    ) {
        value = if (toHighlight == null) {
            null
        } else {
            withContext(Dispatchers.Default) {
                runCatching { CodeHighlighter.highlight(lines, toHighlight, palette, maxLines = 5000) }.getOrNull()
            }
        }
    }

    val offset = if (header != null) 1 else 0
    val displayLines = remember(lines, logLevelFilter) {
        if (logLevelFilter == null || logLevelFilter.isEmpty()) {
            lines
        } else {
            lines.filterIndexed { _, line ->
                line.isBlank() || LogTools.levelOf(line) in logLevelFilter
            }
        }
    }
    // When a log-level filter hides lines, list positions no longer match raw line numbers.
    // This parallel list maps visible index -> raw line index so bookmarks, notes and
    // highlights keep pointing at the same line with or without the filter. Null = no filter.
    val rawIndexes: List<Int>? = remember(lines, logLevelFilter) {
        if (logLevelFilter == null || logLevelFilter.isEmpty()) {
            null
        } else {
            lines.mapIndexedNotNull { i, line ->
                if (line.isBlank() || LogTools.levelOf(line) in logLevelFilter) i else null
            }
        }
    }
    val search = remember(query, searchRegex) { SearchQueryParser.parse(query, searchRegex) }
    val matches = remember(displayLines, search) {
        if (query.isEmpty() || search.error != null) emptyList()
        else search.findLineMatches(displayLines, max = 5000)
    }
    var current by remember(matches) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val currentLine = matches.getOrNull(current) ?: -1

    LaunchedEffect(matches) {
        current = 0
        if (matches.isNotEmpty()) {
            runCatching { listState.scrollToItem(matches[0] + offset) }
        }
    }

    fun jumpTo(index: Int) {
        if (matches.isEmpty()) return
        val next = ((index % matches.size) + matches.size) % matches.size
        current = next
        scope.launch { runCatching { listState.animateScrollToItem(matches[next] + offset) } }
    }

    val searchBg = if (page.isLight) InkColors.EmberDeep.copy(alpha = 0.42f) else InkColors.Ember.copy(alpha = 0.34f)

    val configuration = LocalConfiguration.current
    val maxLen = remember(displayLines) { displayLines.maxOfOrNull { it.length } ?: 0 }
    val logColorsEnabled = group == FormatGroup.LOG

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
                onToggleRegex = if (group == FormatGroup.LOG || group == FormatGroup.CODE || group == FormatGroup.TEXT) {
                    onToggleSearchRegex
                } else null,
                regexError = search.error,
            )
        }

        ZoomableTextReader(
            prefs = prefs,
            page = page,
            stateKey = lines,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { zp ->
            val contentWidth = remember(maxLen, zp.fontSize, zp.lineNumbers, configuration.screenWidthDp) {
                val charDp = zp.fontSize * 0.64f
                val gutter = if (zp.lineNumbers) 46f else 0f
                val needed = (maxLen.coerceAtMost(1400) * charDp + gutter + 40f).dp
                maxOf(configuration.screenWidthDp.dp, needed)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (zp.focusRuler) Modifier.focusRuler(page) else Modifier),
            ) {
                val listModifier = if (zp.wordWrap) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier.fillMaxHeight().width(contentWidth)
                }
                val containerModifier = if (zp.wordWrap) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier.fillMaxSize().horizontalScroll(rememberScrollState())
                }
                val listContent: @Composable () -> Unit = {
                    LazyColumn(
                        state = listState,
                        modifier = listModifier,
                        contentPadding = PaddingValues(top = 6.dp, bottom = 110.dp),
                    ) {
                        if (header != null) {
                            item(key = "reader-header") { header() }
                        }
                        items(
                            count = displayLines.size,
                            key = { idx -> "line-$idx" },
                        ) { idx ->
                            val raw = displayLines[idx]
                            val display = if (raw.isEmpty()) " " else raw
                            val annotated: AnnotatedString = remember(idx, raw, highlighted, search, query, searchBg, logColorsEnabled, page.fg, page.isLight) {
                                val base = highlighted?.getOrNull(idx)?.let { hl ->
                                    if (query.isEmpty() || search.error != null) hl else hl.highlightSearch(search, searchBg)
                                } ?: run {
                                    val styled = if (logColorsEnabled) {
                                        AnnotatedString(raw, SpanStyle(color = logLineColor(raw, page)))
                                    } else {
                                        AnnotatedString(raw)
                                    }
                                    if (query.isEmpty() || search.error != null) styled else styled.highlightSearch(search, searchBg)
                                }
                                base
                            }
                            val lineHeight = (zp.fontSize * zp.lineHeight).sp
                            // Anchors are raw list indices (header included, filter-independent);
                            // translate this row's visible index into that space before comparing.
                            val rawLine = rawIndexes?.getOrNull(idx) ?: idx
                            val isHighlight = (rawLine + offset) in highlightAnchors
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        when {
                                            idx == currentLine -> page.accent.copy(alpha = 0.10f)
                                            isHighlight -> page.accent.copy(alpha = 0.16f)
                                            else -> Color.Transparent
                                        },
                                    )
                                    .then(
                                        if (onLineLongPress != null) {
                                            Modifier.pointerInput(idx, raw) {
                                                // Report the RAW line index (not the visible one)
                                                // so a filtered view can't save a shifted anchor.
                                                detectTapGestures(onLongPress = { onLineLongPress(rawLine, raw) })
                                            }
                                        } else Modifier,
                                    )
                                    .padding(horizontal = 16.dp, vertical = 1.dp),
                            ) {
                                if (zp.lineNumbers) {
                                    Text(
                                        text = (idx + 1).toString(),
                                        color = page.muted.copy(alpha = 0.55f),
                                        fontSize = (zp.fontSize - 2.5f).coerceAtLeast(9f).sp,
                                        lineHeight = lineHeight,
                                        fontFamily = FontFamily.Monospace,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        modifier = Modifier.width(36.dp).padding(end = 9.dp),
                                    )
                                }
                                Text(
                                    text = annotated,
                                    color = page.fg,
                                    fontSize = zp.fontSize.sp,
                                    lineHeight = lineHeight,
                                    fontFamily = fontFamily,
                                    fontWeight = if (logColorsEnabled) FontWeight.Medium else FontWeight.Normal,
                                    softWrap = zp.wordWrap,
                                    maxLines = if (zp.wordWrap) Int.MAX_VALUE else 1,
                                    overflow = TextOverflow.Clip,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
                if (enableSelection) {
                    SelectionContainer {
                        Box(modifier = containerModifier) { listContent() }
                    }
                } else {
                    Box(modifier = containerModifier) { listContent() }
                }
            }
        }
    }
}
