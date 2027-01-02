package app.inkdark.reader.ui.navigation

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.inkdark.reader.BuildConfig
import app.inkdark.reader.InkDarkApp
import app.inkdark.reader.MainActivity
import app.inkdark.reader.automation.AutoBackup
import app.inkdark.reader.automation.AutomationContext
import app.inkdark.reader.automation.AutomationEngine
import app.inkdark.reader.automation.CleanupLogic
import app.inkdark.reader.core.DocMeta
import app.inkdark.reader.core.FormatGroup
import app.inkdark.reader.core.DocumentLoader
import app.inkdark.reader.core.Formats
import app.inkdark.reader.core.PickerErrors
import app.inkdark.reader.core.TextSharing
import app.inkdark.reader.security.ApplySecureFlag
import app.inkdark.reader.security.ClipboardGuard
import app.inkdark.reader.ui.about.AboutScreen
import app.inkdark.reader.ui.automation.AutomationPreviewDialog
import app.inkdark.reader.ui.automation.AutomationScreen
import app.inkdark.reader.ui.home.HomeScreen
import app.inkdark.reader.ui.library.BookmarksHubScreen
import app.inkdark.reader.ui.library.NotesHubScreen
import app.inkdark.reader.ui.library.StatsScreen
import app.inkdark.reader.ui.intro.IntroScreen
import app.inkdark.reader.ui.lock.LockScreen
import app.inkdark.reader.ui.reader.ReaderScreen
import app.inkdark.reader.ui.reader.ReaderTarget
import app.inkdark.reader.ui.reader.readerTargetFromJson
import app.inkdark.reader.ui.reader.readerTargetToJson
import app.inkdark.reader.ui.security.SecurityScreen
import app.inkdark.reader.ui.settings.SettingsScreen
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.update.WhatsNewDialog
import app.inkdark.reader.update.InstallOutcome
import app.inkdark.reader.update.UpdatePhase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import org.json.JSONArray
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

private const val MAX_TABS = 8
private const val KEY_WHATS_NEW_SEEN = "whatsnew_seen_version"

