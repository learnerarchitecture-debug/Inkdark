package app.inkdark.reader.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.inkdark.reader.core.relativeTime
import app.inkdark.reader.data.Annotation
import app.inkdark.reader.data.Bookmark
import app.inkdark.reader.data.DocEntry
import app.inkdark.reader.data.NotesExport
import app.inkdark.reader.ui.components.HorizontalChipRow
import app.inkdark.reader.ui.components.InkCard
import app.inkdark.reader.ui.components.OutlineButton
import app.inkdark.reader.ui.components.PillChip
import app.inkdark.reader.ui.components.ScreenHeader
import app.inkdark.reader.ui.theme.InkColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private data class NoteRow(val entry: DocEntry, val annotation: Annotation)

private data class BookmarkRow(val entry: DocEntry, val bookmark: Bookmark)

/**
 * Unified notes & highlights browser across the whole library: search, copy, share, jump into the
 * file, and export everything (or per file) as Markdown or JSON through the system picker.
 */
@Composable
fun NotesHubScreen(
    entries: List<DocEntry>,
    onOpenAt: (DocEntry, Int) -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onMessage: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    val rows = remember(entries, query) {
        val q = query.trim().lowercase(Locale.ROOT)
        entries.flatMap { entry -> entry.annotations.map { NoteRow(entry, it) } }
            .filter { row ->
                q.isEmpty() ||
                    row.entry.name.lowercase(Locale.ROOT).contains(q) ||
                    row.annotation.note.lowercase(Locale.ROOT).contains(q) ||
                    row.annotation.quote.lowercase(Locale.ROOT).contains(q)
            }
            .sortedByDescending { it.annotation.createdAt }
    }
    val withNotes = entries.filter { it.annotations.isNotEmpty() }

    val markdownLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val stream = context.contentResolver.openOutputStream(uri) ?: return@runCatching false
                        stream.use { it.write(NotesExport.markdownAll(entries).toByteArray(Charsets.UTF_8)) }
                        true
                    }.getOrDefault(false)
                }
                if (ok) onMessage("Notes exported as Markdown")
            }
        }
    }
    val jsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val stream = context.contentResolver.openOutputStream(uri) ?: return@runCatching false
                        stream.use { it.write(NotesExport.json(entries).toByteArray(Charsets.UTF_8)) }
                        true
                    }.getOrDefault(false)
                }
                if (ok) onMessage("Notes exported as JSON")
            }
        }
    }

    Column(modifier = modifier.fillMaxSize().background(InkColors.Void).statusBarsPadding().navigationBarsPadding()) {
        ScreenHeader(
            title = "Notes & highlights",
            subtitle = "${withNotes.size} ${if (withNotes.size == 1) "file" else "files"} with notes · ${rows.size} shown",
            onBack = onBack,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(InkColors.Card)
                    .border(1.dp, InkColors.Stroke, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = InkColors.Muted, modifier = Modifier.size(17.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it.take(80) },
                    singleLine = true,
                    textStyle = TextStyle(color = InkColors.Text, fontSize = 14.sp),
                    cursorBrush = SolidColor(InkColors.InkBlue),
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 10.dp),
                    decorationBox = { inner ->
                        Box {
                            if (query.isEmpty()) Text("Search notes and highlights", color = InkColors.Faint, fontSize = 14.sp)
                            inner()
                        }
                    },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineButton(
                    text = "Export Markdown",
                    icon = Icons.Rounded.UploadFile,
                    enabled = withNotes.isNotEmpty(),
                    onClick = { runCatching { markdownLauncher.launch("inkdark-notes.md") } },
                    modifier = Modifier.weight(1f),
                )
                OutlineButton(
                    text = "Export JSON",
                    icon = Icons.Rounded.UploadFile,
                    accent = InkColors.Teal,
                    enabled = withNotes.isNotEmpty(),
                    onClick = { runCatching { jsonLauncher.launch("inkdark-notes.json") } },
                    modifier = Modifier.weight(1f),
                )
            }
            if (rows.isEmpty()) {
                InkCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (entries.isEmpty()) "No files in the library yet." else "No notes or highlights yet.",
                        color = InkColors.Text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Add notes from the reader's Notes & highlights sheet — quotes, colors and positions stay on this device.",
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            } else {
                for (row in rows) {
                    NoteCard(
                        row = row,
                        onOpen = { onOpenAt(row.entry, row.annotation.anchor) },
                        onCopy = { onCopy(NotesExport.noteAsText(row.entry.name, row.annotation)) },
                        onShare = { onShare(NotesExport.noteAsText(row.entry.name, row.annotation)) },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun NoteCard(row: NoteRow, onOpen: () -> Unit, onCopy: () -> Unit, onShare: () -> Unit) {
    val annotation = row.annotation
    InkCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = row.entry.name,
                color = InkColors.InkBlueSoft,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = relativeTime(annotation.createdAt),
                color = InkColors.Faint,
                fontSize = 10.sp,
            )
        }
        if (annotation.quote.isNotBlank()) {
            Text(
                text = annotation.quote,
                color = InkColors.Muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Text(
            text = annotation.note.ifBlank { "(empty note)" },
            color = InkColors.Text,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Text(
                text = "Position ${annotation.anchor + 1} · ${(annotation.percent * 100).toInt()}%",
                color = InkColors.Faint,
                fontSize = 10.5.sp,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onOpen, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Open file at this note", tint = InkColors.InkBlueSoft, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy note", tint = InkColors.Muted, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onShare, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Share, contentDescription = "Share note", tint = InkColors.Muted, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** Unified bookmark manager: rename, delete, sort and jump across every library file. */
@Composable
fun BookmarksHubScreen(
    entries: List<DocEntry>,
    onOpenAt: (DocEntry, Int) -> Unit,
    onRename: (uri: String, id: String, label: String) -> Unit,
    onDelete: (uri: String, id: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var sort by remember { mutableStateOf("recent") }
    var renaming by remember { mutableStateOf<BookmarkRow?>(null) }
    var renameText by remember { mutableStateOf("") }
    val rows = remember(entries, sort) {
        val all = entries.flatMap { entry -> entry.bookmarks.map { BookmarkRow(entry, it) } }
        when (sort) {
            "file" -> all.sortedWith(compareBy({ it.entry.name.lowercase(Locale.ROOT) }, { it.bookmark.anchor }))
            "progress" -> all.sortedByDescending { it.bookmark.percent }
            else -> all.sortedByDescending { it.bookmark.createdAt }
        }
    }

    Column(modifier = modifier.fillMaxSize().background(InkColors.Void).statusBarsPadding().navigationBarsPadding()) {
        ScreenHeader(
            title = "Bookmarks",
            subtitle = "${rows.size} ${if (rows.size == 1) "bookmark" else "bookmarks"} across the library",
            onBack = onBack,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HorizontalChipRow {
                PillChip(label = "Recent", selected = sort == "recent", onClick = { sort = "recent" })
                PillChip(label = "By file", selected = sort == "file", onClick = { sort = "file" })
                PillChip(label = "By progress", selected = sort == "progress", onClick = { sort = "progress" })
            }
            if (rows.isEmpty()) {
                InkCard(modifier = Modifier.fillMaxWidth()) {
                    Text("No bookmarks yet", color = InkColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "Bookmark from the reader (menu → bookmark, or long-press a line) and they all collect here.",
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            } else {
                for (row in rows) {
                    val bookmark = row.bookmark
                    InkCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = bookmark.label,
                                    color = InkColors.Text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${row.entry.name} · position ${bookmark.anchor + 1} · ${(bookmark.percent * 100).toInt()}% · ${relativeTime(bookmark.createdAt)}",
                                    color = InkColors.Muted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            IconButton(onClick = { onOpenAt(row.entry, bookmark.anchor) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Jump to bookmark", tint = InkColors.InkBlueSoft, modifier = Modifier.size(16.dp))
                            }
                            IconButton(
                                onClick = { renaming = row; renameText = bookmark.label },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Rename bookmark", tint = InkColors.Muted, modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { onDelete(row.entry.uri, bookmark.id) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete bookmark", tint = InkColors.Danger, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    renaming?.let { row ->
        Dialog(onDismissRequest = { renaming = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(InkColors.Card)
                    .border(1.dp, InkColors.Stroke, RoundedCornerShape(20.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Rename bookmark", color = InkColors.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                BasicTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(80) },
                    singleLine = true,
                    textStyle = TextStyle(color = InkColors.Text, fontSize = 14.sp),
                    cursorBrush = SolidColor(InkColors.InkBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(InkColors.Surface)
                        .border(1.dp, InkColors.Stroke, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineButton(
                        text = "Cancel",
                        onClick = { renaming = null },
                        modifier = Modifier.weight(1f),
                    )
                    OutlineButton(
                        text = "Save",
                        accent = InkColors.Teal,
                        enabled = renameText.isNotBlank(),
                        onClick = {
                            onRename(row.entry.uri, row.bookmark.id, renameText.trim())
                            renaming = null
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
