package app.inkdark.reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.inkdark.reader.core.humanSize
import app.inkdark.reader.data.Annotation
import app.inkdark.reader.engines.docs.DocumentFacts
import app.inkdark.reader.engines.log.LogTimestamp
import app.inkdark.reader.engines.markdown.stripInlineMarkdown
import app.inkdark.reader.engines.outline.OutlineItem
import app.inkdark.reader.engines.text.DiffLine
import app.inkdark.reader.engines.text.TextDiff
import app.inkdark.reader.tts.TtsVoice
import app.inkdark.reader.ui.components.HorizontalChipRow
import app.inkdark.reader.ui.components.InkCard
import app.inkdark.reader.ui.components.OutlineButton
import app.inkdark.reader.ui.components.PillChip
import app.inkdark.reader.ui.components.SectionLabel
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PagePalette
import java.util.Locale
import kotlin.math.roundToInt

private fun annotationColor(color: String): Color = when (color.lowercase(Locale.US)) {
    "yellow" -> Color(0xFFFFD166)
    "green" -> Color(0xFF8FD6A8)
    "pink" -> Color(0xFFFF8B7A)
    "purple" -> Color(0xFFC4A5FF)
    else -> InkColors.InkBlueSoft
}

@Composable
internal fun NotesSheetContent(
    annotations: List<Annotation>,
    incognito: Boolean,
    currentQuote: String,
    page: PagePalette,
    onAdd: (String, String) -> Unit,
    onJump: (Int) -> Unit,
    onDelete: (String) -> Unit,
    onShare: ((String) -> Unit)? = null,
    onExport: (() -> Unit)? = null,
) {
    var adding by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var color by remember { mutableStateOf("blue") }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Notes & highlights", color = InkColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = when {
                        incognito -> "Incognito mode — notes stay in this session only"
                        annotations.isEmpty() -> "Nothing marked yet"
                        else -> "${annotations.size} ${if (annotations.size == 1) "note" else "notes"} in this file"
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
                    .clickable { adding = !adding }
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(Icons.Rounded.NoteAdd, contentDescription = null, tint = InkColors.InkBlueSoft, modifier = Modifier.size(15.dp))
                Text(if (adding) "Close" else "Add here", color = InkColors.InkBlueSoft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (adding) {
            InkCard(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                if (currentQuote.isNotBlank()) {
                    Text(
                        text = currentQuote.take(240),
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = note,
                    onValueChange = { note = it.take(2000) },
                    textStyle = TextStyle(color = InkColors.Text, fontSize = 14.sp),
                    cursorBrush = SolidColor(InkColors.InkBlue),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 88.dp, max = 180.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(InkColors.Surface)
                        .border(1.dp, InkColors.Stroke, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    decorationBox = { inner ->
                        Box {
                            if (note.isEmpty()) Text("Your note…", color = InkColors.Faint, fontSize = 14.sp)
                            inner()
                        }
                    },
                )
                HorizontalChipRow {
                    for (option in listOf("blue" to "Blue", "yellow" to "Yellow", "green" to "Green", "pink" to "Pink", "purple" to "Purple")) {
                        PillChip(
                            label = option.second,
                            selected = color == option.first,
                            onClick = { color = option.first },
                            accent = annotationColor(option.first),
                        )
                    }
                }
                OutlineButton(
                    text = "Save note",
                    icon = Icons.Rounded.Check,
                    onClick = {
                        onAdd(note, color)
                        note = ""
                        adding = false
                    },
                    enabled = note.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (incognito) {
            Text(
                "Incognito keeps notes only until this reading session ends. Nothing is written to the library.",
                color = InkColors.Muted,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(vertical = 14.dp),
            )
        } else if (annotations.isEmpty()) {
            Text(
                "Tap “Add here” to keep a note at your current position. Notes and highlight colours are stored only on this device.",
                color = InkColors.Muted,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(vertical = 14.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(annotations.sortedByDescending { it.createdAt }, key = { it.id }) { annotation ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(InkColors.Card)
                            .border(1.dp, InkColors.Stroke, RoundedCornerShape(14.dp))
                            .clickable { onJump(annotation.anchor) }
                            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 3.dp)
                                .size(10.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(annotationColor(annotation.color)),
                        )
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 11.dp)) {
                            if (annotation.quote.isNotBlank()) {
                                Text(
                                    text = annotation.quote,
                                    color = InkColors.Muted,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = annotation.note.ifBlank { "(empty note)" },
                                color = InkColors.Text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                lineHeight = 19.sp,
                            )
                            Text(
                                text = "Position ${annotation.anchor + 1} · ${(annotation.percent * 100).roundToInt()}%",
                                color = InkColors.Faint,
                                fontSize = 10.5.sp,
                                modifier = Modifier.padding(top = 3.dp),
                            )
                        }
                        if (onShare != null) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onShare.invoke(annotationAsText(annotation)) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share note", tint = InkColors.Faint, modifier = Modifier.size(16.dp))
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onDelete(annotation.id) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete note", tint = InkColors.Faint, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
        if (onExport != null && annotations.isNotEmpty()) {
            OutlineButton(
                text = "Export notes…",
                icon = Icons.Rounded.UploadFile,
                onClick = onExport,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
        // [page] is intentionally part of the API so future palette-aware note styling can use it.
        if (page.id.isBlank()) Text("", color = Color.Transparent, fontSize = 1.sp)
    }
}

/** Plain-text projection of one note (quote + note) for sharing. */
private fun annotationAsText(annotation: Annotation): String = buildString {
    if (annotation.quote.isNotBlank()) appendLine(annotation.quote)
    if (annotation.note.isNotBlank()) {
        if (annotation.quote.isNotBlank()) appendLine()
        append(annotation.note)
    }
}.ifBlank { "(empty note)" }

@Composable
internal fun OutlineSheetContent(
    items: List<OutlineItem>,
    onSelect: (OutlineItem) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column {
            Text("Outline", color = InkColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                text = if (items.isEmpty()) "No headings detected in this file" else "${items.size} ${if (items.size == 1) "entry" else "entries"} · best-effort on-device headings",
                color = InkColors.Muted,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (items.isEmpty()) {
            Text(
                "Outlines work from Markdown/HTML headings, common chapter lines in plain text and page breaks in PDFs. This file doesn't expose one.",
                color = InkColors.Muted,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(vertical = 14.dp),
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
                items(items, key = { "${it.anchor}:${it.text}" }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(item) }
                            .padding(start = (4 + (item.level - 1).coerceAtMost(4) * 12).dp, top = 10.dp, end = 8.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "H${item.level}",
                            color = InkColors.Faint,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(end = 10.dp),
                        )
                        Text(
                            text = item.text.ifBlank { "(untitled)" },
                            color = InkColors.Text,
                            fontSize = 14.sp,
                            fontWeight = if (item.level == 1) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun InspectorSheetContent(facts: DocumentFacts, onCopy: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Document inspector", color = InkColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            text = "Everything below is computed on this device from the opened file.",
            color = InkColors.Muted,
            fontSize = 12.sp,
        )
        InkCard(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            FactRow("Name", facts.name)
            FactRow("Format", facts.formatLabel)
            FactRow("Size", humanSize(facts.sizeBytes).ifBlank { "unknown" })
            FactRow("Encoding", facts.encoding)
            FactRow("Characters", facts.characters.toString())
            FactRow("Lines", facts.lines.toString())
            FactRow("Words", facts.words.toString())
            FactRow("Paragraphs", facts.paragraphs.toString())
            FactRow("Reading time", if (facts.readingMinutes > 0) "~${facts.readingMinutes} min" else "—")
            if (facts.truncated) FactRow("Limit", "Extraction was truncated")
            for ((key, value) in facts.extraLines) FactRow(key, value)
        }
        SectionLabel("SHA-256 of extracted text")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = facts.sha256,
                color = InkColors.Muted,
                fontSize = 10.5.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onCopy(facts.sha256) }) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy SHA-256", tint = InkColors.InkBlueSoft)
            }
        }
    }
}

@Composable
private fun FactRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, color = InkColors.Muted, fontSize = 12.sp, modifier = Modifier.weight(0.38f))
        Text(
            text = value,
            color = InkColors.Text,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.62f),
        )
    }
}

@Composable
internal fun LogToolsSheetContent(
    timestamps: List<LogTimestamp>,
    levelFilter: Set<String>,
    onToggleLevel: (String) -> Unit,
    onClearLevels: () -> Unit,
    onJump: (Int) -> Unit,
    onTail: () -> Unit,
    onFollow: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Log tools", color = InkColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            text = "Level filters, timestamp jumps, tail and follow all work on the already-loaded text.",
            color = InkColors.Muted,
            fontSize = 12.sp,
        )
        SectionLabel("Levels")
        HorizontalChipRow {
            for (level in listOf("ERROR", "WARN", "INFO", "DEBUG", "TRACE")) {
                PillChip(
                    label = level,
                    selected = level in levelFilter,
                    onClick = { onToggleLevel(level) },
                    accent = when (level) {
                        "ERROR" -> InkColors.Danger
                        "WARN" -> InkColors.Ember
                        "INFO" -> InkColors.InkBlueSoft
                        else -> InkColors.Muted
                    },
                )
            }
            if (levelFilter.isNotEmpty()) {
                PillChip(label = "Show all", selected = false, onClick = onClearLevels)
            }
        }
        SectionLabel("Jump & follow")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineButton(text = "Jump to end", onClick = onTail, modifier = Modifier.weight(1f))
            OutlineButton(text = "Follow", onClick = onFollow, modifier = Modifier.weight(1f), accent = InkColors.Ember)
        }
        if (timestamps.isEmpty()) {
            Text("No timestamps recognised in the first scanned lines.", color = InkColors.Muted, fontSize = 12.sp)
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                items(timestamps, key = { it.line }) { stamp ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onJump(stamp.line) }
                            .padding(vertical = 9.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stamp.label,
                            color = InkColors.InkBlueSoft,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f),
                        )
                        Text("line ${stamp.line + 1}", color = InkColors.Faint, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ArchivePasswordDialog(
    format: String,
    error: String?,
    busy: Boolean,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(InkColors.Card)
                .border(1.dp, InkColors.Stroke, RoundedCornerShape(22.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Password required", color = InkColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                text = "This $format archive is protected. InkDark decrypts it in memory on this device — the password is never saved.",
                color = InkColors.Muted,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            BasicTextField(
                value = password,
                onValueChange = { password = it },
                singleLine = true,
                textStyle = TextStyle(color = InkColors.Text, fontSize = 15.sp),
                cursorBrush = SolidColor(InkColors.InkBlue),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(InkColors.Surface)
                    .border(1.dp, if (error != null) InkColors.Danger else InkColors.Stroke, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            )
            if (error != null) Text(error, color = InkColors.Danger, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineButton(text = "Cancel", onClick = onDismiss, modifier = Modifier.weight(1f), enabled = !busy)
                OutlineButton(
                    text = if (busy) "Checking…" else "Unlock",
                    onClick = { onSubmit(password) },
                    modifier = Modifier.weight(1f),
                    enabled = !busy && password.isNotBlank(),
                    accent = InkColors.Teal,
                )
            }
        }
    }
}

@Composable
internal fun TextEditorScreen(
    name: String,
    text: String,
    page: PagePalette,
    busy: Boolean,
    status: String?,
    onSave: (String) -> Unit,
    onSaveAs: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var draft by remember(text) { mutableStateOf(text) }
    Column(modifier = Modifier.fillMaxSize().background(page.bg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(page.surface)
                .padding(start = 2.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onCancel) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Leave editor", tint = page.fg)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Editing", color = page.fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = name,
                    color = page.muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(page.accent.copy(alpha = 0.14f))
                    .clickable(enabled = !busy, onClick = { onSaveAs(draft) })
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(Icons.Rounded.Save, contentDescription = null, tint = page.accent, modifier = Modifier.size(15.dp))
                Text("Save as", color = page.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Row(
                modifier = Modifier
                    .padding(start = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(InkColors.InkBlue.copy(alpha = 0.16f))
                    .clickable(enabled = !busy, onClick = { onSave(draft) })
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = InkColors.InkBlueSoft, modifier = Modifier.size(15.dp))
                Text(if (busy) "Saving…" else "Save", color = InkColors.InkBlueSoft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (!status.isNullOrBlank()) {
            Text(
                text = status,
                color = page.muted,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        BasicTextField(
            value = draft,
            onValueChange = { draft = it },
            textStyle = TextStyle(
                color = page.fg,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                fontFamily = FontFamily.Monospace,
            ),
            cursorBrush = SolidColor(page.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier
                .fillMaxSize()
                .background(page.bg)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
internal fun DiffScreen(
    leftName: String,
    rightName: String,
    leftText: String,
    rightText: String,
    onClose: () -> Unit,
) {
    val diff = remember(leftText, rightText) { TextDiff.lines(leftText, rightText) }
    val summary = remember(diff) { TextDiff.summary(diff) }
    Column(modifier = Modifier.fillMaxSize().background(InkColors.Void)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(InkColors.Surface)
                .padding(start = 2.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close comparison", tint = InkColors.Text)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Compare", color = InkColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "$leftName  vs  $rightName · $summary",
                    color = InkColors.Muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            items(diff.size) { index ->
                val line = diff[index]
                val (background, tint, symbol) = when (line.kind) {
                    DiffLine.Kind.SAME -> Triple(Color.Transparent, InkColors.Muted, " ")
                    DiffLine.Kind.ADD -> Triple(InkColors.Teal.copy(alpha = 0.12f), InkColors.Teal, "+")
                    DiffLine.Kind.REMOVE -> Triple(InkColors.Danger.copy(alpha = 0.12f), InkColors.Danger, "-")
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(background)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = symbol,
                        color = tint,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                    Text(
                        text = (line.leftNo?.toString() ?: "    ").padStart(5) + "  " +
                            (line.rightNo?.toString() ?: "    ").padStart(5) + "  " + line.text,
                        color = if (line.kind == DiffLine.Kind.SAME) InkColors.Text else tint,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
internal fun TtsSheetContent(
    speed: Float,
    pitch: Float,
    sleepMinutes: Int,
    voices: List<TtsVoice>,
    selectedVoice: String?,
    available: Boolean?,
    onSpeed: (Float) -> Unit,
    onPitch: (Float) -> Unit,
    onSleep: (Int) -> Unit,
    onVoice: (String?) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Read-aloud", color = InkColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            text = when (available) {
                null -> "Starting the on-device speech engine…"
                false -> "Text-to-speech isn't available on this device. InkDark never sends your text to a network voice service."
                true -> "Uses this device's system voices. Voice downloads, if any, are handled by the system engine."
            },
            color = InkColors.Muted,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
        SliderLabelled("Speed", speed, 0.5f..2.5f, "${String.format(Locale.US, "%.2f", speed)}×", onSpeed, InkColors.Teal)
        SliderLabelled("Pitch", pitch, 0.5f..2f, String.format(Locale.US, "%.2f", pitch), onPitch, InkColors.InkBlue)
        SectionLabel("Sleep timer")
        HorizontalChipRow {
            for (option in listOf(0 to "Off", 5 to "5 min", 10 to "10 min", 15 to "15 min", 30 to "30 min", 60 to "1 hour")) {
                PillChip(label = option.second, selected = sleepMinutes == option.first, onClick = { onSleep(option.first) })
            }
        }
        if (voices.isNotEmpty()) {
            SectionLabel("Voice")
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
                item {
                    PillChip(
                        label = "System default",
                        selected = selectedVoice == null,
                        onClick = { onVoice(null) },
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                items(voices, key = { it.id }) { voice ->
                    PillChip(
                        label = voice.label,
                        selected = selectedVoice == voice.id,
                        onClick = { onVoice(voice.id) },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SliderLabelled(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onChange: (Float) -> Unit,
    accent: Color,
) {
    app.inkdark.reader.ui.components.SliderRow(
        label = label,
        value = value,
        range = range,
        onValueChange = onChange,
        valueText = valueText,
        accent = accent,
    )
}

@Composable
internal fun InfoBanner(text: String, page: PagePalette) {
    Text(
        text = text,
        color = page.muted,
        fontSize = 11.sp,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
    )
}

@Composable
internal fun EditorMenuIcon(tint: Color) {
    Icon(Icons.Rounded.Edit, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
}

@Composable
internal fun InspectorMenuIcon(tint: Color) {
    Icon(Icons.Rounded.Info, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
}