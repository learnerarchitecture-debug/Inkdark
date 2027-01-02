package app.inkdark.reader.ui.security

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.LockPerson
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.inkdark.reader.core.AppSettings
import app.inkdark.reader.core.StorageAccess
import app.inkdark.reader.security.AppLockStore
import app.inkdark.reader.security.ClipboardGuard
import app.inkdark.reader.security.LOCK_PIN_MAX
import app.inkdark.reader.security.LOCK_PIN_MIN
import app.inkdark.reader.security.LockConfig
import app.inkdark.reader.security.LockManager
import app.inkdark.reader.security.VerifyResult
import app.inkdark.reader.ui.brand.InkAurora
import app.inkdark.reader.ui.components.GradientButton
import app.inkdark.reader.ui.components.HorizontalChipRow
import app.inkdark.reader.ui.components.InkCard
import app.inkdark.reader.ui.components.OutlineButton
import app.inkdark.reader.ui.components.PillChip
import app.inkdark.reader.ui.components.ScreenHeader
import app.inkdark.reader.ui.components.SectionLabel
import app.inkdark.reader.ui.components.StatusPill
import app.inkdark.reader.ui.components.SwitchRow
import app.inkdark.reader.ui.theme.InkColors
import java.util.Locale

/**
 * Live read-only storage permission state. Re-checks on every ON_RESUME so returning from the
 * system "All files access" screen or the runtime permission dialog updates the UI.
 */
