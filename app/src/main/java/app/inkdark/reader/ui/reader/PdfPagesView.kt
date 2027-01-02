package app.inkdark.reader.ui.reader

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PagePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

private const val MAX_PDF_ZOOM = 5f

private sealed interface PdfPageRender {
    data object Loading : PdfPageRender
    data class Ready(val bitmap: Bitmap, val width: Int, val height: Int) : PdfPageRender
    data class Failed(val width: Int, val height: Int) : PdfPageRender
}

private sealed interface PdfZoomRender {
    data object Loading : PdfZoomRender
    data class Ready(val bitmap: Bitmap) : PdfZoomRender
    data object Failed : PdfZoomRender
}

private fun PdfPageRender.aspect(): Float = when (this) {
    is PdfPageRender.Ready -> width.toFloat() / height.coerceAtLeast(1)
    is PdfPageRender.Failed -> width.toFloat() / height.coerceAtLeast(1)
    PdfPageRender.Loading -> 595f / 842f
}

private val PdfWhitespace = Regex("\\s+")

/**
 * Continuous, rendered PDF page reader. Each page is drawn from [PdfRenderSession] with its real
 * text, images and layout. The whole page list supports direct pinch-to-zoom (no tap needed)
 * and pans while zoomed; tapping a page still opens the dedicated full-screen zoom viewer. The
 * same [listState] powers progress, bookmarks and auto-scroll, so PDF pages behave like every
 * other InkDark document. [twoPage] renders pages in side-by-side pairs, [marginPercent]
 * (0..14) insets the pages horizontally, and top-end chips copy the current page's text layer
 * or open it for selection when [pageTextsForSelection] is provided. Long-pressing a page also
 * opens its text layer for selection through [onSelectText] (rendered pages are bitmaps, so
 * text selection works on the extracted layer rather than on pixels).
 */
