package app.inkdark.reader.ui.automation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.inkdark.reader.automation.AutoProfiles
import app.inkdark.reader.core.AppSettings
import app.inkdark.reader.core.FormatGroup
import app.inkdark.reader.core.Prefs
import app.inkdark.reader.core.hourLabel
import app.inkdark.reader.data.BackupCodec
import app.inkdark.reader.data.LibraryStore
import app.inkdark.reader.security.LockManager
import app.inkdark.reader.update.UpdateManager
import app.inkdark.reader.ui.brand.FormatBadge
import app.inkdark.reader.ui.brand.InkAurora
import app.inkdark.reader.ui.components.GradientButton
import app.inkdark.reader.ui.components.InkCard
import app.inkdark.reader.ui.components.OutlineButton
import app.inkdark.reader.ui.components.ScreenHeader
import app.inkdark.reader.ui.components.SectionLabel
import app.inkdark.reader.ui.components.SliderRow
import app.inkdark.reader.ui.components.SwitchRow
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.badgeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private fun profileBadge(group: FormatGroup): String = when (group) {
    FormatGroup.TEXT -> "TXT"
    FormatGroup.LOG -> "LOG"
    FormatGroup.MARKDOWN -> "MD"
    FormatGroup.HTML -> "<>"
    FormatGroup.JSON -> "{ }"
    FormatGroup.XML -> "</>"
    FormatGroup.CSV -> "CSV"
    FormatGroup.CODE -> "CODE"
    FormatGroup.PDF -> "PDF"
    FormatGroup.EPUB -> "EPUB"
    FormatGroup.MOBI -> "MOBI"
    FormatGroup.WORD -> "DOC"
    FormatGroup.SPREADSHEET -> "XLS"
    FormatGroup.PRESENTATION -> "PPT"
    FormatGroup.IMAGE -> "IMG"
    FormatGroup.ARCHIVE -> "ZIP"
}

