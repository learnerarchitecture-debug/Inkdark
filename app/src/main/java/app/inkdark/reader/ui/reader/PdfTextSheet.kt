package app.inkdark.reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.ui.components.OutlineButton
import app.inkdark.reader.ui.components.PillChip
import app.inkdark.reader.ui.theme.InkColors

/**
 * Rendered PDF pages are bitmaps (Android's PdfRenderer exposes no text-selection geometry), so
 * this sheet exposes the extracted text layer of one page in a real [SelectionContainer]: users
 * can long-press a word, drag the handles, copy a selection with the system toolbar, or copy /
 * share the whole page. Pages can be flipped here without leaving the sheet.
 */
@Composable
internal fun PdfTextSheetContent(
    pageTexts: List<String>,
    initialPage: Int,
    pageCount: Int,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onOpenTextMode: (() -> Unit)? = null,
) {
    val totalPages = maxOf(pageCount, pageTexts.size, 1)
    var page by remember(initialPage, pageTexts, totalPages) {
        mutableIntStateOf(initialPage.coerceIn(0, totalPages - 1))
    }
    val rawText = pageTexts.getOrNull(page).orEmpty()
    val text = rawText.trim()
    val hasText = text.isNotEmpty()
    val scroll = rememberScrollState()

    LaunchedEffect(page) { scroll.scrollTo(0) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column {
            Text(
                text = "PDF text",
                color = InkColors.Text,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Page ${page + 1} of $totalPages · long-press a word, then drag the handles to select",
                color = InkColors.Muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PillChip(
                label = "Previous",
                selected = false,
                onClick = { if (page > 0) page-- },
                enabled = page > 0,
            )
            Text(
                text = "${page + 1} / $totalPages",
                color = InkColors.Muted,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            PillChip(
                label = "Next",
                selected = false,
                onClick = { if (page < totalPages - 1) page++ },
                enabled = page < totalPages - 1,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 340.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(InkColors.Card)
                .border(1.dp, InkColors.Stroke, RoundedCornerShape(14.dp))
                .verticalScroll(scroll)
                .padding(14.dp),
        ) {
            if (hasText) {
                SelectionContainer {
                    Text(
                        text = text,
                        color = InkColors.Text,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                Text(
                    text = if (page >= pageTexts.size && pageTexts.isNotEmpty()) {
                        "This page wasn't included in the extracted text layer."
                    } else {
                        "This page has no text layer (it may be a scanned image). InkDark doesn't do OCR, so there's no text to select here."
                    },
                    color = InkColors.Muted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlineButton(
                text = "Copy page",
                onClick = { if (hasText) onCopy(text) },
                enabled = hasText,
                modifier = Modifier.weight(1f),
            )
            OutlineButton(
                text = "Share",
                onClick = { if (hasText) onShare(text) },
                enabled = hasText,
                modifier = Modifier.weight(1f),
            )
        }
        if (onOpenTextMode != null) {
            OutlineButton(
                text = "Open full text view",
                onClick = onOpenTextMode,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "Text view shows the whole extracted text layer, so you can search, select across pages and use read-aloud.",
                color = InkColors.Muted,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )
        }
    }
}
