package app.inkdark.reader.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.core.DocFormat
import app.inkdark.reader.core.FormatGroup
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
import app.inkdark.reader.ui.theme.InkColors
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ReaderSettingsContent(
    prefs: ReaderPrefs,
    format: DocFormat,
    detectedEncoding: String?,
    savedNote: String,
    onUpdate: (ReaderPrefs) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    pdfTextLayer: Boolean = true,
    pdfRenderAvailable: Boolean = true,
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
            FormatGroup.MARKDOWN, FormatGroup.HTML, FormatGroup.JSON, FormatGroup.XML, FormatGroup.CSV, FormatGroup.PDF -> true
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
                                PillChip("Rendered", prefs.pdfRendered, { onUpdate(prefs.copy(pdfRendered = true)) })
                            }
                            if (pdfTextLayer) {
                                PillChip(
                                    label = "Text",
                                    selected = !prefs.pdfRendered || !pdfRenderAvailable,
                                    onClick = { onUpdate(prefs.copy(pdfRendered = false)) },
                                )
                            }
                        }
                        else -> Unit
                    }
                }
                Text(
                    text = when (format.group) {
                        FormatGroup.MARKDOWN -> "Rendered builds headings, lists, tables and code blocks. Source shows the raw Markdown."
                        FormatGroup.HTML -> "Reader extracts the article into native blocks. Original renders offline in a locked-down viewer. Source highlights the raw HTML."
                        FormatGroup.JSON -> "Tree validates and lets you fold objects and arrays. Raw shows the original text."
                        FormatGroup.XML -> "Tree validates and folds elements. Raw shows the original text."
                        FormatGroup.PDF -> when {
                            !pdfTextLayer -> "Rendered draws the real PDF pages — text, images and layout — on-device, with pinch-to-zoom, pan and a page overview. This PDF has no text layer (scanned images), so the Text view isn't available."
                            !pdfRenderAvailable -> "Page rendering isn't available for this PDF on this device, so InkDark is showing its extracted text layer."
                            else -> "Rendered draws the real PDF pages — text, images and layout — on-device, with pinch-to-zoom, pan and a page overview. Text shows the extracted text layer for search, copy and read-aloud."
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
