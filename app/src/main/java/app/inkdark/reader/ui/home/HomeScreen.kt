package app.inkdark.reader.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LabelImportant
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.BuildConfig
import app.inkdark.reader.core.AppSettings
import app.inkdark.reader.core.FormatGroup
import app.inkdark.reader.core.HomeCategory
import app.inkdark.reader.core.ReadingGoals
import app.inkdark.reader.core.ReadingGoalLogic
import app.inkdark.reader.core.humanSize
import app.inkdark.reader.core.relativeTime
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import app.inkdark.reader.core.TextSharing
import app.inkdark.reader.data.ContentIndexStore
import app.inkdark.reader.data.ContentMatch
import app.inkdark.reader.data.DocEntry
import app.inkdark.reader.data.LibraryShelves
import app.inkdark.reader.data.LibraryStore
import app.inkdark.reader.data.NotesExport
import app.inkdark.reader.data.ReadingGoalsStore
import app.inkdark.reader.data.SmartShelf
import app.inkdark.reader.engines.text.findRanges
import app.inkdark.reader.ui.brand.BrandLockup
import app.inkdark.reader.ui.brand.FormatBadge
import app.inkdark.reader.ui.brand.InkAurora
import app.inkdark.reader.ui.components.GradientButton
import app.inkdark.reader.ui.components.HorizontalChipRow
import app.inkdark.reader.ui.components.InkCard
import app.inkdark.reader.ui.components.OutlineButton
import app.inkdark.reader.ui.components.PillChip
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.badgeColor
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.BottomSheetDefaults
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private fun entryCategory(e: DocEntry): HomeCategory = when (
    runCatching { FormatGroup.valueOf(e.formatGroup) }.getOrNull()
) {
    FormatGroup.TEXT, FormatGroup.LOG -> HomeCategory.TEXT
    FormatGroup.MARKDOWN -> HomeCategory.MARKDOWN
    FormatGroup.HTML -> HomeCategory.WEB
    FormatGroup.JSON, FormatGroup.XML, FormatGroup.CSV -> HomeCategory.DATA
    FormatGroup.CODE -> HomeCategory.CODE
    FormatGroup.PDF, FormatGroup.EPUB, FormatGroup.MOBI, FormatGroup.WORD,
    FormatGroup.SPREADSHEET, FormatGroup.PRESENTATION -> HomeCategory.DOCUMENTS
    FormatGroup.IMAGE -> HomeCategory.IMAGES
    FormatGroup.ARCHIVE -> HomeCategory.ARCHIVES
    null -> HomeCategory.TEXT
}

private fun highlighted(text: String, query: String, base: Color, match: Color): AnnotatedString {
    if (query.isBlank()) return buildAnnotatedString { append(text) }
    val ranges = findRanges(text, query, ignoreCase = true)
    if (ranges.isEmpty()) return buildAnnotatedString { append(text) }
    return buildAnnotatedString {
        var cursor = 0
        for (r in ranges) {
            if (r.first > cursor) append(text.substring(cursor, r.first))
            withStyle(SpanStyle(color = match, fontWeight = FontWeight.Bold)) {
                append(text.substring(r.first, r.last + 1))
            }
            cursor = r.last + 1
        }
        if (cursor < text.length) append(text.substring(cursor))
    }
}

