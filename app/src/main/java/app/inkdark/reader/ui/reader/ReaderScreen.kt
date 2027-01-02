package app.inkdark.reader.ui.reader

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.print.PrintManager
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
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
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.inkdark.reader.InkDarkApp
import app.inkdark.reader.automation.AutoProfiles
import app.inkdark.reader.automation.AutomationContext
import app.inkdark.reader.automation.AutomationEngine
import app.inkdark.reader.ui.theme.LocalEffectiveTheme
import app.inkdark.reader.core.DocFormat
import app.inkdark.reader.core.DocumentLoader
import app.inkdark.reader.core.BlockPrintAdapter
import app.inkdark.reader.core.DocumentSaver
import app.inkdark.reader.core.FontImport
import app.inkdark.reader.core.FormatGroup
import app.inkdark.reader.core.Formats
import app.inkdark.reader.core.PAGE_THEME_MATCH_APP
import app.inkdark.reader.core.PickerErrors
import app.inkdark.reader.core.ReaderKeys
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.core.ReadingGoalLogic
import app.inkdark.reader.core.ReadingSession
import app.inkdark.reader.core.TextDecode
import app.inkdark.reader.core.TextPrintAdapter
import app.inkdark.reader.core.TextSharing
import app.inkdark.reader.core.relativeTime
import app.inkdark.reader.data.Annotation
import app.inkdark.reader.data.Bookmark
import app.inkdark.reader.data.NotesExport
import app.inkdark.reader.engines.archive.ArchiveEntry
import app.inkdark.reader.engines.archive.ArchiveListing
import app.inkdark.reader.engines.archive.ArchivePasswordRequiredException
import app.inkdark.reader.engines.archive.ArchiveReader
import app.inkdark.reader.engines.csv.CsvData
import app.inkdark.reader.engines.csv.CsvParser
import app.inkdark.reader.engines.csv.CsvTools
import app.inkdark.reader.engines.docs.DocumentExtractor
import app.inkdark.reader.engines.docs.DocumentInspector
import app.inkdark.reader.engines.docs.DocxHtmlConverter
import app.inkdark.reader.engines.docs.ExtractionException
import app.inkdark.reader.engines.docs.FormatSniffer
import app.inkdark.reader.engines.docs.PdfTextExtractor
import app.inkdark.reader.engines.log.LogTools
import app.inkdark.reader.engines.ocr.OcrSupport
import app.inkdark.reader.engines.outline.OutlineBuilder
import app.inkdark.reader.engines.outline.OutlineItem
import app.inkdark.reader.engines.html.HtmlArticle
import app.inkdark.reader.engines.html.HtmlExtractor
import app.inkdark.reader.engines.json.JsonDoc
import app.inkdark.reader.engines.json.JsonNode
import app.inkdark.reader.engines.json.loadJsonDocument
import app.inkdark.reader.engines.markdown.MdBlock
import app.inkdark.reader.engines.markdown.MdParser
import app.inkdark.reader.engines.markdown.blocksSearchTexts
import app.inkdark.reader.engines.markdown.blocksToMarkdown
import app.inkdark.reader.engines.xml.XmlParser
import app.inkdark.reader.engines.xml.XmlResult
import app.inkdark.reader.security.ClipboardGuard
import app.inkdark.reader.security.findActivity
import app.inkdark.reader.ui.components.OutlineButton
import app.inkdark.reader.tts.ReaderTts
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PageThemes
import app.inkdark.reader.ui.theme.PagePalette
import app.inkdark.reader.ui.theme.readerFontFamily
import app.inkdark.reader.ui.theme.resolveChromePalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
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
        /** Converted HTML for Word DOCX rendered in the locked-down document WebView. */
        val documentHtml: String? = null,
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

private data class PendingSave(val text: String, val openAfter: Boolean, val successMessage: String)