@Composable
private fun rememberRawStorageGranted(): MutableState<Boolean> {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val granted = remember { mutableStateOf(StorageAccess.hasRawAccess(context)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted.value = StorageAccess.hasRawAccess(context)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return granted
}

private enum class PinFlow { SETUP, CHANGE, DISABLE }

private val LOCK_TIMEOUT_OPTIONS = listOf(
    0 to "Immediately",
    30 to "30 sec",
    60 to "1 min",
    300 to "5 min",
)

@Composable
fun SecurityScreen(
    settings: AppSettings,
    lockConfig: LockConfig,
    lockStore: AppLockStore,
    lockManager: LockManager,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onMessage: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onClearContentIndex: () -> Unit = {},
) {
    val context = LocalContext.current
    val rawStorageState = rememberRawStorageGranted()
    val rawStorageGranted by rawStorageState
    var flow by remember { mutableStateOf<PinFlow?>(null) }
    var step by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf("") }
    var entry by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    // Read-only storage access is opt-in: it is only requested when the user taps "Allow access"
    // here. InkDark never opens a system permission page on its own.
    val legacyStoragePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        rawStorageState.value = StorageAccess.hasRawAccess(context)
        onMessage(
            if (granted) "Storage access granted — files open read-only"
            else "Storage access declined — the system file picker still works",
        )
    }

    fun requestStorageAccess() {
        if (StorageAccess.needsLegacyRuntimePermission()) {
            runCatching { legacyStoragePermission.launch(Manifest.permission.READ_EXTERNAL_STORAGE) }
                .onFailure { onMessage("Open system settings and allow storage access for InkDark") }
        } else {
            lockManager.beginExternalFlow()
            var opened = false
            for (intent in StorageAccess.allFilesSettingsIntents(context)) {
                if (runCatching { context.startActivity(intent) }.isSuccess) {
                    opened = true
                    break
                }
            }
            if (!opened) onMessage("Open system settings and allow “All files access” for InkDark")
        }
    }

    fun startFlow(f: PinFlow) {
        flow = f
        step = 0
        draft = ""
        entry = ""
        error = null
    }

    fun closeFlow() {
        flow = null
        entry = ""
        draft = ""
        error = null
        step = 0
    }

    fun lockoutText(ms: Long): String = String.format(Locale.US, "%ds", ((ms + 999L) / 1000L).coerceAtLeast(1L))

    fun submit(pin: String) {
        val currentFlow = flow ?: return
        when (currentFlow) {
            PinFlow.SETUP -> {
                if (step == 0) {
                    if (pin.length !in LOCK_PIN_MIN..LOCK_PIN_MAX) {
                        error = "PIN must be $LOCK_PIN_MIN to $LOCK_PIN_MAX digits"
                        return
                    }
                    draft = pin
                    entry = ""
                    error = null
                    step = 1
                } else {
                    if (pin == draft) {
                        lockStore.setPin(draft)
                        closeFlow()
                        onMessage("App lock enabled")
                    } else {
                        step = 0
                        draft = ""
                        entry = ""
                        error = "PINs didn't match — start again"
                    }
                }
            }
            PinFlow.CHANGE -> {
                when (step) {
                    0 -> when (val r = lockStore.verify(pin)) {
                        VerifyResult.Ok -> {
                            step = 1
                            entry = ""
                            error = null
                        }
                        is VerifyResult.Wrong -> {
                            entry = ""
                            error = "Wrong PIN · ${r.attemptsLeft} ${if (r.attemptsLeft == 1) "attempt" else "attempts"} left"
                        }
                        is VerifyResult.Locked -> {
                            entry = ""
                            error = "Too many attempts · try again in ${lockoutText(r.remainingMs)}"
                        }
                    }
                    1 -> {
                        if (pin.length !in LOCK_PIN_MIN..LOCK_PIN_MAX) {
                            error = "PIN must be $LOCK_PIN_MIN to $LOCK_PIN_MAX digits"
                        } else {
                            draft = pin
                            entry = ""
                            error = null
                            step = 2
                        }
                    }
                    else -> {
                        if (pin == draft) {
                            lockStore.setPin(draft)
                            closeFlow()
                            onMessage("PIN changed")
                        } else {
                            step = 1
                            draft = ""
                            entry = ""
                            error = "PINs didn't match — choose again"
                        }
                    }
                }
            }
            PinFlow.DISABLE -> {
                when (val r = lockStore.verify(pin)) {
                    VerifyResult.Ok -> {
                        lockStore.disable()
                        lockManager.unlock()
                        closeFlow()
                        onMessage("App lock turned off")
                    }
                    is VerifyResult.Wrong -> {
                        entry = ""
                        error = "Wrong PIN · ${r.attemptsLeft} ${if (r.attemptsLeft == 1) "attempt" else "attempts"} left"
                    }
                    is VerifyResult.Locked -> {
                        entry = ""
                        error = "Too many attempts · try again in ${lockoutText(r.remainingMs)}"
                    }
                }
            }
        }
    }

    val lockOn = lockConfig.enabled
    val secureActive = settings.incognito || lockOn

    Box(modifier = modifier.fillMaxSize().background(InkColors.Void)) {
        InkAurora(modifier = Modifier.fillMaxSize(), intensity = 0.65f)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            ScreenHeader(
                title = "Security & privacy",
                subtitle = "Private by design · reading stays local",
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
                // ---------- Posture hero ----------
                val postureOk = lockOn && settings.clipboardClearSeconds > 0
                InkCard(
                    color = InkColors.HeroSurface,
                    borderColor = if (lockOn) InkColors.Teal.copy(alpha = 0.42f) else InkColors.Stroke,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (lockOn) InkColors.Teal.copy(alpha = 0.15f) else InkColors.Ember.copy(alpha = 0.13f),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (lockOn) Icons.Rounded.GppGood else Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = if (lockOn) InkColors.Teal else InkColors.Ember,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(
                                text = when {
                                    postureOk -> "Locked down"
                                    lockOn -> "App lock is on"
                                    else -> "App lock is off"
                                },
                                color = InkColors.Text,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = when {
                                    postureOk -> "PIN + clipboard auto-clear + update-only network"
                                    lockOn -> "Add clipboard auto-clear in Settings for full coverage"
                                    else -> "Set a PIN below to protect your reading"
                                },
                                color = InkColors.Muted,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                        }
                        StatusPill(
                            text = if (lockOn) "LOCKED" else "OPEN",
                            color = if (lockOn) InkColors.Teal else InkColors.Ember,
                        )
                    }
                }

                // ---------- App lock ----------
                SectionLabel("App lock")
                InkCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!lockOn) {
                        Text(
                            text = "Require a 4–6 digit PIN every time InkDark opens or returns from the background. The PIN is stored as a salted PBKDF2 hash — never in plain text.",
                            color = InkColors.Muted,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                        GradientButton(
                            text = "Set up PIN",
                            icon = Icons.Rounded.LockPerson,
                            onClick = { startFlow(PinFlow.SETUP) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.LockPerson,
                                contentDescription = null,
                                tint = InkColors.InkBlueSoft,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${lockConfig.pinLength}-digit PIN enabled",
                                color = InkColors.Text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill("ON", InkColors.Teal)
                        }

                        SwitchRow(
                            title = "Biometric unlock",
                            subtitle = if (lockConfig.biometricEnabled) {
                                "Use the fingerprint or face enrolled on this device"
                            } else {
                                "Unlock with fingerprint or face instead of typing your PIN"
                            },
                            checked = lockConfig.biometricEnabled,
                            onChange = { value ->
                                if (value) {
                                    val can = BiometricManager.from(context).canAuthenticate(
                                        BiometricManager.Authenticators.BIOMETRIC_STRONG or
                                            BiometricManager.Authenticators.BIOMETRIC_WEAK,
                                    )
                                    if (can == BiometricManager.BIOMETRIC_SUCCESS) {
                                        lockStore.setBiometricEnabled(true)
                                        onMessage("Biometric unlock enabled")
                                    } else {
                                        onMessage("No biometrics available — enroll a fingerprint or face in system settings first")
                                    }
                                } else {
                                    lockStore.setBiometricEnabled(false)
                                    onMessage("Biometric unlock disabled")
                                }
                            },
                        )

                        Text(
                            text = "AUTO-LOCK WHEN YOU LEAVE",
                            color = InkColors.Muted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.1.sp,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        HorizontalChipRow {
                            for ((secs, label) in LOCK_TIMEOUT_OPTIONS) {
                                PillChip(
                                    label = label,
                                    selected = settings.lockTimeoutSeconds == secs,
                                    onClick = {
                                        onUpdateSettings { it.copy(lockTimeoutSeconds = secs) }
                                        onMessage(
                                            if (secs == 0) "InkDark will lock as soon as you switch away"
                                            else "InkDark will lock after $label away",
                                        )
                                    },
                                )
                            }
                        }
                        Text(
                            text = "File pickers and share sheets you open from InkDark don't trigger the lock.",
                            color = InkColors.Muted,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlineButton(
                                text = "Change PIN",
                                icon = Icons.Rounded.Lock,
                                onClick = { startFlow(PinFlow.CHANGE) },
                                modifier = Modifier.weight(1f),
                            )
                            OutlineButton(
                                text = "Lock now",
                                icon = Icons.Rounded.LockClock,
                                onClick = {
                                    lockManager.lockNow()
                                },
                                accent = InkColors.Teal,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(
                            text = "Turn off app lock",
                            color = InkColors.Danger,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { startFlow(PinFlow.DISABLE) }
                                .padding(vertical = 8.dp),
                            textAlign = TextAlign.Center,
                        )
                    }
                    Text(
                        text = "Failed attempts are throttled: after 5 wrong tries the lock screen waits 1 minute, doubling up to 10 minutes.",
                        color = InkColors.Faint,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                    )
                }

                // ---------- Incognito ----------
                SectionLabel("Incognito")
                InkCard(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SwitchRow(
                        title = "Incognito mode",
                        subtitle = "No recents, no progress, no bookmarks and no saved per-file settings. Screenshots and app-switcher previews are blocked.",
                        checked = settings.incognito,
                        onChange = { value ->
                            onUpdateSettings { it.copy(incognito = value) }
                            onMessage(if (value) "Incognito is on — reading leaves no trace" else "Incognito is off")
                        },
                    )
                    OutlineButton(
                        text = "Clear clipboard now",
                        icon = Icons.Rounded.ContentCopy,
                        onClick = {
                            ClipboardGuard.clearNow(context)
                            onMessage("Clipboard cleared")
                        },
                        accent = InkColors.Teal,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                    OutlineButton(
                        text = "Clear local content index",
                        icon = Icons.Rounded.CloudOff,
                        onClick = {
                            onClearContentIndex()
                            onMessage("Content index cleared — library search will only match names and formats")
                        },
                        accent = InkColors.Ember,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "The index only holds short excerpts of files you opened with indexing on. Incognito files are never indexed.",
                        color = InkColors.Faint,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                    )
                }

                // ---------- Audit ----------
                SectionLabel("Security audit")
                InkCard(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.GppGood,
                            contentDescription = null,
                            tint = InkColors.InkBlueSoft,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "What InkDark does and doesn't do",
                            color = InkColors.Text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    AuditRow(
                        icon = Icons.Rounded.SystemUpdate,
                        title = "Update-only network access",
                        detail = "Reading, decoding, extraction and library data never leave this device. INTERNET is used only to check the official release channel and download a newer package over HTTPS from an allowlisted host set; every redirect is re-validated and sizes are capped. REQUEST_INSTALL_PACKAGES exists only to hand a verified package to Android's installer. Storage access is optional and only granted when you allow it here, so InkDark can read documents you pick; files are never modified or uploaded, and no location, camera, contacts or analytics access is requested.",
                        ok = true,
                        status = "LIMITED",
                    )
                    AuditRow(
                        icon = Icons.Rounded.VerifiedUser,
                        title = "Signed update verification",
                        detail = "Before the system installer opens, InkDark requires a matching SHA-256 checksum, the same package name, a strictly newer version and the same signing certificate as the installed app.",
                        ok = true,
                        status = "VERIFIED",
                    )
                    AuditRow(
                        icon = Icons.Rounded.CloudOff,
                        title = "No cloud backup",
                        detail = "Android backup and device-to-device transfer are disabled. Nothing leaves this device unless you export a backup yourself or ask InkDark to check for a signed update.",
                        ok = true,
                        status = "OFF",
                    )
                    AuditRow(
                        icon = Icons.Rounded.LockPerson,
                        title = "App lock",
                        detail = if (lockOn) {
                            "PIN stored as PBKDF2-HMAC-SHA256 (60,000 rounds) with a random salt. Biometrics ${if (lockConfig.biometricEnabled) "also enabled" else "off"}."
                        } else {
                            "Not enabled. Anyone holding your unlocked device can open InkDark."
                        },
                        ok = lockOn,
                        status = if (lockOn) "ON" else "OFF",
                    )
                    AuditRow(
                        icon = Icons.Rounded.Fingerprint,
                        title = "Biometric unlock",
                        detail = if (lockConfig.biometricEnabled && lockOn) {
                            "Uses Android's BiometricPrompt with strong or weak biometrics; InkDark never sees the biometric data."
                        } else if (!lockOn) {
                            "Available once app lock is set up."
                        } else {
                            "Off — PIN only."
                        },
                        ok = lockOn && lockConfig.biometricEnabled,
                        status = if (lockOn && lockConfig.biometricEnabled) "ON" else "OFF",
                    )
                    AuditRow(
                        icon = Icons.Rounded.Shield,
                        title = "Screenshot & preview protection",
                        detail = if (secureActive) {
                            "FLAG_SECURE is active — screenshots, screen recordings and recent-app previews are blocked while ${if (settings.incognito) "incognito is on" else "app lock is on"}."
                        } else {
                            "Off — stays on automatically while app lock or incognito is active."
                        },
                        ok = secureActive,
                        status = if (secureActive) "ACTIVE" else "OFF",
                    )
                    AuditRow(
                        icon = Icons.Rounded.VisibilityOff,
                        title = "Incognito mode",
                        detail = if (settings.incognito) {
                            "On — opens are ephemeral and nothing is written to the library."
                        } else {
                            "Off — recents, progress and bookmarks are saved locally."
                        },
                        ok = settings.incognito,
                        status = if (settings.incognito) "ON" else "OFF",
                        neutralWhenOff = true,
                    )
                    AuditRow(
                        icon = Icons.Rounded.ContentCopy,
                        title = "Clipboard auto-clear",
                        detail = if (settings.clipboardClearSeconds > 0) {
                            "Copied text is wiped after ${settings.clipboardClearSeconds} seconds if it's still on the clipboard."
                        } else {
                            "Off — copied text stays until replaced. Change it in Settings."
                        },
                        ok = settings.clipboardClearSeconds > 0,
                        status = if (settings.clipboardClearSeconds > 0) "${settings.clipboardClearSeconds}s" else "OFF",
                    )
                    StorageAccessRow(
                        granted = rawStorageGranted,
                        onRequest = { requestStorageAccess() },
                    )
                    AuditRow(
                        icon = Icons.Rounded.Lock,
                        title = "Local-only storage",
                        detail = "Library, settings and backups live in app-private storage or files you choose through the system picker. Original documents are never modified or copied into the app.",
                        ok = true,
                        status = "LOCAL",
                    )
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    // ---------- PIN dialogs ----------
    val currentFlow = flow
    if (currentFlow != null) {
        val (title, message, confirmLabel) = when (currentFlow) {
            PinFlow.SETUP -> if (step == 0) {
                Triple("Create a PIN", "Choose $LOCK_PIN_MIN to $LOCK_PIN_MAX digits. You'll confirm it on the next step.", "Continue")
            } else {
                Triple("Confirm your PIN", "Enter the same PIN once more.", "Enable lock")
            }
            PinFlow.CHANGE -> when (step) {
                0 -> Triple("Enter current PIN", "Verify it's you before changing the PIN.", "Continue")
                1 -> Triple("Choose a new PIN", "$LOCK_PIN_MIN to $LOCK_PIN_MAX digits. The new PIN replaces the old one immediately.", "Continue")
                else -> Triple("Confirm new PIN", "Enter the new PIN once more.", "Save PIN")
            }
            PinFlow.DISABLE -> Triple(
                "Turn off app lock",
                "Enter your current PIN. This removes the PIN and disables biometric unlock.",
                "Turn off",
            )
        }
        PinDialog(
            title = title,
            message = message,
            value = entry,
            onValueChange = { raw ->
                entry = raw.filter { it.isDigit() }.take(LOCK_PIN_MAX)
                if (error != null) error = null
            },
            error = error,
            confirmLabel = confirmLabel,
            destructive = currentFlow == PinFlow.DISABLE,
            onConfirm = { submit(entry) },
            onDismiss = { closeFlow() },
        )
    }
}

@Composable
private fun StorageAccessRow(
    granted: Boolean,
    onRequest: () -> Unit,
) {
    val tone = if (granted) InkColors.Good else InkColors.Muted
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(30.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tone.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Storage, contentDescription = null, tint = tone, modifier = Modifier.size(16.dp))
        }
        Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Read-only storage access",
                    color = InkColors.Text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                StatusPill(text = if (granted) "GRANTED" else "OFF", color = tone)
            }
            Text(
                text = if (granted) {
                    "Granted — InkDark only reads a document when you open it. Files stay read-only and are never modified or uploaded."
                } else {
                    "Optional. The system file picker opens any document without it. Allow read-only access so files shared from other apps can be opened too — InkDark never writes or uploads, and it never asks on its own."
                },
                color = InkColors.Muted,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(top = 3.dp),
            )
            if (!granted) {
                Spacer(Modifier.height(8.dp))
                OutlineButton(
                    text = "Allow access",
                    onClick = onRequest,
                    icon = Icons.Rounded.LockOpen,
                )
            }
        }
    }
}

@Composable
private fun AuditRow(
    icon: ImageVector,
    title: String,
    detail: String,
    ok: Boolean,
    status: String,
    neutralWhenOff: Boolean = false,
) {
    val tone = when {
        ok -> InkColors.Good
        neutralWhenOff -> InkColors.Muted
        else -> InkColors.Ember
    }
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(30.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tone.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tone, modifier = Modifier.size(16.dp))
        }
        Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = InkColors.Text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                StatusPill(text = status, color = tone)
            }
            Text(
                text = detail,
                color = InkColors.Muted,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

@Composable
private fun PinDialog(
    title: String,
    message: String,
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    confirmLabel: String,
    destructive: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(InkColors.InkBlue.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = InkColors.InkBlueSoft,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = title,
                    color = InkColors.Text,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(text = message, color = InkColors.Muted, fontSize = 13.sp, lineHeight = 18.sp)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = InkColors.Text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 8.sp,
                    textAlign = TextAlign.Center,
                ),
                cursorBrush = SolidColor(InkColors.InkBlue),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(InkColors.Surface)
                    .border(1.dp, if (error != null) InkColors.Danger.copy(alpha = 0.7f) else InkColors.Stroke, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.Center) {
                        if (value.isEmpty()) {
                            Text(
                                text = "$LOCK_PIN_MIN–$LOCK_PIN_MAX digits",
                                color = InkColors.Faint,
                                fontSize = 14.sp,
                                letterSpacing = 0.sp,
                            )
                        }
                        inner()
                    }
                },
            )
            if (error != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = InkColors.Danger,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(text = error, color = InkColors.Danger, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Cancel", color = InkColors.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                if (destructive) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(InkColors.Danger.copy(alpha = 0.16f))
                            .border(1.dp, InkColors.Danger.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                            .clickable { onConfirm() }
                            .padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(confirmLabel, color = InkColors.Danger, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Box(modifier = Modifier.weight(1f)) {
                        GradientButton(
                            text = confirmLabel,
                            onClick = onConfirm,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
