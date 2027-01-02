package app.inkdark.reader.ui.lock

import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import app.inkdark.reader.security.AppLockStore
import app.inkdark.reader.security.VerifyResult
import app.inkdark.reader.security.findActivity
import app.inkdark.reader.security.promptBiometric
import app.inkdark.reader.ui.brand.InkAurora
import app.inkdark.reader.ui.brand.InkMark
import app.inkdark.reader.ui.theme.InkColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun LockScreen(
    store: AppLockStore,
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val config by store.config.collectAsState()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() as? FragmentActivity }
    val scope = rememberCoroutineScope()
    val shake = remember { Animatable(0f) }

    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val remainingMs = (config.lockoutUntil - now).coerceAtLeast(0L)
    val lockedOut = remainingMs > 0L
    val pinLength = config.pinLength.coerceIn(1, 8)

    LaunchedEffect(config.lockoutUntil) {
        while (true) {
            now = System.currentTimeMillis()
            if (now >= config.lockoutUntil) break
            delay(250)
        }
    }

    fun triggerShake() {
        scope.launch {
            shake.snapTo(0f)
            repeat(3) {
                shake.animateTo(16f, tween(55))
                shake.animateTo(-16f, tween(55))
            }
            shake.snapTo(0f)
        }
    }

    fun launchBiometric() {
        val act = activity
        if (act == null) {
            message = "Biometric unlock needs the app window — use your PIN"
            messageIsError = false
            return
        }
        promptBiometric(
            activity = act,
            onSuccess = {
                store.resetFailures()
                onUnlocked()
            },
            onError = { code, errString ->
                when (code) {
                    BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                    BiometricPrompt.ERROR_CANCELED,
                    BiometricPrompt.ERROR_USER_CANCELED,
                    -> {
                        // The user asked for the PIN keypad instead; stay quiet.
                    }
                    else -> {
                        message = errString.takeIf { it.isNotBlank() } ?: "Biometric unlock failed — use your PIN"
                        messageIsError = false
                    }
                }
            },
        )
    }

    LaunchedEffect(Unit) {
        if (config.biometricEnabled && store.lockoutRemainingMs() <= 0L) {
            launchBiometric()
        }
    }

    // While locked, the system Back button must not close the reader or leave the app.
    BackHandler(enabled = true) { }

    fun submit(candidate: String) {
        when (val result = store.verify(candidate)) {
            VerifyResult.Ok -> {
                pin = ""
                onUnlocked()
            }
            is VerifyResult.Wrong -> {
                pin = ""
                messageIsError = true
                message = "Wrong PIN · ${result.attemptsLeft} ${if (result.attemptsLeft == 1) "attempt" else "attempts"} left"
                triggerShake()
            }
            is VerifyResult.Locked -> {
                pin = ""
                now = System.currentTimeMillis()
                messageIsError = true
                message = "Too many attempts · locked for ${formatRemaining(result.remainingMs)}"
                triggerShake()
            }
        }
    }

    fun press(digit: Char) {
        if (lockedOut) return
        if (pin.length >= pinLength) return
        message = null
        messageIsError = false
        val next = pin + digit
        pin = next
        if (next.length == pinLength) submit(next)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(InkColors.Void),
    ) {
        InkAurora(modifier = Modifier.fillMaxSize(), intensity = 1.1f)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            InkMark(size = 64.dp)
            Spacer(Modifier.height(12.dp))
            Text(
                text = "InkDark is locked",
                color = InkColors.Text,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Enter your $pinLength-digit PIN to continue",
                color = InkColors.Muted,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(26.dp))

            // PIN dots
            Row(
                modifier = Modifier
                    .graphicsLayer { translationX = shake.value }
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (i in 0 until pinLength) {
                    val filled = i < pin.length
                    val active = i == pin.length && !lockedOut
                    Box(
                        modifier = Modifier
                            .size(15.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    filled -> Brush.linearGradient(listOf(InkColors.GradientStart, InkColors.GradientEnd))
                                    active -> Brush.linearGradient(listOf(InkColors.CardHigh, InkColors.CardHigh))
                                    else -> Brush.linearGradient(listOf(InkColors.Card, InkColors.Card))
                                },
                            )
                            .border(
                                width = if (active) 1.5.dp else 1.dp,
                                color = when {
                                    filled -> InkColors.InkBlueSoft
                                    active -> InkColors.InkBlue.copy(alpha = 0.8f)
                                    else -> InkColors.Stroke
                                },
                                shape = CircleShape,
                            ),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Status line (fixed height so the keypad doesn't jump)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    lockedOut -> Text(
                        text = "Locked · try again in ${formatRemaining(remainingMs)}",
                        color = InkColors.Ember,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    message != null -> Text(
                        text = message ?: "",
                        color = if (messageIsError) InkColors.Danger else InkColors.Muted,
                        fontSize = 13.sp,
                        fontWeight = if (messageIsError) FontWeight.SemiBold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            // Keypad
            val keypadEnabled = !lockedOut
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                for (row in listOf(listOf('1', '2', '3'), listOf('4', '5', '6'), listOf('7', '8', '9'))) {
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        for (d in row) {
                            KeyButton(label = d.toString(), enabled = keypadEnabled) { press(d) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    if (config.biometricEnabled) {
                        KeyButton(
                            enabled = keypadEnabled,
                            content = {
                                Icon(
                                    imageVector = Icons.Rounded.Fingerprint,
                                    contentDescription = "Unlock with biometrics",
                                    tint = InkColors.Teal,
                                    modifier = Modifier.size(28.dp),
                                )
                            },
                            onClick = { launchBiometric() },
                        )
                    } else {
                        Spacer(Modifier.size(72.dp))
                    }
                    KeyButton(label = "0", enabled = keypadEnabled) { press('0') }
                    KeyButton(
                        enabled = pin.isNotEmpty() && keypadEnabled,
                        content = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = "Delete digit",
                                tint = if (pin.isNotEmpty() && keypadEnabled) InkColors.Text else InkColors.Faint,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        onClick = {
                            if (pin.isNotEmpty()) {
                                pin = pin.dropLast(1)
                                message = null
                            }
                        },
                    )
                }
            }

            if (config.biometricEnabled && !lockedOut) {
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "Use fingerprint or face",
                    color = InkColors.Teal,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { launchBiometric() }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        Text(
            text = "PRIVATE BY DESIGN · ON-DEVICE LOCK",
            color = InkColors.Faint,
            fontSize = 9.sp,
            letterSpacing = 1.6.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .systemBarsPadding()
                .padding(bottom = 14.dp),
        )
    }
}

@Composable
private fun KeyButton(
    label: String? = null,
    enabled: Boolean = true,
    content: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(InkColors.Card.copy(alpha = if (enabled) 0.92f else 0.45f))
            .border(
                1.dp,
                if (enabled) InkColors.Stroke else InkColors.StrokeSoft,
                RoundedCornerShape(24.dp),
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (content != null) {
            content()
        } else {
            Text(
                text = label ?: "",
                color = if (enabled) InkColors.Text else InkColors.Faint,
                fontSize = 25.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.SansSerif,
            )
        }
    }
}

private fun formatRemaining(ms: Long): String {
    val total = ((ms.coerceAtLeast(0L) + 999L) / 1000L)
    val m = total / 60
    val s = total % 60
    return String.format(Locale.US, "%d:%02d", m, s)
}