@Composable
fun HomeScreen(
    entries: List<DocEntry>,
    settings: AppSettings,
    contentIndex: ContentIndexStore,
    goalsStore: ReadingGoalsStore,
    library: LibraryStore,
    onOpenFile: () -> Unit,
    onOpenEntry: (DocEntry) -> Unit,
    onToggleIncognito: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onRemoveEntry: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenAutomation: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenNotes: () -> Unit = {},
    onOpenBookmarks: () -> Unit = {},
    onOpenStats: () -> Unit = {},
    onMessage: (String) -> Unit = {},
    updateVersion: String? = null,
    updateReady: Boolean = false,
    backupDue: Boolean = false,
    onPreviewEntry: (DocEntry) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(HomeCategory.ALL) }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var sortMode by rememberSaveable { mutableStateOf("recent") }
    var shelf by rememberSaveable { mutableStateOf(SmartShelf.ALL) }
    var collection by rememberSaveable { mutableStateOf<String?>(null) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var organizeEntry by remember { mutableStateOf<DocEntry?>(null) }
    var newCollection by remember { mutableStateOf("") }
    var newTag by remember { mutableStateOf("") }
    var pendingNotesExport by remember { mutableStateOf<DocEntry?>(null) }

    val recent = remember(entries) { entries.maxByOrNull { it.lastOpenedAt } }
    val indexedSnippets by contentIndex.snippets.collectAsState()
    val goals by goalsStore.goals.collectAsState()
    val todayMinutes = goalsStore.todayMinutes()
    val trimmedQuery = query.trim()
    // The content scan touches up to a few MB of indexed text, so it runs on Dispatchers.Default
    // instead of re-running on the composition thread for every keystroke.
    val contentMatches: List<ContentMatch> by produceState<List<ContentMatch>>(
        initialValue = emptyList(),
        indexedSnippets, trimmedQuery, settings.indexLibraryContents,
    ) {
        value = if (settings.indexLibraryContents && trimmedQuery.length >= 2) {
            withContext(Dispatchers.Default) { contentIndex.search(trimmedQuery) }
        } else emptyList()
    }
    val contentByUri = remember(contentMatches) { contentMatches.associateBy { it.uri } }
    val collections = remember(entries) { LibraryShelves.allCollections(entries) }
    val tags = remember(entries) { LibraryShelves.allTags(entries) }
    val filtered = remember(entries, category, favoritesOnly, trimmedQuery, sortMode, contentMatches, shelf, collection, tag) {
        val base = entries.filter { e ->
            (category == HomeCategory.ALL || entryCategory(e) == category) &&
                (!favoritesOnly || e.favorite) &&
                LibraryShelves.matches(e, shelf) &&
                (collection == null || LibraryShelves.hasCollection(e, collection!!)) &&
                (tag == null || LibraryShelves.hasTag(e, tag!!)) &&
                (trimmedQuery.isEmpty() || e.name.contains(trimmedQuery, ignoreCase = true) ||
                    e.formatLabel.contains(trimmedQuery, ignoreCase = true) ||
                    e.formatBadge.contains(trimmedQuery, ignoreCase = true) ||
                    contentByUri.containsKey(e.uri))
        }
        when (sortMode) {
            "name" -> base.sortedBy { it.name.lowercase() }
            "progress" -> base.sortedByDescending { it.progressPercent }
            else -> base.sortedByDescending { it.lastOpenedAt }
        }
    }
    val hasFilters = category != HomeCategory.ALL || favoritesOnly || trimmedQuery.isNotEmpty() ||
        shelf != SmartShelf.ALL || collection != null || tag != null
    val clearFilters = {
        category = HomeCategory.ALL
        favoritesOnly = false
        query = ""
        shelf = SmartShelf.ALL
        collection = null
        tag = null
    }
    val homeScope = rememberCoroutineScope()
    val notesExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        val entry = pendingNotesExport
        pendingNotesExport = null
        if (uri != null && entry != null) {
            homeScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(NotesExport.markdown(entry).toByteArray(Charsets.UTF_8))
                        } != null
                    }.getOrDefault(false)
                }
                onMessage(if (ok) "Notes exported for ${entry.name}" else "Couldn't write the notes file")
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(InkColors.Void)) {
        InkAurora(modifier = Modifier.fillMaxSize(), intensity = 0.95f)

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 132.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ---------- Header ----------
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        BrandLockup(markSize = 32.dp, fontSize = 20.sp)
                        Text(
                            text = "Read anything. Stay in the dark.",
                            color = InkColors.Muted,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(start = 38.dp, top = 1.dp),
                            maxLines = 1,
                        )
                    }
                    HeaderIcon(
                        icon = Icons.Rounded.Search,
                        description = "Search library",
                        active = searchOpen,
                        activeColor = InkColors.InkBlue,
                        onClick = {
                            searchOpen = !searchOpen
                            if (!searchOpen) query = ""
                        },
                    )
                    HeaderIcon(
                        icon = Icons.Rounded.VisibilityOff,
                        description = "Incognito mode",
                        active = settings.incognito,
                        activeColor = InkColors.Teal,
                        onClick = onToggleIncognito,
                    )
                    HeaderIcon(
                        icon = Icons.Rounded.Security,
                        description = "Security and privacy",
                        active = false,
                        activeColor = InkColors.InkBlue,
                        onClick = onOpenSecurity,
                    )
                    HeaderIcon(
                        icon = Icons.Rounded.Settings,
                        description = "Settings",
                        active = false,
                        activeColor = InkColors.InkBlue,
                        onClick = onOpenSettings,
                    )
                }
            }

            // ---------- Search field ----------
            item(key = "search") {
                AnimatedVisibility(
                    visible = searchOpen,
                    enter = fadeIn(tween(200)) + slideInVertically(tween(220)) { -it / 2 },
                    exit = fadeOut(tween(0)),
                ) {
                    LibrarySearchField(
                        query = query,
                        onQueryChange = { query = it },
                        indexContents = settings.indexLibraryContents,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // ---------- Incognito banner ----------
            if (settings.incognito) {
                item(key = "incognito-banner") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(InkColors.Teal.copy(alpha = 0.10f))
                            .border(1.dp, InkColors.Teal.copy(alpha = 0.38f), RoundedCornerShape(16.dp))
                            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = null,
                            tint = InkColors.Teal,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text("Incognito is on", color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Recents, progress, bookmarks and per-file settings aren't saved. Screenshots are blocked.",
                                color = InkColors.Muted,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                            )
                        }
                        Text(
                            text = "Turn off",
                            color = InkColors.Teal,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onToggleIncognito)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // ---------- Local backup reminder ----------
            if (backupDue) {
                item(key = "backup-banner") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(InkColors.Ember.copy(alpha = 0.09f))
                            .border(1.dp, InkColors.Ember.copy(alpha = 0.36f), RoundedCornerShape(16.dp))
                            .clickable(onClick = onOpenAutomation)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Backup,
                            contentDescription = null,
                            tint = InkColors.Ember,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text("Local backup is due", color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Export your library and rules to a file or folder you trust — nothing leaves the device on its own.",
                                color = InkColors.Muted,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                            )
                        }
                        Text(
                            text = "Back up",
                            color = InkColors.Ember,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }

            // ---------- Available update banner ----------
            if (updateVersion != null) {
                item(key = "update-banner") {
                    UpdateBanner(
                        version = updateVersion,
                        ready = updateReady,
                        onClick = onOpenAutomation,
                    )
                }
            }

            // ---------- Hero / Continue reading ----------
            item(key = "hero") {
                if (recent != null) {
                    HeroContinueCard(
                        entry = recent,
                        onOpen = { onOpenEntry(recent) },
                    )
                } else {
                    WelcomeCard(onOpenFile = onOpenFile)
                }
            }

            // ---------- Reading goals ----------
            if (settings.goalsEnabled) {
                item(key = "goals") {
                    GoalsCard(
                        goals = goals,
                        todayMinutes = todayMinutes,
                    )
                }
            }

            // ---------- Tools ----------
            item(key = "tools") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ToolTile(
                        icon = Icons.Rounded.Bolt,
                        title = "Automation",
                        subtitle = when {
                            updateVersion == null -> "Rules · backup · updates"
                            updateReady -> "v$updateVersion ready to install"
                            else -> "v$updateVersion available"
                        },
                        accent = InkColors.Ember,
                        onClick = onOpenAutomation,
                        modifier = Modifier.weight(1f),
                    )
                    ToolTile(
                        icon = Icons.Rounded.Info,
                        title = "About",
                        subtitle = "v${BuildConfig.VERSION_NAME} · signed updates",
                        accent = InkColors.Teal,
                        onClick = onOpenAbout,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // ---------- Library tools: notes hub, bookmarks hub, stats ----------
            item(key = "library-tools") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ToolTile(
                        icon = Icons.Rounded.NoteAdd,
                        title = "Notes",
                        subtitle = "All highlights & notes",
                        accent = InkColors.InkBlue,
                        onClick = onOpenNotes,
                        modifier = Modifier.weight(1f),
                    )
                    ToolTile(
                        icon = Icons.Rounded.Bookmark,
                        title = "Bookmarks",
                        subtitle = "Rename · sort · jump",
                        accent = InkColors.Ember,
                        onClick = onOpenBookmarks,
                        modifier = Modifier.weight(1f),
                    )
                    ToolTile(
                        icon = Icons.Rounded.Insights,
                        title = "Stats",
                        subtitle = "Reading time & streaks",
                        accent = InkColors.Teal,
                        onClick = onOpenStats,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (entries.isEmpty()) {
                // ---------- First-run showcase ----------
                item(key = "showcase") {
                    FormatShowcaseCard()
                }
                item(key = "showcase-note") {
                    Text(
                        text = "PDFs open as rendered white pages on-device with pinch-to-zoom, two-page mode and a page overview. Text-based formats add notes, outlines, inspector facts, regex search, JSONPath/XPath queries, CSV sort/filter/stats, diff compare, tabs, print/export and editable text — scanned PDFs still render without OCR. Legacy DOC/XLS/PPT extraction is best-effort, and RAR archives are refused with a clear message.",
                        color = InkColors.Faint,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            } else {
                // ---------- Library header ----------
                item(key = "library-header") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, start = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Library", color = InkColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (hasFilters) "${filtered.size} of ${entries.size}" else "${entries.size} ${if (entries.size == 1) "file" else "files"}",
                            color = InkColors.Faint,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f),
                        )
                        val sortLabel = when (sortMode) {
                            "name" -> "A–Z"
                            "progress" -> "Progress"
                            else -> "Recent"
                        }
                        PillChip(
                            label = sortLabel,
                            selected = false,
                            onClick = {
                                sortMode = when (sortMode) {
                                    "recent" -> "name"
                                    "name" -> "progress"
                                    else -> "recent"
                                }
                            },
                            leadingIcon = Icons.AutoMirrored.Rounded.Sort,
                        )
                    }
                }

                // ---------- Filter chips ----------
                item(key = "filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HorizontalChipRow {
                            for (cat in HomeCategory.entries) {
                                PillChip(
                                    label = cat.label,
                                    selected = category == cat,
                                    onClick = { category = if (category == cat && cat != HomeCategory.ALL) HomeCategory.ALL else cat },
                                )
                            }
                        }
                        // Smart shelves computed from progress, stars, notes and bookmarks.
                        HorizontalChipRow {
                            for (option in SmartShelf.entries) {
                                val count = LibraryShelves.count(entries, option)
                                if (option == SmartShelf.ALL && count == entries.size) continue
                                PillChip(
                                    label = if (option == SmartShelf.ALL) "All" else "${option.label} · $count",
                                    selected = shelf == option,
                                    onClick = { shelf = if (shelf == option) SmartShelf.ALL else option },
                                    accent = InkColors.Teal,
                                )
                            }
                        }
                        HorizontalChipRow {
                            PillChip(
                                label = "Starred",
                                selected = favoritesOnly,
                                onClick = { favoritesOnly = !favoritesOnly },
                                accent = InkColors.Ember,
                                leadingIcon = Icons.Rounded.Star,
                            )
                            if (hasFilters) {
                                PillChip(
                                    label = "Clear filters",
                                    selected = false,
                                    onClick = clearFilters,
                                    leadingIcon = Icons.Rounded.Close,
                                )
                            }
                        }
                        if (collections.isNotEmpty()) {
                            HorizontalChipRow {
                                for (name in collections) {
                                    PillChip(
                                        label = if (collection == name) "· $name" else name,
                                        selected = collection == name,
                                        onClick = { collection = if (collection == name) null else name },
                                        accent = InkColors.InkBlue,
                                        leadingIcon = Icons.Rounded.LabelImportant,
                                    )
                                }
                            }
                        }
                        if (tags.isNotEmpty()) {
                            HorizontalChipRow {
                                for (name in tags) {
                                    PillChip(
                                        label = "#$name",
                                        selected = tag == name,
                                        onClick = { tag = if (tag == name) null else name },
                                        accent = InkColors.EmberDeep,
                                    )
                                }
                            }
                        }
                    }
                }

                // ---------- Library items ----------
                if (filtered.isEmpty()) {
                    item(key = "no-matches") {
                        InkCard(modifier = Modifier.fillMaxWidth()) {
                            Text("No files match those filters", color = InkColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Try another category, clear the search, or open a new file.",
                                color = InkColors.Muted,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            )
                            OutlineButton(
                                text = "Clear filters",
                                onClick = clearFilters,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                } else {
                    itemsIndexed(filtered, key = { _, e -> e.uri }) { index, entry ->
                        StaggeredItem(index = index) {
                            LibraryItemCard(
                                entry = entry,
                                highlight = trimmedQuery,
                                snippet = if (settings.librarySnippetPrivacy) null else contentByUri[entry.uri]?.snippet,
                                matchCount = contentByUri[entry.uri]?.matchCount ?: 0,
                                onOpen = { onOpenEntry(entry) },
                                onToggleFavorite = { onToggleFavorite(entry.uri) },
                                onRemove = { onRemoveEntry(entry.uri) },
                                onPreview = { onPreviewEntry(entry) },
                                onOrganize = { organizeEntry = entry },
                            )
                        }
                    }
                }
            }
        }

        // ---------- Bottom fade + Open file pill ----------
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(116.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, InkColors.Void.copy(alpha = 0.86f), InkColors.Void),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GradientButton(
                text = "Open a file",
                icon = Icons.Rounded.FolderOpen,
                onClick = onOpenFile,
                modifier = Modifier.shadow(
                    elevation = 18.dp,
                    shape = RoundedCornerShape(16.dp),
                    ambientColor = InkColors.InkBlue.copy(alpha = 0.5f),
                    spotColor = InkColors.InkBlue.copy(alpha = 0.6f),
                ),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "OPEN A FILE · PDF · DOCX · EPUB · IMAGES · ZIP · 7Z",
                color = InkColors.Faint,
                fontSize = 9.sp,
                letterSpacing = 1.1.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        organizeEntry?.let { stale ->
            // Re-read the live entry so chip selections update after each toggle.
            val entry = entries.firstOrNull { it.uri == stale.uri } ?: stale
            OrganizeSheet(
                entry = entry,
                collections = collections,
                tags = tags,
                newCollection = newCollection,
                onNewCollectionChange = { newCollection = it },
                newTag = newTag,
                onNewTagChange = { newTag = it },
                onToggleCollection = { name -> library.toggleCollection(entry.uri, name) },
                onToggleTag = { name -> library.toggleTag(entry.uri, name) },
                onAddCollection = { name ->
                    val clean = LibraryShelves.normalizeTag(name)
                    if (clean.isNotEmpty()) {
                        library.setCollections(entry.uri, (library.get(entry.uri)?.collections.orEmpty()) + clean)
                        newCollection = ""
                    }
                },
                onAddTag = { name ->
                    val clean = LibraryShelves.normalizeTag(name)
                    if (clean.isNotEmpty()) {
                        library.setTags(entry.uri, (library.get(entry.uri)?.tags.orEmpty()) + clean)
                        newTag = ""
                    }
                },
                onExportNotes = {
                    pendingNotesExport = entry
                    runCatching { notesExportLauncher.launch("${entry.name.substringBeforeLast('.', entry.name)}-notes.md") }
                        .onFailure { onMessage("No file picker available on this device") }
                },
                onShareNotes = {
                    val shared = TextSharing.shareText(
                        context,
                        NotesExport.markdown(entry),
                        subject = "InkDark notes — ${entry.name}",
                    )
                    if (!shared) onMessage("No app is available to share text")
                },
                onDismiss = { organizeEntry = null },
            )
        }
    }
}

/** Per-file collections/tags editor with notes export/share, opened from a library card. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OrganizeSheet(
    entry: DocEntry,
    collections: List<String>,
    tags: List<String>,
    onToggleCollection: (String) -> Unit,
    onToggleTag: (String) -> Unit,
    onAddCollection: (String) -> Unit,
    onAddTag: (String) -> Unit,
    onExportNotes: () -> Unit,
    onShareNotes: () -> Unit,
    onDismiss: () -> Unit,
    newCollection: String = "",
    onNewCollectionChange: (String) -> Unit = {},
    newTag: String = "",
    onNewTagChange: (String) -> Unit = {},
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
                .padding(start = 18.dp, end = 18.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column {
                Text("Organize", color = InkColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = entry.name,
                    color = InkColors.Muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Text("Collections", color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (collections.isEmpty() && entry.collections.isEmpty()) {
                Text("No collections yet — create one below to group files.", color = InkColors.Muted, fontSize = 12.sp)
            } else {
                HorizontalChipRow {
                    for (name in (collections + entry.collections).distinctBy { it.lowercase() }) {
                        PillChip(
                            label = name,
                            selected = LibraryShelves.hasCollection(entry, name),
                            onClick = { onToggleCollection(name) },
                            accent = InkColors.InkBlue,
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f)) {
                    SheetTextInput(value = newCollection, onValueChange = { onNewCollectionChange(it.take(24)) }, placeholder = "New collection")
                }
                OutlineButton(text = "Add", enabled = newCollection.isNotBlank(), onClick = { onAddCollection(newCollection) })
            }
            Text("Tags", color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (tags.isNotEmpty() || entry.tags.isNotEmpty()) {
                HorizontalChipRow {
                    for (name in (tags + entry.tags).distinctBy { it.lowercase() }) {
                        PillChip(
                            label = "#$name",
                            selected = LibraryShelves.hasTag(entry, name),
                            onClick = { onToggleTag(name) },
                            accent = InkColors.EmberDeep,
                        )
                    }
                }
            } else {
                Text("No tags yet — tags make smart shelves like “#urgent” possible.", color = InkColors.Muted, fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f)) {
                    SheetTextInput(value = newTag, onValueChange = { onNewTagChange(it.take(24)) }, placeholder = "New tag")
                }
                OutlineButton(text = "Add", enabled = newTag.isNotBlank(), onClick = { onAddTag(newTag) })
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(InkColors.Stroke))
            Text("Notes & highlights", color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineButton(
                    text = "Export notes",
                    icon = Icons.Rounded.UploadFile,
                    enabled = entry.annotations.isNotEmpty() || entry.bookmarks.isNotEmpty(),
                    onClick = onExportNotes,
                    modifier = Modifier.weight(1f),
                )
                OutlineButton(
                    text = "Share notes",
                    icon = Icons.Rounded.Share,
                    accent = InkColors.Teal,
                    enabled = entry.annotations.isNotEmpty(),
                    onClick = onShareNotes,
                    modifier = Modifier.weight(1f),
                )
            }
            OutlineButton(text = "Done", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun SheetTextInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
) {
    androidx.compose.foundation.text.BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(color = InkColors.Text, fontSize = 14.sp),
        cursorBrush = SolidColor(InkColors.InkBlue),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(InkColors.Card)
            .border(1.dp, InkColors.Stroke, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(placeholder, color = InkColors.Faint, fontSize = 14.sp)
                inner()
            }
        },
    )
}

@Composable
private fun GoalsCard(
    goals: ReadingGoals,
    todayMinutes: Int,
) {
    val progress = ReadingGoalLogic.progressPercent(goals, todayMinutes)
    InkCard(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Today's reading", color = InkColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "$todayMinutes of ${goals.dailyMinutes} min · ${ReadingGoalLogic.streakLabel(goals)}",
                    color = InkColors.Muted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Text(
                text = "${progress.roundToInt()}%",
                color = InkColors.InkBlueSoft,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
        }
        ProgressTrack(progress = progress / 100f, modifier = Modifier.fillMaxWidth())
        Text(
            text = "Goals are counted only while InkDark is open and incognito is off. Stored on this device — no accounts, no sync.",
            color = InkColors.Faint,
            fontSize = 11.sp,
            lineHeight = 15.sp,
        )
    }
}

@Composable
private fun UpdateBanner(
    version: String,
    ready: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(InkColors.Ember.copy(alpha = 0.10f))
            .border(1.dp, InkColors.Ember.copy(alpha = 0.38f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.SystemUpdate,
            contentDescription = null,
            tint = InkColors.Ember,
            modifier = Modifier.size(18.dp),
        )
        Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(
                text = if (ready) "InkDark v$version is ready to install" else "InkDark v$version is available",
                color = InkColors.Text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = if (ready) {
                    "Verified in Software updates and ready for the system installer."
                } else {
                    "Open Software updates to download and verify the signed update."
                },
                color = InkColors.Muted,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }
        Text(
            text = if (ready) "Install" else "View",
            color = InkColors.Ember,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun HeaderIcon(
    icon: ImageVector,
    description: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
) {
    val shape = CircleShape
    Box(
        modifier = Modifier
            .padding(start = 2.dp)
            .size(38.dp)
            .clip(shape)
            .background(if (active) activeColor.copy(alpha = 0.16f) else Color.Transparent)
            .border(1.dp, if (active) activeColor.copy(alpha = 0.5f) else Color.Transparent, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (active) activeColor else InkColors.Muted,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun LibrarySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    indexContents: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(InkColors.Card)
            .border(1.dp, InkColors.InkBlue.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = InkColors.Muted,
            modifier = Modifier.size(18.dp),
        )
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = TextStyle(color = InkColors.Text, fontSize = 15.sp),
            cursorBrush = SolidColor(InkColors.InkBlue),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp, vertical = 13.dp),
            decorationBox = { inner ->
                Box {
                    if (query.isEmpty()) {
                        Text(
                            text = if (indexContents) "Search names, formats and file contents" else "Search by name or format",
                            color = InkColors.Faint,
                            fontSize = 15.sp,
                        )
                    }
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear search",
                    tint = InkColors.Muted,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun HeroContinueCard(
    entry: DocEntry,
    onOpen: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val accent = badgeColor(entry.formatGroup, entry.formatBadge)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(InkColors.CardTintStart, InkColors.Card, InkColors.CardTintEnd),
                ),
            )
            .border(1.dp, InkColors.Stroke, shape)
            .clickable(onClick = onOpen)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.AutoStories,
                        contentDescription = null,
                        tint = InkColors.InkBlueSoft,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "CONTINUE READING",
                        color = InkColors.InkBlueSoft,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.4.sp,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = entry.name,
                    color = InkColors.Text,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 24.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    FormatBadge(entry.formatBadge, accent)
                    Text(
                        text = "${entry.formatLabel} · ${relativeTime(entry.lastOpenedAt)}",
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(InkColors.GradientStart, InkColors.GradientEnd))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Resume reading",
                    tint = InkColors.OnAccent,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        ProgressTrack(progress = entry.progressPercent, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(9.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (entry.progressPercent > 0.005f) {
                    "${(entry.progressPercent * 100).roundToInt()}% read · tap to resume"
                } else {
                    "Not started yet · tap to read"
                },
                color = InkColors.Muted,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (entry.progressPercent > 0.005f) "Resume" else "Read",
                color = InkColors.InkBlueSoft,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun WelcomeCard(onOpenFile: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(InkColors.CardTintStart, InkColors.Card, InkColors.CardTintEnd),
                ),
            )
            .border(1.dp, InkColors.Stroke, shape)
            .padding(18.dp),
    ) {
        Text(
            text = "YOUR PRIVATE READING ROOM",
            color = InkColors.InkBlueSoft,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.4.sp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Every document, read your way.",
            color = InkColors.Text,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 27.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Pick any file through the system picker — text, Markdown, HTML, JSON, XML, CSV, code, PDF, EPUB, MOBI, Word, Excel, PowerPoint, images, or ZIP/TAR/GZ/BZ2/XZ/7z archives. InkDark reads and renders it on-device — no accounts, no uploads, no telemetry.",
            color = InkColors.Muted,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        Spacer(Modifier.height(14.dp))
        GradientButton(
            text = "Open a file",
            icon = Icons.Rounded.FolderOpen,
            onClick = onOpenFile,
        )
    }
}

@Composable
private fun ProgressTrack(progress: Float, modifier: Modifier = Modifier) {
    val p = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .height(6.dp)
            .clip(CircleShape)
            .background(InkColors.Stroke),
    ) {
        if (p > 0.004f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(p.coerceAtLeast(0.03f))
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(InkColors.GradientStart, InkColors.GradientEnd))),
            )
        }
    }
}

@Composable
private fun ToolTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    InkCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = PaddingValues(13.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(9.dp))
            Column {
                Text(title, color = InkColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(
                    subtitle,
                    color = InkColors.Muted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FormatShowcaseCard() {
    InkCard(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("What InkDark reads", color = InkColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        ShowcaseRow(
            badges = listOf("TXT", "LOG"),
            color = InkColors.InkBlueSoft,
            title = "Text & logs",
            detail = "TXT, LOG, INI, CFG, ENV, properties. Log lines are tinted by level.",
        )
        ShowcaseRow(
            badges = listOf("MD"),
            color = InkColors.Teal,
            title = "Markdown",
            detail = "Rendered headings, lists, tables, quotes and code — or raw source.",
        )
        ShowcaseRow(
            badges = listOf("<>"),
            color = InkColors.EmberDeep,
            title = "HTML",
            detail = "On-device reader mode, dark-styled original view, or highlighted source.",
        )
        ShowcaseRow(
            badges = listOf("{ }", "</>", "CSV"),
            color = InkColors.InkBlue,
            title = "Data",
            detail = "JSON/JSONC/JSONL trees, XML trees with error positions, CSV/TSV tables.",
        )
        ShowcaseRow(
            badges = listOf("KT", "PY", "SH"),
            color = InkColors.Ember,
            title = "Code",
            detail = "34 languages and configs, line numbers, syntax colours, copyable blocks.",
        )
        ShowcaseRow(
            badges = listOf("PDF", "EPUB", "DOCX", "XLSX"),
            color = InkColors.Coral,
            title = "Documents",
            detail = "PDF pages rendered white on-device with pinch-to-zoom and page overview; Word DOCX renders as a faithful formatted document (headings, lists, bordered tables, bold); EPUB/MOBI books, ODT/DOC/RTF, Excel/PPT slides, text, Markdown, HTML, JSON/XML and CSV read on-device with direct pinch-to-zoom. No OCR for scans.",
        )
        ShowcaseRow(
            badges = listOf("PNG", "JPG", "WEBP"),
            color = InkColors.Teal,
            title = "Images",
            detail = "Full-screen on-device viewer with pinch zoom, pan and double-tap zoom.",
        )
        ShowcaseRow(
            badges = listOf("ZIP", "7Z", "TAR"),
            color = InkColors.InkBlue,
            title = "Archives",
            detail = "List ZIP, TAR, GZ, TGZ, BZ2, XZ and 7z contents and preview text, documents and images on-device. RAR is refused with a clear message.",
        )
    }
}

@Composable
private fun ShowcaseRow(
    badges: List<String>,
    color: Color,
    title: String,
    detail: String,
) {
    Row(verticalAlignment = Alignment.Top) {
        Row(
            modifier = Modifier.width(88.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            badges.forEach { b -> FormatBadge(b, color) }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = InkColors.Muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 1.dp))
        }
    }
}

@Composable
private fun StaggeredItem(index: Int, content: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay((index.coerceAtMost(8)) * 38L)
        visible = true
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(240)) + slideInVertically(tween(300)) { it / 4 },
    ) {
        content()
    }
}

@Composable
private fun LibraryItemCard(
    entry: DocEntry,
    highlight: String,
    snippet: String?,
    matchCount: Int,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRemove: () -> Unit,
    onPreview: () -> Unit = {},
    onOrganize: () -> Unit = {},
) {
    val accent = badgeColor(entry.formatGroup, entry.formatBadge)
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(InkColors.Card.copy(alpha = 0.94f))
            .border(1.dp, InkColors.Stroke, shape)
            .clickable(onClick = onOpen)
            .padding(start = 12.dp, end = 4.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(accent.copy(alpha = 0.13f))
                .border(1.dp, accent.copy(alpha = 0.32f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = entry.formatBadge,
                color = accent,
                fontSize = if (entry.formatBadge.length >= 3) 11.sp else 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                text = highlighted(entry.name, highlight, InkColors.Text, InkColors.InkBlueSoft),
                color = InkColors.Text,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = buildString {
                    append(entry.formatLabel)
                    val size = humanSize(entry.sizeBytes)
                    if (size.isNotEmpty()) append(" · $size")
                    if (entry.bookmarks.isNotEmpty()) append(" · ${entry.bookmarks.size} ${if (entry.bookmarks.size == 1) "mark" else "marks"}")
                    append(" · ${relativeTime(entry.lastOpenedAt)}")
                },
                color = InkColors.Muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!snippet.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = highlighted(snippet, highlight, InkColors.Muted, InkColors.InkBlueSoft),
                    color = InkColors.Muted,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$matchCount ${if (matchCount == 1) "match" else "matches"} in file",
                    color = InkColors.InkBlueSoft,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (entry.progressPercent > 0.005f) {
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProgressTrack(progress = entry.progressPercent, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "${(entry.progressPercent * 100).roundToInt()}%",
                        color = InkColors.Muted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOrganize),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.LabelImportant,
                    contentDescription = "Organize collections and tags",
                    tint = if (entry.collections.isNotEmpty() || entry.tags.isNotEmpty()) InkColors.InkBlueSoft else InkColors.Faint,
                    modifier = Modifier.size(16.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onPreview),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Preview,
                    contentDescription = "Preview automation",
                    tint = InkColors.Faint,
                    modifier = Modifier.size(17.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleFavorite),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (entry.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = if (entry.favorite) "Unstar" else "Star",
                    tint = if (entry.favorite) InkColors.Ember else InkColors.Faint,
                    modifier = Modifier.size(19.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Remove from library",
                    tint = InkColors.Faint,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}
