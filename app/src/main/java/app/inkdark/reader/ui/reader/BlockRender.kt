package app.inkdark.reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.engines.code.CodeHighlighter
import app.inkdark.reader.engines.code.CodeLanguage
import app.inkdark.reader.engines.code.CodeLanguages
import app.inkdark.reader.engines.markdown.MdBlock
import app.inkdark.reader.engines.markdown.blocksSearchTexts
import app.inkdark.reader.engines.markdown.inlineMarkdown
import app.inkdark.reader.engines.text.SearchQuery
import app.inkdark.reader.engines.text.SearchQueryParser
import app.inkdark.reader.engines.text.findRanges
import app.inkdark.reader.engines.text.highlightQuery
import app.inkdark.reader.engines.text.matches
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PagePalette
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

internal fun resolveFenceLanguage(info: String?): CodeLanguage? {
    if (info.isNullOrBlank()) return null
    val raw = info.trim().lowercase().substringBefore(' ').substringBefore('{').trim()
    if (raw.isEmpty()) return null
    CodeLanguages.byName[info.trim()]?.let { return it }
    CodeLanguages.byExt[raw]?.let { return it }
    val alias = when (raw) {
        "c++", "cxx", "cc" -> "C++"
        "c#", "csharp" -> "C#"
        "golang" -> "Go"
        "rs" -> "Rust"
        "rb" -> "Ruby"
        "kt", "kts" -> "Kotlin"
        "py", "python3" -> "Python"
        "js", "node" -> "JavaScript"
        "ts" -> "TypeScript"
        "sh", "bash", "zsh", "shell", "console" -> "Shell"
        "ps1", "powershell", "pwsh" -> "PowerShell"
        "yml" -> "YAML"
        "toml" -> "TOML"
        "json", "jsonc", "json5" -> "JSON"
        "html", "htm", "xml", "svg" -> "HTML"
        "sql" -> "SQL"
        "css", "scss" -> "CSS"
        "dockerfile", "docker" -> "Dockerfile"
        "makefile", "make" -> "Makefile"
        "bat", "batch", "cmd" -> "Batch"
        "groovy", "gradle" -> "Groovy"
        "scala" -> "Scala"
        "elixir" -> "Elixir"
        "erlang" -> "Erlang"
        "haskell" -> "Haskell"
        "zig" -> "Zig"
        "lua" -> "Lua"
        "swift" -> "Swift"
        "dart" -> "Dart"
        "php" -> "PHP"
        "java" -> "Java"
        "go" -> "Go"
        "rust" -> "Rust"
        "ruby" -> "Ruby"
        "kotlin" -> "Kotlin"
        "swiftui" -> "Swift"
        "r" -> "R"
        "c" -> "C"
        "cpp" -> "C++"
        "cs" -> "C#"
        "hs" -> "Haskell"
        "ex", "exs" -> "Elixir"
        "erl" -> "Erlang"
        else -> null
    } ?: return null
    return CodeLanguages.byName[alias]
}

