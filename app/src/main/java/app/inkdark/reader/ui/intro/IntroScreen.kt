package app.inkdark.reader.ui.intro

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.R
import app.inkdark.reader.ui.brand.AnimatedWordmark
import app.inkdark.reader.ui.brand.InkAurora
import app.inkdark.reader.ui.theme.InkColors
import kotlinx.coroutines.delay

/**
 * Brand intro: the ink-drop mark blooms out of a ripple, the wordmark letters rise in
 * sequence, then the tagline and the privacy promise. ~2.6s, tap anywhere to skip.
 */
@Composable
fun IntroScreen(
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var started by remember { mutableStateOf(false) }
    var lettersVisible by remember { mutableStateOf(false) }
    var taglineVisible by remember { mutableStateOf(false) }
    var chipVisible by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }

    fun finish() {
        if (!finished) {
            finished = true
            onDone()
        }
    }

    LaunchedEffect(Unit) {
        started = true
        delay(240)
        lettersVisible = true
        delay(480)
        taglineVisible = true
        delay(320)
        chipVisible = true
        delay(1450)
        finish()
    }

    val markScale by animateFloatAsState(
        targetValue = if (started) 1f else 0.52f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow),
        label = "markScale",
    )
    val markAlpha by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 460, easing = LinearEasing),
        label = "markAlpha",
    )

    val ripple = rememberInfiniteTransition(label = "ripples")
    val wave1 by ripple.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2300, easing = LinearEasing), RepeatMode.Restart),
        label = "wave1",
    )
    val wave2 by ripple.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2300, easing = LinearEasing, delayMillis = 1150), RepeatMode.Restart),
        label = "wave2",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(InkColors.Void)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { finish() },
    ) {
        InkAurora(modifier = Modifier.fillMaxSize(), intensity = 1.25f)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Mark + halo + ripples
            Box(
                modifier = Modifier.size(236.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val base = 56.dp.toPx()

                    // Soft ember / ink glow behind the mark
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                InkColors.InkBlue.copy(alpha = 0.34f * markAlpha),
                                InkColors.Teal.copy(alpha = 0.10f * markAlpha),
                                Color.Transparent,
                            ),
                            center = c,
                            radius = base * 2.1f,
                        ),
                        radius = base * 2.1f,
                        center = c,
                    )

                    // Expanding ripples
                    for ((wave, color) in listOf(wave1 to InkColors.InkBlue, wave2 to InkColors.Teal)) {
                        val r = base * (1.05f + 1.05f * wave)
                        val a = (1f - wave).coerceIn(0f, 1f) * 0.55f * markAlpha
                        drawCircle(
                            color = color.copy(alpha = a),
                            radius = r,
                            center = c,
                            style = Stroke(width = 1.4.dp.toPx()),
                        )
                    }
                }

                Image(
                    painter = painterResource(R.drawable.ic_ink_mark),
                    contentDescription = null,
                    modifier = Modifier
                        .size(118.dp)
                        .graphicsLayer {
                            scaleX = markScale
                            scaleY = markScale
                            alpha = markAlpha
                            rotationZ = (1f - markScale) * -18f
                        },
                )
            }

            Spacer(Modifier.height(6.dp))

            AnimatedWordmark(
                visible = lettersVisible,
                fontSize = 46.sp,
            )

            Spacer(Modifier.height(10.dp))

            AnimatedVisibility(
                visible = taglineVisible,
                enter = fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 3 },
            ) {
                Text(
                    text = "Read anything. Stay in the dark.",
                    color = InkColors.Muted,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.3.sp,
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(Modifier.height(22.dp))

            AnimatedVisibility(
                visible = chipVisible,
                enter = fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 4 },
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(InkColors.Card.copy(alpha = 0.85f))
                        .border(1.dp, InkColors.Stroke, RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = InkColors.Teal,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "No accounts · reading stays on-device",
                        color = InkColors.InkBlueSoft,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        Text(
            text = "PRIVATE BY DESIGN  ·  LOCAL READING",
            color = InkColors.Faint,
            fontSize = 10.sp,
            letterSpacing = 1.8.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 26.dp),
        )
    }
}
