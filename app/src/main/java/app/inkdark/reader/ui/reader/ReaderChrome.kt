package app.inkdark.reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.engines.json.JsonDoc
import app.inkdark.reader.engines.json.offendingLine
import app.inkdark.reader.engines.xml.XmlParseError
import app.inkdark.reader.ui.components.OutlineButton
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PagePalette

@Composable
internal fun ReaderTopBar(
    title: String,
    subtitle: String,
    page: PagePalette,
    searchActive: Boolean,
    menuOpen: Boolean,
    onBack: () -> Unit,
    onToggleDarkMode: () -> Unit,
    onToggleSearch: () -> Unit,
    onOpenMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    menuContent: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(page.bg.copy(alpha = 0.98f), page.bg.copy(alpha = 0.90f)),
                ),
            )
            .padding(start = 2.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Close reader",
                tint = page.fg,
            )
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 2.dp)) {
            Text(
                text = title,
                color = page.fg,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = page.muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onToggleDarkMode) {
            Icon(
                imageVector = if (page.isLight) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                contentDescription = if (page.isLight) "Switch to dark page" else "Switch to light page",
                tint = page.fg,
            )
        }
        IconButton(onClick = onToggleSearch) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Search in document",
                tint = if (searchActive) page.accent else page.fg,
            )
        }
        Box {
            IconButton(onClick = onOpenMenu) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "More options",
                    tint = page.fg,
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = onDismissMenu,
                containerColor = InkColors.Card,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.border(1.dp, InkColors.Stroke, RoundedCornerShape(16.dp)),
            ) {
                menuContent()
            }
        }
    }
}

@Composable
internal fun MenuRow(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    tint: Color = InkColors.Text,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            color = InkColors.Text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
        if (trailing != null) {
            Text(
                text = trailing,
                color = InkColors.Muted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
    }
}

@Composable
internal fun ReaderDock(
    autoScroll: Boolean,
    ttsSpeaking: Boolean,
    ttsPaused: Boolean,
    progressText: String,
    onSettings: () -> Unit,
    onToggleAutoScroll: () -> Unit,
    onTtsClick: () -> Unit,
    onAddBookmark: () -> Unit,
    onImmersive: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(24.dp))
            .background(InkColors.Card.copy(alpha = 0.97f))
            .border(1.dp, InkColors.Stroke, RoundedCornerShape(24.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DockButton(textGlyph = "Aa", label = "Style", onClick = onSettings)
        DockButton(
            icon = Icons.Rounded.Speed,
            label = if (autoScroll) "Scrolling" else "Scroll",
            active = autoScroll,
            activeTint = InkColors.Ember,
            onClick = onToggleAutoScroll,
        )
        DockButton(
            icon = when {
                ttsSpeaking -> Icons.Rounded.Pause
                ttsPaused -> Icons.Rounded.PlayArrow
                else -> Icons.Rounded.RecordVoiceOver
            },
            label = when {
                ttsSpeaking -> "Pause"
                ttsPaused -> "Resume"
                else -> "Read"
            },
            active = ttsSpeaking || ttsPaused,
            activeTint = InkColors.Teal,
            onClick = onTtsClick,
        )
        DockButton(icon = Icons.Rounded.BookmarkAdd, label = "Mark", onClick = onAddBookmark)
        DockButton(icon = Icons.Rounded.Fullscreen, label = "Focus", onClick = onImmersive)
        Text(
            text = progressText,
            color = InkColors.InkBlueSoft,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 2.dp, end = 8.dp),
        )
    }
}

@Composable
private fun DockButton(
    label: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    textGlyph: String? = null,
    active: Boolean = false,
    activeTint: Color = InkColors.InkBlueSoft,
) {
    Column(
        modifier = Modifier
            .width(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(modifier = Modifier.height(22.dp), contentAlignment = Alignment.Center) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) activeTint else InkColors.Text,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Text(
                    text = textGlyph ?: "",
                    color = if (active) activeTint else InkColors.Text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Text(
            text = label,
            color = if (active) activeTint else InkColors.Muted,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
internal fun ReaderLoading(page: PagePalette) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(
            color = page.accent,
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(28.dp),
        )
        Text("Opening…", color = page.muted, fontSize = 12.sp)
    }
}

@Composable
internal fun ReaderError(
    message: String,
    page: PagePalette,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = InkColors.Danger,
            modifier = Modifier.size(40.dp),
        )
        Text("Couldn't open this file", color = page.fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            text = message,
            color = page.muted,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            textAlign = TextAlign.Center,
        )
        OutlineButton(
            text = "Try again",
            icon = Icons.Rounded.Refresh,
            onClick = onRetry,
            accent = page.accent,
        )
    }
}

@Composable
internal fun ReaderBinary(
    page: PagePalette,
    onTryLegacy: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = InkColors.Ember,
            modifier = Modifier.size(40.dp),
        )
        Text("This doesn't look like readable text", color = page.fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            text = "InkDark couldn't recognise this file as a format it reads. It opens TXT, Markdown, HTML, JSON, XML, CSV, code, PDF, EPUB, MOBI, Word, Excel, PowerPoint, images and ZIP/TAR/GZ/TGZ/BZ2/XZ/7Z archives. If this really is a text file with an unusual encoding, open it as Windows-1252.",
            color = page.muted,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
        )
        OutlineButton(
            text = "Open as Windows-1252",
            onClick = onTryLegacy,
            accent = page.accent,
        )
    }
}

@Composable
internal fun TruncatedStrip(page: PagePalette) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(InkColors.Ember.copy(alpha = 0.13f))
            .padding(horizontal = 14.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = InkColors.Ember,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = "Large file · showing the first part only (size limit or 2.5M characters)",
            color = if (page.isLight) Color(0xFF8A5300) else InkColors.Ember,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
internal fun JsonErrorCard(err: JsonDoc.Invalid, page: PagePalette) {
    ParseErrorCard(
        title = "Invalid JSON",
        detail = "Line ${err.error.line}, column ${err.error.column} — ${err.error.detail}",
        line = err.offendingLine(),
        column = err.error.column,
        page = page,
    )
}

@Composable
internal fun XmlErrorCard(err: XmlParseError, page: PagePalette) {
    ParseErrorCard(
        title = "Malformed XML",
        detail = "Line ${err.line}, column ${err.column} — ${err.message}",
        line = null,
        column = err.column,
        page = page,
    )
}

@Composable
private fun ParseErrorCard(
    title: String,
    detail: String,
    line: String?,
    column: Int,
    page: PagePalette,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp)
            .clip(shape)
            .background(InkColors.Danger.copy(alpha = 0.10f))
            .border(1.dp, InkColors.Danger.copy(alpha = 0.42f), shape)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = InkColors.Danger,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(title, color = InkColors.Danger, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            text = detail,
            color = page.fg,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(top = 5.dp),
        )
        if (!line.isNullOrEmpty()) {
            val clean = line.replace("\t", "    ").take(240)
            val caretPos = (column - 1).coerceIn(0, clean.length)
            Text(
                text = clean + "\n" + " ".repeat(caretPos) + "^",
                color = page.fg.copy(alpha = 0.85f),
                fontSize = 11.sp,
                lineHeight = 16.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(page.bg.copy(alpha = 0.65f))
                    .padding(8.dp),
            )
        }
        Text(
            text = "Showing the highlighted source below so the file is still readable.",
            color = page.muted,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 7.dp),
        )
    }
}
