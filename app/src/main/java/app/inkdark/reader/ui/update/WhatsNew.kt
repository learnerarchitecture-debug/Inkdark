package app.inkdark.reader.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.inkdark.reader.engines.markdown.MdBlock
import app.inkdark.reader.engines.markdown.MdParser
import app.inkdark.reader.engines.markdown.inlineMarkdown
import app.inkdark.reader.engines.markdown.stripInlineMarkdown
import app.inkdark.reader.ui.components.GradientButton
import app.inkdark.reader.ui.components.OutlineButton
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.update.UpdatePhase

/**
 * The "What's New" pop-up shown on Home when a newer signed release is available. It renders the
 * release notes (main features and the security-patches section) and offers a single Download — or
 * Install once the verified package is ready. Dismissing records the version so the same release
 * doesn't nag on every launch, while a newer version shows it again.
 */
@Composable
fun WhatsNewDialog(
    version: String,
    notes: String,
    phase: UpdatePhase,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(InkColors.CardHigh)
                .border(1.dp, InkColors.Stroke, shape)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(InkColors.InkBlue.copy(alpha = 0.16f)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = InkColors.InkBlueSoft,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("What's New", color = InkColors.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "InkDark v$version · signed update",
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                ReleaseNotesView(notes)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlineButton(
                    text = "Later",
                    onClick = onDismiss,
                    accent = InkColors.Muted,
                    modifier = Modifier.weight(1f),
                )
                if (phase == UpdatePhase.READY) {
                    GradientButton(
                        text = "Install",
                        onClick = onInstall,
                        modifier = Modifier.weight(1.4f),
                    )
                } else {
                    GradientButton(
                        text = "Download",
                        onClick = onDownload,
                        modifier = Modifier.weight(1.4f),
                    )
                }
            }
        }
    }
}

/**
 * Minimal Markdown renderer for release notes: headings, paragraphs (with inline bold/italic),
 * bullet/numbered lists, code and rules. Kept deliberately small — it only needs to present the
 * curated "main features" and "security patches" sections clearly inside the pop-up.
 */
@Composable
fun ReleaseNotesView(notes: String, modifier: Modifier = Modifier) {
    val blocks = remember(notes) {
        runCatching { MdParser.parse(notes) }.getOrDefault(emptyList())
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if (blocks.isEmpty()) {
            Text(
                text = notes.ifBlank { "This update improves stability and privacy." },
                color = InkColors.Muted,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
            return@Column
        }
        for (block in blocks) {
            when (block) {
                is MdBlock.Heading -> {
                    val size = when (block.level) {
                        1 -> 17.sp; 2 -> 15.sp; else -> 13.5.sp
                    }
                    Text(
                        text = stripInlineMarkdown(block.text),
                        color = if (block.level <= 2) InkColors.InkBlueSoft else InkColors.Text,
                        fontSize = size,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = if (block.level <= 2) 4.dp else 2.dp),
                    )
                }
                is MdBlock.Paragraph -> Text(
                    text = inlineMarkdown(block.text, InkColors.Text, InkColors.InkBlueSoft, InkColors.Ember, InkColors.CardHigh),
                    color = InkColors.Text,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                is MdBlock.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    block.items.forEachIndexed { i, item ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = if (block.ordered) "${block.start + i}." else "•",
                                color = InkColors.InkBlueSoft,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.width(20.dp),
                            )
                            Text(
                                text = inlineMarkdown(item, InkColors.Text, InkColors.InkBlueSoft, InkColors.Ember, InkColors.CardHigh),
                                color = InkColors.Text,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                is MdBlock.CodeBlock -> Text(
                    text = block.code,
                    color = InkColors.Ember,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(InkColors.Surface)
                        .padding(10.dp),
                )
                is MdBlock.Quote -> Text(
                    text = stripInlineMarkdown(block.text),
                    color = InkColors.Muted,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                )
                is MdBlock.TaskList -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    block.items.forEach { (done, item) ->
                        Text(
                            text = (if (done) "✓ " else "○ ") + stripInlineMarkdown(item),
                            color = if (done) InkColors.Good else InkColors.Muted,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                    }
                }
                is MdBlock.Table -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val all = listOf(block.headers) + block.rows
                    for (row in all) {
                        Text(
                            text = row.joinToString("  ·  ") { stripInlineMarkdown(it) },
                            color = InkColors.Muted,
                            fontSize = 12.sp,
                        )
                    }
                }
                MdBlock.Rule -> Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .height(1.dp)
                        .background(InkColors.Stroke),
                )
            }
        }
    }
}