@Composable
internal fun PdfPagesReader(
    session: PdfRenderSession,
    pageTexts: List<String>,
    page: PagePalette,
    listState: LazyListState,
    searchOpen: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
    onPageTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
    twoPage: Boolean = false,
    marginPercent: Int = 0,
    onCopy: (String) -> Unit = {},
    pageTextsForSelection: List<String> = emptyList(),
    onSelectText: ((Int) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val searchable = remember(pageTexts) {
        pageTexts.map { it.replace(PdfWhitespace, " ").trim().lowercase(Locale.ROOT) }
    }
    val matches = remember(searchable, query) {
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) emptyList()
        else searchable.mapIndexedNotNull { idx, text -> if (text.contains(needle)) idx else null }
    }
    var current by remember(matches) { mutableIntStateOf(0) }

    // Page shown at the top of the viewport; used by the "Copy text layer" action.
    var visiblePage by remember(session) { mutableIntStateOf(0) }

    // In two-page mode each list item holds two pages, so page numbers map to half items.
    fun itemForPage(pageIndex: Int): Int = if (twoPage) pageIndex / 2 else pageIndex

    // Inline zoom state for the page list. At 1x the list scrolls normally; once zoomed the list
    // stops scrolling and drag gestures pan the enlarged pages instead.
    var zoom by remember(session) { mutableFloatStateOf(1f) }
    var zoomOffset by remember(session) { mutableStateOf(Offset.Zero) }
    var viewport by remember(session) { mutableStateOf(IntSize.Zero) }
    val zoomed = zoom > 1.001f

    fun clampZoomOffset(candidate: Offset, scale: Float): Offset {
        if (viewport.width <= 0 || viewport.height <= 0) return Offset.Zero
        val maxX = (viewport.width * (scale - 1f) / 2f).coerceAtLeast(0f)
        val maxY = (viewport.height * (scale - 1f) / 2f).coerceAtLeast(0f)
        return Offset(candidate.x.coerceIn(-maxX, maxX), candidate.y.coerceIn(-maxY, maxY))
    }

    fun resetZoom() {
        zoom = 1f
        zoomOffset = Offset.Zero
    }

    fun jumpTo(pageIndex: Int) {
        if (pageIndex !in 0 until session.pageCount) return
        resetZoom()
        scope.launch { runCatching { listState.scrollToItem(itemForPage(pageIndex)) } }
    }

    LaunchedEffect(matches) {
        current = 0
        if (matches.isNotEmpty()) {
            resetZoom()
            runCatching { listState.scrollToItem(itemForPage(matches[0])) }
        }
    }

    fun pageHasText(index: Int): Boolean {
        val primary = pageTexts.getOrNull(index)
        val fallback = pageTextsForSelection.getOrNull(index)
        return !primary.isNullOrBlank() || !fallback.isNullOrBlank()
    }

    // Copies the current page's text layer (both pages when two-page view is on), falling back
    // to the whole document's text when the visible page(s) have none.
    fun copyTextLayer() {
        val source = if (pageTexts.isNotEmpty()) pageTexts else pageTextsForSelection
        val visiblePages = if (twoPage) listOf(visiblePage, visiblePage + 1) else listOf(visiblePage)
        val visibleText = visiblePages
            .mapNotNull { source.getOrNull(it)?.trim()?.takeIf { text -> text.isNotEmpty() } }
            .joinToString("\n\n")
        val text = visibleText.ifBlank { source.joinToString("\n\n") { it }.trim() }
        if (text.isNotBlank()) onCopy(text)
    }

    // External jumps (bookmarks, page overview) move the first visible page; drop any zoom.
    // Also tracks the page at the top of the viewport for the text-layer copy action.
    LaunchedEffect(session, twoPage) {
        var lastIndex = listState.firstVisibleItemIndex
        snapshotFlow { listState.firstVisibleItemIndex }.collect { idx ->
            visiblePage = (if (twoPage) idx * 2 else idx).coerceIn(0, maxOf(session.pageCount - 1, 0))
            if (idx != lastIndex && zoom > 1.001f) resetZoom()
            lastIndex = idx
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (searchOpen) {
            ReaderSearchBar(
                query = query,
                onQueryChange = onQueryChange,
                matchCount = matches.size,
                currentIndex = current,
                onPrev = {
                    if (matches.isNotEmpty()) {
                        val next = ((current - 1) % matches.size + matches.size) % matches.size
                        current = next
                        jumpTo(matches[next])
                    }
                },
                onNext = {
                    if (matches.isNotEmpty()) {
                        val next = (current + 1) % matches.size
                        current = next
                        jumpTo(matches[next])
                    }
                },
                onClose = onCloseSearch,
                page = page,
                hint = if (pageTexts.isEmpty()) "No text layer to search" else "Find in PDF",
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { viewport = it }
                .clipToBounds()
                .pointerInput(session) {
                    awaitPointerEventScope {
                        var transforming = false
                        var lastSpan = 0f
                        var lastCentroid = Offset.Zero
                        while (true) {
                            // Initial pass: catch two-finger pinch before the page list can consume it.
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) {
                                transforming = false
                                lastSpan = 0f
                                continue
                            }
                            if (pressed.size >= 2) {
                                val centroid = pressed.fold(Offset.Zero) { acc, c -> acc + c.position } /
                                    pressed.size.toFloat()
                                val span = pressed.map { (it.position - centroid).getDistance() }
                                    .average().toFloat()
                                if (!transforming) {
                                    transforming = true
                                    lastSpan = span
                                    lastCentroid = centroid
                                } else if (lastSpan > 0f) {
                                    val oldScale = zoom
                                    val newScale = (oldScale * (span / lastSpan)).coerceIn(1f, MAX_PDF_ZOOM)
                                    val center = Offset(size.width / 2f, size.height / 2f)
                                    val pan = centroid - lastCentroid
                                    if (newScale <= 1.001f) {
                                        zoom = 1f
                                        zoomOffset = Offset.Zero
                                    } else {
                                        val change = newScale / oldScale
                                        val focus = centroid - center
                                        val next = (zoomOffset - focus) * change + focus + pan
                                        zoom = newScale
                                        zoomOffset = clampZoomOffset(next, newScale)
                                    }
                                    lastSpan = span
                                    lastCentroid = centroid
                                }
                                // Consume while pinching so the list and page taps stay still.
                                event.changes.forEach { if (it.pressed) it.consume() }
                            } else if (zoom > 1.001f) {
                                val change = pressed.first()
                                val delta = change.position - change.previousPosition
                                if (delta != Offset.Zero) {
                                    zoomOffset = clampZoomOffset(zoomOffset + delta, zoom)
                                    change.consume()
                                }
                                transforming = false
                                lastSpan = 0f
                            } else {
                                transforming = false
                                lastSpan = 0f
                            }
                        }
                    }
                },
        ) {
            LazyColumn(
                state = listState,
                userScrollEnabled = !zoomed,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = zoomOffset.x
                        translationY = zoomOffset.y
                        transformOrigin = TransformOrigin.Center
                    },
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val itemCount = if (twoPage) (session.pageCount + 1) / 2 else session.pageCount
                items(count = itemCount, key = { idx -> "pdf-page-$idx" }) { itemIndex ->
                    if (twoPage) {
                        // Pages rendered in pairs; an odd page count leaves one page alone.
                        val leftIndex = itemIndex * 2
                        val rightIndex = leftIndex + 1
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PdfPageItem(
                                session = session,
                                index = leftIndex,
                                page = page,
                                zoom = zoom,
                                tapEnabled = !zoomed,
                                onTap = { onPageTap(leftIndex) },
                                modifier = Modifier.weight(1f),
                                marginPercent = marginPercent,
                                hasTextLayer = pageHasText(leftIndex),
                                onLongPress = onSelectText?.let { select -> { select(leftIndex) } },
                            )
                            if (rightIndex < session.pageCount) {
                                PdfPageItem(
                                    session = session,
                                    index = rightIndex,
                                    page = page,
                                    zoom = zoom,
                                    tapEnabled = !zoomed,
                                    onTap = { onPageTap(rightIndex) },
                                    modifier = Modifier.weight(1f),
                                    marginPercent = marginPercent,
                                    hasTextLayer = pageHasText(rightIndex),
                                    onLongPress = onSelectText?.let { select -> { select(rightIndex) } },
                                )
                            }
                        }
                    } else {
                        PdfPageItem(
                            session = session,
                            index = itemIndex,
                            page = page,
                            zoom = zoom,
                            tapEnabled = !zoomed,
                            onTap = { onPageTap(itemIndex) },
                            modifier = Modifier.fillMaxWidth(),
                            marginPercent = marginPercent,
                            hasTextLayer = pageHasText(itemIndex),
                            onLongPress = onSelectText?.let { select -> { select(itemIndex) } },
                        )
                    }
                }
            }
            val showTextActions = pageTextsForSelection.isNotEmpty() || pageTexts.isNotEmpty()
            val selectText = onSelectText
            if (showTextActions || zoomed) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (showTextActions) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (selectText != null) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(InkColors.InkBlue.copy(alpha = 0.16f))
                                        .border(1.dp, InkColors.InkBlue.copy(alpha = 0.45f), RoundedCornerShape(50))
                                        .clickable { selectText(visiblePage) }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Select text",
                                        color = InkColors.InkBlueSoft,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(InkColors.Card.copy(alpha = 0.94f))
                                    .border(1.dp, InkColors.Stroke, RoundedCornerShape(50))
                                    .clickable { copyTextLayer() }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Copy text",
                                    color = InkColors.InkBlueSoft,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    if (zoomed) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(InkColors.Card.copy(alpha = 0.94f))
                                .border(1.dp, InkColors.Stroke, RoundedCornerShape(50))
                                .clickable { resetZoom() }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "${(zoom * 100).roundToInt()}%",
                                color = InkColors.Text,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text("Reset", color = InkColors.InkBlueSoft, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PdfPageItem(
    session: PdfRenderSession,
    index: Int,
    page: PagePalette,
    zoom: Float,
    tapEnabled: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    marginPercent: Int = 0,
    hasTextLayer: Boolean = false,
    onLongPress: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    // Step the render resolution up while zoomed so enlarged text stays crisp; keep showing the
    // previous bitmap until the sharper one arrives so pinching never flashes blank pages.
    val renderScale = when {
        zoom <= 1.05f -> 1f
        zoom < 1.75f -> 1.5f
        zoom < 2.5f -> 2f
        zoom < 3.5f -> 2.5f
        else -> 3f
    }
    BoxWithConstraints(modifier = modifier) {
        // Horizontal content margin as a fraction of the available width (0..14 percent).
        val margin = maxWidth * (marginPercent.coerceIn(0, 14) / 100f)
        val contentWidth = maxWidth - margin * 2f
        val baseWidth = with(density) { contentWidth.roundToPx() }.coerceAtLeast(64)
        val targetWidth = (baseWidth * renderScale).roundToInt().coerceIn(64, 3200)
        var render by remember(session, index) { mutableStateOf<PdfPageRender>(PdfPageRender.Loading) }
        LaunchedEffect(session, index, targetWidth) {
            render = withContext(Dispatchers.IO) {
                val size = session.pageSize(index)
                val bitmap = session.renderPage(index, targetWidth)
                if (bitmap != null) PdfPageRender.Ready(bitmap, size[0], size[1])
                else PdfPageRender.Failed(size[0], size[1])
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = margin),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val shape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(render.aspect())
                    .clip(shape)
                    .background(Color.White)
                    .border(1.dp, InkColors.Stroke, shape)
                    .combinedClickable(
                        enabled = tapEnabled,
                        onLongClick = onLongPress,
                        onClick = onTap,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                when (val state = render) {
                    is PdfPageRender.Ready -> Image(
                        bitmap = state.bitmap.asImageBitmap(),
                        contentDescription = "PDF page ${index + 1}",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize(),
                    )
                    is PdfPageRender.Failed -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = Color(0xFFB4532A),
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = "Page ${index + 1} couldn't be rendered",
                            color = Color(0xFF6B7280),
                            fontSize = 12.sp,
                        )
                    }
                    PdfPageRender.Loading -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            color = Color(0xFF6C8CFF),
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(24.dp),
                        )
                        Text("Page ${index + 1}", color = Color(0xFF6B7280), fontSize = 11.sp)
                    }
                }
            }
            Text(
                text = if (hasTextLayer) {
                    "${index + 1} / ${session.pageCount} · pinch to zoom · hold to select text"
                } else {
                    "${index + 1} / ${session.pageCount} · pinch to zoom"
                },
                color = page.muted,
                fontSize = 10.5.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(top = 5.dp),
            )
        }
    }
}