@Composable
fun InkDarkRoot(activity: MainActivity) {
    val context = LocalContext.current
    val app = remember { context.applicationContext as InkDarkApp }
    val settings by app.prefs.settings.collectAsState()
    val entries by app.library.entries.collectAsState()
    val lockConfig by app.lockStore.config.collectAsState()
    val locked by app.lockManager.locked.collectAsState()
    val pendingOpen by activity.pendingOpen.collectAsState()
    val updateNotice by app.updateManager.notice.collectAsState()
    val updateState by app.updateManager.state.collectAsState()
    val battery by app.automation.battery.collectAsState()
    val statsSessions by app.stats.sessions.collectAsState()
    var automationNow by remember { mutableStateOf(System.currentTimeMillis()) }
    var previewEntry by remember { mutableStateOf<app.inkdark.reader.data.DocEntry?>(null) }

    // Minute-ish clock tick for privacy lock schedules and backup reminders. The active reader
    // recomputes its own overrides from this same wall clock when it ticks.
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            automationNow = System.currentTimeMillis()
            app.automation.refreshBattery()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        automationNow = System.currentTimeMillis()
        app.automation.refreshBattery()
    }
    LaunchedEffect(
        automationNow,
        settings.lockScheduleEnabled,
        settings.lockStartHour,
        settings.lockEndHour,
        lockConfig.enabled,
    ) {
        app.lockManager.syncSchedule(
            AutomationEngine.lockScheduleWindowKey(settings, System.currentTimeMillis()),
        )
    }
    val backupDue = settings.backupReminderEnabled &&
        CleanupLogic.backupDue(settings.lastBackupAt, settings.backupReminderDays, automationNow)
    val autoBackupDue = settings.autoBackupWeekly &&
        CleanupLogic.backupDue(settings.lastBackupAt, 7, automationNow)

    val uiPrefs = remember { context.getSharedPreferences("inkdark_ui", Context.MODE_PRIVATE) }
    var showIntro by rememberSaveable { mutableStateOf(!uiPrefs.getBoolean("intro_seen", false)) }
    var route by rememberSaveable { mutableStateOf("home") }

    // Multi-document tabs. The whole tab list is stored as one JSON string in rememberSaveable,
    // so process death restores every open document (and ephemeral shared text is recreated by
    // the system if the cache file is still there; otherwise the tab simply reports it is gone).
    var tabsJson by rememberSaveable { mutableStateOf("[]") }
    var activeTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var splitActive by rememberSaveable { mutableStateOf(false) }
    val targets: List<ReaderTarget> = remember(tabsJson) {
        runCatching {
            val arr = JSONArray(tabsJson)
            (0 until arr.length()).mapNotNull { i -> readerTargetFromJson(arr.optJSONObject(i)?.toString()) }
        }.getOrDefault(emptyList())
    }
    val target = targets.getOrNull(activeTabIndex.coerceIn(0, maxOf(0, targets.size - 1)))

    fun persistTargets(list: List<ReaderTarget>) {
        tabsJson = JSONArray().apply { list.forEach { put(org.json.JSONObject(readerTargetToJson(it))) } }.toString()
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = remember {
        { msg ->
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    // Weekly local backup into the remembered SAF folder (no network, no permission). Tried at
    // most once per lastBackupAt value per session so failures never loop.
    var autoBackupAttempted by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(settings.autoBackupWeekly, settings.backupFolderUri, settings.lastBackupAt, autoBackupDue) {
        if (!settings.autoBackupWeekly || settings.backupFolderUri.isBlank() || !autoBackupDue) return@LaunchedEffect
        if (autoBackupAttempted == settings.lastBackupAt) return@LaunchedEffect
        autoBackupAttempted = settings.lastBackupAt
        val current = app.prefs.settings.value
        val name = withContext(Dispatchers.IO) {
            AutoBackup.exportToFolder(context, current.backupFolderUri, current, app.library.entries.value)
        }
        if (name != null) {
            app.prefs.update { it.copy(lastBackupAt = System.currentTimeMillis()) }
            showMessage("Weekly backup saved: $name")
        }
    }

    fun finishIntro() {
        if (showIntro) {
            uiPrefs.edit().putBoolean("intro_seen", true).apply()
            showIntro = false
        }
    }

    val openTarget: (ReaderTarget) -> Unit = { t ->
        val current = targets.toMutableList()
        // Re-opening the same document focuses its existing tab instead of duplicating it.
        val existing = current.indexOfFirst { it.uri == t.uri && it.ephemeral == t.ephemeral }
        if (existing >= 0) {
            current[existing] = t
            activeTabIndex = existing
        } else {
            current.add(t)
            // Evict the oldest unpinned tab first; pinned tabs are never auto-closed.
            while (current.size > MAX_TABS) {
                val evictIndex = current.indexOfFirst { !it.pinned }.takeIf { it >= 0 } ?: 0
                val removed = current.removeAt(evictIndex)
                if (removed.ephemeral) cleanupSharedCache(context)
            }
            activeTabIndex = current.lastIndex
        }
        persistTargets(current)
    }

    fun togglePin(index: Int) {
        val current = targets.toMutableList()
        if (index !in current.indices) return
        current[index] = current[index].copy(pinned = !current[index].pinned)
        persistTargets(current)
    }

    fun closeTabIndex(index: Int) {
        val current = targets.toMutableList()
        if (index !in current.indices) return
        val removed = current.removeAt(index)
        if (removed.ephemeral) cleanupSharedCache(context)
        persistTargets(current)
        activeTabIndex = if (current.isEmpty()) 0 else index.coerceIn(0, current.lastIndex)
        if (current.size < 2) splitActive = false
        // Closing the last document that another app handed us returns to that app (e.g. WhatsApp)
        // instead of dropping the user on InkDark's home screen.
        if (current.isEmpty() && removed.fromExternal) {
            activity.finish()
        }
    }

    // Re-point a stale library recent at a freshly picked file and reload the tab.
    val relinkTarget: (String, String) -> Unit = { oldUri, newUri ->
        val parsed = Uri.parse(newUri)
        if (parsed.scheme == "content") {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    parsed,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        if (newUri == oldUri) {
            // Same file re-picked: the read grant was just refreshed, but the tab URI (and so its
            // reload key) is unchanged. Don't wipe the content index or fake a relink — tell the
            // user the access is refreshed and the reader's "Try again" will reopen it.
            showMessage("Access refreshed — tap Try again to open it")
        } else {
            val meta = runCatching { DocumentLoader.queryMeta(context, parsed) }.getOrNull()
            app.library.relink(oldUri, newUri, newName = meta?.name, newSize = meta?.size)
            app.contentIndex.remove(oldUri)
            val current = targets.toMutableList()
            val idx = current.indexOfFirst { it.uri == oldUri }
            if (idx >= 0) {
                current[idx] = current[idx].copy(
                    uri = newUri,
                    name = meta?.name?.takeIf { it.isNotBlank() } ?: current[idx].name,
                    size = meta?.size ?: current[idx].size,
                    mime = meta?.mime ?: current[idx].mime,
                )
                persistTargets(current)
            }
            showMessage("File re-linked — opening it now")
        }
    }

    // ---------- "What's New" pop-up for a newer signed release ----------
    var whatsNewDismissed by remember { mutableStateOf(uiPrefs.getString(KEY_WHATS_NEW_SEEN, null)) }
    val updateRelease = updateState.release
    val showWhatsNew = !showIntro && !locked && target == null && route == "home" &&
        (updateState.phase == UpdatePhase.AVAILABLE || updateState.phase == UpdatePhase.READY) &&
        updateRelease != null && updateRelease.version != whatsNewDismissed

    fun dismissWhatsNew() {
        val version = updateRelease?.version ?: return
        whatsNewDismissed = version
        uiPrefs.edit().putString(KEY_WHATS_NEW_SEEN, version).apply()
    }

    // ---------- System file picker (the only "Open a file" path) ----------
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) openUri(context, app, uri, showMessage, openTarget)
    }
    val fallbackPickFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) openUri(context, app, uri, showMessage, openTarget)
    }
    val openFilePicker: () -> Unit = {
        // Returning from the picker must not re-lock the reader that just opened a file.
        app.lockManager.beginExternalFlow()
        val opened = runCatching { pickFile.launch(arrayOf("*/*")) }.isSuccess
        if (!opened) {
            runCatching { fallbackPickFile.launch("*/*") }.onFailure {
                showMessage(PickerErrors.describe(it))
            }
        }
    }

    // Storage access is never requested automatically. InkDark opens every document through the
    // system file picker without any permission, and read-only access can be granted deliberately
    // from the Security screen. The app itself never jumps to a system permission page.

    // ---------- Update check (throttled; only when enabled and unlocked) ----------
    LaunchedEffect(showIntro, locked, settings.autoUpdateCheck) {
        if (!showIntro && !locked && settings.autoUpdateCheck) {
            app.updateManager.autoCheckIfDue()
        }
    }
    // Re-check whenever InkDark returns to the foreground (e.g. reopened from recents),
    // so a long-lived process doesn't miss a release published after its first launch.
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (!showIntro && !locked && settings.autoUpdateCheck) {
            app.updateManager.autoCheckIfDue()
        }
    }
    LaunchedEffect(updateNotice, showIntro, locked) {
        val notice = updateNotice
        if (notice != null && !showIntro && !locked) {
            app.updateManager.consumeNotice()
            showMessage(notice)
        }
    }

    // Keep the reading-goal store in step with the Settings toggles. The store owns the streak and
    // minutes; the enabled flag and daily target live in AppSettings, so mirror them here (the
    // goal progress ring reads goalEnabled/dailyMinutes from the store).
    LaunchedEffect(settings.goalsEnabled, settings.dailyReadingMinutes) {
        app.goals.update {
            it.copy(goalEnabled = settings.goalsEnabled, dailyMinutes = settings.dailyReadingMinutes)
        }
    }

    // ---------- External opens (VIEW / SEND) ----------
    LaunchedEffect(pendingOpen?.id) {
        val pending = pendingOpen ?: return@LaunchedEffect
        activity.consumePendingOpen(pending.id)
        resolveIncomingIntent(context, pending.intent, showMessage, openTarget)
    }

    // Screenshots and app-switcher previews are blocked whenever incognito or app lock is on.
    ApplySecureFlag(enabled = settings.incognito || lockConfig.enabled)

    BackHandler(enabled = showIntro) { finishIntro() }
    BackHandler(enabled = !showIntro && target == null && route != "home") { route = "home" }

    Box(modifier = Modifier.fillMaxSize().background(InkColors.Void)) {
        if (showIntro) {
            IntroScreen(onDone = { finishIntro() })
        } else {
            val currentTarget = target
            when {
                currentTarget != null -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (targets.size > 1 || splitActive || targets.any { it.pinned }) {
                            ReaderTabStrip(
                                targets = targets,
                                activeIndex = activeTabIndex,
                                splitActive = splitActive,
                                onSelect = { index -> activeTabIndex = index },
                                onClose = { index -> closeTabIndex(index) },
                                onTogglePin = { index -> togglePin(index) },
                                onAdd = openFilePicker,
                                onToggleSplit = {
                                    if (targets.size < 2) openFilePicker() else splitActive = !splitActive
                                },
                            )
                        }
                        if (splitActive && targets.size >= 2) {
                            // Never render the same document in both panes: on the last tab, wrap
                            // around to the first instead of clamping onto the active one.
                            val secondIndex = if (activeTabIndex + 1 < targets.size) activeTabIndex + 1 else 0
                            Row(modifier = Modifier.fillMaxSize().weight(1f)) {
                                key("tab-$activeTabIndex-${currentTarget.uri}-${currentTarget.ephemeral}") {
                                    ReaderScreen(
                                        target = currentTarget,
                                        onClose = { closeTabIndex(activeTabIndex) },
                                        onMessage = showMessage,
                                        modifier = Modifier.weight(1f),
                                        onOpenTarget = openTarget,
                                        onOpenNewTab = openFilePicker,
                                        onToggleSplit = { splitActive = false },
                                        splitActive = true,
                                        tabCount = targets.size,
                                        onRelink = relinkTarget,
                                    )
                                }
                                Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(InkColors.Stroke))
                                val secondTarget = targets[secondIndex]
                                key("tab-$secondIndex-${secondTarget.uri}-${secondTarget.ephemeral}") {
                                    ReaderScreen(
                                        target = secondTarget,
                                        onClose = { closeTabIndex(secondIndex) },
                                        onMessage = showMessage,
                                        modifier = Modifier.weight(1f),
                                        onOpenTarget = openTarget,
                                        onOpenNewTab = openFilePicker,
                                        onToggleSplit = { splitActive = false },
                                        splitActive = true,
                                        tabCount = targets.size,
                                        // The companion pane must not bank reading-goal minutes —
                                        // the primary pane already counts the shared wall time.
                                        countsReadingGoal = false,
                                        onRelink = relinkTarget,
                                    )
                                }
                            }
                        } else {
                            key("tab-$activeTabIndex-${currentTarget.uri}-${currentTarget.ephemeral}") {
                                ReaderScreen(
                                    target = currentTarget,
                                    onClose = { closeTabIndex(activeTabIndex) },
                                    onMessage = showMessage,
                                    modifier = Modifier.weight(1f).fillMaxSize(),
                                    onOpenTarget = openTarget,
                                    onOpenNewTab = openFilePicker,
                                    onToggleSplit = {
                                        if (targets.size < 2) openFilePicker() else splitActive = !splitActive
                                    },
                                    splitActive = splitActive,
                                    tabCount = targets.size,
                                    onRelink = relinkTarget,
                                )
                            }
                        }
                    }
                }
                route == "settings" -> SettingsScreen(
                    settings = settings,
                    onUpdate = { transform -> app.prefs.update(transform) },
                    onMessage = showMessage,
                    onBack = { route = "home" },
                )
                route == "security" -> SecurityScreen(
                    settings = settings,
                    lockConfig = lockConfig,
                    lockStore = app.lockStore,
                    lockManager = app.lockManager,
                    onUpdateSettings = { transform -> app.prefs.update(transform) },
                    onMessage = showMessage,
                    onBack = { route = "home" },
                    onClearContentIndex = { app.contentIndex.clear() },
                )
                route == "automation" -> AutomationScreen(
                    settings = settings,
                    entriesCount = entries.size,
                    prefs = app.prefs,
                    library = app.library,
                    contentIndex = app.contentIndex,
                    lockManager = app.lockManager,
                    lockEnabled = lockConfig.enabled,
                    updateManager = app.updateManager,
                    runtime = app.automation,
                    battery = battery,
                    onUpdateSettings = { transform -> app.prefs.update(transform) },
                    onMessage = showMessage,
                    onBack = { route = "home" },
                )
                route == "about" -> AboutScreen(onBack = { route = "home" })
                route == "notes" -> NotesHubScreen(
                    entries = entries,
                    onOpenAt = { entry, anchor ->
                        openTarget(
                            ReaderTarget(
                                uri = entry.uri,
                                name = entry.name,
                                size = entry.sizeBytes,
                                incognito = settings.incognito,
                                anchor = anchor,
                            ),
                        )
                    },
                    onCopy = { text ->
                        ClipboardGuard.copy(context, "InkDark", text, settings.clipboardClearSeconds)
                        showMessage(
                            if (settings.clipboardClearSeconds > 0) {
                                "Copied · clipboard clears in ${settings.clipboardClearSeconds}s"
                            } else {
                                "Copied to clipboard"
                            },
                        )
                    },
                    onShare = { text ->
                        if (!TextSharing.shareText(context, text, subject = "InkDark note")) {
                            showMessage("No app is available to share text")
                        }
                    },
                    onMessage = showMessage,
                    onBack = { route = "home" },
                )
                route == "bookmarks" -> BookmarksHubScreen(
                    entries = entries,
                    onOpenAt = { entry, anchor ->
                        openTarget(
                            ReaderTarget(
                                uri = entry.uri,
                                name = entry.name,
                                size = entry.sizeBytes,
                                incognito = settings.incognito,
                                anchor = anchor,
                            ),
                        )
                    },
                    onRename = { uri, id, label -> app.library.renameBookmark(uri, id, label) },
                    onDelete = { uri, id ->
                        app.library.removeBookmark(uri, id)
                        showMessage("Bookmark deleted")
                    },
                    onBack = { route = "home" },
                )
                route == "stats" -> StatsScreen(
                    sessions = statsSessions,
                    onBack = { route = "home" },
                )
                else -> HomeScreen(
                    entries = entries,
                    settings = settings,
                    contentIndex = app.contentIndex,
                    goalsStore = app.goals,
                    backupDue = backupDue,
                    onPreviewEntry = { entry -> previewEntry = entry },
                    onOpenFile = openFilePicker,
                    onOpenEntry = { entry ->
                        openTarget(
                            ReaderTarget(
                                uri = entry.uri,
                                name = entry.name,
                                size = entry.sizeBytes,
                                mime = null,
                                incognito = app.prefs.settings.value.incognito,
                                ephemeral = false,
                            ),
                        )
                    },
                    onToggleIncognito = {
                        val next = !app.prefs.settings.value.incognito
                        app.prefs.update { it.copy(incognito = next) }
                        showMessage(if (next) "Incognito is on — nothing will be saved" else "Incognito is off")
                    },
                    onToggleFavorite = { uri -> app.library.toggleFavorite(uri) },
                    onRemoveEntry = { uri ->
                        app.library.remove(uri)
                        app.contentIndex.remove(uri)
                        showMessage("Removed from library")
                    },
                    onOpenSettings = { route = "settings" },
                    onOpenSecurity = { route = "security" },
                    onOpenAutomation = { route = "automation" },
                    onOpenAbout = { route = "about" },
                    onOpenNotes = { route = "notes" },
                    onOpenBookmarks = { route = "bookmarks" },
                    onOpenStats = { route = "stats" },
                    onMessage = showMessage,
                    library = app.library,
                    updateVersion = updateState.release?.version?.takeIf {
                        updateState.phase == UpdatePhase.AVAILABLE || updateState.phase == UpdatePhase.READY
                    },
                    updateReady = updateState.phase == UpdatePhase.READY,
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 12.dp, end = 12.dp, bottom = 102.dp),
        ) { data ->
            Snackbar(
                snackbarData = data,
                shape = RoundedCornerShape(14.dp),
                containerColor = InkColors.CardHigh,
                contentColor = InkColors.Text,
                actionColor = InkColors.InkBlueSoft,
            )
        }

        // "What's New" pop-up for a newer signed release (Home only, once per version).
        if (showWhatsNew && updateRelease != null) {
            WhatsNewDialog(
                version = updateRelease.version,
                notes = updateRelease.notes,
                phase = updateState.phase,
                onDownload = {
                    app.updateManager.download()
                    dismissWhatsNew()
                },
                onInstall = {
                    when (app.updateManager.install()) {
                        // Skip the auto-lock for the system-installer round trip, exactly like the
                        // Automation update card does, so returning doesn't land on the lock screen.
                        InstallOutcome.STARTED -> {
                            app.lockManager.beginExternalFlow()
                            dismissWhatsNew()
                        }
                        // The pop-up stays open so the user can grant the permission in system
                        // settings and tap Install again without losing the release notes.
                        InstallOutcome.NEEDS_PERMISSION ->
                            showMessage("Allow “Install unknown apps” for InkDark in system settings, then tap Install")
                        InstallOutcome.FAILED -> showMessage("Couldn't open the system installer")
                    }
                },
                onDismiss = { dismissWhatsNew() },
            )
        }

        // Automation preview for a library file before opening it.
        previewEntry?.let { entry ->
            val cal = Calendar.getInstance().apply { timeInMillis = System.currentTimeMillis() }
            val group = FormatGroup.entries.firstOrNull { it.name.equals(entry.formatGroup, ignoreCase = true) }
            val resolution = AutomationEngine.resolve(
                settings,
                AutomationContext(
                    formatGroup = group,
                    fileName = entry.name,
                    uri = entry.uri,
                    sizeBytes = entry.sizeBytes,
                    hour = cal.get(Calendar.HOUR_OF_DAY),
                    dayOfWeek = cal.get(Calendar.DAY_OF_WEEK),
                    battery = battery,
                    incognito = settings.incognito,
                    firstOpen = entry.openCount == 0,
                ),
            )
            AutomationPreviewDialog(
                fileName = entry.name,
                resolution = resolution,
                settings = settings,
                onDismiss = { previewEntry = null },
            )
        }

        // Lock gate is composed last so it covers everything, including snackbars.
        if (locked && lockConfig.enabled) {
            key(lockConfig.pinLength) {
                LockScreen(
                    store = app.lockStore,
                    onUnlocked = { app.lockManager.unlock() },
                )
            }
        }
    }
}

