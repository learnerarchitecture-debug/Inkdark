package app.inkdark.reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.core.DocFormat
import app.inkdark.reader.core.FormatGroup
import app.inkdark.reader.core.PAGE_THEME_MATCH_APP
import app.inkdark.reader.core.ReaderFont
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.core.TextDecode
import app.inkdark.reader.ui.components.HorizontalChipRow
import app.inkdark.reader.ui.components.InkCard
import app.inkdark.reader.ui.components.OutlineButton
import app.inkdark.reader.ui.components.PillChip
import app.inkdark.reader.ui.components.SectionLabel
import app.inkdark.reader.ui.components.SliderRow
import app.inkdark.reader.ui.components.SwitchRow
import app.inkdark.reader.ui.components.ThemeSwatches
import app.inkdark.reader.ui.theme.ChromePalette
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.PageThemes
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ReaderSettingsContent(
    prefs: ReaderPrefs,
    format: DocFormat,
    appChrome: ChromePalette,
    detectedEncoding: String?,
    savedNote: String,
    onUpdate: (ReaderPrefs) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    pdfTextLayer: Boolean = true,
    pdfRenderAvailable: Boolean = true,
    onImportFont: () -> Unit = {},
    onRemoveFont: () -> Unit = {},
    customFontName: String? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 4.dp)) {
            Text("Reading settings", color = InkColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(savedNote, color = InkColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }

        // ---------- Page ----------
        SectionLabel("Page")
        InkCard(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ThemeSwatches(
                selectedId = prefs.pageTheme,
                onSelect = { onUpdate(prefs.copy(pageTheme = it)) },
            )
            HorizontalChipRow {
                PillChip(
                    label = "Match app theme",
                    selected = prefs.pageTheme == PAGE_THEME_MATCH_APP,
                    onClick = { onUpdate(prefs.copy(pageTheme = PAGE_THEME_MATCH_APP)) },
                )
                PillChip(
                    label = "Custom colours",
                    selected = prefs.pageTheme == "custom",
                    onClick = { onUpdate(prefs.copy(pageTheme = "custom")) },
                )
            }
            if (prefs.pageTheme == PAGE_THEME_MATCH_APP) {
                Text(
                    text = "Following the app theme — currently ${PageThemes.forChrome(appChrome).label}. Pick a swatch to use a fixed page theme.",
                    color = InkColors.Muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )
            }
            if (prefs.pageTheme == "custom") {
                ColorField("Background", prefs.customBackground) { onUpdate(prefs.copy(customBackground = it)) }
                ColorField("Text", prefs.customText) { onUpdate(prefs.copy(customText = it)) }
                ColorField("Accent", prefs.customAccent) { onUpdate(prefs.copy(customAccent = it)) }
                Text(
                    text = "Use #RGB or #RRGGBB. Missing colours fall back to readable Paper/Void tones.",
                    color = InkColors.Muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )
            }
            SliderRow(
                label = "Night filter · warm tint",
                value = prefs.nightFilter.toFloat(),
                range = 0f..100f,
                onValueChange = { onUpdate(prefs.copy(nightFilter = it.roundToInt())) },
                valueText = "${prefs.nightFilter}%",
                accent = InkColors.Ember,
            )
            SliderRow(
                label = "Extra dim",
                value = prefs.extraDim.toFloat(),
                range = 0f..100f,
                onValueChange = { onUpdate(prefs.copy(extraDim = it.roundToInt())) },
                valueText = "${prefs.extraDim}%",
                accent = InkColors.InkBlue,
            )
        }

        // ---------- Typography ----------
        SectionLabel("Typography")
        InkCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HorizontalChipRow {
                for (f in ReaderFont.entries) {
                    PillChip(
                        label = f.label,
                        selected = prefs.font == f,
                        onClick = { onUpdate(prefs.copy(font = f)) },
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(InkColors.Surface)
                    .border(1.dp, InkColors.Stroke, RoundedCornerShape(12.dp))
                    .clickable(onClick = onImportFont)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.FontDownload, contentDescription = null, tint = InkColors.InkBlueSoft, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(9.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = customFontName ?: "Import a font",
                        color = InkColors.Text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                    Text(
                        text = if (customFontName != null) "Used for reading type · tap to replace" else "TTF or OTF from the system picker · stays in InkDark's private folder",
                        color = InkColors.Muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
                if (customFontName != null) {
                    Text(
                        text = "Remove",
                        color = InkColors.Danger,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .clickable(onClick = onRemoveFont)
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
            SliderRow(
                label = "Font size",
                value = prefs.fontSize,
                range = 10f..34f,
                onValueChange = { onUpdate(prefs.copy(fontSize = it.coerceIn(10f, 34f))) },
                valueText = "${prefs.fontSize.roundToInt()} sp",
            )
            SliderRow(
                label = "Line height",
                value = prefs.lineHeight,
                range = 1.1f..2.4f,
                onValueChange = { onUpdate(prefs.copy(lineHeight = it.coerceIn(1.1f, 2.4f))) },
                valueText = String.format(Locale.US, "%.2f", prefs.lineHeight),
            )
            SliderRow(
                label = "Read-aloud speed",
                value = prefs.ttsSpeed,
                range = 0.5f..2.5f,
                onValueChange = { onUpdate(prefs.copy(ttsSpeed = it.coerceIn(0.5f, 2.5f))) },
                valueText = String.format(Locale.US, "%.2f×", prefs.ttsSpeed),
                accent = InkColors.Teal,
            )
        }

        // ---------- Layout ----------
        SectionLabel("Layout & motion")
        InkCard(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SwitchRow(
                title = "Word wrap",
                subtitle = "Off gives horizontal scrolling for long lines",
                checked = prefs.wordWrap,
                onChange = { onUpdate(prefs.copy(wordWrap = it)) },
            )
            SwitchRow(
                title = "Line numbers",
                subtitle = "Gutter with line numbers in text views",
                checked = prefs.lineNumbers,
                onChange = { onUpdate(prefs.copy(lineNumbers = it)) },
            )
            SwitchRow(
                title = "Focus ruler",
                subtitle = "Dims everything outside a reading band",
                checked = prefs.focusRuler,
                onChange = { onUpdate(prefs.copy(focusRuler = it)) },
            )
            SwitchRow(
                title = "Keep screen on",
                subtitle = "Stop the display from sleeping while this file is open",
                checked = prefs.keepScreenOn,
                onChange = { onUpdate(prefs.copy(keepScreenOn = it)) },
            )
            SwitchRow(
                title = "Volume keys turn pages",
                subtitle = "While InkDark is open, volume up/down scroll the document",
                checked = prefs.volumeKeysPaging,
                onChange = { onUpdate(prefs.copy(volumeKeysPaging = it)) },
            )
            SliderRow(
                label = "Side margins",
                value = prefs.contentMargin.toFloat(),
                range = 0f..48f,
                steps = 7,
                onValueChange = { onUpdate(prefs.copy(contentMargin = it.roundToInt().coerceIn(0, 48))) },
                valueText = "${prefs.contentMargin} dp",
            )
            Text(
                text = "EDGE TAP ZONES",
                color = InkColors.Muted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.1.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
            HorizontalChipRow {
                for (zone in listOf("off" to "Off", "scroll" to "Page left/right")) {
                    PillChip(
                        label = zone.second,
                        selected = prefs.tapZones == zone.first,
                        onClick = { onUpdate(prefs.copy(tapZones = zone.first)) },
                    )
                }
            }
            Text(
                text = "TOOLBAR SIDE",
                color = InkColors.Muted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.1.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
            HorizontalChipRow {
                for (hand in listOf("auto" to "Auto", "left" to "Left", "right" to "Right")) {
                    PillChip(
                        label = hand.second,
                        selected = prefs.handedness == hand.first,
                        onClick = { onUpdate(prefs.copy(handedness = hand.first)) },
                    )
                }
            }
            SliderRow(
                label = "Auto-scroll speed",
                value = prefs.autoScrollSpeed.toFloat(),
                range = 1f..5f,
                steps = 3,
                onValueChange = { onUpdate(prefs.copy(autoScrollSpeed = it.roundToInt().coerceIn(1, 5))) },
                valueText = "Level ${prefs.autoScrollSpeed}",
                modifier = Modifier.padding(top = 6.dp),
                accent = InkColors.Ember,
            )
        }

        // ---------- Format-specific view mode ----------
        val hasModeOptions = when (format.group) {
            FormatGroup.MARKDOWN, FormatGroup.HTML, FormatGroup.JSON, FormatGroup.XML, FormatGroup.CSV, FormatGroup.PDF, FormatGroup.WORD -> true
            else -> false
        }
        if (hasModeOptions) {
            SectionLabel("${format.label} view")
            InkCard(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalChipRow {
                    when (format.group) {
                        FormatGroup.MARKDOWN -> {
                            PillChip("Rendered", prefs.mdRendered, { onUpdate(prefs.copy(mdRendered = true)) })
                            PillChip("Source", !prefs.mdRendered, { onUpdate(prefs.copy(mdRendered = false)) })
                        }
                        FormatGroup.WORD -> {
                            // Only DOCX/ODT have a rendered view; DOC/RTF extract to text only, so
                            // offering a "Rendered" chip there would be a no-op.
                            val canRender = format.badge.uppercase() == "DOCX" || format.badge.uppercase() == "ODT"
                            if (canRender) {
                                PillChip("Rendered", prefs.officeRendered, { onUpdate(prefs.copy(officeRendered = true)) })
                            }
                            PillChip("Text", !prefs.officeRendered || !canRender, { onUpdate(prefs.copy(officeRendered = false)) })
                        }
                        FormatGroup.HTML -> {
                            PillChip("Reader", prefs.htmlMode == "reader", { onUpdate(prefs.copy(htmlMode = "reader")) })
                            PillChip("Original", prefs.htmlMode == "original", { onUpdate(prefs.copy(htmlMode = "original")) })
                            PillChip("Source", prefs.htmlMode == "source", { onUpdate(prefs.copy(htmlMode = "source")) })
                        }
                        FormatGroup.JSON -> {
                            PillChip("Tree", prefs.jsonTree, { onUpdate(prefs.copy(jsonTree = true)) })
                            PillChip("Raw", !prefs.jsonTree, { onUpdate(prefs.copy(jsonTree = false)) })
                        }
                        FormatGroup.XML -> {
                            PillChip("Tree", prefs.xmlTree, { onUpdate(prefs.copy(xmlTree = true)) })
                            PillChip("Raw", !prefs.xmlTree, { onUpdate(prefs.copy(xmlTree = false)) })
                        }
                        FormatGroup.CSV -> {
                            PillChip("Table", prefs.csvTable, { onUpdate(prefs.copy(csvTable = true)) })
                            PillChip("Raw", !prefs.csvTable, { onUpdate(prefs.copy(csvTable = false)) })
                        }
                        FormatGroup.PDF -> {
                            if (pdfRenderAvailable) {
                                PillChip("Pages", prefs.pdfMode == "pages" && prefs.pdfRendered, { onUpdate(prefs.copy(pdfRendered = true, pdfMode = "pages")) })
                                PillChip("Two-page", prefs.pdfMode == "two" && pdfTextLayer, { onUpdate(prefs.copy(pdfRendered = true, pdfMode = "two")) })
                            }
                            if (pdfTextLayer) {
                                PillChip(
                                    label = "Text",
                                    selected = prefs.pdfMode == "text" || !pdfRenderAvailable,
                                    onClick = { onUpdate(prefs.copy(pdfMode = "text")) },
                                )
                            }
                        }
                        else -> Unit
                    }
                }
                if (format.group == FormatGroup.PDF && prefs.pdfMode != "text" && pdfRenderAvailable) {
                    SliderRow(
                        label = "Page margins",
                        value = prefs.pdfMargin.toFloat(),
                        range = 0f..14f,
                        steps = 6,
                        onValueChange = { onUpdate(prefs.copy(pdfMargin = it.roundToInt().coerceIn(0, 14))) },
                        valueText = "${prefs.pdfMargin}%",
                    )
                }
                Text(
                    text = when (format.group) {
                        FormatGroup.MARKDOWN -> "Rendered builds headings, lists, tables and code blocks. Source shows the raw Markdown."
                        FormatGroup.WORD -> "Rendered shows the Word document as a formatted page — headings, lists, real tables and bold — in your reader theme (light or dark). Text shows the flattened extracted text, which keeps in-document search and read-aloud."
                        FormatGroup.HTML -> "Reader extracts the article into native blocks. Original renders offline in a locked-down viewer. Source highlights the raw HTML."
                        FormatGroup.JSON -> "Tree validates and lets you fold objects and arrays. Raw shows the original text."
                        FormatGroup.XML -> "Tree validates and folds elements. Raw shows the original text."
                        FormatGroup.PDF -> when {
                            !pdfTextLayer -> "Rendered draws the real PDF pages — text, images and layout — on-device, with pinch-to-zoom, pan and a page overview. This PDF has no text layer (scanned images), so the Text view isn't available."
                            !pdfRenderAvailable -> "Page rendering isn't available for this PDF on this device, so InkDark is showing its extracted text layer."
                            else -> "Rendered draws the real PDF pages — text, images and layout — on-device, with pinch-to-zoom, pan and a page overview. Press and hold a page, or tap Select text, to select, copy or share its text layer. Text shows the whole extracted text for search, selection and read-aloud."
                        }
                        else -> "Table auto-detects the delimiter and pins the header row. Raw shows the original text."
                    },
                    color = InkColors.Muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        }

        // ---------- Encoding (raw text files only) ----------
        if (format.isRawText) {
        SectionLabel("Text encoding")
        InkCard(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = if (detectedEncoding != null) "Detected: $detectedEncoding" else "Detected after the file loads",
                color = InkColors.Text,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            HorizontalChipRow {
                for (opt in TextDecode.encodingOptions) {
                    PillChip(
                        label = opt,
                        selected = prefs.encoding == opt,
                        onClick = { onUpdate(prefs.copy(encoding = opt)) },
                    )
                }
            }
            Text(
                text = "Auto tries the BOM, strict UTF-8, then Windows-1252. Override if characters look wrong.",
                color = InkColors.Muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
        }

        OutlineButton(
            text = "Reset this file's settings",
            icon = Icons.Rounded.RestartAlt,
            onClick = onReset,
            accent = InkColors.Muted,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun ColorField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(label, color = InkColors.Text, fontSize = 13.sp, modifier = Modifier.weight(0.34f))
        BasicTextField(
            value = value,
            onValueChange = { onChange(it.take(9)) },
            singleLine = true,
            textStyle = TextStyle(color = InkColors.Text, fontSize = 13.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
            cursorBrush = SolidColor(InkColors.InkBlue),
            modifier = Modifier
                .weight(0.66f)
                .clip(RoundedCornerShape(10.dp))
                .background(InkColors.Surface)
                .border(1.dp, InkColors.Stroke, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}
