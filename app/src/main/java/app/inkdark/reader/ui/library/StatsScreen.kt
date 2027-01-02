package app.inkdark.reader.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.core.ReadingSession
import app.inkdark.reader.core.ReadingStats
import app.inkdark.reader.ui.components.InkCard
import app.inkdark.reader.ui.components.ScreenHeader
import app.inkdark.reader.ui.components.SectionLabel
import app.inkdark.reader.ui.theme.InkColors

private fun minutesLabel(minutes: Int): String = when {
    minutes >= 60 -> "${minutes / 60}h ${minutes % 60}m"
    else -> "${minutes}m"
}

/**
 * Local reading-stats dashboard: foreground minutes per day, per format and per file, plus
 * streaks. Everything is computed on-device from [ReadingStatsStore]; nothing is synced.
 */
@Composable
fun StatsScreen(
    sessions: List<ReadingSession>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val now = remember { System.currentTimeMillis() }
    val total = ReadingStats.totalMinutes(sessions)
    val activeDays = ReadingStats.activeDays(sessions)
    val average = ReadingStats.averagePerActiveDay(sessions)
    val streak = ReadingStats.currentStreak(sessions, now)
    val best = ReadingStats.bestStreak(sessions)
    val days = remember(sessions, now) { ReadingStats.lastDays(sessions, now, 14) }
    val peak = remember(days) { days.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1 }
    val formats = remember(sessions) { ReadingStats.byFormat(sessions) }
    val files = remember(sessions) { ReadingStats.byFile(sessions).take(5) }

    Column(modifier = modifier.fillMaxSize().background(InkColors.Void).statusBarsPadding().navigationBarsPadding()) {
        ScreenHeader(
            title = "Reading stats",
            subtitle = "Foreground reading time, counted on this device only",
            onBack = onBack,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            InkCard(modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatBlock("Total", minutesLabel(total), Modifier.weight(1f))
                    StatBlock("Active days", activeDays.toString(), Modifier.weight(1f))
                    StatBlock("Avg / day", minutesLabel(average), Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatBlock("Streak", if (streak > 0) "$streak d" else "—", Modifier.weight(1f))
                    StatBlock("Best streak", if (best > 0) "$best d" else "—", Modifier.weight(1f))
                    StatBlock("Sessions", sessions.size.toString(), Modifier.weight(1f))
                }
            }

            SectionLabel("Last 14 days")
            InkCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(72.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    for ((key, minutes) in days) {
                        val fraction = minutes.toFloat() / peak
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height((8 + fraction * 52).dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        if (minutes > 0) InkColors.InkBlue else InkColors.Stroke,
                                    ),
                            )
                            Text(
                                text = key.takeLast(2),
                                color = InkColors.Faint,
                                fontSize = 8.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(top = 3.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Only time InkDark was in the foreground counts; incognito sessions are never recorded.",
                    color = InkColors.Faint,
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                )
            }

            if (formats.isNotEmpty()) {
                SectionLabel("By format")
                InkCard(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val formatPeak = formats.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
                    for ((group, minutes) in formats) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = group,
                                color = InkColors.Muted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.width(52.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(InkColors.Stroke),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(minutes.toFloat() / formatPeak)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(InkColors.Teal),
                                )
                            }
                            Text(
                                text = minutesLabel(minutes),
                                color = InkColors.Text,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }

            if (files.isNotEmpty()) {
                SectionLabel("Most read files")
                InkCard(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((name, minutes) in files) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = name,
                                color = InkColors.Text,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.padding(horizontal = 6.dp))
                            Text(
                                text = minutesLabel(minutes),
                                color = InkColors.Muted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun StatBlock(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, color = InkColors.Faint, fontSize = 10.sp, fontWeight = FontWeight.Medium)
        Text(
            text = value,
            color = InkColors.Text,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
