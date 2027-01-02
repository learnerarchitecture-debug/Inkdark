package app.inkdark.reader.ui.automation

import android.content.Intent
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.inkdark.reader.automation.AutoBackup
import app.inkdark.reader.automation.AutoProfiles
import app.inkdark.reader.automation.AutomationContext
import app.inkdark.reader.automation.AutomationEngine
import app.inkdark.reader.automation.AutomationResolution
import app.inkdark.reader.automation.AutomationRule
import app.inkdark.reader.automation.AutomationRuntime
import app.inkdark.reader.automation.BatteryMode
import app.inkdark.reader.automation.BatteryState
import app.inkdark.reader.automation.ConditionMatch
import app.inkdark.reader.automation.DayScope
import app.inkdark.reader.automation.RuleAction
import app.inkdark.reader.automation.RuleCondition
import app.inkdark.reader.automation.RuleDiagnostics
import app.inkdark.reader.automation.RulePresets
import app.inkdark.reader.automation.RuleTransfer
import app.inkdark.reader.automation.RuleTrigger
import app.inkdark.reader.core.AppSettings
import app.inkdark.reader.core.AppTheme
import app.inkdark.reader.core.DocumentLoader
import app.inkdark.reader.core.FormatGroup
import app.inkdark.reader.core.Formats
import app.inkdark.reader.core.Prefs
import app.inkdark.reader.core.ReaderFont
import app.inkdark.reader.core.hourLabel
import app.inkdark.reader.core.relativeTime
import app.inkdark.reader.data.BackupCodec
import app.inkdark.reader.data.ContentIndexStore
import app.inkdark.reader.data.LibraryStore
import app.inkdark.reader.security.LockManager
import app.inkdark.reader.ui.brand.FormatBadge
import app.inkdark.reader.ui.brand.InkAurora
import app.inkdark.reader.ui.components.GradientButton
import app.inkdark.reader.ui.components.HorizontalChipRow
import app.inkdark.reader.ui.components.InkCard
import app.inkdark.reader.ui.components.OutlineButton
import app.inkdark.reader.ui.components.PillChip
import app.inkdark.reader.ui.components.ScreenHeader
import app.inkdark.reader.ui.components.SectionLabel
import app.inkdark.reader.ui.components.SliderRow
import app.inkdark.reader.ui.components.SwitchRow
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PageThemes
import app.inkdark.reader.ui.theme.badgeColor
import app.inkdark.reader.update.UpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

private val RULE_THEME_OPTIONS: List<Pair<String, String>> =
    listOf("app" to "Match app") + PageThemes.all.map { it.id to it.label }