@Composable
fun AutomationScreen(
    settings: AppSettings,
    entriesCount: Int,
    prefs: Prefs,
    library: LibraryStore,
    contentIndex: app.inkdark.reader.data.ContentIndexStore,
    lockManager: LockManager,
    updateManager: UpdateManager,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onMessage: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showClearConfirm by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val json = BackupCodec.export(prefs.settings.value, library.entries.value)
                        val stream = context.contentResolver.openOutputStream(uri)
                            ?: error("Couldn't open the destination")
                        stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    }.isSuccess
                }
                onMessage(if (ok) "Backup saved" else "Couldn't write the backup file")
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(64 * 1024)
                            var total = 0
                            while (true) {
                                val r = input.read(buf)
                                if (r < 0) break
                                total += r
                                if (total > 5 * 1024 * 1024) throw IllegalArgumentException("That backup file is too large")
                                out.write(buf, 0, r)
                            }
                            out.toByteArray()
                        } ?: throw IllegalArgumentException("Couldn't read the backup file")
                        val text = String(bytes, Charsets.UTF_8)
                        BackupCodec.import(text, prefs, library)
                    }
                }
                result.fold(
                    onSuccess = { onMessage(it) },
                    onFailure = { e -> onMessage(e.message?.takeIf { m -> m.isNotBlank() } ?: "Couldn't restore that backup") },
                )
            }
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
                title = "Automation",
                subtitle = "Quiet rules that run on-device",
                onBack = onBack,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // ---------- Hero ----------
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Brush.linearGradient(listOf(InkColors.CardTintStart, InkColors.Card, InkColors.CardTintEnd)))
                        .border(1.dp, InkColors.Stroke, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = InkColors.Ember,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = "ALWAYS ON, ON-DEVICE",
                            color = InkColors.Ember,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.3.sp,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "InkDark adapts to the format, the clock and where you stopped reading — no accounts, no sync, no telemetry. Reading stays on-device; network access is only for signed updates.",
                        color = InkColors.Text,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                }

                // ---------- Smart profiles ----------
                SectionLabel("Smart rules · per-format profiles")
                InkCard(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SwitchRow(
                        title = "Auto-apply format profiles",
                        subtitle = "When a file opens for the first time, pick the best type, spacing and view mode for its format",
                        checked = settings.autoProfiles,
                        onChange = { value -> onUpdateSettings { it.copy(autoProfiles = value) } },
                    )
                    Box(Modifier.fillMaxWidth().height(1.dp).background(InkColors.StrokeSoft))
                    for (profile in AutoProfiles.profiles) {
                        val badge = profileBadge(profile.group)
                        val color = badgeColor(profile.group.name, badge)
                        Row(verticalAlignment = Alignment.Top) {
                            Box(modifier = Modifier.width(58.dp)) {
                                FormatBadge(badge = badge, color = color)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.title,
                                    color = InkColors.Text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = profile.detail,
                                    color = InkColors.Muted,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    modifier = Modifier.padding(top = 1.dp),
                                )
                            }
                        }
                    }
                }

                // ---------- Rules ----------
                SectionLabel("Rules")
                InkCard(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SwitchRow(
                        title = "Auto-resume progress",
                        subtitle = "Remember the exact line, block or tree item per file and jump back there when you return",
                        checked = settings.autoResume,
                        onChange = { value -> onUpdateSettings { it.copy(autoResume = value) } },
                    )
                    SwitchRow(
                        title = "Auto-night schedule",
                        subtitle = if (settings.autoNight) {
                            "${hourLabel(settings.nightStartHour)} → ${hourLabel(settings.nightEndHour)} local time · new files open with at least 55% night filter"
                        } else {
                            "Warm the page automatically during your night hours"
                        },
                        checked = settings.autoNight,
                        onChange = { value -> onUpdateSettings { it.copy(autoNight = value) } },
                    )
                }

                // ---------- Motion defaults ----------
                SectionLabel("Reader motion")
                InkCard(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SliderRow(
                        label = "Default auto-scroll speed",
                        value = settings.defaults.autoScrollSpeed.toFloat(),
                        range = 1f..5f,
                        steps = 3,
                        onValueChange = { v ->
                            onUpdateSettings { s ->
                                s.copy(defaults = s.defaults.copy(autoScrollSpeed = v.roundToInt().coerceIn(1, 5)))
                            }
                        },
                        valueText = "Level ${settings.defaults.autoScrollSpeed}",
                        accent = InkColors.Ember,
                    )
                    SliderRow(
                        label = "Default read-aloud speed",
                        value = settings.defaults.ttsSpeed,
                        range = 0.5f..2.5f,
                        onValueChange = { v ->
                            onUpdateSettings { s ->
                                s.copy(defaults = s.defaults.copy(ttsSpeed = v.coerceIn(0.5f, 2.5f)))
                            }
                        },
                        valueText = String.format(Locale.US, "%.2f×", settings.defaults.ttsSpeed),
                        accent = InkColors.Teal,
                    )
                    Text(
                        text = "Auto-scroll is started from the reader dock (0–5 speed levels, about 28–76 dp per second). Read-aloud uses the system text-to-speech engine offline.",
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }

                // ---------- Backup & restore ----------
                SectionLabel("Backup & restore")
                InkCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.GppGood,
                            contentDescription = null,
                            tint = InkColors.Teal,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = "$entriesCount ${if (entriesCount == 1) "file" else "files"} in your library",
                            color = InkColors.Text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = "Export your library list (names, formats, progress, bookmarks and per-file settings) plus global settings into one JSON file wherever you choose. Your PIN, biometric flag and files themselves are never included. Restore merges a backup without deleting anything already here.",
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            GradientButton(
                                text = "Export backup",
                                icon = Icons.Rounded.UploadFile,
                                onClick = {
                                    lockManager.beginExternalFlow()
                                    val name = "inkdark-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json"
                                    runCatching { exportLauncher.launch(name) }
                                        .onFailure { onMessage("No file picker available on this device") }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            OutlineButton(
                                text = "Restore",
                                icon = Icons.Rounded.Restore,
                                onClick = {
                                    lockManager.beginExternalFlow()
                                    runCatching { importLauncher.launch(arrayOf("*/*")) }
                                        .onFailure { onMessage("No file picker available on this device") }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Text(
                        text = "Backups are plain JSON — store them somewhere you trust.",
                        color = InkColors.Faint,
                        fontSize = 11.sp,
                    )
                }

                // ---------- Software updates ----------
                SectionLabel("Software updates")
                UpdateCard(
                    updateManager = updateManager,
                    autoUpdate = settings.autoUpdateCheck,
                    onAutoUpdateChange = { value -> onUpdateSettings { it.copy(autoUpdateCheck = value) } },
                    onMessage = onMessage,
                    onBeforeExternal = { lockManager.beginExternalFlow() },
                )

                // ---------- Clear library ----------
                SectionLabel("Danger zone")
                InkCard(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Clear library history",
                        color = InkColors.Text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Removes recents, progress, bookmarks and per-file settings from InkDark. Your files on disk are untouched.",
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                    OutlineButton(
                        text = "Clear library (${entriesCount})",
                        icon = Icons.Rounded.CleaningServices,
                        onClick = { showClearConfirm = true },
                        accent = InkColors.Danger,
                        enabled = entriesCount > 0,
                    )
                    Box(Modifier.fillMaxWidth().height(1.dp).background(InkColors.StrokeSoft))
                    Text(
                        text = "Clear local content index",
                        color = InkColors.Text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Deletes the private excerpts used for “search inside files”. Your library entries, bookmarks, notes and settings stay.",
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                    OutlineButton(
                        text = "Clear content index",
                        icon = Icons.Rounded.CleaningServices,
                        onClick = {
                            contentIndex.clear()
                            onMessage("Content index cleared")
                        },
                        accent = InkColors.Ember,
                    )
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showClearConfirm) {
        Dialog(onDismissRequest = { showClearConfirm = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(InkColors.Card)
                    .border(1.dp, InkColors.Stroke, RoundedCornerShape(24.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Clear library history?", color = InkColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "This forgets every recent file, reading position, bookmark and per-file setting in InkDark. Files on your device are not deleted. Settings and app lock stay as they are.",
                    color = InkColors.Muted,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(InkColors.Surface)
                            .border(1.dp, InkColors.Stroke, RoundedCornerShape(14.dp))
                            .clickable { showClearConfirm = false }
                            .padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text("Cancel", color = InkColors.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(InkColors.Danger.copy(alpha = 0.16f))
                            .border(1.dp, InkColors.Danger.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                            .clickable {
                                library.clearRecents()
                                contentIndex.clear()
                                showClearConfirm = false
                                onMessage("Library history and content index cleared")
                            }
                            .padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text("Clear", color = InkColors.Danger, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}