// ---------- Intent / URI helpers ----------

@Suppress("DEPRECATION")
private fun streamFrom(intent: Intent): Uri? = intent.getParcelableExtra(Intent.EXTRA_STREAM)

private fun tryTakePersistable(context: Context, intent: Intent, uri: Uri) {
    if (uri.scheme != "content") return
    val readFlag = Intent.FLAG_GRANT_READ_URI_PERMISSION
    if (intent.flags and readFlag == 0) return
    runCatching { context.contentResolver.takePersistableUriPermission(uri, readFlag) }
}

private suspend fun resolveIncomingIntent(
    context: Context,
    intent: Intent,
    onMessage: (String) -> Unit,
    openTarget: (ReaderTarget) -> Unit,
) {
    val app = context.applicationContext as InkDarkApp
    when (intent.action) {
        Intent.ACTION_VIEW -> {
            val uri = intent.data ?: return
            tryTakePersistable(context, intent, uri)
            openUri(context, app, uri, onMessage, openTarget, fromExternal = true)
        }
        Intent.ACTION_SEND -> {
            val stream = streamFrom(intent)
            if (stream != null) {
                tryTakePersistable(context, intent, stream)
                openUri(context, app, stream, onMessage, openTarget, fromExternal = true)
            } else {
                val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                if (text.isNullOrEmpty()) return
                val target = withContext(Dispatchers.IO) { writeSharedText(context, text) }
                if (target != null) openTarget(target.copy(fromExternal = true)) else onMessage("Couldn't open the shared text")
            }
        }
        else -> Unit
    }
}