private fun bookmarkLabelFor(mode: ViewMode?, index: Int, headerOffset: Int, csvHasHeader: Boolean = false): String = when (mode) {
    ViewMode.BLOCKS -> "Block ${index + 1}"
    ViewMode.JSON_TREE, ViewMode.XML_TREE -> "Item ${index + 1}"
    // CSV anchors are body-row indices (the header renders outside the list); with a header
    // present, body row i is file row i + 2.
    ViewMode.CSV_TABLE -> "Row ${index + if (csvHasHeader) 2 else 1}"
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
    onOpenTarget: ((ReaderTarget) -> Unit)? = null,
    onOpenNewTab: (() -> Unit)? = null,
    onToggleSplit: (() -> Unit)? = null,
    splitActive: Boolean = false,
    tabCount: Int = 1,
    /**
     * Whether this pane accumulates reading-goal minutes. In split view only the primary pane
     * passes true, so the same wall-clock time is never counted twice.
     */
    countsReadingGoal: Boolean = true,
    /** Re-points a stale library entry at a freshly picked file (oldUri, newUri). */
    onRelink: ((oldUri: String, newUri: String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val app = context.applicationContext as InkDarkApp
    val library = app.library
    val appSettings by app.prefs.settings.collectAsState()
    val battery by app.automation.battery.collectAsState()
    val entries by library.entries.collectAsState()

    val format = remember(target.name, target.mime) { Formats.resolve(target.name, target.mime) }
    val existingEntry = remember(target.uri) { library.get(target.uri) }

    // Live clock for time-window rules / auto-night (recomputed every 30 s, plus on open).
    var automationNow by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            automationNow = System.currentTimeMillis()
            app.automation.refreshBattery()
        }
    }
    LaunchedEffect(Unit) { app.automation.refreshBattery() }

    val automationContext = remember(
        automationNow, battery, appSettings, target.uri, target.name, target.size, format, target.incognito,
    ) {
        val cal = Calendar.getInstance().apply { timeInMillis = automationNow }
        val forced = AutomationEngine.shouldForceIncognito(appSettings, format.group.name, target.name, target.uri)
        AutomationContext(
            formatGroup = format.group,
            fileName = target.name,
            uri = target.uri,
            sizeBytes = target.size,
            hour = cal.get(Calendar.HOUR_OF_DAY),
            dayOfWeek = cal.get(Calendar.DAY_OF_WEEK),
            battery = battery,
            incognito = appSettings.incognito || target.incognito || forced,
            firstOpen = existingEntry == null,
        )
    }
    // Custom rules, auto-night, battery-aware and reading-flow layers for this file. Recomputed
    // live; nothing here is persisted, so morning restores the file's own saved appearance.
    val rawResolution = remember(appSettings, automationContext) {
        AutomationEngine.resolve(appSettings, automationContext)
    }
    // Feed the runtime "recently applied" inspector whenever a rule changes this file's setup.
    LaunchedEffect(rawResolution, target.uri, target.name) {
        for (ruleId in rawResolution.matchedRuleIds) {
            val rule = appSettings.rules.firstOrNull { it.id == ruleId } ?: continue
            app.automation.recordApplied(ruleId, rule.displayName, target.name)
        }
    }
    val persist = !rawResolution.forcedIncognito && !target.incognito && !target.ephemeral
    val liveEntry = if (persist) entries.firstOrNull { it.uri == target.uri } else null

    val baseline = remember(format, appSettings.autoProfiles, appSettings.defaults) {
        AutoProfiles.baseline(format, appSettings)
    }
    // Fields the reader manually changed in this session escape the automation overlay until
    // the file is reopened, so sliders/toggles respond immediately.
    var manualFields by remember(target.uri) { mutableStateOf(emptySet<String>()) }
    val overrides = remember(rawResolution.overrides, manualFields) {
        rawResolution.overrides.without(manualFields)
    }
    var basePrefs by remember {
        mutableStateOf(
            if (!target.incognito && !target.ephemeral) existingEntry?.settings ?: baseline else baseline,
        )
    }
    var prefs by remember { mutableStateOf(overrides.applyTo(basePrefs)) }
    val prefsState = rememberUpdatedState(prefs)
    val basePrefsState = rememberUpdatedState(basePrefs)
    val overridesState = rememberUpdatedState(overrides)
    val resolutionState = rememberUpdatedState(rawResolution)
    LaunchedEffect(overrides) { prefs = overrides.applyTo(basePrefs) }
    // Rule-selected app theme for the chrome while this reader is in front.
    val themeOwner = remember { Any() }
    DisposableEffect(overrides.appTheme) {
        app.automation.setReaderTheme(themeOwner, overrides.appTheme)
        onDispose { app.automation.clearReaderTheme(themeOwner) }
    }
    val systemDark = isSystemInDarkTheme()
    val effectiveAppTheme = LocalEffectiveTheme.current
    val chromePalette = resolveChromePalette(effectiveAppTheme, systemDark)
    val page = PageThemes.resolve(
        id = prefs.pageTheme,
        chrome = chromePalette,
        customBackground = prefs.customBackground,
        customText = prefs.customText,
        customAccent = prefs.customAccent,
    )
    // Remember the last explicit light/dark page themes so the top-bar moon/sun button can toggle
    // between them without losing a chosen theme (e.g. Solar ↔ Nord).
    var lastLightPageTheme by rememberSaveable { mutableStateOf("paper") }
    var lastDarkPageTheme by rememberSaveable {
        mutableStateOf(if (chromePalette.id == "black") "amoled" else "void")
    }
    LaunchedEffect(prefs.pageTheme, page.isLight) {
        when (prefs.pageTheme) {
            PAGE_THEME_MATCH_APP -> Unit
            "custom" -> if (page.isLight) lastLightPageTheme = "custom" else lastDarkPageTheme = "custom"
            else -> if (page.isLight) {
                lastLightPageTheme = prefs.pageTheme
            } else {
                lastDarkPageTheme = prefs.pageTheme
            }
        }
    }
    val fontFamily = remember(prefs, context) { readerFontFamily(prefs, context) }

    // ---------- Text to speech ----------
    val tts = remember { ReaderTts(context) }
    DisposableEffect(Unit) {
        onDispose { runCatching { tts.shutdown() } }
    }
    LaunchedEffect(prefs.ttsVoice) {
        tts.selectVoice(prefs.ttsVoice.ifBlank { null })
    }

    // ---------- Load & decode ----------
    var retryNonce by rememberSaveable { mutableIntStateOf(0) }
    var loadState by remember { mutableStateOf<LoadState>(LoadState.Loading) }
    var zoomPage by remember { mutableStateOf<Int?>(null) }
    var pdfTextPage by remember { mutableStateOf<Int?>(null) }
    var showPages by remember { mutableStateOf(false) }
    var recorded by rememberSaveable(target.uri) { mutableStateOf(false) }
    var archivePreview by remember { mutableStateOf<ArchivePreview?>(null) }
    var archivePreviewName by remember { mutableStateOf<String?>(null) }
    var archivePreviewLoading by remember { mutableStateOf(false) }
    /** (name, mime, bytes) of the opened archive entry, kept for the "Save entry" action. */
    var archiveEntrySave by remember { mutableStateOf<Triple<String, String, ByteArray>?>(null) }
    var pendingBinarySave by remember { mutableStateOf<Triple<String, String, ByteArray>?>(null) }
    var archivePassword by remember { mutableStateOf<String?>(null) }
    var archivePasswordPrompt by remember { mutableStateOf(false) }
    var archivePasswordError by remember { mutableStateOf<String?>(null) }
    // Bumped on every Unlock tap: re-submitting the SAME wrong password doesn't change
    // archivePassword, and without this nonce the load effect never restarts — the second
    // tap would be a silent no-op forever.
    var passwordNonce by remember { mutableIntStateOf(0) }
    var searchRegex by rememberSaveable { mutableStateOf(appSettings.defaultSearchRegex) }
    var logLevelFilter by remember { mutableStateOf<Set<String>?>(null) }
    var showTtsSettings by rememberSaveable { mutableStateOf(false) }
    var showNotes by rememberSaveable { mutableStateOf(false) }
    var showOutline by rememberSaveable { mutableStateOf(false) }
    var showInspector by rememberSaveable { mutableStateOf(false) }
    var showLogTools by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var saveBusy by remember { mutableStateOf(false) }
    var saveStatus by remember { mutableStateOf<String?>(null) }
    var diffTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var ephemeralNotes by remember { mutableStateOf<List<Annotation>>(emptyList()) }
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

    LaunchedEffect(target.uri, prefs.encoding, retryNonce, archivePassword, passwordNonce) {
        loadState = LoadState.Loading
        runCatching { strayPdfSession[0]?.close() }
        strayPdfSession[0] = null
        zoomPage = null
        pdfTextPage = null
        showPages = false
        archivePreview = null
        archivePreviewName = null
        archivePreviewLoading = false
        archivePasswordPrompt = false
        archivePasswordError = null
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
                        val listing = ArchiveReader.list(
                            bytes.data,
                            fmt,
                            target.name,
                            scratchDir = context.cacheDir,
                            password = archivePassword,
                        )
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
                            // The reader can be closed while text extraction is still running:
                            // the DisposableEffect that closes stray sessions has already run,
                            // so if this job is cancelled, close the session now instead of
                            // orphaning the native PdfRenderer and its file descriptors.
                            if (!isActive) {
                                runCatching { session.close() }
                                strayPdfSession[0] = null
                                throw CancellationException("Reader closed while the PDF was loading")
                            }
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
                    // Word documents also get a structured block view (headings, lists, tables) and,
                    // for DOCX, a faithful HTML render for the document WebView. Either failing just
                    // falls back to the plain-text view.
                    val wordBlocks = if (fmt.group == FormatGroup.WORD) {
                        runCatching { DocumentExtractor.extractBlocks(fmt, bytes.data) }
                            .getOrNull()?.takeIf { it.isNotEmpty() }
                    } else null
                    val wordHtml = if (fmt.group == FormatGroup.WORD && fmt.badge.uppercase() == "DOCX") {
                        runCatching { DocxHtmlConverter.fromBytes(bytes.data) }
                            .getOrNull()?.takeIf { it.isNotBlank() }
                    } else null
                    return LoadState.Ready(
                        text = text,
                        lines = text.split('\n'),
                        encoding = extracted.metaLabel,
                        truncated = extracted.truncated,
                        format = fmt,
                        mdBlocks = wordBlocks,
                        article = null,
                        jsonDoc = null,
                        xmlResult = null,
                        csv = null,
                        documentHtml = wordHtml,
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
                    // Persist only the file's own (non-automation) preferences; live rule/night/
                    // battery overlays stay runtime-only and never overwrite saved choices.
                    val current = basePrefsState.value
                    if (current != baseline) {
                        library.updateSettings(target.uri, current, incognito = false)
                    }
                }
                if (appSettings.indexLibraryContents && persist && state is LoadState.Ready) {
                    val indexed = state as LoadState.Ready
                    if (indexed.format.isTextOutput && indexed.text.isNotBlank()) {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                runCatching { app.contentIndex.record(target.uri, target.name, indexed.text) }
                            }
                        }
                    }
                }
            },
            onFailure = { e ->
                if (e is CancellationException) throw e
                if (e is ArchivePasswordRequiredException) {
                    archivePasswordPrompt = true
                    archivePasswordError = if (archivePassword.isNullOrBlank()) null
                    else "That password didn't unlock this archive. Try again."
                    loadState = LoadState.Loading
                } else {
                    val message = when (e) {
                        is SecurityException -> "InkDark can't read this file. Re-open it from Open a file — if it came from another app, share it to InkDark again."
                        is java.io.FileNotFoundException -> "The file could not be found. It may have been moved, renamed or deleted."
                        is IllegalStateException -> "Couldn't open this file. The provider may have removed it or refused access — pick it again with Open a file."
                        else -> e.message?.takeIf { it.isNotBlank() } ?: "Unknown error while reading the file."
                    }
                    loadState = LoadState.Error(message)
                }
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
        archiveEntrySave = null
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val data = ArchiveReader.readEntry(
                        state.bytes,
                        state.format,
                        entry.name,
                        target.name,
                        scratchDir = context.cacheDir,
                        password = archivePassword,
                    )
                    val entryFormat = Formats.fromName(entry.name) ?: FormatSniffer.sniff(data)
                        ?: DocFormat(FormatGroup.TEXT, "Plain text")
                    val preview = when {
                        entryFormat.group == FormatGroup.IMAGE -> {
                            val bmp = decodeBitmapSafe(data)
                                ?: throw ExtractionException("This image entry couldn't be decoded on this device.")
                            ArchivePreview.ImagePreview(entry.name, bmp, bmp.width, bmp.height) to data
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
                            ArchivePreview.TextPreview(entry.name, body, meta) to data
                        }
                        entryFormat.group == FormatGroup.ARCHIVE -> throw ExtractionException(
                            "Nested archives aren't previewed here. Extract this entry on its own to open it.",
                        )
                        else -> throw ExtractionException("InkDark can't preview this kind of entry.")
                    }
                    preview
                }
            }
            val resolvedPair = result.getOrElse { e ->
                if (e is CancellationException) throw e
                Pair(
                    ArchivePreview.Failure(
                        entry.name,
                        e.message?.takeIf { it.isNotBlank() } ?: "This entry couldn't be previewed.",
                    ),
                    null,
                )
            }
            archivePreview = resolvedPair.first
            // Keep the raw entry bytes (within the reader's size cap) so "Save entry" can hand
            // them to the SAF destination the user picks — no storage permission involved.
            val bytes = resolvedPair.second
            archiveEntrySave = if (bytes != null && bytes.size <= BINARY_MAX_BYTES) {
                Triple(entry.name, Formats.fromName(entry.name)?.let { DocumentSaver.mimeFor(it) } ?: "application/octet-stream", bytes)
            } else {
                null
            }
            archivePreviewLoading = false
        }
    }

    val ready = loadState as? LoadState.Ready
    val mode: ViewMode? = when {
        ready == null -> null
        else -> when (ready.format.group) {
            FormatGroup.PDF -> when {
                prefs.pdfMode == "text" -> ViewMode.LINES
                ready.pdf != null && (prefs.pdfRendered || ready.lines.isEmpty()) -> ViewMode.PDF_PAGES
                else -> ViewMode.LINES
            }
            FormatGroup.TEXT, FormatGroup.LOG, FormatGroup.CODE,
            FormatGroup.EPUB, FormatGroup.MOBI,
            FormatGroup.SPREADSHEET, FormatGroup.PRESENTATION -> ViewMode.LINES
            FormatGroup.WORD -> when {
                !prefs.officeRendered -> ViewMode.LINES
                !ready.documentHtml.isNullOrBlank() -> ViewMode.HTML_ORIGINAL
                ready.mdBlocks?.isNotEmpty() == true -> ViewMode.BLOCKS
                else -> ViewMode.LINES
            }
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
        FormatGroup.WORD -> ready.mdBlocks
        else -> null
    }

    // Outline anchors must live in the SAME index space the current view scrolls: block indices
    // only in the rendered-block view, line indices for every text view (including Markdown/
    // HTML/Word "Source" and PDF "Text"), page indices only for PDF pages. Building the outline
    // once from blocks and then using it in line mode jumped to block-index-as-line-index.
    val outlineItems: List<OutlineItem> = remember(ready, blocks, mode) {
        when {
            ready == null -> emptyList()
            blocks != null && mode == ViewMode.BLOCKS -> OutlineBuilder.fromMarkdown(blocks)
            ready.format.group == FormatGroup.PDF && mode == ViewMode.PDF_PAGES ->
                OutlineBuilder.fromPdfPages(ready.pdfPageTexts)
            blocks != null || ready.format.isRawText ||
                ready.format.group == FormatGroup.EPUB ||
                ready.format.group == FormatGroup.MOBI || ready.format.group == FormatGroup.WORD ||
                ready.format.group == FormatGroup.PDF ->
                OutlineBuilder.fromLines(ready.lines)
            else -> emptyList()
        }
    }

    val annotations: List<Annotation> = if (persist) liveEntry?.annotations ?: emptyList() else ephemeralNotes

    val highlightAnchors: Set<Int> = remember(annotations, tts.speaking, tts.paused, tts.currentSourceIndex) {
        buildSet {
            annotations.forEach { add(it.anchor) }
            if (tts.speaking || tts.paused) {
                val spoken = tts.currentSourceIndex
                if (spoken >= 0) add(spoken)
            }
        }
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

    // Reading-flow automation: focus mode (immersive) and auto-scroll start once per open when
    // a rule or long-book flow asks for them; a manual exit/toggle is never fought.
    LaunchedEffect(target.uri, overrides.focusMode) {
        if (overrides.focusMode == true) immersive = true
    }
    LaunchedEffect(target.uri, overrides.autoScroll) {
        overrides.autoScroll?.let { autoScroll = it }
    }

    val closeSearch = {
        searchOpen = false
        query = ""
    }

    // ---------- Restore reading position ----------
    LaunchedEffect(loadState) {
        val state = loadState as? LoadState.Ready
        if (state != null) {
            if (target.anchor >= 0) {
                // Opened from the notes/bookmarks hubs: jump straight to the saved anchor.
                val anchor = target.anchor
                val pdfPageCount = state.pdf?.pageCount ?: 0
                val targetPage = if (pdfPageCount > 0 && anchor < pdfPageCount) anchor else anchor
                val targetIndex = if (state.pdf != null && prefs.pdfMode == "two") targetPage / 2 else targetPage
                withFrameNanos { }
                runCatching { listState.scrollToItem(targetIndex.coerceAtLeast(0)) }
            } else if (appSettings.autoResume && persist) {
                val entry = library.get(target.uri)
                val anchor = entry?.anchor ?: 0
                val pct = entry?.progressPercent ?: 0f
                if (anchor > 0 && pct > 0.001f) {
                    withFrameNanos { }
                    val pdfPageCount = state.pdf?.pageCount ?: 0
                    val targetPage = when {
                        pdfPageCount <= 0 -> anchor
                        // Anchors saved from the old text-only PDF view are line indexes; map them
                        // to a page through the saved progress instead of clamping to the end.
                        anchor in 0 until pdfPageCount -> anchor
                        else -> (pct * pdfPageCount).toInt().coerceIn(0, pdfPageCount - 1)
                    }
                    val targetIndex = if (state.pdf != null && prefs.pdfMode == "two") targetPage / 2 else targetPage
                    runCatching { listState.scrollToItem(targetIndex) }
                }
            }
            restored = true
        }
    }

    // Switching views (rendered pages <-> extracted text) or the one/two-page mode can leave the
    // list anchored past the new item count; pull it back inside the PDF page range. Keyed on the
    // page mode and count too, so toggling "two-page" while already in PDF_PAGES re-clamps.
    val clampPdf = (loadState as? LoadState.Ready)?.pdf
    LaunchedEffect(mode, prefs.pdfMode, clampPdf?.pageCount) {
        val pdf = clampPdf
        if (mode == ViewMode.PDF_PAGES && pdf != null && pdf.pageCount > 0) {
            val idx = listState.firstVisibleItemIndex
            val maxItem = if (prefs.pdfMode == "two") ((pdf.pageCount + 1) / 2) - 1 else pdf.pageCount - 1
            if (idx > maxItem) runCatching { listState.scrollToItem(maxItem.coerceAtLeast(0)) }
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

    /** PDF anchors are always page indexes; two-page view items hold two pages each. */
    fun currentPdfAnchor(): Int {
        val index = listState.firstVisibleItemIndex
        return if (mode == ViewMode.PDF_PAGES && prefs.pdfMode == "two") index * 2 else index
    }

    fun pdfListItemForPage(page: Int): Int =
        if (mode == ViewMode.PDF_PAGES && prefs.pdfMode == "two") page / 2 else page

    fun saveProgressNow() {
        if (!persist || !restored) return
        if (mode == null || mode == ViewMode.HTML_ORIGINAL) return
        if (listState.layoutInfo.totalItemsCount <= 0) return
        library.updateProgress(
            uri = target.uri,
            percent = computeProgress(),
            anchor = currentPdfAnchor(),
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

    // Reading-flow automation: optionally drop a bookmark where the reader was closed. Skips
    // when a bookmark already exists at that anchor so repeated closes stay tidy.
    val autoBookmarkOnClose = rememberUpdatedState(newValue = {
        val res = resolutionState.value
        if (res.autoBookmarkOnClose && persist && ready != null && mode != null && mode != ViewMode.HTML_ORIGINAL) {
            val anchor = currentPdfAnchor()
            val exists = library.get(target.uri)?.bookmarks?.any { it.anchor == anchor } == true
            if (!exists) {
                runCatching { library.addBookmark(target.uri, "Auto bookmark", computeProgress(), anchor) }
            }
        }
    })
    DisposableEffect(Unit) {
        onDispose { runCatching { autoBookmarkOnClose.value() } }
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
        val ov = overridesState.value
        val base = basePrefsState.value
        val changed = ov.editedFields(base, next)
        val merged = AutomationEngine.applyUserEdit(base, ov, next)
        if (changed.isNotEmpty()) manualFields = manualFields + changed
        basePrefs = merged
        prefs = next
        if (persist) library.updateSettings(target.uri, merged, incognito = false)
    }

    // ---------- Reader dark mode toggle ----------
    // Switches the page between its last light and dark themes; falls back to Paper / Void
    // (or AMOLED when the app uses the true-black theme) if a saved candidate no longer fits.
    val togglePageDarkMode: () -> Unit = {
        val current = prefs
        val target = if (page.isLight) {
            val candidate = lastDarkPageTheme
            val resolved = PageThemes.resolve(
                id = candidate,
                chrome = chromePalette,
                customBackground = current.customBackground,
                customText = current.customText,
                customAccent = current.customAccent,
            )
            when {
                !resolved.isLight -> candidate
                chromePalette.id == "black" -> "amoled"
                else -> "void"
            }
        } else {
            val candidate = lastLightPageTheme
            val resolved = PageThemes.resolve(
                id = candidate,
                chrome = chromePalette,
                customBackground = current.customBackground,
                customText = current.customText,
                customAccent = current.customAccent,
            )
            if (resolved.isLight) candidate else "paper"
        }
        updatePrefs(current.copy(pageTheme = target))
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

    // ---------- Save / export / compare (system SAF only; no storage permission) ----------
    var pendingSave by remember { mutableStateOf<PendingSave?>(null) }
    var editingDraft by remember { mutableStateOf("") }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = result.data?.data
        val pending = pendingSave
        pendingSave = null
        if (uri == null || pending == null) return@rememberLauncherForActivityResult
        scope.launch {
            saveBusy = true
            saveStatus = "Saving…"
            val outcome = runCatching {
                withContext(Dispatchers.IO) { DocumentSaver.writeText(context, uri, pending.text) }
            }
            saveBusy = false
            outcome.fold(
                onSuccess = { saved ->
                    saveStatus = null
                    onMessage(pending.successMessage)
                    if (pending.openAfter) {
                        onOpenTarget?.invoke(
                            ReaderTarget(
                                uri = saved.uri,
                                name = target.name,
                                size = saved.bytes.toLong(),
                                mime = DocumentSaver.mimeFor(format),
                                incognito = target.incognito,
                                ephemeral = false,
                            ),
                        )
                    }
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    saveStatus = null
                    onMessage(e.message?.takeIf { it.isNotBlank() } ?: "The file couldn't be saved.")
                },
            )
        }
    }

    fun launchCreateDocument(mime: String, name: String, pending: PendingSave) {
        pendingSave = pending
        app.lockManager.beginExternalFlow()
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mime
            putExtra(Intent.EXTRA_TITLE, DocumentSaver.suggestName(name))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        runCatching { createDocumentLauncher.launch(intent) }.onFailure {
            pendingSave = null
            onMessage(PickerErrors.describe(it))
        }
    }

    // Binary "save as" for archive entries: same SAF CreateDocument flow, raw bytes out.
    val binarySaveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = result.data?.data
        val pending = pendingBinarySave
        pendingBinarySave = null
        if (uri == null || pending == null) return@rememberLauncherForActivityResult
        scope.launch {
            saveBusy = true
            saveStatus = "Saving…"
            val outcome = runCatching {
                withContext(Dispatchers.IO) { DocumentSaver.writeBytes(context, uri, pending.third) }
            }
            saveBusy = false
            outcome.fold(
                onSuccess = {
                    saveStatus = null
                    onMessage("Saved ${pending.first}")
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    saveStatus = null
                    onMessage(e.message?.takeIf { it.isNotBlank() } ?: "The file couldn't be saved.")
                },
            )
        }
    }

    fun launchBinarySave(name: String, mime: String, bytes: ByteArray) {
        pendingBinarySave = Triple(name, mime, bytes)
        app.lockManager.beginExternalFlow()
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mime
            putExtra(Intent.EXTRA_TITLE, name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        runCatching { binarySaveLauncher.launch(intent) }.onFailure {
            pendingBinarySave = null
            onMessage(PickerErrors.describe(it))
        }
    }

    suspend fun loadCompareText(uri: Uri): Pair<String, String> {
        val meta = runCatching { DocumentLoader.queryMeta(context, uri) }.getOrNull()
        val name = meta?.name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Comparison"
        val byName = Formats.fromName(name)
        val byMime = Formats.fromMime(meta?.mime)
        val fmt = byName ?: byMime ?: DocFormat(FormatGroup.TEXT, "Plain text")
        return if (fmt.isRawText) {
            val bytes = DocumentLoader.readCapped(context, uri, TextDecode.MAX_BYTES)
            val decoded = TextDecode.decode(bytes.data, "Auto", bytes.truncated)
            if (decoded.binary) throw ExtractionException("That file is binary, so it can't be compared as text.")
            name to decoded.text.replace("\r\n", "\n").replace('\r', '\n')
        } else {
            val bytes = DocumentLoader.readCapped(context, uri, BINARY_MAX_BYTES)
            if (bytes.truncated) throw ExtractionException("That file is larger than 32 MB, too large to compare here.")
            val extracted = DocumentExtractor.extract(fmt, bytes.data)
            name to extracted.text.replace("\r\n", "\n").replace('\r', '\n')
        }
    }

    fun loadCompareFrom(uri: Uri) {
        scope.launch {
            saveStatus = "Reading the comparison file…"
            val outcome = runCatching {
                withContext(Dispatchers.IO) { loadCompareText(uri) }
            }
            saveStatus = null
            outcome.fold(
                onSuccess = { (name, text) -> diffTarget = name to text },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    onMessage(e.message?.takeIf { it.isNotBlank() } ?: "That file couldn't be read for comparison.")
                },
            )
        }
    }

    val openCompareLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) loadCompareFrom(uri)
    }

    // Read-only fallback picker for devices where ACTION_OPEN_DOCUMENT won't launch.
    val compareFallbackLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) loadCompareFrom(uri)
    }

    val writeInPlaceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = result.data?.data
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            saveBusy = true
            saveStatus = "Saving…"
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                        )
                    }
                    DocumentSaver.writeText(context, uri, editingDraft)
                }
            }
            saveBusy = false
            outcome.fold(
                onSuccess = {
                    saveStatus = null
                    editing = false
                    onMessage("Saved in place")
                    retryNonce++
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    saveStatus = null
                    onMessage(e.message?.takeIf { it.isNotBlank() } ?: "The original file couldn't be written. Use Save as instead.")
                },
            )
        }
    }

    fun launchWriteInPlace() {
        app.lockManager.beginExternalFlow()
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = DocumentSaver.mimeFor(format)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        // Write access needs ACTION_OPEN_DOCUMENT with write flags; a read-only GetContent
        // fallback can't grant it, so only the diagnostic message applies here.
        runCatching { writeInPlaceLauncher.launch(intent) }.onFailure {
            onMessage(PickerErrors.describe(it))
        }
    }

    // Re-pick a file when a saved recent can no longer be opened (expired grant / moved file).
    val relinkLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        onRelink?.invoke(target.uri, uri.toString())
    }

    // Read-only fallback picker, mirroring Home's "Open a file": a relink only needs a read
    // grant, so if ACTION_OPEN_DOCUMENT can't launch on this device, ACTION_GET_CONTENT still
    // can. Without this, one failed launch left the user stuck on an error screen.
    val relinkFallbackLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        onRelink?.invoke(target.uri, uri.toString())
    }

    fun launchRelink() {
        if (onRelink == null) {
            onMessage("Open this file again with “Open a file”")
            return
        }
        app.lockManager.beginExternalFlow()
        val primary = runCatching { relinkLauncher.launch(arrayOf("*/*")) }.isSuccess
        if (!primary) {
            runCatching { relinkFallbackLauncher.launch("*/*") }
                .onFailure { onMessage(PickerErrors.describe(it)) }
        }
    }

    fun exportText() {
        val text = ready?.text
        if (text.isNullOrBlank()) {
            onMessage("There is no extracted text to export for this file")
            return
        }
        launchCreateDocument(
            DocumentSaver.mimeFor(format),
            target.name,
            PendingSave(text, openAfter = false, successMessage = "Text exported"),
        )
    }

    /** Exports the reader-mode HTML article as portable Markdown via SAF. */
    fun exportArticle() {
        val article = ready?.article
        if (article == null) {
            onMessage("There is no reader article to export for this file")
            return
        }
        val markdown = buildString {
            if (!article.title.isNullOrBlank()) appendLine("# ${article.title}")
            appendLine()
            append(blocksToMarkdown(article.blocks))
        }
        launchCreateDocument(
            "text/markdown",
            "${target.name.substringBeforeLast('.', target.name)}.md",
            PendingSave(markdown, openAfter = false, successMessage = "Article exported as Markdown"),
        )
    }

    fun printText() {
        val text = ready?.text
        val structured = blocks
        if (text.isNullOrBlank() && structured.isNullOrEmpty()) {
            onMessage("There is no extracted text to print for this file")
            return
        }
        val manager = context.getSystemService(PrintManager::class.java)
        if (manager == null) {
            onMessage("No system print service is available on this device")
            return
        }
        app.lockManager.beginExternalFlow()
        // Prefer the structured renderer (headings, bold, real tables) when blocks are available;
        // otherwise fall back to the flattened text printer (which enforces the print size cap).
        val adapter = if (!structured.isNullOrEmpty()) {
            BlockPrintAdapter(target.name, structured, text.orEmpty())
        } else {
            try {
                TextPrintAdapter.requirePrintable(text.orEmpty())
            } catch (e: Exception) {
                onMessage(e.message ?: "This document can't be printed.")
                return
            }
            TextPrintAdapter(target.name, text.orEmpty(), format.group == FormatGroup.LOG || format.group == FormatGroup.CODE)
        }
        val opened = runCatching {
            manager.print("InkDark · ${target.name}", adapter, null)
        }.isSuccess
        if (!opened) onMessage("The system print service couldn't be opened")
    }

    // ---------- Editing ----------
    val canEdit = format.isRawText && ready is LoadState.Ready && !(ready as LoadState.Ready).truncated

    fun startEditing() {
        val text = (ready as? LoadState.Ready)?.text
        if (text == null) {
            onMessage("Wait for the file to finish opening")
            return
        }
        if (!format.isRawText) {
            onMessage("Only text-based files can be edited; binary documents stay read-only")
            return
        }
        if ((ready as? LoadState.Ready)?.truncated == true) {
            onMessage("This file was truncated while opening, so editing it could lose content")
            return
        }
        editingDraft = text
        saveStatus = null
        editing = true
    }

    // ---------- Notes & highlights ----------
    fun currentQuoteFor(anchor: Int): String {
        val state = ready ?: return ""
        return when (mode) {
            ViewMode.BLOCKS -> blocksSearchTexts(blocks.orEmpty()).getOrNull(anchor)?.take(500).orEmpty()
            ViewMode.PDF_PAGES -> state.pdfPageTexts.getOrNull(anchor)?.take(500).orEmpty()
            ViewMode.CSV_TABLE -> {
                // The table renders its header row outside the list, so anchors are body-row
                // indices — skip the header when quoting, or every note cites the wrong row.
                val rows = state.csv?.rows.orEmpty()
                val row = if (rows.size > 1) rows.getOrNull(anchor + 1) else rows.getOrNull(anchor)
                row?.joinToString(" | ")?.take(500).orEmpty()
            }
            else -> state.lines.getOrNull((anchor - headerOffset).coerceAtLeast(0))?.take(500).orEmpty()
        }
    }

    fun addNoteAtCurrent(note: String, color: String) {
        if (ready == null || mode == null) {
            onMessage("Wait for the file to finish opening")
            return
        }
        val anchor = if (mode == ViewMode.HTML_ORIGINAL) 0 else currentPdfAnchor()
        val percent = if (mode == ViewMode.HTML_ORIGINAL) 0f else progressPercent
        val quote = currentQuoteFor(anchor)
        if (persist) {
            library.addAnnotation(target.uri, anchor, percent, quote, note, color)
        } else {
            ephemeralNotes = ephemeralNotes + Annotation(
                id = java.util.UUID.randomUUID().toString(),
                anchor = anchor.coerceAtLeast(0),
                percent = percent.coerceIn(0f, 1f),
                quote = quote.take(500),
                note = note.take(2000),
                createdAt = System.currentTimeMillis(),
                color = color,
            )
        }
        onMessage("Note added")
    }

    fun removeNote(id: String) {
        if (persist) library.removeAnnotation(target.uri, id)
        else ephemeralNotes = ephemeralNotes.filterNot { it.id == id }
    }

    // ---------- Custom font import (system picker -> private files dir) ----------
    var fontsNonce by remember { mutableIntStateOf(0) }

    fun importFontFrom(uri: Uri) {
        scope.launch {
            val outcome = runCatching {
                withContext(Dispatchers.IO) { FontImport.import(context, uri, null) }
            }
            outcome.fold(
                onSuccess = { imported ->
                    updatePrefs(prefs.copy(customFont = imported.path))
                    fontsNonce++
                    onMessage("Font imported: ${imported.name}")
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    onMessage(e.message?.takeIf { it.isNotBlank() } ?: "That font couldn't be imported.")
                },
            )
        }
    }

    val fontPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) importFontFrom(uri)
    }

    // Read-only fallback picker for devices where ACTION_OPEN_DOCUMENT won't launch.
    val fontFallbackLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) importFontFrom(uri)
    }

    fun importFont() {
        app.lockManager.beginExternalFlow()
        val primary = runCatching { fontPickerLauncher.launch(arrayOf("*/*")) }.isSuccess
        if (!primary) {
            runCatching { fontFallbackLauncher.launch("*/*") }
                .onFailure { onMessage(PickerErrors.describe(it)) }
        }
    }

    fun removeFont() {
        val path = prefs.customFont
        if (path.isBlank()) return
        FontImport.delete(context, path)
        updatePrefs(prefs.copy(customFont = ""))
        fontsNonce++
        onMessage("Imported font removed")
    }

    // ---------- Reading goals ----------
    // Only FOREGROUND time counts: each ON_RESUME opens an interval and ON_PAUSE/ON_STOP closes
    // it, so time the app spent in the background no longer inflates the daily minutes (the old
    // open→close wall-clock span did). The split view's second pane passes countsReadingGoal
    // = false so one wall-clock minute is never banked twice.
    var goalAccumulatedMs by remember(target.uri) { mutableLongStateOf(0L) }
    var goalResumeAt by remember(target.uri) { mutableLongStateOf(0L) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, target.uri) {
        fun settle() {
            val started = goalResumeAt
            if (started > 0L) {
                goalAccumulatedMs += System.currentTimeMillis() - started
                goalResumeAt = 0L
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> if (goalResumeAt == 0L) goalResumeAt = System.currentTimeMillis()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> settle()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            goalResumeAt = System.currentTimeMillis()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            settle()
            val minutes = (goalAccumulatedMs / 60_000L).toInt()
            if (minutes > 0 && countsReadingGoal && !target.incognito && !target.ephemeral) {
                runCatching { app.goals.recordReading(minutes) }
                // Local stats dashboard: same foreground-time gate, stored app-private.
                runCatching {
                    app.stats.recordSession(
                        ReadingSession(
                            dayKey = ReadingGoalLogic.dayKey(System.currentTimeMillis()),
                            uri = target.uri,
                            name = target.name,
                            formatGroup = format.group.name,
                            minutes = minutes,
                            at = System.currentTimeMillis(),
                        ),
                    )
                }
            }
        }
    }

    // ---------- Text to speech ----------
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
                        val pageIdx = currentPdfAnchor()
                        val pageTexts = ready?.pdfPageTexts.orEmpty()
                        if (pageIdx > 0 && pageTexts.isNotEmpty()) {
                            pageTexts.take(pageIdx.coerceAtMost(pageTexts.size))
                                .sumOf { p -> p.count { it == '\n' } }
                                .coerceIn(0, (items.size - 1).coerceAtLeast(0))
                        } else 0
                    } else {
                        (listState.firstVisibleItemIndex - headerOffset).coerceAtLeast(0)
                    }
                    tts.speak(items, start, prefs.ttsSpeed, prefs.ttsPitch, prefs.ttsSleepMinutes)
                    if (tts.available == false) onMessage("Text-to-speech isn't available on this device")
                }
            }
        }
    }

    // Reading-flow automation: start read-aloud with the configured sleep timer for EPUBs.
    var autoTtsStarted by remember(target.uri) { mutableStateOf(false) }
    LaunchedEffect(ready != null, rawResolution.autoTtsEpub, target.uri) {
        val state = (loadState as? LoadState.Ready) ?: return@LaunchedEffect
        if (autoTtsStarted || !rawResolution.autoTtsEpub || state.format.group != FormatGroup.EPUB) {
            return@LaunchedEffect
        }
        val items = state.lines
        if (items.none { it.isNotBlank() }) return@LaunchedEffect
        autoTtsStarted = true
        val current = prefsState.value
        val sleep = if (rawResolution.autoTtsEpubSleepMinutes > 0) {
            rawResolution.autoTtsEpubSleepMinutes
        } else {
            current.ttsSleepMinutes
        }
        val start = if (appSettings.autoResume && persist) {
            (library.get(target.uri)?.anchor ?: 0).coerceIn(0, (items.size - 1).coerceAtLeast(0))
        } else 0
        tts.speak(items, start, current.ttsSpeed, current.ttsPitch, sleep)
        if (tts.available == false) {
            onMessage("Text-to-speech isn't available on this device")
        } else {
            onMessage(if (sleep > 0) "Read-aloud started · sleep timer $sleep min" else "Read-aloud started")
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
            val anchor = if (mode == ViewMode.HTML_ORIGINAL) 0 else currentPdfAnchor()
            val pct = if (mode == ViewMode.HTML_ORIGINAL) 0f else progressPercent
            val csvHasHeader = (ready as? LoadState.Ready)?.csv?.let { it.rows.size > 1 } == true
            library.addBookmark(target.uri, bookmarkLabelFor(mode, anchor, headerOffset, csvHasHeader), pct, anchor)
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
            // Hand the bars back to the app chrome appearance (light chrome needs dark icons).
            controller?.isAppearanceLightStatusBars = InkColors.isLight
            controller?.isAppearanceLightNavigationBars = InkColors.isLight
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
                    onToggleDarkMode = togglePageDarkMode,
                    onToggleSearch = {
                        when {
                            loadState is LoadState.Image -> onMessage("Search isn't available for images")
                            loadState is LoadState.Archive -> onMessage("Search isn't available in archive view")
                            mode == ViewMode.HTML_ORIGINAL -> onMessage("Search isn't available in the formatted document view — switch to Text mode to search and read aloud")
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
                        icon = if (page.isLight) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                        label = "Dark page",
                        trailing = if (page.isLight) "Off" else "On",
                        onClick = { menuOpen = false; togglePageDarkMode() },
                    )
                    MenuRow(
                        icon = Icons.Rounded.Tune,
                        label = "Reading settings",
                        onClick = { menuOpen = false; showSettings = true },
                    )
                    MenuRow(
                        icon = Icons.Rounded.RecordVoiceOver,
                        label = "Read-aloud settings",
                        onClick = { menuOpen = false; showTtsSettings = true },
                    )
                    if (outlineItems.isNotEmpty()) {
                        MenuRow(
                            icon = Icons.Rounded.List,
                            label = "Outline",
                            trailing = "${outlineItems.size}",
                            onClick = { menuOpen = false; showOutline = true },
                        )
                    }
                    MenuRow(
                        icon = Icons.Rounded.NoteAdd,
                        label = "Notes & highlights",
                        trailing = "${annotations.size}",
                        onClick = { menuOpen = false; showNotes = true },
                    )
                    MenuRow(
                        icon = Icons.Rounded.Info,
                        label = "Document inspector",
                        onClick = { menuOpen = false; showInspector = true },
                    )
                    if (canEdit) {
                        MenuRow(
                            icon = Icons.Rounded.Edit,
                            label = "Edit text",
                            onClick = { menuOpen = false; startEditing() },
                        )
                    }
                    if (ready != null && ready.format.isTextOutput) {
                        MenuRow(
                            icon = Icons.Rounded.CompareArrows,
                            label = "Compare with…",
                            onClick = {
                                menuOpen = false
                                app.lockManager.beginExternalFlow()
                                val primary = runCatching { openCompareLauncher.launch(arrayOf("*/*")) }.isSuccess
                                if (!primary) {
                                    runCatching { compareFallbackLauncher.launch("*/*") }
                                        .onFailure { onMessage(PickerErrors.describe(it)) }
                                }
                            },
                        )
                        MenuRow(
                            icon = Icons.Rounded.UploadFile,
                            label = "Export text…",
                            onClick = { menuOpen = false; exportText() },
                        )
                        MenuRow(
                            icon = Icons.Rounded.Print,
                            label = "Print…",
                            onClick = { menuOpen = false; printText() },
                        )
                    }
                    if (ready?.article != null) {
                        MenuRow(
                            icon = Icons.Rounded.UploadFile,
                            label = "Export article…",
                            onClick = { menuOpen = false; exportArticle() },
                        )
                    }
                    if (format.group == FormatGroup.LOG) {
                        MenuRow(
                            icon = Icons.Rounded.Tune,
                            label = "Log tools",
                            onClick = { menuOpen = false; showLogTools = true },
                        )
                    }
                    if (format.group == FormatGroup.PDF && ready != null && ready.lines.isEmpty()) {
                        MenuRow(
                            icon = Icons.Rounded.Lock,
                            label = "Scanned text (OCR)",
                            onClick = {
                                menuOpen = false
                                onMessage(OcrSupport.availability().reason)
                            },
                        )
                    }
                    if (onOpenNewTab != null) {
                        MenuRow(
                            icon = Icons.Rounded.Description,
                            label = "Open in new tab",
                            onClick = { menuOpen = false; onOpenNewTab.invoke() },
                        )
                    }
                    if (onToggleSplit != null) {
                        MenuRow(
                            icon = Icons.Rounded.GridView,
                            label = if (splitActive) "Exit split view" else "Split view",
                            onClick = { menuOpen = false; onToggleSplit.invoke() },
                        )
                    }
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
                    .fillMaxWidth()
                    .then(if (prefs.contentMargin > 0) Modifier.padding(horizontal = prefs.contentMargin.dp) else Modifier),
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
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                ReaderError(
                                    message = state.message,
                                    page = page,
                                    onRetry = { retryNonce++ },
                                )
                                // A saved recent that can no longer be opened (expired grant or a
                                // moved file) can be re-pointed at a freshly picked copy.
                                if (persist && onRelink != null) {
                                    OutlineButton(
                                        text = "Choose file again",
                                        icon = Icons.Rounded.FolderOpen,
                                        onClick = { launchRelink() },
                                        accent = page.accent,
                                    )
                                }
                            }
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
                                    archiveEntrySave = null
                                },
                                onSave = archiveEntrySave?.let { save ->
                                    { launchBinarySave(save.first, save.second, save.third) }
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
                                        twoPage = prefs.pdfMode == "two",
                                        marginPercent = prefs.pdfMargin,
                                        onCopy = copyText,
                                        pageTextsForSelection = state.pdfPageTexts,
                                        onSelectText = { pageIndex ->
                                            if (state.pdfPageTexts.getOrNull(pageIndex).isNullOrBlank()) {
                                                onMessage("This page has no text layer to select (it may be a scanned image)")
                                            } else {
                                                pdfTextPage = pageIndex
                                            }
                                        },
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
                                    fontFamily = fontFamily,
                                    highlightAnchors = highlightAnchors,
                                    searchRegex = searchRegex,
                                    onToggleSearchRegex = { searchRegex = !searchRegex },
                                    logLevelFilter = if (format.group == FormatGroup.LOG) logLevelFilter else null,
                                    enableSelection = format.group == FormatGroup.PDF && mode == ViewMode.LINES,
                                    onLineLongPress = { rawLine, line ->
                                        if (persist) {
                                            // Canonical bookmark anchor = raw list index (header
                                            // included), the same space the menu bookmark and the
                                            // jump/quote handlers use — otherwise this lands one
                                            // row high whenever an error header is shown.
                                            val anchor = rawLine + headerOffset
                                            library.addBookmark(target.uri, bookmarkLabelFor(mode, anchor, headerOffset), progressPercent, anchor)
                                        }
                                        onMessage(line.take(120).ifBlank { "Empty line" }.let { "Marked: $it" })
                                    },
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
                                        fontFamily = fontFamily,
                                        highlightAnchors = highlightAnchors,
                                        searchRegex = searchRegex,
                                        onToggleSearchRegex = { searchRegex = !searchRegex },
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
                                        fontFamily = FontFamily.Monospace,
                                        onCopy = copyText,
                                        highlightAnchors = highlightAnchors,
                                        searchRegex = searchRegex,
                                        onToggleSearchRegex = { searchRegex = !searchRegex },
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
                                        fontFamily = FontFamily.Monospace,
                                        onCopy = copyText,
                                        highlightAnchors = highlightAnchors,
                                        searchRegex = searchRegex,
                                        onToggleSearchRegex = { searchRegex = !searchRegex },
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
                                        fontFamily = fontFamily,
                                        onCopy = copyText,
                                        highlightAnchors = highlightAnchors,
                                        searchRegex = searchRegex,
                                        onToggleSearchRegex = { searchRegex = !searchRegex },
                                        onExportVisible = { visible ->
                                            val text = visible.rows.joinToString("\n") { row ->
                                                CsvTools.rowToText(row, visible.delimiter)
                                            }
                                            launchCreateDocument(
                                                "text/csv",
                                                target.name,
                                                PendingSave(text, openAfter = false, successMessage = "Exported the visible CSV rows"),
                                            )
                                        },
                                    )
                                }
                            }
                            ViewMode.HTML_ORIGINAL -> {
                                // HTML files render their own source; Word DOCX renders the
                                // converted document HTML (documentHtml). Both use the locked-down
                                // WebView with the reader theme (light or dark) injected.
                                HtmlOriginalView(
                                    html = state.documentHtml ?: state.text,
                                    prefs = prefs,
                                    page = page,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }

                // Volume-key paging. This reader only claims the volume keys while it is the
                // active, paging-enabled, single-pane view, so the system volume still works
                // everywhere else in InkDark and split view never double-scrolls both panes.
                val volumePagingEnabled =
                    prefs.volumeKeysPaging && mode != null && mode != ViewMode.HTML_ORIGINAL && !splitActive
                DisposableEffect(volumePagingEnabled) {
                    ReaderKeys.setActive(volumePagingEnabled)
                    onDispose { ReaderKeys.setActive(false) }
                }
                val keyEvents by ReaderKeys.events.collectAsState()
                LaunchedEffect(keyEvents, volumePagingEnabled) {
                    val event = keyEvents ?: return@LaunchedEffect
                    if (!volumePagingEnabled) {
                        ReaderKeys.consume(event.token)
                        return@LaunchedEffect
                    }
                    val total = listState.layoutInfo.totalItemsCount
                    if (total > 0) {
                        val pageStep = if (mode == ViewMode.PDF_PAGES) 1 else 12
                        val delta = if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) pageStep else -pageStep
                        val next = (listState.firstVisibleItemIndex + delta).coerceIn(0, total - 1)
                        runCatching { listState.animateScrollToItem(next) }
                    }
                    ReaderKeys.consume(event.token)
                }

                // Optional edge tap zones for one-handed paging. They cover only narrow side
                // strips, so normal reading, selection and tree expansion stay untouched.
                if (prefs.tapZones == "scroll" && mode != null && mode != ViewMode.HTML_ORIGINAL) {
                    val total = listState.layoutInfo.totalItemsCount
                    if (total > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .fillMaxHeight()
                                .width(44.dp)
                                .clickable {
                                    val next = (listState.firstVisibleItemIndex - 12).coerceAtLeast(0)
                                    scope.launch { runCatching { listState.animateScrollToItem(next) } }
                                },
                            contentAlignment = Alignment.CenterStart,
                        ) {}
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(44.dp)
                                .clickable {
                                    val next = (listState.firstVisibleItemIndex + 12).coerceAtMost(total - 1)
                                    scope.launch { runCatching { listState.animateScrollToItem(next) } }
                                },
                            contentAlignment = Alignment.CenterEnd,
                        ) {}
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
                val layoutDirection = LocalLayoutDirection.current
                val dockAlignment = when (prefs.handedness) {
                    "left" -> Alignment.BottomStart
                    "right" -> Alignment.BottomEnd
                    else -> if (layoutDirection == LayoutDirection.Rtl) Alignment.BottomEnd else Alignment.BottomStart
                }
                Box(
                    modifier = Modifier
                        .align(dockAlignment)
                        .navigationBarsPadding()
                        .padding(bottom = 10.dp, start = if (dockAlignment == Alignment.BottomStart) 10.dp else 0.dp, end = if (dockAlignment == Alignment.BottomEnd) 10.dp else 0.dp),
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
            val zoomText = ready?.pdfPageTexts?.getOrNull(zoomIndex).orEmpty().trim()
            PdfZoomOverlay(
                session = zoomSession,
                index = zoomIndex,
                nightFilter = prefs.nightFilter,
                extraDim = prefs.extraDim,
                onClose = { zoomPage = null },
                modifier = Modifier.fillMaxSize(),
                hasText = zoomText.isNotEmpty(),
                onSelectText = {
                    if (zoomText.isNotEmpty()) pdfTextPage = zoomIndex
                    else onMessage("This page has no text layer to select (it may be a scanned image)")
                },
                onCopyText = { if (zoomText.isNotEmpty()) copyText(zoomText) },
            )
        }

        // Full-screen text editor (raw text formats only).
        if (editing) {
            Box(modifier = Modifier.fillMaxSize()) {
                TextEditorScreen(
                    name = target.name,
                    text = editingDraft,
                    page = page,
                    busy = saveBusy,
                    status = saveStatus,
                    onSave = { draft ->
                        editingDraft = draft
                        launchWriteInPlace()
                    },
                    onSaveAs = { draft ->
                        editingDraft = draft
                        launchCreateDocument(
                            DocumentSaver.mimeFor(format),
                            target.name,
                            PendingSave(draft, openAfter = true, successMessage = "Saved as a new file"),
                        )
                    },
                    onCancel = { editing = false },
                )
            }
        }

        // Full-screen line diff against another local file.
        val diff = diffTarget
        if (diff != null) {
            Box(modifier = Modifier.fillMaxSize()) {
                DiffScreen(
                    leftName = target.name,
                    rightName = diff.first,
                    leftText = ready?.text.orEmpty(),
                    rightText = diff.second,
                    onClose = { diffTarget = null },
                )
            }
        }

        if (archivePasswordPrompt) {
            ArchivePasswordDialog(
                format = format.badge,
                error = archivePasswordError,
                busy = false,
                onSubmit = { password ->
                    archivePasswordError = null
                    archivePassword = password
                    passwordNonce++
                },
                onDismiss = {
                    archivePasswordPrompt = false
                    archivePassword = null
                    archivePasswordError = null
                    loadState = LoadState.Error("The archive stays closed until its password is entered.")
                },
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
                appChrome = chromePalette,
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
                onImportFont = { importFont() },
                onRemoveFont = { removeFont() },
                customFontName = prefs.customFont.substringAfterLast('/').substringAfterLast('\\').takeIf { it.isNotBlank() },
                onReset = {
                    manualFields = emptySet()
                    basePrefs = baseline
                    prefs = rawResolution.overrides.applyTo(baseline)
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
                    val page = targetPage.coerceIn(0, pdf.pageCount - 1)
                    val idx = if (prefs.pdfMode == "two") page / 2 else page
                    scope.launch { runCatching { listState.scrollToItem(idx) } }
                }
            },
        )
    }

    // ---------- PDF text layer sheet (select / copy text from rendered pages) ----------
    val textSheetPage = pdfTextPage
    if (textSheetPage != null && ready != null && ready.pdfPageTexts.any { it.isNotBlank() }) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { pdfTextPage = null },
            sheetState = sheetState,
            containerColor = InkColors.Surface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = InkColors.Stroke) },
        ) {
            PdfTextSheetContent(
                pageTexts = ready.pdfPageTexts,
                initialPage = textSheetPage,
                pageCount = ready.pdf?.pageCount ?: ready.pdfPageTexts.size,
                onCopy = { text -> copyText(text) },
                onShare = { text ->
                    val shared = TextSharing.shareText(
                        context = context,
                        text = text,
                        subject = target.name,
                    )
                    if (!shared) onMessage("No app is available to share text")
                },
                onOpenTextMode = {
                    pdfTextPage = null
                    if (mode == ViewMode.PDF_PAGES) updatePrefs(prefs.copy(pdfMode = "text"))
                },
            )
        }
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
                        val targetPage = when {
                            mode != ViewMode.PDF_PAGES || pdfPages <= 0 -> bm.anchor.coerceAtLeast(0)
                            bm.anchor in 0 until pdfPages -> bm.anchor
                            // Old text-view bookmarks ("Line N") map by saved percentage.
                            else -> (bm.percent * pdfPages).toInt().coerceIn(0, pdfPages - 1)
                        }
                        val targetIndex = if (mode == ViewMode.PDF_PAGES) pdfListItemForPage(targetPage) else targetPage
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

    // ---------- Read-aloud settings ----------
    if (showTtsSettings) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showTtsSettings = false },
            sheetState = sheetState,
            containerColor = InkColors.Surface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = InkColors.Stroke) },
        ) {
            TtsSheetContent(
                speed = prefs.ttsSpeed,
                pitch = prefs.ttsPitch,
                sleepMinutes = prefs.ttsSleepMinutes,
                voices = tts.voices,
                selectedVoice = tts.selectedVoice,
                available = tts.available,
                onSpeed = { updatePrefs(prefs.copy(ttsSpeed = it)) },
                onPitch = { updatePrefs(prefs.copy(ttsPitch = it)) },
                onSleep = { updatePrefs(prefs.copy(ttsSleepMinutes = it)) },
                onVoice = { id ->
                    updatePrefs(prefs.copy(ttsVoice = id.orEmpty()))
                    tts.selectVoice(id)
                },
            )
        }
    }

    // ---------- Notes & highlights ----------
    if (showNotes) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showNotes = false },
            sheetState = sheetState,
            containerColor = InkColors.Surface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = InkColors.Stroke) },
        ) {
            NotesSheetContent(
                annotations = annotations,
                incognito = !persist,
                // Use the same anchor addNoteAtCurrent stores, so the preview matches the note
                // (matters in two-page PDF view, where the anchor is a page, not a list item).
                currentQuote = currentQuoteFor(if (mode == ViewMode.HTML_ORIGINAL) 0 else currentPdfAnchor()),
                page = page,
                onAdd = { note, color -> addNoteAtCurrent(note, color) },
                onJump = { anchor ->
                    showNotes = false
                    if (mode == ViewMode.HTML_ORIGINAL) {
                        onMessage("Switch out of Original HTML view to jump to a note")
                    } else {
                        val item = if (mode == ViewMode.PDF_PAGES) pdfListItemForPage(anchor) else anchor
                        scope.launch { runCatching { listState.scrollToItem(item.coerceAtLeast(0)) } }
                    }
                },
                onDelete = { id -> removeNote(id) },
                onShare = { text ->
                    val shared = TextSharing.shareText(context, text, subject = target.name)
                    if (!shared) onMessage("No app is available to share text")
                },
                onExport = {
                    val markdown = NotesExport.markdownFor(
                        target.name,
                        annotations,
                        liveEntry?.bookmarks.orEmpty(),
                    )
                    launchCreateDocument(
                        "text/markdown",
                        "${target.name.substringBeforeLast('.', target.name)}-notes.md",
                        PendingSave(markdown, openAfter = false, successMessage = "Notes exported"),
                    )
                },
            )
        }
    }

    // ---------- Outline ----------
    if (showOutline) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showOutline = false },
            sheetState = sheetState,
            containerColor = InkColors.Surface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = InkColors.Stroke) },
        ) {
            OutlineSheetContent(
                items = outlineItems,
                onSelect = { item ->
                    showOutline = false
                    if (mode == ViewMode.HTML_ORIGINAL) {
                        onMessage("Switch out of Original HTML view to use the outline")
                    } else {
                        val targetIndex = when (mode) {
                            ViewMode.PDF_PAGES -> pdfListItemForPage(item.anchor)
                            ViewMode.BLOCKS -> item.anchor
                            else -> item.anchor + headerOffset
                        }
                        scope.launch { runCatching { listState.scrollToItem(targetIndex.coerceAtLeast(0)) } }
                    }
                },
            )
        }
    }

    // ---------- Document inspector ----------
    if (showInspector) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showInspector = false },
            sheetState = sheetState,
            containerColor = InkColors.Surface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = InkColors.Stroke) },
        ) {
            val state = loadState
            val facts = remember(state, target, format) {
                when (state) {
                    is LoadState.Ready -> {
                        val extras = ArrayList<Pair<String, String>>()
                        state.pdf?.let { pdf -> extras += "PDF pages" to pdf.pageCount.toString() }
                        (state.jsonDoc as? JsonDoc.Valid)?.let { json ->
                            extras += "JSON nodes" to json.nodeCount.toString()
                            extras += "JSON Lines" to if (json.isLines) "yes" else "no"
                        }
                        state.xmlResult?.let { xml ->
                            extras += "XML elements" to xml.nodeCount.toString()
                            extras += "XML attributes" to xml.attributeCount.toString()
                        }
                        state.csv?.let { csv ->
                            extras += "CSV rows" to csv.rows.size.toString()
                            extras += "CSV delimiter" to CsvParser.delimiterLabel(csv.delimiter)
                        }
                        DocumentInspector.inspect(
                            name = target.name,
                            sizeBytes = target.size,
                            formatLabel = format.label,
                            encoding = state.encoding,
                            text = state.text,
                            truncated = state.truncated,
                            extras = extras,
                        )
                    }
                    is LoadState.Image -> DocumentInspector.inspect(
                        name = target.name,
                        sizeBytes = target.size,
                        formatLabel = state.format.label,
                        encoding = "image",
                        text = "",
                        truncated = false,
                        extras = listOf("Image size" to "${state.width} × ${state.height}", "Rendering" to "on-device"),
                    )
                    is LoadState.Archive -> DocumentInspector.inspect(
                        name = target.name,
                        sizeBytes = target.size,
                        formatLabel = state.format.label,
                        encoding = "archive",
                        text = "",
                        truncated = false,
                        extras = listOf(
                            "Entries" to state.listing.totalEntries.toString(),
                            "Preview cap" to "16 MB per entry",
                        ),
                    )
                    else -> null
                }
            }
            if (facts != null) {
                InspectorSheetContent(facts = facts, onCopy = copyText)
            } else {
                Text(
                    "Wait for the file to finish opening, then inspect it here.",
                    color = InkColors.Muted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    }

    // ---------- Log tools ----------
    if (showLogTools && format.group == FormatGroup.LOG) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showLogTools = false },
            sheetState = sheetState,
            containerColor = InkColors.Surface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = InkColors.Stroke) },
        ) {
            val lines = ready?.lines.orEmpty()
            val stamps = remember(lines) { LogTools.timestamps(lines) }
            LogToolsSheetContent(
                timestamps = stamps,
                levelFilter = logLevelFilter.orEmpty(),
                onToggleLevel = { level ->
                    val current = logLevelFilter.orEmpty().toMutableSet()
                    if (level in current) current.remove(level) else current.add(level)
                    logLevelFilter = if (current.isEmpty()) null else current
                },
                onClearLevels = { logLevelFilter = null },
                onJump = { line ->
                    showLogTools = false
                    scope.launch { runCatching { listState.scrollToItem(line) } }
                },
                onTail = {
                    showLogTools = false
                    val total = listState.layoutInfo.totalItemsCount
                    if (total > 0) scope.launch { runCatching { listState.scrollToItem(total - 1) } }
                },
                onFollow = {
                    showLogTools = false
                    autoScroll = true
                    val total = listState.layoutInfo.totalItemsCount
                    if (total > 0) scope.launch { runCatching { listState.scrollToItem(total - 1) } }
                    onMessage("Following — InkDark will keep scrolling until the end or you stop it")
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
