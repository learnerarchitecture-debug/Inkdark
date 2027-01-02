package app.inkdark.reader.ui.brand

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.R
import app.inkdark.reader.ui.theme.InkColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Slow-drifting ink-blue / quill-teal / ember aurora on the brand void.
 * Drawn on a Canvas; the animation is a single 0..1 phase so it is cheap and smooth.
 */
@Composable
fun InkAurora(
    modifier: Modifier = Modifier,
    intensity: Float = 1f,
    ember: Boolean = true,
) {
    val transition = rememberInfiniteTransition(label = "aurora")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 26_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "phase",
    )
    val void = InkColors.Void
    val voidTop = InkColors.AuroraTop
    val voidBottom = InkColors.AuroraBottom
    val inkBlue = InkColors.InkBlue
    val teal = InkColors.Teal
    val emberColor = InkColors.Ember
    val vignette = InkColors.AuroraVignette
    val vignetteAlpha = InkColors.AuroraVignetteAlpha
    val bloom = InkColors.AuroraBloomScale * intensity

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // Base void gradient
        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to voidTop,
                    0.5f to void,
                    1f to voidBottom,
                ),
            ),
        )

        val t = phase * 2f * PI.toFloat()

        // Ink blue bloom, lower-left
        run {
            val cx = w * (0.16f + 0.08f * cos(t))
            val cy = h * (0.24f + 0.06f * sin(t))
            val r = maxOf(w, h) * 0.62f
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        inkBlue.copy(alpha = 0.30f * bloom),
                        inkBlue.copy(alpha = 0.10f * bloom),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = r,
                ),
                topLeft = Offset.Zero,
                size = Size(w, h),
            )
        }

        // Quill teal bloom, right / bottom
        run {
            val cx = w * (0.88f + 0.07f * sin(t + 1.2f))
            val cy = h * (0.58f + 0.08f * cos(t + 0.6f))
            val r = maxOf(w, h) * 0.56f
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        teal.copy(alpha = 0.17f * bloom),
                        teal.copy(alpha = 0.05f * bloom),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = r,
                ),
                topLeft = Offset.Zero,
                size = Size(w, h),
            )
        }

        // Ember glow, top-right
        if (ember) {
            val cx = w * (0.84f + 0.05f * cos(t * 0.7f + 2.0f))
            val cy = h * (0.06f + 0.03f * sin(t + 0.4f))
            val r = w * 0.55f
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        emberColor.copy(alpha = 0.12f * bloom),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = r,
                ),
                topLeft = Offset.Zero,
                size = Size(w, h),
            )
        }

        // Soft vignette to keep edges quiet
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color.Transparent, vignette.copy(alpha = vignetteAlpha)),
                center = Offset(w * 0.5f, h * 0.42f),
                radius = maxOf(w, h) * 0.78f,
            ),
        )
    }
}

/** The InkDark ink-drop nib mark (vector, gradients included). */
@Composable
fun InkMark(
    size: Dp = 40.dp,
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(R.drawable.ic_ink_mark),
        contentDescription = "InkDark",
        modifier = modifier.size(size),
    )
}

/** Static wordmark: "Ink" in paper white, "Dark" in the ink-blue → quill-teal gradient. */
@Composable
fun Wordmark(
    fontSize: TextUnit = 24.sp,
    modifier: Modifier = Modifier,
    inkColor: Color = InkColors.Text,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
        Text(
            text = "Ink",
            color = inkColor,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.6).sp,
            maxLines = 1,
            modifier = Modifier.alignByBaseline(),
        )
        Text(
            text = "Dark",
            style = TextStyle(
                brush = Brush.linearGradient(listOf(InkColors.InkBlueSoft, InkColors.InkBlue, InkColors.Teal)),
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.6).sp,
            ),
            maxLines = 1,
            modifier = Modifier.alignByBaseline(),
        )
    }
}

/** Wordmark with staggered per-letter reveal, used by the intro. */
@Composable
fun AnimatedWordmark(
    visible: Boolean,
    fontSize: TextUnit = 40.sp,
    modifier: Modifier = Modifier,
) {
    val word = "InkDark"
    val density = LocalDensity.current
    Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
        word.forEachIndexed { index, ch ->
            val delay = 40 * index
            val alpha by animateFloatAsState(
                targetValue = if (visible) 1f else 0f,
                animationSpec = tween(durationMillis = 320, delayMillis = delay, easing = FastOutSlowInEasing),
                label = "letterAlpha$index",
            )
            val offsetY by animateDpAsState(
                targetValue = if (visible) 0.dp else 16.dp,
                animationSpec = tween(durationMillis = 380, delayMillis = delay, easing = FastOutSlowInEasing),
                label = "letterY$index",
            )
            val color = if (index < 3) {
                InkColors.Text
            } else {
                lerp(InkColors.InkBlueSoft, InkColors.Teal, (index - 3) / 3.6f)
            }
            Text(
                text = ch.toString(),
                color = color,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.graphicsLayer {
                    this.alpha = alpha
                    translationY = with(density) { offsetY.toPx() }
                },
            )
        }
    }
}

/** Small tinted format badge, e.g. `MD`, `{ }`, `</>`. */
@Composable
fun FormatBadge(
    badge: String,
    color: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 10.sp,
) {
    Box(
        modifier = modifier
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(7.dp))
            .border(1.dp, color.copy(alpha = 0.42f), RoundedCornerShape(7.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = badge,
            color = color,
            fontSize = fontSize,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            letterSpacing = 0.2.sp,
        )
    }
}

/** Compact brand lockup: mark + wordmark, used in headers. */
@Composable
fun BrandLockup(
    markSize: Dp = 34.dp,
    fontSize: TextUnit = 21.sp,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        InkMark(size = markSize)
        Box(modifier = Modifier.size(width = 6.dp, height = 1.dp))
        Wordmark(fontSize = fontSize)
    }
}