private fun openUri(
    context: Context,
    app: InkDarkApp,
    uri: Uri,
    onMessage: (String) -> Unit,
    openTarget: (ReaderTarget) -> Unit,
    fromExternal: Boolean = false,
) {
    // Files chosen through the system picker stay readable across restarts thanks to a
    // persistable read grant. Intents that do not offer one simply throw and are ignored.
    if (uri.scheme == "content") {
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }
    val meta = runCatching { DocumentLoader.queryMeta(context, uri) }.getOrElse {
        val fallback = uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.substringAfterLast(':')
            ?.takeIf { it.isNotBlank() && !it.all(Char::isDigit) }
            ?: "Untitled"
        DocMeta(fallback, -1L, null)
    }
    val byName = Formats.fromName(meta.name)
    val byMime = Formats.fromMime(meta.mime)
    if (byName == null && byMime == null) {
        // Unknown extensions and generic MIME types reach the reader, which sniffs formats
        // from magic bytes (PDF, EPUB, Office, images, archives) or decodes them as text.
        // Only clearly non-document media are refused up front.
        val normalizedMime = meta.mime?.lowercase()?.substringBefore(';')?.trim().orEmpty()
        val clearlyUnsupported = normalizedMime.startsWith("audio/") ||
            normalizedMime.startsWith("video/") ||
            normalizedMime.startsWith("font/") ||
            normalizedMime == "application/vnd.android.package-archive" ||
            normalizedMime == "application/x-msdownload" ||
            normalizedMime == "application/x-executable" ||
            normalizedMime == "application/x-sharedlib"
        if (clearlyUnsupported) {
            onMessage("InkDark can't open ${meta.name.take(42)}: audio, video, fonts and app packages aren't supported")
            return
        }
    }
    openTarget(
        ReaderTarget(
            uri = uri.toString(),
            name = meta.name,
            size = meta.size,
            mime = meta.mime,
            incognito = app.prefs.settings.value.incognito,
            ephemeral = false,
            fromExternal = fromExternal,
        ),
    )
}

