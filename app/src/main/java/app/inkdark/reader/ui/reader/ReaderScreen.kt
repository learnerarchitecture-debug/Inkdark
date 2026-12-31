package app.inkdark.reader.ui.reader

import android.graphics.Bitmap
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.inkdark.reader.InkDarkApp
import app.inkdark.reader.automation.AutoProfiles
import app.inkdark.reader.core.DocFormat
import app.inkdark.reader.core.DocumentLoader
import app.inkdark.reader.core.FormatGroup
import app.inkdark.reader.core.Formats
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.core.TextDecode
import app.inkdark.reader.core.relativeTime
import app.inkdark.reader.data.Bookmark
import app.inkdark.reader.engines.archive.ArchiveEntry
import app.inkdark.reader.engines.archive.ArchiveListing
import app.inkdark.reader.engines.archive.ArchiveReader
import app.inkdark.reader.engines.csv.CsvData
import app.inkdark.reader.engines.csv.CsvParser
import app.inkdark.reader.engines.docs.DocumentExtractor
import app.inkdark.reader.engines.docs.ExtractionException
import app.inkdark.reader.engines.docs.FormatSniffer
import app.inkdark.reader.engines.docs.PdfTextExtractor
import app.inkdark.reader.engines.html.HtmlArticle
import app.inkdark.reader.engines.html.HtmlExtractor
import app.inkdark.reader.engines.json.JsonDoc
import app.inkdark.reader.engines.json.JsonNode
import app.inkdark.reader.engines.json.loadJsonDocument
import app.inkdark.reader.engines.markdown.MdBlock
import app.inkdark.reader.engines.markdown.MdParser
import app.inkdark.reader.engines.markdown.blocksSearchTexts
import app.inkdark.reader.engines.xml.XmlParser
import app.inkdark.reader.engines.xml.XmlResult
import app.inkdark.reader.security.ClipboardGuard
import app.inkdark.reader.security.findActivity
import app.inkdark.reader.tts.ReaderTts
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PageThemes
import app.inkdark.reader.ui.theme.PagePalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val BINARY_MAX_BYTES = 32 * 1024 * 1024
private const val ARCHIVE_PREVIEW_CHAR_CAP = 600_000

private sealed interface LoadState {
    data object Loading : LoadState
    data class Error(val message: String) : LoadState
    data object Binary : LoadState
    data class Ready(
        val text: String,
        val lines: List<String>,
        val encoding: String,
        val truncated: Boolean,
        val format: DocFormat,
        val mdBlocks: List<MdBlock>?,
        val article: HtmlArticle?,
        val jsonDoc: JsonDoc?,
        val xmlResult: XmlResult?,
        val csv: CsvData?,
        val pdf: PdfRenderSession? = null,
        val pdfPageTexts: List<String> = emptyList(),
    ) : LoadState
    data class Image(
        val bitmap: Bitmap,
        val width: Int,
        val height: Int,
        val format: DocFormat,
    ) : LoadState
    data class Archive(
        val listing: ArchiveListing,
        val format: DocFormat,
        val bytes: ByteArray,
    ) : LoadState
}

private enum class ViewMode { LINES, BLOCKS, JSON_TREE, XML_TREE, CSV_TABLE, HTML_ORIGINAL, PDF_PAGES }

private fun bookmarkLabelFor(mode: ViewMode?, index: Int, headerOffset: Int): String = when (mode) {
    ViewMode.BLOCKS -> "Block ${index + 1}"
    ViewMode.JSON_TREE, ViewMode.XML_TREE -> "Item ${index + 1}"
    ViewMode.CSV_TABLE -> "Row ${index + 1}"
    ViewMode.HTML_ORIGINAL -> "Top of page"
    ViewMode.PDF_PAGES -> "Page ${index + 1}"
    else -> "Line ${(index - headerOffset + 1).coerceAtLeast(1)}"
}

@Composable
private fun JsonErrorHeader(err: JsonDoc.Invalid, page: PagePalette) {
    Box(modifier = Modifier.padding(vertical = 4.dp)) {
        JsonErrorCard(err, page)
    }
}

@Composable
private fun XmlErrorHeader(err: app.inkdark.reader.engines.xml.XmlParseError, page: PagePalette) {
    Box(modifier = Modifier.padding(vertical = 4.dp)) {
        XmlErrorCard(err, page)
    }
}

