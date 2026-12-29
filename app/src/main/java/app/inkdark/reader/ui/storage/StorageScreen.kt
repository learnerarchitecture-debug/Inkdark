package app.inkdark.reader.ui.storage

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.inkdark.reader.core.Formats
import app.inkdark.reader.core.ScannedFile
import app.inkdark.reader.core.StorageAccess
import app.inkdark.reader.core.StorageScanResult
import app.inkdark.reader.core.humanSize
import app.inkdark.reader.ui.brand.FormatBadge
import app.inkdark.reader.ui.brand.InkAurora
import app.inkdark.reader.ui.components.GradientButton
import app.inkdark.reader.ui.components.InkCard
import app.inkdark.reader.ui.components.OutlineButton
import app.inkdark.reader.ui.components.ScreenHeader
import app.inkdark.reader.ui.components.StatusPill
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.badgeColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Live raw-storage permission state. Re-checks on every ON_RESUME so returning from the
 * system "All files access" screen or the runtime permission dialog updates the UI.
 */
@Composable
fun rememberRawStorageGranted(): MutableState<Boolean> {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val granted = remember { mutableStateOf(StorageAccess.hasRawAccess(context)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted.value = StorageAccess.hasRawAccess(context)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return granted
}

/**
 * "Open a file" hub. Gives the user three truthful routes:
 *  1. grant read-only storage access and scan supported text files locally,
 *  2. choose a folder through the Storage Access Framework (no extra permission),
 *  3. use the system file picker.
 */
@Composable
fun StorageScreen(
    onOpenUri: (Uri) -> Unit,
    onBeforeExternal: () -> Unit,
    onMessage: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rawAccess = rememberRawStorageGranted()
    val rawGranted = rawAccess.value

    var treeUri by remember { mutableStateOf(StorageAccess.persistedTreeUri(context)) }
    var isScanning by remember { mutableStateOf(false) }
    var scanResult by remember { mutableStateOf<StorageScanResult?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var scanJob by remember { mutableStateOf<Job?>(null) }

    fun runScan(tree: Uri?) {
        scanJob?.cancel()
        isScanning = true
        scanResult = null
        val appContext = context.applicationContext
        scanJob = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    if (tree != null) StorageAccess.scanTree(appContext, tree)
                    else StorageAccess.scanRawStorage(appContext)
                }
                scanResult = result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onMessage("Couldn't scan storage: ${e.message?.takeIf { it.isNotBlank() } ?: "unknown error"}")
            } finally {
                if (isActive) isScanning = false
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { scanJob?.cancel() }
    }

    val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onOpenUri(uri)
    }

    val fallbackDoc = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onOpenUri(uri)
    }

    val legacyPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        rawAccess.value = StorageAccess.hasRawAccess(context)
        if (granted) {
            onMessage("Storage access granted — scanning supported text files")
        } else {
            onMessage("Storage access denied — use Choose folder or System picker instead")
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val picked = result.data?.data
            if (picked != null) {
                val persisted = StorageAccess.takeTreePermission(context, picked)
                if (persisted) {
                    StorageAccess.saveTreeUri(context, picked)
                } else {
                    onMessage("Folder opened for this session only")
                }
                treeUri = picked
                runScan(picked)
            }
        }
    }

    LaunchedEffect(rawGranted) {
        if (rawGranted) {
            runScan(null)
        } else {
            val saved = StorageAccess.persistedTreeUri(context)
            if (saved != null) {
                treeUri = saved
                runScan(saved)
            } else {
                scanJob?.cancel()
                isScanning = false
                scanResult = null
            }
        }
    }

    fun launchSystemPicker() {
        onBeforeExternal()
        val first = runCatching { openDoc.launch(arrayOf("*/*")) }
        if (first.isFailure) {
            val second = runCatching { fallbackDoc.launch("*/*") }
            if (second.isFailure) onMessage("No file picker is available on this device")
        }
    }

    fun launchFolderPicker() {
        onBeforeExternal()
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        }
        runCatching { folderPicker.launch(intent) }
            .onFailure { onMessage("No folder picker is available on this device") }
    }

    fun requestRawAccess() {
        onBeforeExternal()
        if (StorageAccess.needsLegacyRuntimePermission()) {
            runCatching { legacyPermission.launch(Manifest.permission.READ_EXTERNAL_STORAGE) }
                .onFailure { onMessage("Couldn't request storage permission") }
        } else {
            var opened = false
            for (intent in StorageAccess.allFilesSettingsIntents(context)) {
                if (runCatching { context.startActivity(intent) }.isSuccess) {
                    opened = true
                    break
                }
            }
            if (!opened) onMessage("Couldn't open storage settings")
        }
    }

    val trimmedQuery = query.trim()
    val filtered = remember(scanResult, trimmedQuery) {
        val all = scanResult?.files ?: emptyList()
        if (trimmedQuery.isEmpty()) all
        else all.filter {
            it.name.contains(trimmedQuery, ignoreCase = true) ||
                it.location.contains(trimmedQuery, ignoreCase = true)
        }
    }

    Box(modifier = modifier.fillMaxSize().background(InkColors.Void)) {
        InkAurora(modifier = Modifier.fillMaxSize(), intensity = 0.65f)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            ScreenHeader(
                title = "Open a file",
                subtitle = "Scan storage or pick a file",
                onBack = onBack,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "storage-access") {
                    StorageAccessCard(
                        rawGranted = rawGranted,
                        treeActive = treeUri != null,
                        onRequestAccess = { requestRawAccess() },
                        onRescanStorage = { runScan(null) },
                        onRescanFolder = { treeUri?.let { runScan(it) } },
                        onChooseFolder = { launchFolderPicker() },
                        onSystemPicker = { launchSystemPicker() },
                    )
                }

                if (isScanning) {
                    item(key = "scanning") {
                        InkCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = InkColors.Teal,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "Scanning on-device for supported text files…",
                                    color = InkColors.Muted,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }
                }

                val current = scanResult
                if (current != null) {
                    if (current.files.isNotEmpty()) {
                        item(key = "search") {
                            StorageSearchField(query = query, onQueryChange = { query = it })
                        }
                    }
                    item(key = "result-header") {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = when {
                                    current.files.isEmpty() -> "No supported text files found in ${current.sourceLabel.lowercase()}"
                                    trimmedQuery.isNotEmpty() -> "${filtered.size} of ${current.files.size} files match"
                                    else -> "${current.files.size} supported ${if (current.files.size == 1) "file" else "files"} in ${current.sourceLabel.lowercase()}"
                                },
                                color = InkColors.Text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                            )
                            val note = when {
                                current.files.isEmpty() -> {
                                    "Try Choose folder or System picker. InkDark reads TXT, LOG, MD, HTML, JSON, XML, CSV/TSV and 34 code/config languages."
                                }
                                current.truncated -> {
                                    "Showing the first ${current.files.size} files. Hidden folders, app data and media libraries are skipped."
                                }
                                else -> {
                                    "Hidden folders, app data and media libraries are skipped. Tap a file to read it."
                                }
                            }
                            Text(
                                text = note,
                                color = InkColors.Faint,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                    if (current.files.isNotEmpty() && filtered.isEmpty()) {
                        item(key = "no-matches") {
                            InkCard(modifier = Modifier.fillMaxWidth()) {
                                Text("No files match \"$trimmedQuery\"", color = InkColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Clear the filter or try another name or folder.",
                                    color = InkColors.Muted,
                                    fontSize = 12.sp,
                                )
                                OutlineButton(
                                    text = "Clear filter",
                                    icon = Icons.Rounded.Close,
                                    onClick = { query = "" },
                                )
                            }
                        }
                    } else if (filtered.isNotEmpty()) {
                        items(filtered, key = { it.uri }) { file ->
                            ScannedFileCard(file = file, onClick = { onOpenUri(Uri.parse(file.uri)) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageAccessCard(
    rawGranted: Boolean,
    treeActive: Boolean,
    onRequestAccess: () -> Unit,
    onRescanStorage: () -> Unit,
    onRescanFolder: () -> Unit,
    onChooseFolder: () -> Unit,
    onSystemPicker: () -> Unit,
) {
    val accent = if (rawGranted) InkColors.Teal else InkColors.InkBlue
    InkCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = if (rawGranted) InkColors.Teal.copy(alpha = 0.45f) else InkColors.Stroke,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (rawGranted) Icons.Rounded.FolderOpen else Icons.Rounded.Storage,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    text = if (rawGranted) "Storage access granted" else "Read-only storage access",
                    color = InkColors.Text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (rawGranted) "Local scanning is on" else "Optional — enables scanning device storage",
                    color = InkColors.Muted,
                    fontSize = 11.sp,
                )
            }
            StatusPill(
                text = if (rawGranted) "ON" else "OFF",
                color = if (rawGranted) InkColors.Teal else InkColors.Muted,
            )
        }

        Text(
            text = if (rawGranted) {
                "InkDark can list supported text files from shared storage on this device. Scanning is read-only, runs locally, skips hidden folders, app data and media libraries, and never uploads anything."
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                "To scan your device for supported text files in one place, allow read-only storage access. Android calls this \"All files access\"; InkDark only lists text formats and reads a file when you tap it. Media, app data and hidden folders are skipped. You can skip it and use Choose folder or System picker below."
            } else {
                "To scan your device for supported text files in one place, allow read-only storage access. InkDark only lists supported text formats and reads a file when you tap it; files are never modified or uploaded. You can skip it and use Choose folder or System picker below."
            },
            color = InkColors.Muted,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )

        if (rawGranted) {
            GradientButton(
                text = "Rescan device storage",
                icon = Icons.Rounded.Refresh,
                onClick = onRescanStorage,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            GradientButton(
                text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "Allow All files access" else "Allow storage access",
                icon = Icons.Rounded.Storage,
                onClick = onRequestAccess,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (treeActive) {
            OutlineButton(
                text = "Rescan chosen folder",
                icon = Icons.Rounded.Refresh,
                onClick = onRescanFolder,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlineButton(
                text = "Choose folder",
                icon = Icons.Rounded.Folder,
                onClick = onChooseFolder,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlineButton(
                text = "System picker",
                icon = Icons.Rounded.Description,
                onClick = onSystemPicker,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Text(
            text = "No permission needed for Choose folder or System picker. Files open read-only and stay on this device.",
            color = InkColors.Faint,
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )
    }
}

@Composable
private fun StorageSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(InkColors.Card)
            .border(1.dp, InkColors.InkBlue.copy(alpha = 0.40f), RoundedCornerShape(16.dp))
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
            textStyle = TextStyle(color = InkColors.Text, fontSize = 14.sp),
            cursorBrush = SolidColor(InkColors.InkBlue),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp, vertical = 12.dp),
            decorationBox = { inner ->
                Box {
                    if (query.isEmpty()) {
                        Text("Filter scanned files by name or folder", color = InkColors.Faint, fontSize = 14.sp)
                    }
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear filter",
                    tint = InkColors.Muted,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun ScannedFileCard(
    file: ScannedFile,
    onClick: () -> Unit,
) {
    val format = remember(file.name) { Formats.resolve(file.name, null) }
    val accent = badgeColor(format.group.name, format.badge)
    InkCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.width(58.dp)) {
                FormatBadge(badge = format.badge, color = accent, fontSize = 10.sp)
            }
            Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                Text(
                    text = file.name,
                    color = InkColors.Text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(file.location)
                        val size = humanSize(file.size)
                        if (size.isNotEmpty()) append(" · $size")
                    },
                    color = InkColors.Muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = InkColors.Faint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
