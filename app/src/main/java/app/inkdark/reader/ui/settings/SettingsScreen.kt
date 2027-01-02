package app.inkdark.reader.ui.settings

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.core.AppSettings
import app.inkdark.reader.core.AppTheme
import app.inkdark.reader.core.PAGE_THEME_MATCH_APP
import app.inkdark.reader.core.ReaderFont
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.core.hourLabel
import app.inkdark.reader.security.ClipboardGuard
import app.inkdark.reader.ui.brand.InkAurora
import app.inkdark.reader.ui.components.HorizontalChipRow
import app.inkdark.reader.ui.components.InkCard
import app.inkdark.reader.ui.components.OutlineButton
import app.inkdark.reader.ui.components.PillChip
import app.inkdark.reader.ui.components.ScreenHeader
import app.inkdark.reader.ui.components.SectionLabel
import app.inkdark.reader.ui.components.SliderRow
import app.inkdark.reader.ui.components.SwitchRow
import app.inkdark.reader.ui.components.ThemeSwatches
import app.inkdark.reader.ui.theme.ChromePalette
import app.inkdark.reader.ui.theme.ChromePalettes
import app.inkdark.reader.ui.theme.InkColors
import java.util.Locale
import kotlin.math.roundToInt

private val CLIPBOARD_OPTIONS = listOf(0 to "Off", 15 to "15s", 30 to "30s", 60 to "1 min", 120 to "2 min")

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onMessage: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val defaults = settings.defaults
    val updateDefaults: (ReaderPrefs) -> Unit = { next ->
        onUpdate { it.copy(defaults = next) }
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
                title = "Settings",
                subtitle = "Defaults for newly opened files",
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
                // ---------- App theme ----------
                SectionLabel("App theme · chrome")
                InkCard(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (theme in AppTheme.entries) {
                            AppThemeOption(
                                theme = theme,
                                selected = settings.appTheme == theme,
                                onClick = { onUpdate { it.copy(appTheme = theme) } },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Text(
                        text = when (settings.appTheme) {
                            AppTheme.DARK -> "InkDark's deep navy chrome. Reading pages match it with Void by default."
                            AppTheme.BLACK -> "True-black AMOLED chrome for dark rooms. Reading pages match it with AMOLED."
                            AppTheme.LIGHT -> "Bright chrome with dark text and stronger daylight contrast. Reading pages match it with Paper."
                            AppTheme.SYSTEM -> "Follows this device's dark theme. Reading pages match it too (Void or Paper)."
                        },
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }

                // ---------- Default page look ----------
                SectionLabel("Default page · new files")
                InkCard(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HorizontalChipRow {
                        PillChip(
                            label = "Match app theme",
                            selected = defaults.pageTheme == PAGE_THEME_MATCH_APP,
                            onClick = { updateDefaults(defaults.copy(pageTheme = PAGE_THEME_MATCH_APP)) },
                        )
                    }
                    ThemeSwatches(
                        selectedId = defaults.pageTheme,
                        onSelect = { updateDefaults(defaults.copy(pageTheme = it)) },
                    )
                    Text(
                        text = if (defaults.pageTheme == PAGE_THEME_MATCH_APP) {
                            "Match app theme follows the app: Void with Dark, AMOLED with Black, Paper with Light, and the device setting with System. Existing files keep their own saved look — change a file's page theme from the Aa button inside the reader."
                        } else {
                            "New files start with this page theme. Existing files keep their own saved look — change a file's page theme from the Aa button inside the reader."
                        },
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }

                // ---------- Default typography ----------
                SectionLabel("Default typography")
                InkCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalChipRow {
                        for (f in ReaderFont.entries) {
                            PillChip(
                                label = f.label,
                                selected = defaults.font == f,
                                onClick = { updateDefaults(defaults.copy(font = f)) },
                            )
                        }
                    }
                    SliderRow(
                        label = "Font size",
                        value = defaults.fontSize,
                        range = 10f..32f,
                        onValueChange = { updateDefaults(defaults.copy(fontSize = it.coerceIn(10f, 32f))) },
                        valueText = "${defaults.fontSize.roundToInt()} sp",
                    )
                    SliderRow(
                        label = "Line height",
                        value = defaults.lineHeight,
                        range = 1.1f..2.2f,
                        onValueChange = { updateDefaults(defaults.copy(lineHeight = it.coerceIn(1.1f, 2.2f))) },
                        valueText = String.format(Locale.US, "%.2f", defaults.lineHeight),
                    )
                    SliderRow(
                        label = "Night filter",
                        value = defaults.nightFilter.toFloat(),
                        range = 0f..100f,
                        onValueChange = { updateDefaults(defaults.copy(nightFilter = it.roundToInt())) },
                        valueText = "${defaults.nightFilter}%",
                        accent = InkColors.Ember,
                    )
                    SliderRow(
                        label = "Extra dim",
                        value = defaults.extraDim.toFloat(),
                        range = 0f..100f,
                        onValueChange = { updateDefaults(defaults.copy(extraDim = it.roundToInt())) },
                        valueText = "${defaults.extraDim}%",
                    )
                }

                // ---------- Reading behaviour ----------
                SectionLabel("Reading behaviour")
                InkCard(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SwitchRow(
                        title = "Auto-resume",
                        subtitle = "Reopen a file at the exact position you left it",
                        checked = settings.autoResume,
                        onChange = { value -> onUpdate { it.copy(autoResume = value) } },
                    )
                    SwitchRow(
                        title = "Smart per-format profiles",
                        subtitle = "Logs, code, JSON, XML, CSV and Markdown each get tailored type, spacing and view mode on first open",
                        checked = settings.autoProfiles,
                        onChange = { value -> onUpdate { it.copy(autoProfiles = value) } },
                    )
                    SwitchRow(
                        title = "Keep screen on while reading",
                        subtitle = "New files default to keeping the display awake until you leave the reader",
                        checked = defaults.keepScreenOn,
                        onChange = { value ->
                            updateDefaults(defaults.copy(keepScreenOn = value))
                        },
                    )
                    SwitchRow(
                        title = "Regex search by default",
                        subtitle = "New in-document searches start in regular-expression mode (the .* button still toggles)",
                        checked = settings.defaultSearchRegex,
                        onChange = { value -> onUpdate { it.copy(defaultSearchRegex = value) } },
                    )
                }

                // ---------- Library index ----------
                SectionLabel("Library · content search")
                InkCard(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SwitchRow(
                        title = "Index opened files",
                        subtitle = "Keep a small local excerpt of each opened text document so the library can search inside files",
                        checked = settings.indexLibraryContents,
                        onChange = { value -> onUpdate { it.copy(indexLibraryContents = value) } },
                    )
                    SwitchRow(
                        title = "Hide content snippets",
                        subtitle = "Search still matches file contents, but results don't show quoted text in the library",
                        checked = settings.librarySnippetPrivacy,
                        onChange = { value -> onUpdate { it.copy(librarySnippetPrivacy = value) } },
                    )
                    Text(
                        text = "The index stays in InkDark's private app folder, is capped at about 120 files / 2.4 MB, and is never indexed while incognito is on.",
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                // ---------- Reading goals ----------
                SectionLabel("Reading goals")
                InkCard(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SwitchRow(
                        title = "Daily reading goal",
                        subtitle = "Show today's minutes and streak on the home screen",
                        checked = settings.goalsEnabled,
                        onChange = { value -> onUpdate { it.copy(goalsEnabled = value) } },
                    )
                    if (settings.goalsEnabled) {
                        SliderRow(
                            label = "Daily target",
                            value = settings.dailyReadingMinutes.toFloat(),
                            range = 5f..120f,
                            steps = 10,
                            onValueChange = { v -> onUpdate { it.copy(dailyReadingMinutes = v.roundToInt().coerceIn(1, 240)) } },
                            valueText = "${settings.dailyReadingMinutes} min",
                            accent = InkColors.Teal,
                        )
                    }
                }

                // ---------- Night schedule ----------
                SectionLabel("Automation · night schedule")
                InkCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SwitchRow(
                        title = "Auto-night schedule",
                        subtitle = "After dark, new files open with a warmer night filter (55% or your default, whichever is stronger)",
                        checked = settings.autoNight,
                        onChange = { value -> onUpdate { it.copy(autoNight = value) } },
                    )
                    if (settings.autoNight) {
                        HourStepper(
                            label = "Night starts",
                            hour = settings.nightStartHour,
                            onChange = { h -> onUpdate { it.copy(nightStartHour = h) } },
                        )
                        HourStepper(
                            label = "Night ends",
                            hour = settings.nightEndHour,
                            onChange = { h -> onUpdate { it.copy(nightEndHour = h) } },
                        )
                        Text(
                            text = "Uses this device's local clock only. No network time, no location.",
                            color = InkColors.Muted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }

                // ---------- Clipboard ----------
                SectionLabel("Privacy · clipboard")
                InkCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalChipRow {
                        for ((secs, label) in CLIPBOARD_OPTIONS) {
                            PillChip(
                                label = label,
                                selected = settings.clipboardClearSeconds == secs,
                                onClick = { onUpdate { it.copy(clipboardClearSeconds = secs) } },
                                accent = InkColors.Teal,
                            )
                        }
                    }
                    Text(
                        text = if (settings.clipboardClearSeconds == 0) {
                            "Copied text stays on the clipboard until something else replaces it."
                        } else {
                            "Text copied from the reader is cleared from the clipboard after ${if (settings.clipboardClearSeconds >= 60) "${settings.clipboardClearSeconds / 60} min" else "${settings.clipboardClearSeconds}s"}, unless you copied something else in the meantime."
                        },
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                    OutlineButton(
                        text = "Clear clipboard now",
                        icon = Icons.Rounded.ContentCut,
                        onClick = {
                            ClipboardGuard.clearNow(context)
                            onMessage("Clipboard cleared")
                        },
                        accent = InkColors.Teal,
                    )
                }

                OutlineButton(
                    text = "Reset all settings to defaults",
                    icon = Icons.Rounded.RestartAlt,
                    onClick = {
                        // Reset everything except the incognito flag — a reset should not silently
                        // turn off a privacy mode the user deliberately switched on.
                        onUpdate { current -> AppSettings().copy(incognito = current.incognito) }
                        onMessage(if (settings.incognito) "Settings reset (incognito kept on)" else "Settings reset to defaults")
                    },
                    accent = InkColors.Muted,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun AppThemeOption(
    theme: AppTheme,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val shape = RoundedCornerShape(12.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(shape)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) InkColors.InkBlue else InkColors.Stroke,
                    shape = shape,
                ),
        ) {
            if (theme == AppTheme.SYSTEM) {
                ThemePreviewPane(ChromePalettes.Light, Modifier.weight(1f))
                ThemePreviewPane(ChromePalettes.Dark, Modifier.weight(1f))
            } else {
                ThemePreviewPane(
                    palette = ChromePalettes.resolve(theme, systemDark = true),
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Text(
            text = theme.label,
            color = if (selected) InkColors.Text else InkColors.Muted,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            modifier = Modifier.padding(top = 5.dp),
        )
    }
}

@Composable
private fun ThemePreviewPane(
    palette: ChromePalette,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .background(palette.void),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 8.dp)
                .fillMaxWidth()
                .height(15.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(palette.card)
                .border(1.dp, palette.stroke, RoundedCornerShape(5.dp)),
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(5.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(palette.inkBlue),
        )
    }
}

@Composable
private fun HourStepper(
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
        StepButton(icon = Icons.Rounded.Remove, description = "Earlier", onClick = { onChange((hour + 23) % 24) })
        Text(
            text = hourLabel(hour),
            color = InkColors.InkBlueSoft,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
        StepButton(icon = Icons.Rounded.Add, description = "Later", onClick = { onChange((hour + 1) % 24) })
    }
}

@Composable
private fun StepButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(34.dp)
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
            modifier = Modifier.size(18.dp),
        )
    }
}