@Composable
fun BlocksReader(
    blocks: List<MdBlock>,
    prefs: ReaderPrefs,
    page: PagePalette,
    listState: LazyListState,
    searchOpen: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
    onCopyText: (String) -> Unit,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    fontFamily: androidx.compose.ui.text.font.FontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
    highlightAnchors: Set<Int> = emptySet(),
    searchRegex: Boolean = false,
    onToggleSearchRegex: () -> Unit = {},
) {
    val offset = if (header != null) 1 else 0
    val searchTexts = remember(blocks) { blocksSearchTexts(blocks) }
    val search = remember(query, searchRegex) {
        app.inkdark.reader.engines.text.SearchQueryParser.parse(query, searchRegex)
    }
    val matches = remember(searchTexts, search, query) {
        if (query.isEmpty() || search.error != null) emptyList()
        else searchTexts.mapIndexedNotNull { idx, text ->
            if (search.matches(text)) idx else null
        }
    }
    var current by remember(matches) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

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
                regexError = search.error,
            )
        }
        ZoomableTextReader(
            prefs = prefs,
            page = page,
            stateKey = blocks,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { zp ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (zp.focusRuler) Modifier.focusRuler(page) else Modifier),
            ) {
                SelectionContainer {
                    CompositionLocalProvider(LocalTextStyle provides TextStyle(fontFamily = fontFamily)) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 120.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (header != null) {
                            item(key = "reader-header") { header() }
                        }
                        itemsIndexed(
                            items = blocks,
                            key = { idx, _ -> "block-$idx" },
                        ) { idx, block ->
                            BlockView(
                                block = block,
                                prefs = zp,
                                page = page,
                                query = query,
                                search = search,
                                searchBg = searchBg,
                                isHighlight = idx in highlightAnchors,
                                onCopyText = onCopyText,
                            )
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun BlockView(
    block: MdBlock,
    prefs: ReaderPrefs,
    page: PagePalette,
    query: String,
    search: app.inkdark.reader.engines.text.SearchQuery,
    searchBg: Color,
    isHighlight: Boolean,
    onCopyText: (String) -> Unit,
) {
    val base = prefs.fontSize
    val lineHeight = prefs.lineHeight
    val codeText = if (page.isLight) Color(0xFF9A3412) else InkColors.Ember
    val codeBg = page.surface

    when (block) {
        is MdBlock.Heading -> {
            val scale = when (block.level) {
                1 -> 1.55f
                2 -> 1.36f
                3 -> 1.22f
                4 -> 1.1f
                5 -> 1.03f
                else -> 0.96f
            }
            val size = (base * scale).coerceIn(base + 1f, 40f)
            val annotated = remember(block.text, query, search, page.fg, page.isLight, base) {
                inlineMarkdown(block.text, page.fg, page.accent, codeText, codeBg)
                    .highlightSearch(search, searchBg)
            }
            Column(modifier = Modifier.fillMaxWidth().padding(top = if (block.level <= 2) 12.dp else 8.dp, bottom = 2.dp)) {
                Text(
                    text = annotated,
                    color = page.fg,
                    fontSize = size.sp,
                    lineHeight = (size * 1.28f).sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = if (block.level <= 2) (-0.3).sp else 0.sp,
                )
                if (block.level == 1) {
                    Box(
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .fillMaxWidth()
                            .height(1.5.dp)
                            .background(
                                Brush.horizontalGradient(listOf(page.accent.copy(alpha = 0.85f), page.accent.copy(alpha = 0f))),
                            ),
                    )
                }
            }
        }

        is MdBlock.Paragraph -> {
            val annotated = remember(block.text, query, search, page.fg, page.isLight) {
                inlineMarkdown(block.text, page.fg, page.accent, codeText, codeBg)
                    .highlightSearch(search, searchBg)
            }
            Text(
                text = annotated,
                color = page.fg,
                fontSize = base.sp,
                lineHeight = (base * lineHeight).sp,
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
            )
        }

        is MdBlock.CodeBlock -> CodeBlockCard(
            lang = block.lang,
            code = block.code,
            page = page,
            prefs = prefs,
            query = query,
            search = search,
            searchBg = searchBg,
            onCopyText = onCopyText,
        )

        is MdBlock.ListBlock -> {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                block.items.forEachIndexed { i, item ->
                    val annotated = inlineMarkdown(item, page.fg, page.accent, codeText, codeBg).highlightSearch(search, searchBg)
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (block.ordered) "${block.start + i}." else "•",
                            color = page.accent,
                            fontSize = base.sp,
                            lineHeight = (base * lineHeight).sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(30.dp).padding(end = 8.dp),
                        )
                        Text(
                            text = annotated,
                            color = page.fg,
                            fontSize = base.sp,
                            lineHeight = (base * lineHeight).sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        is MdBlock.TaskList -> {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                block.items.forEach { (done, text) ->
                    val color = if (done) page.muted else page.fg
                    val annotated = inlineMarkdown(text, color, page.accent, codeText, codeBg).highlightSearch(search, searchBg)
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Box(
                            modifier = Modifier
                                .padding(top = (base * 0.22f).dp, end = 10.dp)
                                .size(17.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (done) page.accent else Color.Transparent)
                                .border(1.5.dp, if (done) page.accent else page.muted, RoundedCornerShape(5.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (done) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }
                        Text(
                            text = annotated,
                            color = color,
                            fontSize = base.sp,
                            lineHeight = (base * lineHeight).sp,
                            textDecoration = if (done) TextDecoration.LineThrough else null,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        is MdBlock.Quote -> {
            val annotated = remember(block.text, query, search, page.muted, page.isLight) {
                inlineMarkdown(block.text, page.muted, page.accent, codeText, codeBg)
                    .highlightSearch(search, searchBg)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .height(IntrinsicSize.Min),
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.dp))
                        .background(page.accent.copy(alpha = 0.85f)),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = annotated,
                    color = page.muted,
                    fontSize = base.sp,
                    lineHeight = (base * lineHeight).sp,
                    fontStyle = FontStyle.Italic,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        is MdBlock.Table -> MdTableView(block.headers, block.rows, prefs, page, query, search, searchBg, codeText, codeBg)

        MdBlock.Rule -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
                    .height(1.dp)
                    .background(page.divider),
            )
        }
    }
}

@Composable
private fun CodeBlockCard(
    lang: String?,
    code: String,
    page: PagePalette,
    prefs: ReaderPrefs,
    query: String,
    search: app.inkdark.reader.engines.text.SearchQuery,
    searchBg: Color,
    onCopyText: (String) -> Unit,
) {
    val palette = remember(page.isLight) { syntaxPaletteFor(page) }
    val language = remember(lang) { resolveFenceLanguage(lang) }
    val codeSize = (prefs.fontSize - 2f).coerceAtLeast(11f)
    val highlighted by produceState<AnnotatedString?>(
        initialValue = null,
        code, language, palette,
    ) {
        value = if (language == null) {
            null
        } else {
            withContext(Dispatchers.Default) {
                runCatching {
                    val hl = CodeHighlighter.highlight(code.split('\n'), language, palette, maxLines = 3000)
                    buildAnnotatedString {
                        hl.forEachIndexed { i, line ->
                            if (i > 0) append('\n')
                            append(line)
                        }
                    }
                }.getOrNull()
            }
        }
    }
    val shown = remember(highlighted, code, query, search, searchBg) {
        val base = highlighted ?: AnnotatedString(code)
        if (query.isEmpty()) base else base.highlightSearch(search, searchBg)
    }
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(shape)
            .background(page.surface)
            .border(1.dp, page.divider, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(page.fg.copy(alpha = 0.04f))
                .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = (language?.name ?: lang?.takeIf { it.isNotBlank() } ?: "code").uppercase(),
                color = page.muted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onCopyText(code) }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    tint = page.accent,
                    modifier = Modifier.size(13.dp),
                )
                Text("Copy", color = page.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            Text(
                text = shown,
                color = page.fg,
                fontSize = codeSize.sp,
                lineHeight = (codeSize * 1.5f).sp,
                fontFamily = FontFamily.Monospace,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun MdTableView(
    headers: List<String>,
    rows: List<List<String>>,
    prefs: ReaderPrefs,
    page: PagePalette,
    query: String,
    search: app.inkdark.reader.engines.text.SearchQuery,
    searchBg: Color,
    codeText: Color,
    codeBg: Color,
) {
    val colCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0)
    if (colCount == 0) return
    val cellSize = (prefs.fontSize - 2f).coerceAtLeast(11.5f)
    val widths = remember(headers, rows, prefs.fontSize) {
        List(colCount) { c ->
            var maxChars = headers.getOrNull(c)?.length ?: 0
            val sample = rows.take(60)
            for (r in sample) {
                val len = r.getOrNull(c)?.length ?: 0
                if (len > maxChars) maxChars = len
            }
            (maxChars.coerceIn(5, 32) * prefs.fontSize * 0.64f + 26f).coerceIn(88f, 250f).dp
        }
    }
    val shape = RoundedCornerShape(12.dp)
    val totalWidth = widths.fold(0.dp) { acc, w -> acc + w }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(shape)
            .border(1.dp, page.divider, shape)
            .horizontalScroll(rememberScrollState()),
    ) {
        Column {
            Row(modifier = Modifier.width(totalWidth).background(page.surface)) {
                for (c in 0 until colCount) {
                    val text = headers.getOrNull(c) ?: ""
                    val annotated = remember(text, query, search, page.fg, page.isLight) {
                        inlineMarkdown(text, page.fg, page.accent, codeText, codeBg).highlightSearch(search, searchBg)
                    }
                    Text(
                        text = annotated,
                        color = page.fg,
                        fontSize = cellSize.sp,
                        lineHeight = (cellSize * 1.4f).sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(widths[c]).padding(horizontal = 10.dp, vertical = 9.dp),
                    )
                }
            }
            Box(Modifier.width(totalWidth).height(1.dp).background(page.divider))
            rows.forEachIndexed { rIdx, row ->
                Row(
                    modifier = Modifier
                        .width(totalWidth)
                        .background(
                            if (rIdx % 2 == 1) page.fg.copy(alpha = 0.035f) else Color.Transparent,
                        ),
                ) {
                    for (c in 0 until colCount) {
                        val text = row.getOrNull(c) ?: ""
                        val annotated = remember(text, query, search, page.fg, page.isLight) {
                            inlineMarkdown(text, page.fg, page.accent, codeText, codeBg).highlightSearch(search, searchBg)
                        }
                        Text(
                            text = annotated,
                            color = page.fg,
                            fontSize = cellSize.sp,
                            lineHeight = (cellSize * 1.42f).sp,
                            modifier = Modifier.width(widths[c]).padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
                if (rIdx < rows.lastIndex) {
                    Box(Modifier.width(totalWidth).height(1.dp).background(page.divider.copy(alpha = 0.7f)))
                }
            }
        }
    }
}

/** Badge-safe default span style for inline headings etc. */
internal val InlineBoldSpan = SpanStyle(fontWeight = FontWeight.Bold)
