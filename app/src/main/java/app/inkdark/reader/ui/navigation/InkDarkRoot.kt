package app.inkdark.reader.ui.navigation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.inkdark.reader.BuildConfig
import app.inkdark.reader.InkDarkApp
import app.inkdark.reader.MainActivity
import app.inkdark.reader.core.DocMeta
import app.inkdark.reader.core.DocumentLoader
import app.inkdark.reader.core.Formats
import app.inkdark.reader.core.StorageAccess
import app.inkdark.reader.security.ApplySecureFlag
import app.inkdark.reader.ui.about.AboutScreen
import app.inkdark.reader.ui.automation.AutomationScreen
import app.inkdark.reader.ui.home.HomeScreen
import app.inkdark.reader.ui.intro.IntroScreen
import app.inkdark.reader.ui.lock.LockScreen
import app.inkdark.reader.ui.reader.ReaderScreen
import app.inkdark.reader.ui.reader.ReaderTarget
import app.inkdark.reader.ui.reader.readerTargetFromJson
import app.inkdark.reader.ui.reader.readerTargetToJson
import app.inkdark.reader.ui.security.SecurityScreen
import app.inkdark.reader.ui.settings.SettingsScreen
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.update.UpdatePhase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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

    val uiPrefs = remember { context.getSharedPreferences("inkdark_ui", Context.MODE_PRIVATE) }
    var showIntro by rememberSaveable { mutableStateOf(!uiPrefs.getBoolean("intro_seen", false)) }
    var route by rememberSaveable { mutableStateOf("home") }
    var targetJson by rememberSaveable { mutableStateOf<String?>(null) }
    val target = remember(targetJson) { readerTargetFromJson(targetJson) }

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

    fun finishIntro() {
        if (showIntro) {
            uiPrefs.edit().putBoolean("intro_seen", true).apply()
            showIntro = false
        }
    }

    val openTarget: (ReaderTarget) -> Unit = { t -> targetJson = readerTargetToJson(t) }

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
                showMessage("No system file picker is available on this device")
            }
        }
    }

    // ---------- One-time storage permission request (after intro, never repeated) ----------
    val legacyPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) showMessage("Storage access granted — files open read-only")
    }
    LaunchedEffect(showIntro, locked) {
        if (showIntro || locked) return@LaunchedEffect
        if (uiPrefs.getBoolean("storage_asked", false)) return@LaunchedEffect
        if (StorageAccess.hasRawAccess(context)) {
            uiPrefs.edit().putBoolean("storage_asked", true).apply()
            return@LaunchedEffect
        }
        uiPrefs.edit().putBoolean("storage_asked", true).apply()
        app.lockManager.beginExternalFlow()
        if (StorageAccess.needsLegacyRuntimePermission()) {
            runCatching { legacyPermission.launch(Manifest.permission.READ_EXTERNAL_STORAGE) }
        } else {
            for (intent in StorageAccess.allFilesSettingsIntents(context)) {
                if (runCatching { context.startActivity(intent) }.isSuccess) break
            }
        }
    }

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
                    key(currentTarget.uri, currentTarget.ephemeral) {
                        ReaderScreen(
                            target = currentTarget,
                            onClose = {
                                targetJson = null
                                if (currentTarget.ephemeral) cleanupSharedCache(context)
                            },
                            onMessage = showMessage,
                        )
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
                )
                route == "automation" -> AutomationScreen(
                    settings = settings,
                    entriesCount = entries.size,
                    prefs = app.prefs,
                    library = app.library,
                    lockManager = app.lockManager,
                    updateManager = app.updateManager,
                    onUpdateSettings = { transform -> app.prefs.update(transform) },
                    onMessage = showMessage,
                    onBack = { route = "home" },
                )
                route == "about" -> AboutScreen(onBack = { route = "home" })
                else -> HomeScreen(
                    entries = entries,
                    settings = settings,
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
                        showMessage("Removed from library")
                    },
                    onOpenSettings = { route = "settings" },
                    onOpenSecurity = { route = "security" },
                    onOpenAutomation = { route = "automation" },
                    onOpenAbout = { route = "about" },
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
            openUri(context, app, uri, onMessage, openTarget)
        }
        Intent.ACTION_SEND -> {
            val stream = streamFrom(intent)
            if (stream != null) {
                tryTakePersistable(context, intent, stream)
                openUri(context, app, stream, onMessage, openTarget)
            } else {
                val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                if (text.isNullOrEmpty()) return
                val target = withContext(Dispatchers.IO) { writeSharedText(context, text) }
                if (target != null) openTarget(target) else onMessage("Couldn't open the shared text")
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