private fun writeSharedText(context: Context, text: String): ReaderTarget? = runCatching {
    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
    val fileName = "shared-${System.currentTimeMillis()}.txt"
    dir.listFiles()?.forEach { old -> if (old.name != fileName) runCatching { old.delete() } }
    val file = File(dir, fileName)
    file.writeText(text.replace("\r\n", "\n").replace('\r', '\n'), Charsets.UTF_8)
    val uri = FileProvider.getUriForFile(context, BuildConfig.APPLICATION_ID + ".files", file)
    val incognito = (context.applicationContext as InkDarkApp).prefs.settings.value.incognito
    ReaderTarget(
        uri = uri.toString(),
        name = "Shared text.txt",
        size = file.length(),
        mime = "text/plain",
        incognito = incognito,
        ephemeral = true,
    )
}.getOrNull()

private fun cleanupSharedCache(context: Context) {
    runCatching {
        File(context.cacheDir, "shared").listFiles()?.forEach { it.delete() }
    }
}

@Composable
private fun ReaderTabStrip(
    targets: List<ReaderTarget>,
    activeIndex: Int,
    splitActive: Boolean,
    onSelect: (Int) -> Unit,
    onClose: (Int) -> Unit,
    onTogglePin: (Int) -> Unit,
    onAdd: () -> Unit,
    onToggleSplit: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(InkColors.Surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        targets.forEachIndexed { index, target ->
            val selected = index == activeIndex
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) InkColors.InkBlue.copy(alpha = 0.18f) else InkColors.Card)
                    .border(1.dp, if (selected) InkColors.InkBlue.copy(alpha = 0.55f) else InkColors.Stroke, RoundedCornerShape(10.dp))
                    .clickable { onSelect(index) }
                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (target.pinned) "📌" else "•",
                    color = if (target.pinned) InkColors.Ember else InkColors.Faint,
                    fontSize = if (target.pinned) 10.sp else 14.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .semantics { contentDescription = if (target.pinned) "Unpin ${target.name}" else "Pin ${target.name}" }
                        .clickable { onTogglePin(index) }
                        .padding(horizontal = 3.dp, vertical = 1.dp),
                )
                Text(
                    text = target.name,
                    color = if (selected) InkColors.Text else InkColors.Muted,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(120.dp),
                )
                Text(
                    text = "×",
                    color = InkColors.Faint,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .semantics { contentDescription = "Close ${target.name}" }
                        .clickable { onClose(index) }
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
        Text(
            text = "+",
            color = InkColors.InkBlueSoft,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onAdd)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
        Text(
            text = if (splitActive) "One" else "Split",
            color = if (splitActive) InkColors.Teal else InkColors.Muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onToggleSplit)
                .padding(horizontal = 9.dp, vertical = 6.dp),
        )
    }
}
