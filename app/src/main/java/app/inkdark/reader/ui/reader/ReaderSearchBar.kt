package app.inkdark.reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.ui.theme.PagePalette

/** Shared in-document search bar used by every reader view. */
@Composable
fun ReaderSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    matchCount: Int,
    currentIndex: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    page: PagePalette,
    modifier: Modifier = Modifier,
    hint: String = "Find in document",
    regex: Boolean = false,
    onToggleRegex: (() -> Unit)? = null,
    regexError: String? = null,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(page.surface)
                .border(1.dp, page.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .padding(start = 11.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = page.muted,
                modifier = Modifier.size(17.dp),
            )
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = page.fg, fontSize = 15.sp),
                cursorBrush = SolidColor(page.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 9.dp, vertical = 11.dp)
                    .focusRequester(focusRequester),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) {
                            Text(hint, color = page.muted.copy(alpha = 0.85f), fontSize = 15.sp)
                        }
                        inner()
                    }
                },
            )
            if (query.isNotEmpty()) {
                Text(
                    text = when {
                        regexError != null -> "Bad regex"
                        matchCount == 0 -> "No matches"
                        else -> "${currentIndex + 1} / $matchCount"
                    },
                    color = when {
                        regexError != null -> page.muted
                        matchCount == 0 -> page.muted
                        else -> page.fg
                    },
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            if (onToggleRegex != null) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (regex) page.accent.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable(onClick = onToggleRegex),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = ".*",
                        color = if (regex) page.accent else page.muted,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            val navAlpha = if (matchCount > 0) 1f else 0.3f
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .alpha(navAlpha)
                    .clip(RoundedCornerShape(9.dp))
                    .clickable(enabled = matchCount > 0, onClick = onPrev),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match", tint = page.fg, modifier = Modifier.size(22.dp))
            }
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .alpha(navAlpha)
                    .clip(RoundedCornerShape(9.dp))
                    .clickable(enabled = matchCount > 0, onClick = onNext),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match", tint = page.fg, modifier = Modifier.size(22.dp))
            }
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close search", tint = page.muted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Dims everything outside a horizontal band in the middle of the view. */
fun Modifier.focusRuler(page: PagePalette): Modifier = this.drawWithContent {
    drawContent()
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return@drawWithContent
    val topEnd = h * 0.34f
    val bottomStart = h * 0.68f
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0f to page.bg.copy(alpha = 0.94f),
                0.7f to page.bg.copy(alpha = 0.62f),
                1f to Color.Transparent,
            ),
            startY = 0f,
            endY = topEnd,
        ),
        topLeft = Offset.Zero,
        size = Size(w, topEnd),
    )
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color.Transparent,
                0.3f to page.bg.copy(alpha = 0.62f),
                1f to page.bg.copy(alpha = 0.94f),
            ),
            startY = bottomStart,
            endY = h,
        ),
        topLeft = Offset(0f, bottomStart),
        size = Size(w, h - bottomStart),
    )
    val guide = page.accent.copy(alpha = 0.24f)
    drawLine(guide, Offset(0f, topEnd), Offset(w, topEnd), strokeWidth = 1.dp.toPx())
    drawLine(guide, Offset(0f, bottomStart), Offset(w, bottomStart), strokeWidth = 1.dp.toPx())
}