/** Full-screen pinch-zoom view of one rendered PDF page (drawn in the same window). */
@Composable
internal fun PdfZoomOverlay(
    session: PdfRenderSession,
    index: Int,
    nightFilter: Int,
    extraDim: Int,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    hasText: Boolean = false,
    onSelectText: (() -> Unit)? = null,
    onCopyText: (() -> Unit)? = null,
) {
    BackHandler(onBack = onClose)
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val targetWidth = remember(index, configuration.screenWidthDp, density.density) {
        (configuration.screenWidthDp * density.density * 2f).toInt().coerceIn(720, 2800)
    }
    val zoomState by produceState<PdfZoomRender>(PdfZoomRender.Loading, session, index, targetWidth) {
        value = withContext(Dispatchers.IO) {
            val rendered = session.renderPage(index, targetWidth)
            if (rendered != null) PdfZoomRender.Ready(rendered) else PdfZoomRender.Failed
        }
    }
    Box(modifier = modifier.fillMaxSize().background(Color(0xFF0B0B0F))) {
        when (val state = zoomState) {
            is PdfZoomRender.Ready -> ImageViewer(bitmap = state.bitmap, modifier = Modifier.fillMaxSize())
            PdfZoomRender.Loading -> Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(28.dp),
                )
                Text("Rendering page ${index + 1}…", color = Color(0xFFB8B8C2), fontSize = 12.sp)
            }
            PdfZoomRender.Failed -> Column(
                modifier = Modifier.align(Alignment.Center).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = Color(0xFFE0A170),
                    modifier = Modifier.size(28.dp),
                )
                Text(
                    text = "Page ${index + 1} couldn't be rendered on this device.",
                    color = Color(0xFFB8B8C2),
                    fontSize = 13.sp,
                )
            }
        }
        if (nightFilter > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFFF8A2B).copy(alpha = nightFilter / 100f * 0.42f)),
            )
        }
        if (extraDim > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = extraDim / 100f * 0.65f)),
            )
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .statusBarsPadding()
                .padding(start = 2.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close zoomed page",
                    tint = Color.White,
                )
            }
            Text(
                text = "Page ${index + 1} of ${session.pageCount}",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (hasText) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (onCopyText != null) {
                        Text(
                            text = "Copy",
                            color = Color(0xFF9DB5FF),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable(onClick = onCopyText)
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                        )
                    }
                    if (onSelectText != null) {
                        Text(
                            text = "Select text",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFF4C6FFF).copy(alpha = 0.8f))
                                .clickable(onClick = onSelectText)
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Thumbnail grid of every page; tapping one jumps the reader to that page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PdfPagesSheet(
    session: PdfRenderSession,
    page: PagePalette,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = InkColors.Surface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = InkColors.Stroke) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 18.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 18.dp)) {
                Text("Page overview", color = InkColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "${session.pageCount} ${if (session.pageCount == 1) "page" else "pages"} · tap a page to jump there",
                    color = InkColors.Muted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .padding(top = 12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(count = session.pageCount, key = { idx -> "pdf-thumb-$idx" }) { index ->
                    PdfPageThumbnail(
                        session = session,
                        index = index,
                        page = page,
                        onClick = { onSelect(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfPageThumbnail(
    session: PdfRenderSession,
    index: Int,
    page: PagePalette,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val targetWidth = with(density) { maxWidth.roundToPx() }.coerceAtLeast(96)
        val render by produceState<PdfPageRender>(PdfPageRender.Loading, session, index, targetWidth) {
            value = withContext(Dispatchers.IO) {
                val size = session.pageSize(index)
                val bitmap = session.renderPage(index, targetWidth)
                if (bitmap != null) PdfPageRender.Ready(bitmap, size[0], size[1])
                else PdfPageRender.Failed(size[0], size[1])
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick),
        ) {
            val shape = RoundedCornerShape(8.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(render.aspect())
                    .clip(shape)
                    .background(Color.White)
                    .border(1.dp, InkColors.Stroke, shape),
                contentAlignment = Alignment.Center,
            ) {
                when (val state = render) {
                    is PdfPageRender.Ready -> Image(
                        bitmap = state.bitmap.asImageBitmap(),
                        contentDescription = "Page ${index + 1}",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize(),
                    )
                    is PdfPageRender.Failed -> Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = page.muted,
                        modifier = Modifier.size(20.dp),
                    )
                    PdfPageRender.Loading -> CircularProgressIndicator(
                        color = page.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Text(
                text = "${index + 1}",
                color = page.muted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
