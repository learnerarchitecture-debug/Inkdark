package app.inkdark.reader.ui.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.core.DocFormat
import app.inkdark.reader.core.Formats
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.core.humanSize
import app.inkdark.reader.engines.archive.ArchiveEntry
import app.inkdark.reader.engines.archive.ArchiveListing
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PagePalette
import app.inkdark.reader.ui.theme.badgeColor
import kotlin.math.roundToInt

/** In-memory preview of an archive entry (never written to disk). */
sealed interface ArchivePreview {
    val title: String
    data class TextPreview(override val title: String, val text: String, val meta: String) : ArchivePreview
    data class ImagePreview(
        override val title: String,
        val bitmap: Bitmap,
        val width: Int,
        val height: Int,
    ) : ArchivePreview
    data class Failure(override val title: String, val message: String) : ArchivePreview
}

/** Decodes an image with sub-sampling so very large bitmaps stay within a safe memory budget. */
internal fun decodeBitmapSafe(bytes: ByteArray, maxDim: Int = 4096): Bitmap? = runCatching {
    if (bytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val w = bounds.outWidth
    val h = bounds.outHeight
    if (w <= 0 || h <= 0) return null
    var sample = 1
    while (sample < 1024 && (w.toLong() / sample > maxDim || h.toLong() / sample > maxDim)) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}.getOrNull()

@Composable
internal fun ImageViewer(
    bitmap: Bitmap,
    modifier: Modifier = Modifier,
) {
    var scale by remember(bitmap) { mutableFloatStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val imgW = bitmap.width.toFloat().coerceAtLeast(1f)
    val imgH = bitmap.height.toFloat().coerceAtLeast(1f)

    fun clampToBox(candidate: Offset, s: Float): Offset {
        if (boxSize.width <= 0 || boxSize.height <= 0) return Offset.Zero
        val fit = minOf(boxSize.width / imgW, boxSize.height / imgH)
        val dispW = imgW * fit
        val dispH = imgH * fit
        val maxX = ((dispW * s - boxSize.width) / 2f).coerceAtLeast(0f)
        val maxY = ((dispH * s - boxSize.height) / 2f).coerceAtLeast(0f)
        return Offset(candidate.x.coerceIn(-maxX, maxX), candidate.y.coerceIn(-maxY, maxY))
    }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val newScale = (scale * zoomChange).coerceIn(1f, 8f)
        scale = newScale
        offset = if (newScale <= 1.001f) Offset.Zero else clampToBox(offset + panChange, newScale)
    }

    BoxWithConstraints(
        modifier = modifier
            .onSizeChanged { boxSize = it }
            .pointerInput(bitmap) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                            offset = Offset.Zero
                        }
                    },
                )
            }
            .transformable(transformState),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Image",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                    transformOrigin = TransformOrigin.Center
                },
        )
        val hintAlpha = if (scale > 1.05f) 0f else 1f
        if (hintAlpha > 0f) {
            Text(
                text = "Pinch to zoom · double-tap to toggle",
                color = InkColors.Muted,
                fontSize = 10.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
                    .clip(RoundedCornerShape(50))
                    .background(InkColors.Card.copy(alpha = 0.78f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
internal fun ArchiveListView(
    listing: ArchiveListing,
    format: DocFormat,
    page: PagePalette,
    onEntryClick: (ArchiveEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (listing.entries.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(28.dp),
            ) {
                Text("This archive has no files", color = page.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "InkDark can list ZIP, TAR, GZ, TGZ, BZ2, XZ and 7z archives. This one appears to be valid but empty.",
                    color = page.muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "archive-header") {
            Column(
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "${format.label} · ${listing.totalEntries} ${if (listing.totalEntries == 1) "file" else "files"}",
                    color = page.fg,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Tap a file to preview it on-device. Previews stay in memory (7z uses a short-lived private cache scratch file, deleted immediately), and nested folders are shown as part of each path.",
                    color = page.muted,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                )
                if (!listing.note.isNullOrBlank()) {
                    Text(
                        text = listing.note,
                        color = page.muted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
        itemsIndexed(listing.entries, key = { index, e -> "$index:${e.name}" }) { _, entry ->
            ArchiveEntryRow(entry = entry, page = page, onClick = { onEntryClick(entry) })
        }
    }
}

@Composable
private fun ArchiveEntryRow(
    entry: ArchiveEntry,
    page: PagePalette,
    onClick: () -> Unit,
) {
    val slash = entry.name.lastIndexOf('/')
    val fileName = if (slash >= 0) entry.name.substring(slash + 1) else entry.name
    val dir = if (slash > 0) entry.name.substring(0, slash) else ""
    val format = remember(entry.name) { Formats.fromName(entry.name) }
    val badge = format?.badge ?: "FILE"
    val accent = badgeColor(format?.group?.name ?: "", badge)
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(InkColors.Card.copy(alpha = 0.94f))
            .border(1.dp, InkColors.Stroke, shape)
            .clickable(onClick = onClick)
            .padding(start = 11.dp, end = 13.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.13f))
                .border(1.dp, accent.copy(alpha = 0.32f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = badge.take(5),
                color = accent,
                fontSize = if (badge.length >= 4) 9.sp else 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 11.dp)) {
            Text(
                text = fileName,
                color = page.fg,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (dir.isNotEmpty()) {
                Text(
                    text = dir,
                    color = page.muted,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = humanSize(entry.size).ifEmpty { "—" },
            color = page.muted,
            fontSize = 10.5.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
        )
    }
}

@Composable
internal fun ArchivePreviewView(
    preview: ArchivePreview?,
    loading: Boolean,
    selectedName: String?,
    page: PagePalette,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onSave: (() -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to archive list",
                    tint = page.fg,
                )
            }
            if (onSave != null) {
                IconButton(onClick = onSave) {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = "Save entry to a file",
                        tint = page.accent,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = selectedName ?: "Preview",
                    color = page.fg,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = when (preview) {
                    is ArchivePreview.TextPreview -> preview.meta
                    is ArchivePreview.ImagePreview -> "${preview.width} × ${preview.height} · rendered on-device"
                    is ArchivePreview.Failure -> "Preview unavailable"
                    null -> if (loading) "Loading…" else ""
                }
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        color = page.muted,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ReaderLoading(page)
                }
                preview is ArchivePreview.Failure -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = InkColors.Ember,
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = "Can't preview this entry",
                            color = page.fg,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                        Text(
                            text = preview.message,
                            color = page.muted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                preview is ArchivePreview.ImagePreview -> {
                    ImageViewer(bitmap = preview.bitmap, modifier = Modifier.fillMaxSize())
                }
                preview is ArchivePreview.TextPreview -> {
                    val lines = remember(preview.text) { preview.text.split('\n') }
                    val basePrefs = remember { ReaderPrefs(fontSize = 14f, lineHeight = 1.5f) }
                    ZoomableTextReader(
                        prefs = basePrefs,
                        page = page,
                        stateKey = preview.text,
                        modifier = Modifier.fillMaxSize(),
                    ) { zp ->
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            itemsIndexed(lines) { _, line ->
                                Text(
                                    text = line,
                                    color = page.fg,
                                    fontSize = zp.fontSize.sp,
                                    lineHeight = (zp.fontSize * zp.lineHeight).sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
