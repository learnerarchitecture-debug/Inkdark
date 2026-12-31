package app.inkdark.reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.core.nextTextZoom
import app.inkdark.reader.core.zoomedTextPrefs
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PagePalette
import kotlin.math.roundToInt

/**
 * Direct pinch-to-zoom wrapper shared by all reflowable reader formats: plain text, logs, code,
 * Markdown, HTML reader, JSON/XML trees, CSV/TSV tables, EPUB/MOBI/Word/Excel/PowerPoint extracted
 * text, PDF text view and archive text previews.
 *
 * Pinching anywhere over the reader scales the type size (1x-3x) so text reflows and stays crisp;
 * normal scrolling, selection, expansion and search keep working. A chip shows the current zoom
 * with a Reset action while zoomed. The zoom is temporary and never changes saved preferences.
 */
@Composable
internal fun ZoomableTextReader(
    prefs: ReaderPrefs,
    page: PagePalette,
    stateKey: Any?,
    modifier: Modifier = Modifier,
    content: @Composable (ReaderPrefs) -> Unit,
) {
    var zoom by remember(stateKey) { mutableFloatStateOf(1f) }
    val zoomed = zoom > 1.001f
    val scaled = remember(prefs, zoom) { zoomedTextPrefs(prefs, zoom) }

    Box(
        modifier = modifier.pointerInput(stateKey) {
            awaitPointerEventScope {
                var lastSpan = 0f
                while (true) {
                    // Initial pass: catch a two-finger pinch before list scrolling sees it.
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.size < 2) {
                        lastSpan = 0f
                        continue
                    }
                    val centroid = pressed.fold(Offset.Zero) { acc, c -> acc + c.position } /
                        pressed.size.toFloat()
                    val span = pressed.map { (it.position - centroid).getDistance() }
                        .average().toFloat()
                    if (lastSpan > 0f && span > 0f) {
                        zoom = nextTextZoom(zoom, span / lastSpan)
                    }
                    lastSpan = span
                    // Consume while pinching so the list doesn't scroll underneath the gesture.
                    event.changes.forEach { if (it.pressed) it.consume() }
                }
            }
        },
    ) {
        content(scaled)
        if (zoomed) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(InkColors.Card.copy(alpha = 0.94f))
                    .border(1.dp, InkColors.Stroke, RoundedCornerShape(50))
                    .clickable { zoom = 1f }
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
                Text(
                    text = "Reset",
                    color = InkColors.InkBlueSoft,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