@Composable
private fun TreeInfoBanner(text: String, page: PagePalette) {
    Text(
        text = text,
        color = page.muted,
        fontSize = 11.sp,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    target: ReaderTarget,
    onClose: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = context.applicationContext as InkDarkApp
    val library = app.library
    val appSettings by app.prefs.settings.collectAsState()
    val entries by library.entries.collectAsState()
    val liveEntry = if (!target.incognito && !target.ephemeral) {
        entries.firstOrNull { it.uri == target.uri }
    } else null
    val persist = !target.incognito && !target.ephemeral

    val format = remember(target.name, target.mime) { Formats.resolve(target.name, target.mime) }
    val baseline = remember(format) { AutoProfiles.baseline(format, app.prefs.settings.value) }

    var prefs by remember {
        mutableStateOf(
            if (persist) library.get(target.uri)?.settings ?: baseline else baseline,
        )
    }
    val prefsState = rememberUpdatedState(prefs)
    val page = PageThemes.byId(prefs.pageTheme)

    // ---------- Load & decode ----------
    var retryNonce by rememberSaveable { mutableIntStateOf(0) }
    var loadState by remember { mutableStateOf<LoadState>(LoadState.Loading) }
    var zoomPage by remember { mutableStateOf<Int?>(null) }
    var showPages by remember { mutableStateOf(false) }
    var recorded by rememberSaveable(target.uri) { mutableStateOf(false) }
    var archivePreview by remember { mutableStateOf<ArchivePreview?>(null) }
    var archivePreviewName by remember { mutableStateOf<String?>(null) }
    var archivePreviewLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Tracks the latest PDF render session, so a cancelled load or a composition leaving before
    // LoadState is disposed can never leak the native renderer or its descriptor (close is
    // idempotent, so status changes may close it as well).
    val strayPdfSession = remember { arrayOfNulls<PdfRenderSession>(1) }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { strayPdfSession[0]?.close() }
            strayPdfSession[0] = null
        }
    }

    LaunchedEffect(target.uri, prefs.encoding, retryNonce) {
        loadState = LoadState.Loading
        runCatching { strayPdfSession[0]?.close() }
        strayPdfSession[0] = null
        zoomPage = null
        showPages = false
        archivePreview = null
        archivePreviewName = null
        archivePreviewLoading = false
        val result = runCatching {
            withContext(Dispatchers.IO) {
                val uri = Uri.parse(target.uri)

                fun loadBinary(fmt: DocFormat, bytes: DocumentLoader.Bytes): LoadState {
                    if (fmt.group == FormatGroup.IMAGE) {
                        val bmp = decodeBitmapSafe(bytes.data)
                            ?: throw ExtractionException(
                                if (bytes.truncated) "This image is larger than 32 MB, too large to open here."
                                else "This image couldn't be decoded on this device — it may be damaged or use a variant this device's decoder doesn't support.",
                            )
                        return LoadState.Image(bmp, bmp.width, bmp.height, fmt)
                    }
                    if (bytes.truncated) {
                        if (fmt.group == FormatGroup.ARCHIVE) {
                            throw ExtractionException("This archive is larger than 32 MB, too large to open here.")
                        }
                        throw ExtractionException("This document is larger than 32 MB, too large for on-device extraction in InkDark.")
                    }
                    if (fmt.group == FormatGroup.ARCHIVE) {
                        val listing = ArchiveReader.list(bytes.data, fmt, target.name, scratchDir = context.cacheDir)
                        return LoadState.Archive(listing, fmt, bytes.data)
                    }
                    if (fmt.group == FormatGroup.PDF) {
                        // PDFs open as real rendered pages (text, images and layout via Android's
                        // PdfRenderer). The text layer is extracted as well for search, read-aloud
                        // and the Text view; if rendering isn't possible we fall back to plain text.
                        val renderAttempt = runCatching { PdfRenderSession.open(context, bytes.data) }
                        val session = renderAttempt.getOrNull()
                        if (session != null) {
                            strayPdfSession[0] = session
                            val extraction = runCatching { PdfTextExtractor.extractWithPages(bytes.data) }.getOrNull()
                            val raw = extraction?.extracted?.text
                                ?.replace("\r\n", "\n")?.replace('\r', '\n') ?: ""
                            val pagesLabel = "${session.pageCount} ${if (session.pageCount == 1) "page" else "pages"}"
                            val label = if (extraction != null) {
                                "$pagesLabel · rendered on-device · text layer"
                            } else {
                                "$pagesLabel · rendered on-device"
                            }
                            return LoadState.Ready(
                                text = raw,
                                lines = if (raw.isEmpty()) emptyList() else raw.split('\n'),
                                encoding = label,
                                truncated = extraction?.extracted?.truncated ?: false,
                                format = fmt,
                                mdBlocks = null,
                                article = null,
                                jsonDoc = null,
                                xmlResult = null,
                                csv = null,
                                pdf = session,
                                pdfPageTexts = extraction?.pageTexts ?: emptyList(),
                            )
                        }
                        val textAttempt = runCatching { DocumentExtractor.extract(fmt, bytes.data) }
                        val extracted = textAttempt.getOrNull()
                        if (extracted != null) {
                            val text = extracted.text.replace("\r\n", "\n").replace('\r', '\n')
                            return LoadState.Ready(
                                text = text,
                                lines = text.split('\n'),
                                encoding = extracted.metaLabel,
                                truncated = extracted.truncated,
                                format = fmt,
                                mdBlocks = null,
                                article = null,
                                jsonDoc = null,
                                xmlResult = null,
                                csv = null,
                            )
                        }
                        val message = renderAttempt.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                            ?: textAttempt.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                            ?: "InkDark couldn't open this PDF."
                        throw ExtractionException(message)
                    }
                    val extracted = DocumentExtractor.extract(fmt, bytes.data)
                    val text = extracted.text.replace("\r\n", "\n").replace('\r', '\n')
                    return LoadState.Ready(
                        text = text,
                        lines = text.split('\n'),
                        encoding = extracted.metaLabel,
                        truncated = extracted.truncated,
                        format = fmt,
                        mdBlocks = null,
                        article = null,
                        jsonDoc = null,
                        xmlResult = null,
                        csv = null,
                    )
                }

                fun decodeRawText(bytes: DocumentLoader.Bytes): LoadState {
                    val decoded = TextDecode.decode(bytes.data, prefsState.value.encoding, bytes.truncated)
                    if (decoded.binary) return LoadState.Binary
                    val text = decoded.text.replace("\r\n", "\n").replace('\r', '\n')
                    val lines = text.split('\n')
                    var mdBlocks: List<MdBlock>? = null
                    var article: HtmlArticle? = null
                    var jsonDoc: JsonDoc? = null
                    var xmlResult: XmlResult? = null
                    var csv: CsvData? = null
                    when (format.group) {
                        FormatGroup.MARKDOWN -> mdBlocks = MdParser.parse(text)
                        FormatGroup.HTML -> article = HtmlExtractor.extract(text)
                        FormatGroup.JSON -> jsonDoc = loadJsonDocument(text, format.lenientJson, format.jsonLines)
                        FormatGroup.XML -> xmlResult = XmlParser.parse(text)
                        FormatGroup.CSV -> {
                            val delimiter = CsvParser.detectDelimiter(text, target.name)
                            csv = CsvParser.parse(text, delimiter)
                        }
                        else -> Unit
                    }
                    return LoadState.Ready(
                        text = text,
                        lines = lines,
                        encoding = decoded.charsetLabel,
                        truncated = decoded.truncated,
                        format = format,
                        mdBlocks = mdBlocks,
                        article = article,
                        jsonDoc = jsonDoc,
                        xmlResult = xmlResult,
                        csv = csv,
                    )
                }

                if (!format.isRawText) {
                    val bytes = DocumentLoader.readCapped(context, uri, BINARY_MAX_BYTES)
                    loadBinary(format, bytes)
                } else {
                    val first = DocumentLoader.readCapped(context, uri, TextDecode.MAX_BYTES)
                    val sniffed = FormatSniffer.sniff(first.data)
                    if (sniffed != null && !sniffed.isRawText) {
                        val full = if (first.truncated) {
                            DocumentLoader.readCapped(context, uri, BINARY_MAX_BYTES)
                        } else first
                        loadBinary(sniffed, full)
                    } else {
                        decodeRawText(first)
                    }
                }
            }
        }
        result.fold(
            onSuccess = { state ->
                loadState = state
                val openedFormat = when (state) {
                    is LoadState.Ready -> state.format
                    is LoadState.Image -> state.format
                    is LoadState.Archive -> state.format
                    else -> null
                }
                if (openedFormat != null && persist && !recorded) {
                    recorded = true
                    library.recordOpen(
                        uri = target.uri,
                        name = target.name,
                        sizeBytes = target.size,
                        formatGroup = openedFormat.group.name,
                        formatLabel = openedFormat.label,
                        formatBadge = openedFormat.badge,
                        incognito = false,
                    )
                    val current = prefsState.value
                    if (current != baseline) {
                        library.updateSettings(target.uri, current, incognito = false)
                    }
                }
            },
            onFailure = { e ->
                if (e is CancellationException) throw e
                val message = when (e) {
                    is SecurityException -> "InkDark can't read this file. Re-open it from Open a file — if it came from another app, share it to InkDark again."
                    is java.io.FileNotFoundException -> "The file could not be found. It may have been moved, renamed or deleted."
                    is IllegalStateException -> "Couldn't open this file. The provider may have removed it or refused access — pick it again with Open a file."
                    else -> e.message?.takeIf { it.isNotBlank() } ?: "Unknown error while reading the file."
                }
                loadState = LoadState.Error(message)
            },
        )
    }

    // Close the PDF renderer/descriptor whenever the document is replaced or the reader leaves.
    DisposableEffect(loadState) {
        val session = (loadState as? LoadState.Ready)?.pdf
        onDispose { session?.close() }
    }

    fun openArchiveEntry(state: LoadState.Archive, entry: ArchiveEntry) {
        archivePreviewName = entry.name
        archivePreview = null
        archivePreviewLoading = true
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val data = ArchiveReader.readEntry(state.bytes, state.format, entry.name, target.name, scratchDir = context.cacheDir)
                    val entryFormat = Formats.fromName(entry.name) ?: FormatSniffer.sniff(data)
                        ?: DocFormat(FormatGroup.TEXT, "Plain text")
                    when {
                        entryFormat.group == FormatGroup.IMAGE -> {
                            val bmp = decodeBitmapSafe(data)
                                ?: throw ExtractionException("This image entry couldn't be decoded on this device.")
                            ArchivePreview.ImagePreview(entry.name, bmp, bmp.width, bmp.height)
                        }
                        entryFormat.isTextOutput -> {
                            var body: String
                            var meta: String
                            if (entryFormat.isRawText) {
                                val decoded = TextDecode.decode(data)
                                if (decoded.binary) {
                                    throw ExtractionException("This entry looks like binary data InkDark can't preview.")
                                }
                                body = decoded.text.replace("\r\n", "\n").replace('\r', '\n')
                                meta = "${decoded.charsetLabel} · entry preview"
                                if (decoded.truncated) meta += " · truncated"
                            } else {
                                val extracted = DocumentExtractor.extract(entryFormat, data)
                                body = extracted.text
                                meta = extracted.metaLabel.ifBlank { "${entryFormat.badge} · entry preview" }
                                if (extracted.truncated) meta += " · truncated"
                            }
                            if (body.length > ARCHIVE_PREVIEW_CHAR_CAP) {
                                body = body.substring(0, ARCHIVE_PREVIEW_CHAR_CAP)
                                meta += " · preview cut to 600k characters"
                            }
                            ArchivePreview.TextPreview(entry.name, body, meta)
                        }
                        entryFormat.group == FormatGroup.ARCHIVE -> throw ExtractionException(
                            "Nested archives aren't previewed here. Extract this entry on its own to open it.",
                        )
                        else -> throw ExtractionException("InkDark can't preview this kind of entry.")
                    }
                }
            }
            val resolved = result.getOrElse { e ->
                if (e is CancellationException) throw e
                ArchivePreview.Failure(
                    entry.name,
                    e.message?.takeIf { it.isNotBlank() } ?: "This entry couldn't be previewed.",
                )
            }
            archivePreview = resolved
            archivePreviewLoading = false
        }
    }

    val ready = loadState as? LoadState.Ready
    val mode: ViewMode? = when {
        ready == null -> null
        else -> when (ready.format.group) {
            FormatGroup.PDF -> if (ready.pdf != null && (prefs.pdfRendered || ready.lines.isEmpty())) ViewMode.PDF_PAGES else ViewMode.LINES
            FormatGroup.TEXT, FormatGroup.LOG, FormatGroup.CODE,
            FormatGroup.EPUB, FormatGroup.MOBI, FormatGroup.WORD,
            FormatGroup.SPREADSHEET, FormatGroup.PRESENTATION -> ViewMode.LINES
            FormatGroup.MARKDOWN -> if (prefs.mdRendered) ViewMode.BLOCKS else ViewMode.LINES
            FormatGroup.HTML -> when (prefs.htmlMode) {
                "original" -> ViewMode.HTML_ORIGINAL
                "source" -> ViewMode.LINES
                else -> ViewMode.BLOCKS
            }
            FormatGroup.JSON -> if (prefs.jsonTree && ready.jsonDoc is JsonDoc.Valid) ViewMode.JSON_TREE else ViewMode.LINES
            FormatGroup.XML -> {
                val xr = ready.xmlResult
                if (prefs.xmlTree && xr != null && xr.error == null && xr.root != null) ViewMode.XML_TREE else ViewMode.LINES
            }
            FormatGroup.CSV -> if (prefs.csvTable) ViewMode.CSV_TABLE else ViewMode.LINES
            FormatGroup.IMAGE, FormatGroup.ARCHIVE -> null
        }
    }

    val blocks: List<MdBlock>? = if (ready == null) null else when (ready.format.group) {
        FormatGroup.MARKDOWN -> ready.mdBlocks
        FormatGroup.HTML -> ready.article?.blocks
        else -> null
    }

    val lineHeader: (@Composable () -> Unit)? = if (ready != null) {
        when (ready.format.group) {
            FormatGroup.JSON -> {
                val jd = ready.jsonDoc
                if (prefs.jsonTree && jd is JsonDoc.Invalid) {
                    val lambda: @Composable () -> Unit = { JsonErrorHeader(jd, page) }
                    lambda
                } else null
            }
            FormatGroup.XML -> {
                val xe = ready.xmlResult?.error
                if (prefs.xmlTree && xe != null) {
                    val lambda: @Composable () -> Unit = { XmlErrorHeader(xe, page) }
                    lambda
                } else null
            }
            else -> null
        }
    } else null

    val jsonBanner: (@Composable () -> Unit)? = if (ready != null && ready.format.group == FormatGroup.JSON && ready.format.jsonLines) {
        val valid = ready.jsonDoc as? JsonDoc.Valid
        val root = valid?.root as? JsonNode.Arr
        val count = root?.items?.size ?: 0
        val label = "JSON Lines · $count ${if (count == 1) "record" else "records"}"
        val lambda: @Composable () -> Unit = { TreeInfoBanner(label, page) }
        lambda
    } else null

    val xmlBanner: @Composable () -> Unit = {
        val xr = ready?.xmlResult
        val label = "XML · ${xr?.nodeCount ?: 0} elements · ${xr?.attributeCount ?: 0} attributes"
        TreeInfoBanner(label, page)
    }

    val headerOffset = when (mode) {
        ViewMode.LINES -> if (lineHeader != null) 1 else 0
        ViewMode.JSON_TREE -> if (jsonBanner != null) 1 else 0
        ViewMode.XML_TREE -> 1
        else -> 0
    }

    // ---------- UI state ----------
    val listState = rememberLazyListState()
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var autoScroll by rememberSaveable { mutableStateOf(false) }
    var immersive by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showBookmarks by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var restored by remember(target.uri) { mutableStateOf(false) }

    val closeSearch = {
        searchOpen = false
        query = ""
    }

    // ---------- Restore reading position ----------
    LaunchedEffect(loadState) {
        val state = loadState as? LoadState.Ready
        if (state != null) {
            if (appSettings.autoResume && persist) {
                val entry = library.get(target.uri)
                val anchor = entry?.anchor ?: 0
                val pct = entry?.progressPercent ?: 0f
                if (anchor > 0 && pct > 0.001f) {
                    withFrameNanos { }
                    val pdfPageCount = state.pdf?.pageCount ?: 0
                    val targetIndex = when {
                        pdfPageCount <= 0 -> anchor
                        // Anchors saved from the old text-only PDF view are line indexes; map them
                        // to a page through the saved progress instead of clamping to the end.
                        anchor in 0 until pdfPageCount -> anchor
                        else -> (pct * pdfPageCount).toInt().coerceIn(0, pdfPageCount - 1)
                    }
                    runCatching { listState.scrollToItem(targetIndex) }
                }
            }
            restored = true
        }
    }

    // Switching views (rendered pages <-> extracted text) can leave the list anchored past the
    // new item count; pull it back inside the PDF page range.
    LaunchedEffect(mode) {
        val pdf = (loadState as? LoadState.Ready)?.pdf
        if (mode == ViewMode.PDF_PAGES && pdf != null && pdf.pageCount > 0) {
            val idx = listState.firstVisibleItemIndex
            if (idx > pdf.pageCount - 1) runCatching { listState.scrollToItem(pdf.pageCount - 1) }
        }
    }

    // ---------- Progress ----------
    fun computeProgress(): Float {
        val info = listState.layoutInfo
        val total = info.totalItemsCount
        if (total <= 0) return 0f
        val first = listState.firstVisibleItemIndex.coerceIn(0, total - 1)
        if (!listState.canScrollForward) return 1f
        val firstInfo = info.visibleItemsInfo.firstOrNull { it.index == first }
        val frac = if (firstInfo != null && firstInfo.size > 0) {
            (listState.firstVisibleItemScrollOffset.toFloat() / firstInfo.size).coerceIn(0f, 1f)
        } else 0f
        return ((first + frac) / total).coerceIn(0f, 1f)
    }

    fun saveProgressNow() {
        if (!persist || !restored) return
        if (mode == null || mode == ViewMode.HTML_ORIGINAL) return
        if (listState.layoutInfo.totalItemsCount <= 0) return
        library.updateProgress(
            uri = target.uri,
            percent = computeProgress(),
            anchor = listState.firstVisibleItemIndex,
            incognito = false,
        )
    }

    fun closeReader() {
        runCatching { saveProgressNow() }
        onClose()
    }

    val saveProgressState = rememberUpdatedState(newValue = { saveProgressNow() })
    val modeState = rememberUpdatedState(mode)

    LaunchedEffect(restored, mode, persist) {
        if (!restored || !persist || mode == null || mode == ViewMode.HTML_ORIGINAL) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collectLatest {
                delay(1200)
                saveProgressState.value()
            }
    }

    DisposableEffect(Unit) {
        onDispose { runCatching { saveProgressState.value() } }
    }

    val progressPercent by produceState(0f, mode) {
        val m = modeState.value
        if (m == null || m == ViewMode.HTML_ORIGINAL) {
            value = 0f
            return@produceState
        }
        snapshotFlow {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            if (total <= 0) 0f else {
                val first = listState.firstVisibleItemIndex.coerceIn(0, total - 1)
                if (!listState.canScrollForward) 1f else {
                    val fi = info.visibleItemsInfo.firstOrNull { it.index == first }
                    val frac = if (fi != null && fi.size > 0) {
                        (listState.firstVisibleItemScrollOffset.toFloat() / fi.size).coerceIn(0f, 1f)
                    } else 0f
                    ((first + frac) / total).coerceIn(0f, 1f)
                }
            }
        }.collect { value = it }
    }

    // ---------- Prefs ----------
    val updatePrefs: (ReaderPrefs) -> Unit = { next ->
        prefs = next
        if (persist) library.updateSettings(target.uri, next, incognito = false)
    }

    // ---------- Copy ----------
    val copyText: (String) -> Unit = { text ->
        ClipboardGuard.copy(context, "InkDark", text, appSettings.clipboardClearSeconds)
        onMessage(
            if (appSettings.clipboardClearSeconds > 0) {
                "Copied · clipboard clears in ${appSettings.clipboardClearSeconds}s"
            } else {
                "Copied to clipboard"
            },
        )
    }

    // ---------- Text to speech ----------
    val tts = remember { ReaderTts(context) }
    DisposableEffect(Unit) {
        onDispose { runCatching { tts.shutdown() } }
    }
    val onTtsClick: () -> Unit = {
        when {
            tts.speaking -> tts.pause()
            tts.paused -> tts.resume()
            else -> {
                val items: List<String>? = when {
                    ready == null -> null
                    mode == ViewMode.PDF_PAGES || mode == ViewMode.LINES -> ready.lines
                    mode == ViewMode.BLOCKS -> blocks?.let { blocksSearchTexts(it) }
                    else -> null
                }
                if (items == null) {
                    onMessage("Read-aloud works in line and rendered views — switch to Raw/Reader for data views")
                } else if (items.none { it.isNotBlank() }) {
                    if (mode == ViewMode.PDF_PAGES) onMessage("This PDF has no text layer to read aloud")
                    else onMessage("Nothing to read aloud")
                } else {
                    val start = if (mode == ViewMode.PDF_PAGES) {
                        val pageIdx = listState.firstVisibleItemIndex
                        val pageTexts = ready?.pdfPageTexts.orEmpty()
                        if (pageIdx > 0 && pageTexts.isNotEmpty()) {
                            pageTexts.take(pageIdx.coerceAtMost(pageTexts.size))
                                .sumOf { p -> p.count { it == '\n' } }
                                .coerceIn(0, (items.size - 1).coerceAtLeast(0))
                        } else 0
                    } else {
                        (listState.firstVisibleItemIndex - headerOffset).coerceAtLeast(0)
                    }
                    tts.speak(items, start, prefs.ttsSpeed)
                    if (tts.available == false) onMessage("Text-to-speech isn't available on this device")
                }
            }
        }
    }

    // ---------- Auto scroll ----------
    val density = LocalDensity.current
    LaunchedEffect(mode) {
        if (mode == ViewMode.HTML_ORIGINAL) autoScroll = false
    }
    LaunchedEffect(autoScroll, prefs.autoScrollSpeed, mode) {
        if (!autoScroll) return@LaunchedEffect
        if (mode == null || mode == ViewMode.HTML_ORIGINAL) return@LaunchedEffect
        val dpPerSecond = 16f + prefs.autoScrollSpeed * 12f
        val stepPx = with(density) { dpPerSecond.dp.toPx() } / 60f
        var idleTicks = 0
        while (isActive) {
            val consumed = runCatching { listState.scrollBy(stepPx) }.getOrDefault(0f)
            if (consumed <= 0.01f) {
                idleTicks++
                if (idleTicks > 24) {
                    autoScroll = false
                    break
                }
            } else {
                idleTicks = 0
            }
            delay(16)
        }
    }
    val toggleAutoScroll: () -> Unit = {
        if (mode == ViewMode.HTML_ORIGINAL || mode == null) {
            onMessage("Auto-scroll isn't available in Original HTML view")
        } else {
            autoScroll = !autoScroll
        }
    }

    // ---------- Bookmarks ----------
    val addBookmark: () -> Unit = {
        if (!persist) {
            onMessage("Bookmarks are off in incognito mode")
        } else if (ready == null || mode == null) {
            onMessage("Wait for the file to finish opening")
        } else {
            val anchor = if (mode == ViewMode.HTML_ORIGINAL) 0 else listState.firstVisibleItemIndex
            val pct = if (mode == ViewMode.HTML_ORIGINAL) 0f else progressPercent
            library.addBookmark(target.uri, bookmarkLabelFor(mode, anchor, headerOffset), pct, anchor)
            onMessage("Bookmark added")
        }
    }

    // ---------- System bars & appearance ----------
    val view = LocalView.current
    ImmersiveSystemBars(immersive)
    // The zoomed PDF page is always drawn on a near-black backdrop, so keep light bar icons
    // there even on light page themes.
    val lightSystemBars = page.isLight && zoomPage == null
    DisposableEffect(lightSystemBars, view) {
        val window = context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = lightSystemBars
        controller?.isAppearanceLightNavigationBars = lightSystemBars
        onDispose {
            controller?.isAppearanceLightStatusBars = false
            controller?.isAppearanceLightNavigationBars = false
        }
    }
    DisposableEffect(prefs.keepScreenOn) {
        val window = context.findActivity()?.window
        if (prefs.keepScreenOn) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    BackHandler {
        when {
            archivePreviewName != null -> {
                archivePreviewName = null
                archivePreview = null
            }
            searchOpen -> closeSearch()
            immersive -> immersive = false
            else -> closeReader()
        }
    }

    val subtitle = buildString {
        append(format.label)
        ready?.let { r ->
            append(" · ${r.encoding}")
            if (r.truncated) append(" · truncated")
            when (mode) {
                ViewMode.JSON_TREE -> append(" · ${(r.jsonDoc as? JsonDoc.Valid)?.nodeCount ?: 0} nodes")
                ViewMode.XML_TREE -> append(" · ${r.xmlResult?.nodeCount ?: 0} elements")
                ViewMode.CSV_TABLE -> append(" · ${r.csv?.rows?.size ?: 0} rows")
                ViewMode.BLOCKS -> append(" · ${blocks?.size ?: 0} blocks")
                ViewMode.PDF_PAGES -> r.pdf?.let { pdf ->
                    val cur = (progressPercent * pdf.pageCount).toInt().coerceIn(0, (pdf.pageCount - 1).coerceAtLeast(0)) + 1
                    append(" · page $cur of ${pdf.pageCount}")
                }
                ViewMode.LINES -> if (r.pdf != null) append(" · text view")
                else -> Unit
            }
        }
        (loadState as? LoadState.Image)?.let { img ->
            append(" · ${img.width} × ${img.height} · rendered on-device")
        }
        (loadState as? LoadState.Archive)?.let { arc ->
            append(" · ${arc.listing.totalEntries} ${if (arc.listing.totalEntries == 1) "file" else "files"}")
        }
        if (target.incognito) append(" · incognito")
        if (target.ephemeral) append(" · shared text")
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(page.bg),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (!immersive) Modifier.statusBarsPadding() else Modifier),
        ) {
            if (!immersive) {
                ReaderTopBar(
                    title = target.name,
                    subtitle = subtitle,
                    page = page,
                    searchActive = searchOpen,
                    menuOpen = menuOpen,
                    onBack = { closeReader() },
                    onToggleSearch = {
                        when {
                            loadState is LoadState.Image -> onMessage("Search isn't available for images")
                            loadState is LoadState.Archive -> onMessage("Search isn't available in archive view")
                            mode == ViewMode.HTML_ORIGINAL -> onMessage("Search isn't available in Original HTML view")
                            ready == null -> onMessage("Wait for the file to finish opening")
                            mode == ViewMode.PDF_PAGES && ready.lines.isEmpty() -> onMessage("This PDF has no text layer to search — its pages are rendered as images")
                            else -> {
                                searchOpen = !searchOpen
                                if (!searchOpen) query = ""
                            }
                        }
                    },
                    onOpenMenu = { menuOpen = true },
                    onDismissMenu = { menuOpen = false },
                ) {
                    MenuRow(
                        icon = Icons.Rounded.Tune,
                        label = "Reading settings",
                        onClick = { menuOpen = false; showSettings = true },
                    )
                    val pdfForMenu = ready?.pdf
                    if (mode == ViewMode.PDF_PAGES && pdfForMenu != null) {
                        MenuRow(
                            icon = Icons.Rounded.GridView,
                            label = "Page overview",
                            trailing = "${pdfForMenu.pageCount}",
                            onClick = { menuOpen = false; showPages = true },
                        )
                    }
                    MenuRow(
                        icon = Icons.Rounded.Bookmark,
                        label = "Bookmarks",
                        trailing = "${liveEntry?.bookmarks?.size ?: 0}",
                        onClick = {
                            menuOpen = false
                            if (!showBookmarks) showBookmarks = true
                        },
                    )
                    MenuRow(
                        icon = Icons.Rounded.BookmarkAdd,
                        label = "Add bookmark here",
                        onClick = { menuOpen = false; addBookmark() },
                    )
                    MenuRow(
                        icon = if (immersive) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        label = if (immersive) "Exit focus mode" else "Focus mode",
                        onClick = { menuOpen = false; immersive = true },
                    )
                    MenuRow(
                        icon = Icons.Rounded.Refresh,
                        label = "Reload file",
                        onClick = { menuOpen = false; retryNonce++ },
                    )
                }
            }

            if (ready?.truncated == true) {
                TruncatedStrip(page)
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val state = loadState
                when (state) {
                    LoadState.Loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            ReaderLoading(page)
                        }
                    }
                    is LoadState.Error -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            ReaderError(
                                message = state.message,
                                page = page,
                                onRetry = { retryNonce++ },
                            )
                        }
                    }
                    LoadState.Binary -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            ReaderBinary(
                                page = page,
                                onTryLegacy = {
                                    onMessage("Re-opening as Windows-1252")
                                    updatePrefs(prefs.copy(encoding = "Windows-1252"))
                                },
                            )
                        }
                    }
                    is LoadState.Image -> {
                        ImageViewer(
                            bitmap = state.bitmap,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    is LoadState.Archive -> {
                        if (archivePreviewName != null) {
                            ArchivePreviewView(
                                preview = archivePreview,
                                loading = archivePreviewLoading,
                                selectedName = archivePreviewName,
                                page = page,
                                onBack = {
                                    archivePreviewName = null
                                    archivePreview = null
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            ArchiveListView(
                                listing = state.listing,
                                format = state.format,
                                page = page,
                                onEntryClick = { entry -> openArchiveEntry(state, entry) },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    is LoadState.Ready -> {
                        if (mode != null) when (mode) {
                            ViewMode.PDF_PAGES -> {
                                val pdf = state.pdf
                                if (pdf != null) {
                                    PdfPagesReader(
                                        session = pdf,
                                        pageTexts = state.pdfPageTexts,
                                        page = page,
                                        listState = listState,
                                        searchOpen = searchOpen,
                                        query = query,
                                        onQueryChange = { query = it },
                                        onCloseSearch = closeSearch,
                                        onPageTap = { zoomPage = it },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            ViewMode.LINES -> {
                                LineReader(
                                    lines = state.lines,
                                    group = format.group,
                                    lang = format.codeLanguage,
                                    prefs = prefs,
                                    page = page,
                                    listState = listState,
                                    searchOpen = searchOpen,
                                    query = query,
                                    onQueryChange = { query = it },
                                    onCloseSearch = closeSearch,
                                    header = lineHeader,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            ViewMode.BLOCKS -> {
                                val b = blocks ?: emptyList()
                                if (b.isEmpty()) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "This document has no readable text.",
                                            color = page.muted,
                                            fontSize = 14.sp,
                                        )
                                    }
                                } else {
                                    BlocksReader(
                                        blocks = b,
                                        prefs = prefs,
                                        page = page,
                                        listState = listState,
                                        searchOpen = searchOpen,
                                        query = query,
                                        onQueryChange = { query = it },
                                        onCloseSearch = closeSearch,
                                        onCopyText = copyText,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            ViewMode.JSON_TREE -> {
                                val valid = state.jsonDoc as? JsonDoc.Valid
                                if (valid != null) {
                                    JsonTreeView(
                                        root = valid.root,
                                        prefs = prefs,
                                        page = page,
                                        listState = listState,
                                        searchOpen = searchOpen,
                                        query = query,
                                        onQueryChange = { query = it },
                                        onCloseSearch = closeSearch,
                                        banner = jsonBanner,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            ViewMode.XML_TREE -> {
                                val root = state.xmlResult?.root
                                if (root != null) {
                                    XmlTreeView(
                                        root = root,
                                        prefs = prefs,
                                        page = page,
                                        listState = listState,
                                        searchOpen = searchOpen,
                                        query = query,
                                        onQueryChange = { query = it },
                                        onCloseSearch = closeSearch,
                                        banner = xmlBanner,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            ViewMode.CSV_TABLE -> {
                                val csv = state.csv
                                if (csv != null) {
                                    CsvTableView(
                                        data = csv,
                                        prefs = prefs,
                                        page = page,
                                        listState = listState,
                                        searchOpen = searchOpen,
                                        query = query,
                                        onQueryChange = { query = it },
                                        onCloseSearch = closeSearch,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            ViewMode.HTML_ORIGINAL -> {
                                HtmlOriginalView(
                                    html = state.text,
                                    prefs = prefs,
                                    page = page,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }

                // Night filter + extra dim overlays sit above the document only.
                if (prefs.nightFilter > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFFFF8A2B).copy(alpha = prefs.nightFilter / 100f * 0.42f)),
                    )
                }
                if (prefs.extraDim > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = prefs.extraDim / 100f * 0.65f)),
                    )
                }
            }
        }

        val showDock = mode != null
        if (!immersive) {
            if (showDock) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 10.dp),
                ) {
                    val dockProgress = run {
                        val pdf = ready?.pdf
                        when {
                            mode == ViewMode.HTML_ORIGINAL -> "OFFLINE"
                            mode == ViewMode.PDF_PAGES && pdf != null -> {
                                val current = (progressPercent * pdf.pageCount).toInt().coerceIn(0, (pdf.pageCount - 1).coerceAtLeast(0)) + 1
                                "$current / ${pdf.pageCount}"
                            }
                            else -> "${(progressPercent * 100).roundToInt()}%"
                        }
                    }
                    ReaderDock(
                        autoScroll = autoScroll,
                        ttsSpeaking = tts.speaking,
                        ttsPaused = tts.paused,
                        progressText = dockProgress,
                        onSettings = { showSettings = true },
                        onToggleAutoScroll = toggleAutoScroll,
                        onTtsClick = onTtsClick,
                        onAddBookmark = addBookmark,
                        onImmersive = { immersive = true },
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(14.dp)
                    .clip(RoundedCornerShape(50))
                    .background(InkColors.Card.copy(alpha = 0.86f))
                    .border(1.dp, InkColors.Stroke, RoundedCornerShape(50))
                    .clickable { immersive = false }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.FullscreenExit,
                    contentDescription = "Show reader controls",
                    tint = InkColors.Text,
                    modifier = Modifier.size(16.dp),
                )
                Text("Controls", color = InkColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Full-screen pinch-zoom view of a tapped PDF page (same window, so FLAG_SECURE and
        // night filter settings stay in effect).
        val zoomSession = ready?.pdf
        val zoomIndex = zoomPage
        if (zoomIndex != null && zoomSession != null && zoomIndex in 0 until zoomSession.pageCount) {
            PdfZoomOverlay(
                session = zoomSession,
                index = zoomIndex,
                nightFilter = prefs.nightFilter,
                extraDim = prefs.extraDim,
                onClose = { zoomPage = null },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    // ---------- Reading settings sheet ----------
    if (showSettings) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSettings = false },
            sheetState = sheetState,
            containerColor = InkColors.Surface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = InkColors.Stroke) },
        ) {
            ReaderSettingsContent(
                prefs = prefs,
                format = format,
                detectedEncoding = ready?.encoding,
                pdfTextLayer = when {
                    format.group != FormatGroup.PDF -> true
                    ready == null -> true
                    else -> ready.lines.isNotEmpty()
                },
                pdfRenderAvailable = when {
                    format.group != FormatGroup.PDF -> true
                    ready == null -> true
                    else -> ready.pdf != null
                },
                savedNote = if (persist) "Saved for this file" else "Incognito — changes apply to this session only",
                onUpdate = updatePrefs,
                onReset = {
                    prefs = baseline
                    if (persist) library.clearSettings(target.uri)
                    onMessage("Reset to the ${format.label} baseline")
                },
                modifier = Modifier.navigationBarsPadding(),
            )
        }
    }

    // ---------- PDF page overview sheet ----------
    val sheetPdf = ready?.pdf
    if (showPages && sheetPdf != null) {
        val pdf = sheetPdf
        PdfPagesSheet(
            session = pdf,
            page = page,
            onDismiss = { showPages = false },
            onSelect = { targetPage ->
                showPages = false
                if (mode == ViewMode.PDF_PAGES) {
                    val idx = targetPage.coerceIn(0, pdf.pageCount - 1)
                    scope.launch { runCatching { listState.scrollToItem(idx) } }
                }
            },
        )
    }

    // ---------- Bookmarks sheet ----------
    if (showBookmarks) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showBookmarks = false },
            sheetState = sheetState,
            containerColor = InkColors.Surface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = InkColors.Stroke) },
        ) {
            BookmarksSheetContent(
                bookmarks = liveEntry?.bookmarks ?: emptyList(),
                incognito = !persist,
                page = page,
                onJump = { bm ->
                    showBookmarks = false
                    if (mode == ViewMode.HTML_ORIGINAL) {
                        onMessage("Switch out of Original HTML view to jump to a bookmark")
                    } else {
                        val pdfPages = ready?.pdf?.pageCount ?: 0
                        val targetIndex = when {
                            mode != ViewMode.PDF_PAGES || pdfPages <= 0 -> bm.anchor.coerceAtLeast(0)
                            bm.anchor in 0 until pdfPages -> bm.anchor
                            // Old text-view bookmarks ("Line N") map by saved percentage.
                            else -> (bm.percent * pdfPages).toInt().coerceIn(0, pdfPages - 1)
                        }
                        scope.launch { runCatching { listState.scrollToItem(targetIndex) } }
                    }
                },
                onDelete = { bm -> library.removeBookmark(target.uri, bm.id) },
                onAdd = {
                    showBookmarks = false
                    addBookmark()
                },
            )
        }
    }
}

@Composable
private fun BookmarksSheetContent(
    bookmarks: List<Bookmark>,
    incognito: Boolean,
    page: PagePalette,
    onJump: (Bookmark) -> Unit,
    onDelete: (Bookmark) -> Unit,
    onAdd: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Bookmarks", color = InkColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = when {
                        incognito -> "Incognito mode"
                        bookmarks.isEmpty() -> "Nothing marked yet"
                        else -> "${bookmarks.size} ${if (bookmarks.size == 1) "place" else "places"} in this file"
                    },
                    color = InkColors.Muted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(InkColors.InkBlue.copy(alpha = 0.13f))
                    .border(1.dp, InkColors.InkBlue.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .clickable(onClick = onAdd)
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.BookmarkAdd,
                    contentDescription = null,
                    tint = InkColors.InkBlueSoft,
                    modifier = Modifier.size(15.dp),
                )
                Text("Add here", color = InkColors.InkBlueSoft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        when {
            incognito -> {
                Text(
                    text = "Bookmarks are off in incognito mode so nothing about what you read is written to this device.",
                    color = InkColors.Muted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(vertical = 18.dp),
                )
            }
            bookmarks.isEmpty() -> {
                Text(
                    text = "Tap “Add here” to mark your place. Bookmarks remember the exact position and are stored only on this device.",
                    color = InkColors.Muted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(vertical = 18.dp),
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(bookmarks, key = { it.id }) { bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(InkColors.Card)
                                .border(1.dp, InkColors.Stroke, RoundedCornerShape(14.dp))
                                .clickable { onJump(bm) }
                                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(InkColors.InkBlue.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Jump to bookmark",
                                    tint = InkColors.InkBlueSoft,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f).padding(horizontal = 11.dp)) {
                                Text(
                                    text = bm.label,
                                    color = InkColors.Text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${(bm.percent * 100).roundToInt()}% · ${relativeTime(bm.createdAt)}",
                                    color = InkColors.Muted,
                                    fontSize = 11.sp,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onDelete(bm) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Delete bookmark",
                                    tint = InkColors.Faint,
                                    modifier = Modifier.size(18.dp),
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
private fun ImmersiveSystemBars(enabled: Boolean) {
    val view = LocalView.current
    val activity = LocalContext.current.findActivity()
    DisposableEffect(enabled) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            if (enabled) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (window != null) {
                runCatching { WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars()) }
            }
        }
    }
}
