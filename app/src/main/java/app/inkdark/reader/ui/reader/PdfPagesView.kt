package app.inkdark.reader.ui.reader

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PagePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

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
 * text, images and layout; tapping a page opens the pinch-zoom viewer. The same [listState] powers
 * progress, bookmarks and auto-scroll, so PDF pages behave like every other InkDark document.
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

    fun jumpTo(pageIndex: Int) {
        if (pageIndex !in 0 until session.pageCount) return
        scope.launch { runCatching { listState.scrollToItem(pageIndex) } }
    }

    LaunchedEffect(matches) {
        current = 0
        if (matches.isNotEmpty()) runCatching { listState.scrollToItem(matches[0]) }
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
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(count = session.pageCount, key = { idx -> "pdf-page-$idx" }) { index ->
                PdfPageItem(
                    session = session,
                    index = index,
                    page = page,
                    onTap = { onPageTap(index) },
                )
            }
        }
    }
}

@Composable
private fun PdfPageItem(
    session: PdfRenderSession,
    index: Int,
    page: PagePalette,
    onTap: () -> Unit,
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val targetWidth = with(density) { maxWidth.roundToPx() }.coerceAtLeast(64)
        val render by produceState<PdfPageRender>(PdfPageRender.Loading, session, index, targetWidth) {
            value = withContext(Dispatchers.IO) {
                val size = session.pageSize(index)
                val bitmap = session.renderPage(index, targetWidth)
                if (bitmap != null) PdfPageRender.Ready(bitmap, size[0], size[1])
                else PdfPageRender.Failed(size[0], size[1])
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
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
                    .clickable(onClick = onTap),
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
                text = "${index + 1} / ${session.pageCount} · tap to zoom",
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
            )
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