private fun pageThemeName(id: String): String = when (id) {
    "app" -> "Match app"
    else -> PageThemes.all.firstOrNull { it.id == id }?.label ?: id.replaceFirstChar { it.uppercase() }
}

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
    contentIndex: ContentIndexStore,
    lockManager: LockManager,
    updateManager: UpdateManager,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onMessage: (String) -> Unit,
    onBack: () -> Unit,
    runtime: AutomationRuntime,
    modifier: Modifier = Modifier,
    battery: BatteryState = BatteryState(),
    lockEnabled: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showClearConfirm by remember { mutableStateOf(false) }
    var showResetAutomationConfirm by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<AutomationRule?>(null) }
    var editingIsNew by remember { mutableStateOf(false) }
    var previewResult by remember { mutableStateOf<Pair<String, AutomationResolution>?>(null) }
    var newPattern by remember { mutableStateOf("") }
    var showPresetPicker by remember { mutableStateOf(false) }
    val recentlyApplied by runtime.recentlyApplied.collectAsState()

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
                if (ok) onUpdateSettings { it.copy(lastBackupAt = System.currentTimeMillis()) }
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

    // Rule-only export/import (small JSON with just the custom rules).
    val rulesExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val json = RuleTransfer.export(prefs.settings.value.rules)
                        val stream = context.contentResolver.openOutputStream(uri)
                            ?: error("Couldn't open the destination")
                        stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    }.isSuccess
                }
                onMessage(if (ok) "Rules exported" else "Couldn't write the rules file")
            }
        }
    }
    val rulesImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = context.contentResolver.openInputStream(uri)?.use { input ->
                            String(input.readBytes().take(2 * 1024 * 1024).toByteArray(), Charsets.UTF_8)
                        } ?: throw IllegalArgumentException("Couldn't read the rules file")
                        RuleTransfer.import(text)
                    }
                }
                result.fold(
                    onSuccess = { imported ->
                        onUpdateSettings { s -> s.copy(rules = RuleTransfer.merge(s.rules, imported)) }
                        onMessage("Imported ${imported.size} ${if (imported.size == 1) "rule" else "rules"}")
                    },
                    onFailure = { e -> onMessage(e.message?.takeIf { m -> m.isNotBlank() } ?: "Couldn't import those rules") },
                )
            }
        }
    }

    val previewLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val meta = withContext(Dispatchers.IO) {
                    runCatching { DocumentLoader.queryMeta(context, uri) }.getOrNull()
                }
                val name = meta?.name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "Selected file"
                val format = Formats.resolve(name, meta?.mime)
                val cal = Calendar.getInstance()
                val resolution = AutomationEngine.resolve(
                    settings,
                    AutomationContext(
                        formatGroup = format.group,
                        fileName = name,
                        uri = uri.toString(),
                        sizeBytes = meta?.size ?: -1L,
                        hour = cal.get(Calendar.HOUR_OF_DAY),
                        dayOfWeek = cal.get(Calendar.DAY_OF_WEEK),
                        battery = battery,
                        incognito = settings.incognito,
                        firstOpen = true,
                    ),
                )
                previewResult = name to resolution
            }
        }
    }

    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            onUpdateSettings { it.copy(backupFolderUri = uri.toString()) }
            onMessage("Backup folder saved")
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
                        text = "InkDark adapts to the format, the clock, the battery and where you stopped reading — no accounts, no sync, no telemetry. Every rule is evaluated locally; network access is only for signed updates.",
                        color = InkColors.Text,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                }

                // ---------- Preview ----------
                SectionLabel("Preview · before opening")
                InkCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Choose a file to see which custom rules, night schedule, reading-flow and battery layers will apply right now. Nothing is saved or opened.",
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                    OutlineButton(
                        text = "Preview a file",
                        icon = Icons.Rounded.Preview,
                        accent = InkColors.Teal,
                        onClick = {
                            lockManager.beginExternalFlow()
                            runCatching { previewLauncher.launch(arrayOf("*/*")) }
                                .onFailure { onMessage("No file picker available on this device") }
                        },
                    )
                    Text(
                        text = "Tip: tap the preview icon on any library card to preview that file before opening.",
                        color = InkColors.Faint,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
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

                // ---------- Custom When -> Then rules ----------
                SectionLabel("Custom rules · When → Then")
                InkCard(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (settings.rules.isEmpty()) {
                        Text(
                            text = "No custom rules yet. Build rules such as “Markdown files in the evening → night filter 40%” or “files named *report* → PDF text view”. Later matching rules win, and each rule can be switched off without deleting it.",
                            color = InkColors.Muted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    } else {
                        settings.rules.forEachIndexed { index, rule ->
                            RuleRow(
                                rule = rule,
                                index = index,
                                lastIndex = settings.rules.lastIndex,
                                onToggle = { enabled ->
                                    onUpdateSettings { s ->
                                        s.copy(rules = s.rules.map { if (it.id == rule.id) it.copy(enabled = enabled) else it })
                                    }
                                },
                                onMoveUp = {
                                    if (index > 0) onUpdateSettings { s ->
                                        val list = s.rules.toMutableList()
                                        val prev = list[index - 1]
                                        list[index - 1] = list[index]
                                        list[index] = prev
                                        s.copy(rules = list)
                                    }
                                },
                                onMoveDown = {
                                    if (index < settings.rules.lastIndex) onUpdateSettings { s ->
                                        val list = s.rules.toMutableList()
                                        val next = list[index + 1]
                                        list[index + 1] = list[index]
                                        list[index] = next
                                        s.copy(rules = list)
                                    }
                                },
                                onEdit = {
                                    editingRule = rule
                                    editingIsNew = false
                                },
                                onDelete = {
                                    onUpdateSettings { s -> s.copy(rules = s.rules.filterNot { it.id == rule.id }) }
                                    onMessage("Rule deleted")
                                },
                            )
                            if (index != settings.rules.lastIndex) {
                                Box(Modifier.fillMaxWidth().height(1.dp).background(InkColors.StrokeSoft))
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            GradientButton(
                                text = "Add rule",
                                icon = Icons.Rounded.Add,
                                onClick = {
                                    editingRule = AutomationRule(id = UUID.randomUUID().toString())
                                    editingIsNew = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            OutlineButton(
                                text = "Reset rules",
                                icon = Icons.Rounded.RestartAlt,
                                enabled = settings.rules.isNotEmpty(),
                                onClick = {
                                    onUpdateSettings { it.copy(rules = emptyList()) }
                                    onMessage("Custom rules reset")
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            OutlineButton(
                                text = "Templates",
                                icon = Icons.Rounded.Category,
                                onClick = { showPresetPicker = true },
                                accent = InkColors.Teal,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            OutlineButton(
                                text = "Export rules",
                                icon = Icons.Rounded.UploadFile,
                                enabled = settings.rules.isNotEmpty(),
                                onClick = {
                                    lockManager.beginExternalFlow()
                                    runCatching { rulesExportLauncher.launch("inkdark-rules.json") }
                                        .onFailure { onMessage("No file picker available on this device") }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            OutlineButton(
                                text = "Import rules",
                                icon = Icons.Rounded.Restore,
                                onClick = {
                                    lockManager.beginExternalFlow()
                                    runCatching { rulesImportLauncher.launch(arrayOf("*/*")) }
                                        .onFailure { onMessage("No file picker available on this device") }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // ---------- Rule health, conflicts and recently applied ----------
                SectionLabel("Rule health · conflicts · recently applied")
                InkCard(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val cal = Calendar.getInstance()
                    val analysis = RuleDiagnostics.analyze(
                        settings.rules,
                        AutomationContext(
                            hour = cal.get(Calendar.HOUR_OF_DAY),
                            dayOfWeek = cal.get(Calendar.DAY_OF_WEEK),
                            battery = battery,
                            incognito = settings.incognito,
                        ),
                    )
                    if (settings.rules.isEmpty()) {
                        Text(
                            text = "Add a rule (or a template) and this panel shows conflicts and which rules match right now.",
                            color = InkColors.Muted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    } else {
                        if (analysis.conflicts.isEmpty()) {
                            Text(
                                text = "No conflicts — every enabled rule sets a different field.",
                                color = InkColors.Teal,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                        } else {
                            Text("Conflicts", color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            analysis.conflicts.forEach { conflict ->
                                Text(
                                    text = "“${conflict.field}” is set by ${conflict.ruleNames.joinToString(" and ")} — the later rule in the list wins.",
                                    color = InkColors.Ember,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                )
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(InkColors.StrokeSoft))
                        Text("Matches right now", color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        analysis.traces.forEach { trace ->
                            val mark = when {
                                !trace.enabled -> "off"
                                trace.matched -> "yes"
                                else -> "no"
                            }
                            val tint = when (mark) {
                                "yes" -> InkColors.Teal
                                "off" -> InkColors.Faint
                                else -> InkColors.Muted
                            }
                            Text(
                                text = "$mark · ${trace.ruleName}${if (trace.matched) " → ${trace.sets}" else ""}",
                                color = tint,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                        }
                    }
                    if (recentlyApplied.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(InkColors.StrokeSoft))
                        Text("Recently applied (this session)", color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        recentlyApplied.forEach { record ->
                            Text(
                                text = "• ${record.ruleName} → ${record.fileName} · ${relativeTime(record.at)}",
                                color = InkColors.Muted,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                        }
                    }
                }

                // ---------- Auto-night ----------
                SectionLabel("Auto-night")
                InkCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SwitchRow(
                        title = "Auto-night schedule",
                        subtitle = if (settings.autoNight) {
                            "Night hours apply a live overlay; morning restores each file's own saved look"
                        } else {
                            "Choose night page/app themes and warm light during your night hours"
                        },
                        checked = settings.autoNight,
                        onChange = { value -> onUpdateSettings { it.copy(autoNight = value) } },
                    )
                    if (settings.autoNight) {
                        HourStepperRow(
                            label = "Night starts",
                            hour = settings.nightStartHour,
                            onChange = { h -> onUpdateSettings { it.copy(nightStartHour = h) } },
                        )
                        HourStepperRow(
                            label = "Night ends",
                            hour = settings.nightEndHour,
                            onChange = { h -> onUpdateSettings { it.copy(nightEndHour = h) } },
                        )
                        SwitchRow(
                            title = "Separate weekend schedule",
                            subtitle = if (settings.nightWeekendSeparate) {
                                "Fri/Sat late nights use ${hourLabel(settings.nightWeekendStartHour)} → ${hourLabel(settings.nightWeekendEndHour)}"
                            } else {
                                "Use the same hours every day"
                            },
                            checked = settings.nightWeekendSeparate,
                            onChange = { value -> onUpdateSettings { it.copy(nightWeekendSeparate = value) } },
                        )
                        if (settings.nightWeekendSeparate) {
                            HourStepperRow(
                                label = "Weekend night starts",
                                hour = settings.nightWeekendStartHour,
                                onChange = { h -> onUpdateSettings { it.copy(nightWeekendStartHour = h) } },
                            )
                            HourStepperRow(
                                label = "Weekend night ends",
                                hour = settings.nightWeekendEndHour,
                                onChange = { h -> onUpdateSettings { it.copy(nightWeekendEndHour = h) } },
                            )
                        }
                        Text("Night page theme", color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        HorizontalChipRow {
                            PillChip(
                                label = "Keep file theme",
                                selected = settings.nightPageTheme.isEmpty(),
                                onClick = { onUpdateSettings { it.copy(nightPageTheme = "") } },
                                accent = InkColors.Ember,
                            )
                            for ((id, label) in RULE_THEME_OPTIONS) {
                                PillChip(
                                    label = label,
                                    selected = settings.nightPageTheme == id,
                                    onClick = { onUpdateSettings { it.copy(nightPageTheme = id) } },
                                    accent = InkColors.Ember,
                                )
                            }
                        }
                        Text("Night app theme", color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        HorizontalChipRow {
                            PillChip(
                                label = "Keep current",
                                selected = settings.nightAppTheme.isEmpty(),
                                onClick = { onUpdateSettings { it.copy(nightAppTheme = "") } },
                                accent = InkColors.Teal,
                            )
                            for (theme in AppTheme.entries) {
                                PillChip(
                                    label = theme.label,
                                    selected = settings.nightAppTheme == theme.name,
                                    onClick = { onUpdateSettings { it.copy(nightAppTheme = theme.name) } },
                                    accent = InkColors.Teal,
                                )
                            }
                        }
                        SliderRow(
                            label = "Night filter strength",
                            value = settings.nightFilterPercent.toFloat(),
                            range = 0f..100f,
                            steps = 9,
                            onValueChange = { v -> onUpdateSettings { it.copy(nightFilterPercent = v.roundToInt().coerceIn(0, 100)) } },
                            valueText = "${settings.nightFilterPercent}%",
                            accent = InkColors.Ember,
                        )
                        SliderRow(
                            label = "Night extra dim",
                            value = settings.nightExtraDim.toFloat(),
                            range = 0f..100f,
                            steps = 9,
                            onValueChange = { v -> onUpdateSettings { it.copy(nightExtraDim = v.roundToInt().coerceIn(0, 100)) } },
                            valueText = "${settings.nightExtraDim}%",
                            accent = InkColors.Ember,
                        )
                    }
                }

                // ---------- Battery-aware reading ----------
                SectionLabel("Battery-aware reading")
                InkCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SwitchRow(
                        title = "Battery-aware reading",
                        subtitle = if (battery.percent != null) {
                            "Now ${battery.percent}%${if (battery.charging) " · charging" else ""}. Low battery dims the page, switches chrome to AMOLED and pauses auto-scroll; charging keeps the screen on; unplugging restores defaults."
                        } else {
                            "Low battery dims the page, switches chrome to AMOLED and pauses auto-scroll; charging keeps the screen on."
                        },
                        checked = settings.batteryAware,
                        onChange = { value -> onUpdateSettings { it.copy(batteryAware = value) } },
                    )
                    if (settings.batteryAware) {
                        SliderRow(
                            label = "Low-battery threshold",
                            value = settings.batteryLowPercent.toFloat(),
                            range = 5f..50f,
                            steps = 8,
                            onValueChange = { v ->
                                onUpdateSettings { it.copy(batteryLowPercent = (v / 5f).roundToInt().coerceIn(1, 10) * 5) }
                            },
                            valueText = "${settings.batteryLowPercent}% or lower",
                            accent = InkColors.Ember,
                        )
                        SliderRow(
                            label = "Low-battery extra dim",
                            value = settings.batteryLowDim.toFloat(),
                            range = 0f..80f,
                            steps = 7,
                            onValueChange = { v ->
                                onUpdateSettings { it.copy(batteryLowDim = (v / 10f).roundToInt().coerceIn(0, 8) * 10) }
                            },
                            valueText = "${settings.batteryLowDim}%",
                            accent = InkColors.Ember,
                        )
                    }
                }

                // ---------- Reading flow ----------
                SectionLabel("Reading flow")
                InkCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SwitchRow(
                        title = "Auto focus mode",
                        subtitle = "Hide the chrome when a long file opens",
                        checked = settings.autoFocusMode,
                        onChange = { value -> onUpdateSettings { it.copy(autoFocusMode = value) } },
                    )
                    SwitchRow(
                        title = "Keep screen on for long reads",
                        subtitle = "Prevents the display from sleeping while a long file is open",
                        checked = settings.autoKeepScreenOn,
                        onChange = { value -> onUpdateSettings { it.copy(autoKeepScreenOn = value) } },
                    )
                    SwitchRow(
                        title = "Auto-scroll long files",
                        subtitle = "Starts scrolling at your default speed when a long file opens",
                        checked = settings.autoScrollOnOpen,
                        onChange = { value -> onUpdateSettings { it.copy(autoScrollOnOpen = value) } },
                    )
                    NumberStepperRow(
                        label = "Long-file threshold",
                        value = settings.longBookMinKb,
                        min = 0,
                        max = 100_000,
                        step = 50,
                        valueText = if (settings.longBookMinKb == 0) "Every file" else "${settings.longBookMinKb} KB+",
                        onChange = { v -> onUpdateSettings { it.copy(longBookMinKb = v.coerceIn(0, 100_000)) } },
                    )
                    SwitchRow(
                        title = "Auto-bookmark on close",
                        subtitle = "Adds a bookmark where you stopped (skipped if a bookmark already sits there)",
                        checked = settings.autoBookmarkOnClose,
                        onChange = { value -> onUpdateSettings { it.copy(autoBookmarkOnClose = value) } },
                    )
                    SwitchRow(
                        title = "Auto read-aloud for EPUB",
                        subtitle = "Starts text-to-speech when an EPUB finishes opening",
                        checked = settings.autoTtsEpub,
                        onChange = { value -> onUpdateSettings { it.copy(autoTtsEpub = value) } },
                    )
                    if (settings.autoTtsEpub) {
                        SliderRow(
                            label = "EPUB sleep timer",
                            value = settings.autoTtsEpubSleepMinutes.toFloat(),
                            range = 0f..120f,
                            steps = 11,
                            onValueChange = { v ->
                                onUpdateSettings { it.copy(autoTtsEpubSleepMinutes = (v / 10f).roundToInt().coerceIn(0, 12) * 10) }
                            },
                            valueText = if (settings.autoTtsEpubSleepMinutes == 0) "Off" else "${settings.autoTtsEpubSleepMinutes} min",
                            accent = InkColors.Teal,
                        )
                    }
                    Text(
                        text = "Uses the file's size to judge “long”; 0 KB means every file qualifies. Read-aloud uses the system TTS engine offline.",
                        color = InkColors.Faint,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }

                // ---------- Privacy schedules ----------
                SectionLabel("Privacy schedules")
                InkCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SwitchRow(
                        title = "Auto-lock schedule",
                        subtitle = if (!lockEnabled) {
                            "Set up app lock in Security first — the schedule stays saved and activates once a PIN exists"
                        } else {
                            "Require unlock during these hours (once per window; your PIN is never stored in backups)"
                        },
                        checked = settings.lockScheduleEnabled,
                        onChange = { value -> onUpdateSettings { it.copy(lockScheduleEnabled = value) } },
                    )
                    if (settings.lockScheduleEnabled) {
                        HourStepperRow(
                            label = "Lock starts",
                            hour = settings.lockStartHour,
                            onChange = { h -> onUpdateSettings { it.copy(lockStartHour = h) } },
                        )
                        HourStepperRow(
                            label = "Lock ends",
                            hour = settings.lockEndHour,
                            onChange = { h -> onUpdateSettings { it.copy(lockEndHour = h) } },
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(InkColors.StrokeSoft))
                    SwitchRow(
                        title = "Clear clipboard when the screen turns off",
                        subtitle = "Wipes whatever InkDark copied as soon as the display sleeps",
                        checked = settings.clearClipboardOnScreenOff,
                        onChange = { value -> onUpdateSettings { it.copy(clearClipboardOnScreenOff = value) } },
                    )
                    Box(Modifier.fillMaxWidth().height(1.dp).background(InkColors.StrokeSoft))
                    Text("Always incognito for formats", color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    HorizontalChipRow {
                        for (group in FormatGroup.entries) {
                            val selected = settings.incognitoFormats.any { it.equals(group.name, ignoreCase = true) }
                            PillChip(
                                label = group.label,
                                selected = selected,
                                onClick = {
                                    onUpdateSettings { s ->
                                        val next = if (selected) {
                                            s.incognitoFormats.filterNot { it.equals(group.name, ignoreCase = true) }
                                        } else {
                                            s.incognitoFormats + group.name
                                        }
                                        s.copy(incognitoFormats = next)
                                    }
                                },
                                accent = InkColors.Teal,
                            )
                        }
                    }
                    Text("Always incognito for names / paths", color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(
                        text = "InkDark doesn't store folders (files come from the system picker), so patterns match the file name or its URI/path. Use a substring like private, or a glob like *.secret or *report*.pdf.",
                        color = InkColors.Muted,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                    )
                    if (settings.incognitoPathPatterns.isNotEmpty()) {
                        HorizontalChipRow {
                            for (pattern in settings.incognitoPathPatterns) {
                                PillChip(
                                    label = "$pattern  ×",
                                    selected = true,
                                    onClick = {
                                        onUpdateSettings { s ->
                                            s.copy(incognitoPathPatterns = s.incognitoPathPatterns.filterNot { it == pattern })
                                        }
                                    },
                                    accent = InkColors.Teal,
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            TextInput(
                                value = newPattern,
                                onValueChange = { newPattern = it.take(80) },
                                placeholder = "e.g. private or *.secret",
                            )
                        }
                        OutlineButton(
                            text = "Add",
                            enabled = newPattern.isNotBlank(),
                            onClick = {
                                val pattern = newPattern.trim()
                                if (pattern.isNotEmpty()) {
                                    onUpdateSettings { s ->
                                        if (s.incognitoPathPatterns.any { it.equals(pattern, ignoreCase = true) }) s
                                        else s.copy(incognitoPathPatterns = (s.incognitoPathPatterns + pattern).take(40))
                                    }
                                    newPattern = ""
                                    onMessage("Incognito pattern added")
                                }
                            },
                        )
                    }
                }

                // ---------- Cleanup & backup hygiene ----------
                SectionLabel("Cleanup & backup hygiene")
                InkCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SwitchRow(
                        title = "Auto-trim old recents on launch",
                        subtitle = "Forgets files not opened recently; starred files stay",
                        checked = settings.autoTrimRecents,
                        onChange = { value -> onUpdateSettings { it.copy(autoTrimRecents = value) } },
                    )
                    if (settings.autoTrimRecents) {
                        NumberStepperRow(
                            label = "Keep recents for",
                            value = settings.recentsMaxAgeDays,
                            min = 1,
                            max = 3650,
                            step = 15,
                            valueText = "${settings.recentsMaxAgeDays} days",
                            onChange = { v -> onUpdateSettings { it.copy(recentsMaxAgeDays = v.coerceIn(1, 3650)) } },
                        )
                    }
                    SwitchRow(
                        title = "Auto-prune content index on launch",
                        subtitle = "Drops old search excerpts and keeps the index under your entry limit",
                        checked = settings.autoPruneIndex,
                        onChange = { value -> onUpdateSettings { it.copy(autoPruneIndex = value) } },
                    )
                    if (settings.autoPruneIndex) {
                        NumberStepperRow(
                            label = "Drop excerpts older than",
                            value = settings.indexMaxAgeDays,
                            min = 7,
                            max = 3650,
                            step = 7,
                            valueText = "${settings.indexMaxAgeDays} days",
                            onChange = { v -> onUpdateSettings { it.copy(indexMaxAgeDays = v.coerceIn(1, 3650)) } },
                        )
                        NumberStepperRow(
                            label = "Keep at most",
                            value = settings.indexMaxEntries,
                            min = 10,
                            max = 120,
                            step = 10,
                            valueText = "${settings.indexMaxEntries} excerpts",
                            onChange = { v -> onUpdateSettings { it.copy(indexMaxEntries = v.coerceIn(1, 120)) } },
                        )
                    }
                    OutlineButton(
                        text = "Run cleanup now",
                        icon = Icons.Rounded.CleaningServices,
                        accent = InkColors.Ember,
                        onClick = {
                            val current = prefs.settings.value
                            scope.launch {
                                val (removedRecents, removedSnippets) = withContext(Dispatchers.IO) {
                                    val r = runCatching { library.trimOlderThan(current.recentsMaxAgeDays) }.getOrDefault(0)
                                    val s = runCatching { contentIndex.prune(current.indexMaxAgeDays, current.indexMaxEntries) }.getOrDefault(0)
                                    r to s
                                }
                                onMessage("Cleanup removed $removedRecents recents and $removedSnippets index excerpts")
                            }
                        },
                    )
                    Box(Modifier.fillMaxWidth().height(1.dp).background(InkColors.StrokeSoft))
                    SwitchRow(
                        title = "Backup reminder",
                        subtitle = if (settings.lastBackupAt > 0) {
                            "Last backup ${relativeTime(settings.lastBackupAt)} · shown on Home when overdue"
                        } else {
                            "Show a reminder on Home when no backup has been made"
                        },
                        checked = settings.backupReminderEnabled,
                        onChange = { value -> onUpdateSettings { it.copy(backupReminderEnabled = value) } },
                    )
                    if (settings.backupReminderEnabled) {
                        NumberStepperRow(
                            label = "Remind every",
                            value = settings.backupReminderDays,
                            min = 1,
                            max = 90,
                            step = 1,
                            valueText = "${settings.backupReminderDays} ${if (settings.backupReminderDays == 1) "day" else "days"}",
                            onChange = { v -> onUpdateSettings { it.copy(backupReminderDays = v.coerceIn(1, 90)) } },
                        )
                    }
                    SwitchRow(
                        title = "Auto-export weekly to a folder",
                        subtitle = if (settings.backupFolderUri.isNotBlank()) {
                            "Writes an InkDark backup JSON into your chosen folder when 7 days have passed"
                        } else {
                            "Choose a folder below, then InkDark writes a local backup every week"
                        },
                        checked = settings.autoBackupWeekly,
                        onChange = { value -> onUpdateSettings { it.copy(autoBackupWeekly = value) } },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            OutlineButton(
                                text = if (settings.backupFolderUri.isBlank()) "Choose folder" else "Change folder",
                                icon = Icons.Rounded.FolderOpen,
                                onClick = {
                                    lockManager.beginExternalFlow()
                                    runCatching { folderLauncher.launch(null) }
                                        .onFailure { onMessage("No folder picker available on this device") }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            GradientButton(
                                text = "Back up now",
                                icon = Icons.Rounded.Backup,
                                enabled = settings.backupFolderUri.isNotBlank(),
                                onClick = {
                                    val current = prefs.settings.value
                                    scope.launch {
                                        val name = withContext(Dispatchers.IO) {
                                            AutoBackup.exportToFolder(context, current.backupFolderUri, current, library.entries.value)
                                        }
                                        if (name != null) {
                                            onUpdateSettings { it.copy(lastBackupAt = System.currentTimeMillis()) }
                                            onMessage("Backup saved: $name")
                                        } else {
                                            onMessage("Couldn't write to the chosen folder — pick it again")
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Text(
                        text = "Auto-backup writes only to the SAF folder you picked; InkDark asks for no storage permission and uploads nothing.",
                        color = InkColors.Faint,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }

                // ---------- Auto-resume ----------
                SectionLabel("Reading position")
                InkCard(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SwitchRow(
                        title = "Auto-resume progress",
                        subtitle = "Remember the exact line, block or tree item per file and jump back there when you return",
                        checked = settings.autoResume,
                        onChange = { value -> onUpdateSettings { it.copy(autoResume = value) } },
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
                        text = "Export your library list (names, formats, progress, bookmarks and per-file settings), every custom rule, schedule and global setting into one JSON file wherever you choose. Your PIN, biometric flag and files themselves are never included. Restore merges a backup without deleting anything already here.",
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
                                    val name = AutoBackup.backupFileName()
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

                // ---------- Danger zone ----------
                SectionLabel("Danger zone")
                InkCard(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Reset automation",
                        color = InkColors.Text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Turns off rules, auto-night, battery-aware reading, reading flow, privacy schedules and cleanup/backup automation. Appearance, reader defaults, app lock, update settings and your library stay untouched.",
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                    OutlineButton(
                        text = "Reset automation settings",
                        icon = Icons.Rounded.RestartAlt,
                        accent = InkColors.Ember,
                        onClick = { showResetAutomationConfirm = true },
                    )
                    Box(Modifier.fillMaxWidth().height(1.dp).background(InkColors.StrokeSoft))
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
                        text = "Clear library ($entriesCount)",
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

    // ---------- Rule editor ----------
    editingRule?.let { initial ->
        RuleEditorDialog(
            initial = initial,
            isNew = editingIsNew,
            onSave = { saved ->
                onUpdateSettings { s ->
                    val exists = s.rules.any { it.id == saved.id }
                    s.copy(rules = if (exists) s.rules.map { if (it.id == saved.id) saved else it } else s.rules + saved)
                }
                editingRule = null
                onMessage(if (editingIsNew) "Rule added" else "Rule updated")
            },
            onDismiss = { editingRule = null },
        )
    }

    // ---------- Rule template picker ----------
    if (showPresetPicker) {
        Dialog(onDismissRequest = { showPresetPicker = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .heightIn(max = 620.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(InkColors.Card)
                    .border(1.dp, InkColors.Stroke, RoundedCornerShape(24.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Rule templates", color = InkColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "One tap adds ready-made rules — edit them afterwards like any other rule.",
                    color = InkColors.Muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                RulePresets.presets.forEach { preset ->
                    InkCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val added = preset.build()
                            onUpdateSettings { s -> s.copy(rules = s.rules + added) }
                            showPresetPicker = false
                            onMessage("Added ${added.size} ${if (added.size == 1) "rule" else "rules"} from “${preset.title}”")
                        },
                    ) {
                        Text(preset.title, color = InkColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(preset.detail, color = InkColors.Muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                }
                OutlineButton(
                    text = "Close",
                    onClick = { showPresetPicker = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    // ---------- File preview dialog ----------
    previewResult?.let { (name, resolution) ->
        AutomationPreviewDialog(
            fileName = name,
            resolution = resolution,
            settings = settings,
            onDismiss = { previewResult = null },
        )
    }

    if (showResetAutomationConfirm) {
        ConfirmDialog(
            title = "Reset automation settings?",
            body = "Rules, auto-night, battery-aware reading, reading flow, privacy schedules and cleanup/backup automation return to defaults. Appearance, reader defaults, app lock, updates and library entries are kept.",
            confirmLabel = "Reset",
            confirmColor = InkColors.Ember,
            onDismiss = { showResetAutomationConfirm = false },
            onConfirm = {
                onUpdateSettings { it.resetAutomation() }
                showResetAutomationConfirm = false
                onMessage("Automation settings reset")
            },
        )
    }

    if (showClearConfirm) {
        ConfirmDialog(
            title = "Clear library history?",
            body = "This forgets every recent file, reading position, bookmark and per-file setting in InkDark. Files on your device are not deleted. Settings and app lock stay as they are.",
            confirmLabel = "Clear",
            confirmColor = InkColors.Danger,
            onDismiss = { showClearConfirm = false },
            onConfirm = {
                library.clearRecents()
                contentIndex.clear()
                showClearConfirm = false
                onMessage("Library history and content index cleared")
            },
        )
    }
}

/** Shared preview dialog used from Automation and Home library cards. */
@Composable
fun AutomationPreviewDialog(
    fileName: String,
    resolution: AutomationResolution,
    settings: AppSettings,
    onDismiss: () -> Unit,
) {
    val o = resolution.overrides
    val changes = buildList {
        o.pageTheme?.let { add("Page theme → ${pageThemeName(it)}") }
        o.appTheme?.let { add("App chrome → ${it.label}") }
        o.nightFilter?.let { add("Night filter → $it%") }
        o.extraDim?.let { add("Extra dim → $it%") }
        o.font?.let { add("Font → ${it.label}") }
        o.fontSize?.let { add("Font size → ${it.toInt()} sp") }
        o.lineHeight?.let { add("Line height → ${String.format(Locale.US, "%.2f", it)}×") }
        o.wordWrap?.let { add("Word wrap → ${if (it) "on" else "off"}") }
        o.lineNumbers?.let { add("Line numbers → ${if (it) "on" else "off"}") }
        o.pdfMode?.let { add("PDF view → ${if (it == "text") "Text" else "Pages"}") }
        o.mdRendered?.let { add("Markdown → ${if (it) "Rendered" else "Raw source"}") }
        o.csvTable?.let { add("CSV → ${if (it) "Table" else "Raw source"}") }
        o.focusMode?.let { add("Focus mode → ${if (it) "on" else "off"}") }
        o.autoScroll?.let { add("Auto-scroll → ${if (it) "on" else "off"}") }
        o.autoScrollSpeed?.let { add("Auto-scroll speed → level $it") }
        o.ttsSleepMinutes?.let { add("TTS sleep timer → $it min") }
        o.keepScreenOn?.let { add("Keep screen on → ${if (it) "on" else "off"}") }
        if (resolution.forcedIncognito) add("Incognito forced → nothing will be saved")
        if (resolution.autoBookmarkOnClose) add("Bookmark added when you close the file")
        if (resolution.autoTtsEpub) {
            add("Read-aloud starts automatically · ${resolution.autoTtsEpubSleepMinutes} min sleep timer")
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .heightIn(max = 620.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(InkColors.Card)
                .border(1.dp, InkColors.Stroke, RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Preview,
                    contentDescription = null,
                    tint = InkColors.Teal,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Automation preview", color = InkColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Text(fileName, color = InkColors.InkBlueSoft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (resolution.reasons.isEmpty()) {
                Text(
                    text = "No rule, night schedule or battery layer matches right now. This file keeps its format profile and your saved choices.",
                    color = InkColors.Muted,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                )
            } else {
                Text("Why", color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                resolution.reasons.forEach { reason ->
                    Text("• $reason", color = InkColors.Muted, fontSize = 12.5.sp, lineHeight = 17.sp)
                }
            }
            if (changes.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(InkColors.StrokeSoft))
                Text("What this file will get", color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                changes.forEach { line ->
                    Text("• $line", color = InkColors.Text, fontSize = 12.5.sp, lineHeight = 17.sp)
                }
            }
            Text(
                text = "Auto-night runs ${hourLabel(settings.nightStartHour)} → ${hourLabel(settings.nightEndHour)}" +
                    if (settings.nightWeekendSeparate) " · weekends ${hourLabel(settings.nightWeekendStartHour)} → ${hourLabel(settings.nightWeekendEndHour)}" else "",
                color = InkColors.Faint,
                fontSize = 11.sp,
            )
            GradientButton(
                text = "Close",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    confirmColor: Color,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(InkColors.Card)
                .border(1.dp, InkColors.Stroke, RoundedCornerShape(24.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, color = InkColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(body, color = InkColors.Muted, fontSize = 13.sp, lineHeight = 18.sp)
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
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 13.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text("Cancel", color = InkColors.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(confirmColor.copy(alpha = 0.16f))
                        .border(1.dp, confirmColor.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .clickable(onClick = onConfirm)
                        .padding(vertical = 13.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(confirmLabel, color = confirmColor, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun RuleRow(
    rule: AutomationRule,
    index: Int,
    lastIndex: Int,
    onToggle: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Switch(
            checked = rule.enabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = InkColors.OnAccent,
                checkedTrackColor = InkColors.InkBlue,
                checkedBorderColor = InkColors.InkBlue,
                uncheckedThumbColor = InkColors.Muted,
                uncheckedTrackColor = InkColors.CardHigh,
                uncheckedBorderColor = InkColors.Stroke,
            ),
        )
        Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(
                text = rule.displayName,
                color = if (rule.enabled) InkColors.Text else InkColors.Muted,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 16.sp,
            )
            Text(
                text = buildString {
                    append("Rule ${index + 1} · ")
                    if (rule.conditions.isNotEmpty()) {
                        append("${rule.conditions.size} ${if (rule.conditions.size == 1) "condition" else "conditions"} (${rule.conditionMatch.label.lowercase()})")
                    } else {
                        append(rule.trigger.label)
                    }
                    append(" → ${rule.action.label}")
                },
                color = InkColors.Faint,
                fontSize = 10.5.sp,
            )
        }
        MiniIconButton(Icons.Rounded.KeyboardArrowUp, "Move rule up", enabled = index > 0, onClick = onMoveUp)
        MiniIconButton(Icons.Rounded.KeyboardArrowDown, "Move rule down", enabled = index < lastIndex, onClick = onMoveDown)
        MiniIconButton(Icons.Rounded.Edit, "Edit rule", onClick = onEdit)
        MiniIconButton(Icons.Rounded.Delete, "Delete rule", tint = InkColors.Danger, onClick = onDelete)
    }
}

@Composable
private fun MiniIconButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    tint: Color = InkColors.Muted,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (enabled) tint else InkColors.Faint.copy(alpha = 0.35f),
            modifier = Modifier.size(17.dp),
        )
    }
}

@Composable
private fun RuleEditorDialog(
    initial: AutomationRule,
    isNew: Boolean,
    onSave: (AutomationRule) -> Unit,
    onDismiss: () -> Unit,
) {
    var rule by remember { mutableStateOf(initial) }
    var name by remember { mutableStateOf(initial.name) }
    var useMulti by remember { mutableStateOf(initial.conditions.isNotEmpty()) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .heightIn(max = 680.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(InkColors.Card)
                .border(1.dp, InkColors.Stroke, RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (isNew) "New automation rule" else "Edit rule",
                color = InkColors.Text,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Text("WHEN", color = InkColors.Faint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            HorizontalChipRow {
                PillChip(
                    label = "Single trigger",
                    selected = !useMulti,
                    onClick = { useMulti = false },
                    accent = InkColors.InkBlue,
                )
                PillChip(
                    label = "Multiple conditions",
                    selected = useMulti,
                    onClick = {
                        useMulti = true
                        if (rule.conditions.isEmpty()) {
                            rule = rule.copy(
                                conditions = listOf(
                                    RuleCondition(
                                        trigger = rule.trigger,
                                        formatGroup = rule.formatGroup,
                                        extension = rule.extension,
                                        pattern = rule.pattern,
                                        minSizeMb = rule.minSizeMb,
                                        maxSizeMb = rule.maxSizeMb,
                                        startHour = rule.startHour,
                                        endHour = rule.endHour,
                                        dayScope = rule.dayScope,
                                        batteryMode = rule.batteryMode,
                                        batteryPercent = rule.batteryPercent,
                                    ),
                                ),
                            )
                        }
                    },
                    accent = InkColors.InkBlue,
                )
            }
            if (useMulti) {
                HorizontalChipRow {
                    for (mode in ConditionMatch.entries) {
                        PillChip(
                            label = mode.label,
                            selected = rule.conditionMatch == mode,
                            onClick = { rule = rule.copy(conditionMatch = mode) },
                            accent = InkColors.Ember,
                        )
                    }
                }
                rule.conditions.forEachIndexed { idx, condition ->
                    InkCard(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Condition ${idx + 1} · ${condition.trigger.label}",
                                color = InkColors.Text,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            MiniIconButton(
                                icon = Icons.Rounded.Delete,
                                description = "Remove condition",
                                tint = InkColors.Danger,
                                enabled = rule.conditions.size > 1,
                                onClick = {
                                    rule = rule.copy(conditions = rule.conditions.filterIndexed { i, _ -> i != idx })
                                },
                            )
                        }
                        HorizontalChipRow {
                            for (trigger in RuleTrigger.entries) {
                                PillChip(
                                    label = trigger.label,
                                    selected = condition.trigger == trigger,
                                    onClick = {
                                        val updated = condition.copy(trigger = trigger)
                                        rule = rule.copy(
                                            conditions = rule.conditions.toMutableList().also { it[idx] = updated },
                                        )
                                    },
                                    accent = InkColors.InkBlue,
                                )
                            }
                        }
                        TriggerValueEditor(condition) { updated ->
                            rule = rule.copy(conditions = rule.conditions.toMutableList().also { it[idx] = updated })
                        }
                    }
                }
                OutlineButton(
                    text = "Add condition",
                    icon = Icons.Rounded.Add,
                    enabled = rule.conditions.size < 12,
                    onClick = { rule = rule.copy(conditions = rule.conditions + RuleCondition()) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (!useMulti) when (rule.trigger) {
                RuleTrigger.FORMAT -> {
                    Text("Format", color = InkColors.Muted, fontSize = 12.sp)
                    HorizontalChipRow {
                        for (group in FormatGroup.entries) {
                            PillChip(
                                label = group.label,
                                selected = rule.formatGroup.equals(group.name, ignoreCase = true),
                                onClick = { rule = rule.copy(formatGroup = group.name) },
                                accent = InkColors.InkBlue,
                            )
                        }
                    }
                }
                RuleTrigger.EXTENSION -> {
                    Text("Extensions (comma separated, e.g. pdf, epub, md)", color = InkColors.Muted, fontSize = 12.sp)
                    TextInput(value = rule.extension, onValueChange = { rule = rule.copy(extension = it.take(120)) }, placeholder = "pdf, epub")
                }
                RuleTrigger.FILENAME -> {
                    Text("Filename pattern — substring, or glob with * and ?", color = InkColors.Muted, fontSize = 12.sp)
                    TextInput(value = rule.pattern, onValueChange = { rule = rule.copy(pattern = it.take(160)) }, placeholder = "*report*.pdf")
                }
                RuleTrigger.FILE_SIZE -> {
                    Text("File size in MB (0 = no limit on that side)", color = InkColors.Muted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) {
                            NumberStepperRow(
                                label = "At least",
                                value = rule.minSizeMb,
                                min = 0,
                                max = 100_000,
                                step = 1,
                                valueText = if (rule.minSizeMb == 0) "Any" else "${rule.minSizeMb} MB",
                                onChange = { v -> rule = rule.copy(minSizeMb = v) },
                                compact = true,
                            )
                        }
                    }
                    NumberStepperRow(
                        label = "At most",
                        value = rule.maxSizeMb,
                        min = 0,
                        max = 100_000,
                        step = 1,
                        valueText = if (rule.maxSizeMb == 0) "Any" else "${rule.maxSizeMb} MB",
                        onChange = { v -> rule = rule.copy(maxSizeMb = v) },
                    )
                }
                RuleTrigger.TIME_WINDOW -> {
                    HourStepperRow(label = "From", hour = rule.startHour, onChange = { h -> rule = rule.copy(startHour = h) })
                    HourStepperRow(label = "To", hour = rule.endHour, onChange = { h -> rule = rule.copy(endHour = h) })
                    HorizontalChipRow {
                        for (scope in DayScope.entries) {
                            PillChip(
                                label = scope.label,
                                selected = rule.dayScope == scope,
                                onClick = { rule = rule.copy(dayScope = scope) },
                                accent = InkColors.Ember,
                            )
                        }
                    }
                }
                RuleTrigger.BATTERY -> {
                    HorizontalChipRow {
                        for (mode in BatteryMode.entries) {
                            PillChip(
                                label = mode.label,
                                selected = rule.batteryMode == mode,
                                onClick = { rule = rule.copy(batteryMode = mode) },
                                accent = InkColors.Ember,
                            )
                        }
                    }
                    if (rule.batteryMode == BatteryMode.LOW) {
                        SliderRow(
                            label = "Battery threshold",
                            value = rule.batteryPercent.coerceIn(0, 100).toFloat(),
                            range = 5f..50f,
                            steps = 8,
                            onValueChange = { v ->
                                rule = rule.copy(batteryPercent = (v / 5f).roundToInt().coerceIn(1, 10) * 5)
                            },
                            valueText = "${rule.batteryPercent}% or lower",
                            accent = InkColors.Ember,
                        )
                    }
                }
                RuleTrigger.INCOGNITO, RuleTrigger.FIRST_OPEN -> {
                    Text(
                        text = if (rule.trigger == RuleTrigger.INCOGNITO) {
                            "Matches when incognito is on (globally, per file, or forced by a privacy schedule)."
                        } else {
                            "Matches only the first time a file is opened (no library history for it yet)."
                        },
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }

            Box(Modifier.fillMaxWidth().height(1.dp).background(InkColors.StrokeSoft))
            Text("THEN", color = InkColors.Faint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            HorizontalChipRow {
                for (action in RuleAction.entries) {
                    PillChip(
                        label = action.label,
                        selected = rule.action == action,
                        onClick = { rule = normalizeRuleForAction(rule, action) },
                        accent = InkColors.Teal,
                    )
                }
            }
            when (rule.action) {
                RuleAction.PAGE_THEME -> {
                    ChoiceRow(
                        options = RULE_THEME_OPTIONS,
                        selected = rule.textValue,
                        onSelect = { rule = rule.copy(textValue = it) },
                        accent = InkColors.Ember,
                    )
                }
                RuleAction.APP_THEME -> {
                    ChoiceRow(
                        options = AppTheme.entries.map { it.name to it.label },
                        selected = rule.textValue,
                        onSelect = { rule = rule.copy(textValue = it) },
                        accent = InkColors.Teal,
                    )
                }
                RuleAction.FONT -> {
                    ChoiceRow(
                        options = ReaderFont.entries.map { it.name to it.label },
                        selected = rule.textValue,
                        onSelect = { rule = rule.copy(textValue = it) },
                        accent = InkColors.InkBlue,
                    )
                }
                RuleAction.PDF_MODE -> {
                    ChoiceRow(
                        options = listOf("pages" to "Pages", "text" to "Text"),
                        selected = rule.textValue,
                        onSelect = { rule = rule.copy(textValue = it) },
                        accent = InkColors.InkBlue,
                    )
                }
                RuleAction.NIGHT_FILTER, RuleAction.EXTRA_DIM -> {
                    SliderRow(
                        label = "Strength",
                        value = rule.numberValue.coerceIn(0, 100).toFloat(),
                        range = 0f..100f,
                        steps = 9,
                        onValueChange = { v -> rule = rule.copy(numberValue = (v / 5f).roundToInt().coerceIn(0, 20) * 5) },
                        valueText = "${rule.numberValue.coerceIn(0, 100)}%",
                        accent = InkColors.Ember,
                    )
                }
                RuleAction.FONT_SIZE -> {
                    SliderRow(
                        label = "Font size",
                        value = rule.numberValue.coerceIn(9, 40).toFloat(),
                        range = 9f..40f,
                        steps = 30,
                        onValueChange = { v -> rule = rule.copy(numberValue = v.roundToInt().coerceIn(9, 40)) },
                        valueText = "${rule.numberValue.coerceIn(9, 40)} sp",
                        accent = InkColors.InkBlue,
                    )
                }
                RuleAction.LINE_HEIGHT -> {
                    SliderRow(
                        label = "Line height",
                        value = rule.numberValue.coerceIn(100, 260).toFloat(),
                        range = 100f..260f,
                        steps = 15,
                        onValueChange = { v -> rule = rule.copy(numberValue = (v / 10f).roundToInt().coerceIn(10, 26) * 10) },
                        valueText = String.format(Locale.US, "%.2f×", rule.numberValue.coerceIn(100, 260) / 100f),
                        accent = InkColors.InkBlue,
                    )
                }
                RuleAction.AUTO_SCROLL_SPEED -> {
                    SliderRow(
                        label = "Auto-scroll speed",
                        value = rule.numberValue.coerceIn(1, 5).toFloat(),
                        range = 1f..5f,
                        steps = 3,
                        onValueChange = { v -> rule = rule.copy(numberValue = v.roundToInt().coerceIn(1, 5)) },
                        valueText = "Level ${rule.numberValue.coerceIn(1, 5)}",
                        accent = InkColors.Ember,
                    )
                }
                RuleAction.TTS_SLEEP_MINUTES -> {
                    SliderRow(
                        label = "Sleep timer",
                        value = rule.numberValue.coerceIn(0, 180).toFloat(),
                        range = 0f..120f,
                        steps = 11,
                        onValueChange = { v -> rule = rule.copy(numberValue = (v / 10f).roundToInt().coerceIn(0, 12) * 10) },
                        valueText = if (rule.numberValue <= 0) "Off" else "${rule.numberValue} min",
                        accent = InkColors.Teal,
                    )
                }
                RuleAction.WORD_WRAP,
                RuleAction.LINE_NUMBERS,
                RuleAction.MD_RENDERED,
                RuleAction.CSV_TABLE,
                RuleAction.FOCUS_MODE,
                RuleAction.AUTO_SCROLL,
                RuleAction.KEEP_SCREEN_ON -> {
                    ChoiceRow(
                        options = listOf("true" to "On", "false" to "Off"),
                        selected = rule.boolValue.toString(),
                        onSelect = { rule = rule.copy(boolValue = it == "true") },
                        accent = InkColors.InkBlue,
                    )
                }
            }

            Box(Modifier.fillMaxWidth().height(1.dp).background(InkColors.StrokeSoft))
            Text("SUMMARY · optional name", color = InkColors.Faint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            TextInput(value = name, onValueChange = { name = it.take(80) }, placeholder = AutomationEngine.ruleSummary(rule))
            Text(
                text = AutomationEngine.ruleSummary(rule),
                color = InkColors.Muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    OutlineButton(
                        text = "Cancel",
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    GradientButton(
                        text = if (isNew) "Add rule" else "Save rule",
                        onClick = {
                            onSave(
                                rule.copy(
                                    name = name.trim().take(80),
                                    conditions = if (useMulti) rule.conditions else emptyList(),
                                    conditionMatch = if (useMulti) rule.conditionMatch else ConditionMatch.ALL,
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** Value editors for one [RuleCondition] inside the multi-condition rule editor. */
@Composable
private fun TriggerValueEditor(condition: RuleCondition, onChange: (RuleCondition) -> Unit) {
    when (condition.trigger) {
        RuleTrigger.FORMAT -> {
            Text("Format", color = InkColors.Muted, fontSize = 12.sp)
            HorizontalChipRow {
                for (group in FormatGroup.entries) {
                    PillChip(
                        label = group.label,
                        selected = condition.formatGroup.equals(group.name, ignoreCase = true),
                        onClick = { onChange(condition.copy(formatGroup = group.name)) },
                        accent = InkColors.InkBlue,
                    )
                }
            }
        }
        RuleTrigger.EXTENSION -> {
            Text("Extensions (comma separated, e.g. pdf, epub, md)", color = InkColors.Muted, fontSize = 12.sp)
            TextInput(
                value = condition.extension,
                onValueChange = { onChange(condition.copy(extension = it.take(120))) },
                placeholder = "pdf, epub",
            )
        }
        RuleTrigger.FILENAME -> {
            Text("Filename pattern — substring, or glob with * and ?", color = InkColors.Muted, fontSize = 12.sp)
            TextInput(
                value = condition.pattern,
                onValueChange = { onChange(condition.copy(pattern = it.take(160))) },
                placeholder = "*report*.pdf",
            )
        }
        RuleTrigger.FILE_SIZE -> {
            Text("File size in MB (0 = no limit on that side)", color = InkColors.Muted, fontSize = 12.sp)
            NumberStepperRow(
                label = "At least",
                value = condition.minSizeMb,
                min = 0,
                max = 100_000,
                step = 1,
                valueText = if (condition.minSizeMb == 0) "Any" else "${condition.minSizeMb} MB",
                onChange = { v -> onChange(condition.copy(minSizeMb = v)) },
                compact = true,
            )
            NumberStepperRow(
                label = "At most",
                value = condition.maxSizeMb,
                min = 0,
                max = 100_000,
                step = 1,
                valueText = if (condition.maxSizeMb == 0) "Any" else "${condition.maxSizeMb} MB",
                onChange = { v -> onChange(condition.copy(maxSizeMb = v)) },
            )
        }
        RuleTrigger.TIME_WINDOW -> {
            HourStepperRow(label = "From", hour = condition.startHour, onChange = { h -> onChange(condition.copy(startHour = h)) })
            HourStepperRow(label = "To", hour = condition.endHour, onChange = { h -> onChange(condition.copy(endHour = h)) })
            HorizontalChipRow {
                for (scope in DayScope.entries) {
                    PillChip(
                        label = scope.label,
                        selected = condition.dayScope == scope,
                        onClick = { onChange(condition.copy(dayScope = scope)) },
                        accent = InkColors.Ember,
                    )
                }
            }
        }
        RuleTrigger.BATTERY -> {
            HorizontalChipRow {
                for (mode in BatteryMode.entries) {
                    PillChip(
                        label = mode.label,
                        selected = condition.batteryMode == mode,
                        onClick = { onChange(condition.copy(batteryMode = mode)) },
                        accent = InkColors.Ember,
                    )
                }
            }
            if (condition.batteryMode == BatteryMode.LOW) {
                SliderRow(
                    label = "Battery threshold",
                    value = condition.batteryPercent.coerceIn(0, 100).toFloat(),
                    range = 5f..50f,
                    steps = 8,
                    onValueChange = { v -> onChange(condition.copy(batteryPercent = (v / 5f).roundToInt().coerceIn(1, 10) * 5)) },
                    valueText = "${condition.batteryPercent}% or lower",
                    accent = InkColors.Ember,
                )
            }
        }
        RuleTrigger.INCOGNITO, RuleTrigger.FIRST_OPEN -> {
            Text(
                text = if (condition.trigger == RuleTrigger.INCOGNITO) {
                    "Matches when incognito is on (globally, per file, or forced by a privacy schedule)."
                } else {
                    "Matches only the first time a file is opened (no library history for it yet)."
                },
                color = InkColors.Muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
    }
}

private fun normalizeRuleForTrigger(rule: AutomationRule): AutomationRule = when (rule.trigger) {
    RuleTrigger.FORMAT -> rule.copy(formatGroup = rule.formatGroup.ifBlank { FormatGroup.TEXT.name })
    RuleTrigger.BATTERY -> rule.copy(batteryPercent = rule.batteryPercent.coerceIn(1, 100).let { if (it == 0) 20 else it })
    else -> rule
}

private fun normalizeRuleForAction(rule: AutomationRule, action: RuleAction): AutomationRule {
    val next = rule.copy(action = action)
    return when (action) {
        RuleAction.PAGE_THEME -> next.copy(textValue = rule.textValue.takeIf { it in RULE_THEME_OPTIONS.map { o -> o.first } } ?: "void")
        RuleAction.APP_THEME -> next.copy(textValue = rule.textValue.takeIf { AppTheme.entries.any { t -> t.name == it } } ?: AppTheme.DARK.name)
        RuleAction.FONT -> next.copy(textValue = rule.textValue.takeIf { ReaderFont.entries.any { f -> f.name == it } } ?: ReaderFont.SERIF.name)
        RuleAction.PDF_MODE -> next.copy(textValue = if (rule.textValue == "text") "text" else "pages")
        RuleAction.NIGHT_FILTER, RuleAction.EXTRA_DIM -> next.copy(numberValue = rule.numberValue.takeIf { it in 0..100 } ?: 40)
        RuleAction.FONT_SIZE -> next.copy(numberValue = rule.numberValue.takeIf { it in 9..40 } ?: 18)
        RuleAction.LINE_HEIGHT -> next.copy(numberValue = rule.numberValue.takeIf { it in 100..260 } ?: 150)
        RuleAction.AUTO_SCROLL_SPEED -> next.copy(numberValue = rule.numberValue.takeIf { it in 1..5 } ?: 3)
        RuleAction.TTS_SLEEP_MINUTES -> next.copy(numberValue = rule.numberValue.takeIf { it in 0..180 } ?: 30)
        RuleAction.WORD_WRAP,
        RuleAction.LINE_NUMBERS,
        RuleAction.MD_RENDERED,
        RuleAction.CSV_TABLE,
        RuleAction.FOCUS_MODE,
        RuleAction.AUTO_SCROLL,
        RuleAction.KEEP_SCREEN_ON -> next
    }
}

@Composable
private fun ChoiceRow(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    accent: Color,
) {
    HorizontalChipRow {
        for ((value, label) in options) {
            PillChip(
                label = label,
                selected = selected == value,
                onClick = { onSelect(value) },
                accent = accent,
            )
        }
    }
}

@Composable
private fun TextInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(color = InkColors.Text, fontSize = 14.sp),
        cursorBrush = SolidColor(InkColors.InkBlue),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(InkColors.Surface)
                    .border(1.dp, InkColors.Stroke, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, color = InkColors.Faint, fontSize = 14.sp)
                }
                inner()
            }
        },
    )
}

@Composable
private fun HourStepperRow(
    label: String,
    hour: Int,
    onChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(InkColors.Surface)
            .border(1.dp, InkColors.Stroke, RoundedCornerShape(14.dp))
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = InkColors.Text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        StepButton(Icons.Rounded.Remove, "Earlier", onClick = { onChange((hour + 23) % 24) })
        Text(
            text = hourLabel(hour),
            color = InkColors.InkBlueSoft,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
        StepButton(Icons.Rounded.Add, "Later", onClick = { onChange((hour + 1) % 24) })
    }
}

@Composable
private fun NumberStepperRow(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    step: Int,
    valueText: String,
    onChange: (Int) -> Unit,
    compact: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(InkColors.Surface)
            .border(1.dp, InkColors.Stroke, RoundedCornerShape(14.dp))
            .padding(start = if (compact) 10.dp else 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = InkColors.Text,
            fontSize = if (compact) 12.5.sp else 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        StepButton(Icons.Rounded.Remove, "Decrease", onClick = { onChange((value - step).coerceIn(min, max)) })
        Text(
            text = valueText,
            color = InkColors.InkBlueSoft,
            fontSize = if (compact) 12.sp else 13.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = if (compact) 5.dp else 8.dp).width(if (compact) 54.dp else 88.dp),
        )
        StepButton(Icons.Rounded.Add, "Increase", onClick = { onChange((value + step).coerceIn(min, max)) })
    }
}

@Composable
private fun StepButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(InkColors.Card)
            .border(1.dp, InkColors.Stroke, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = InkColors.InkBlueSoft,
            modifier = Modifier.size(17.dp),
        )
    }
}
