package app.inkdark.reader.ui.automation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.BuildConfig
import app.inkdark.reader.core.relativeTime
import app.inkdark.reader.ui.components.GradientButton
import app.inkdark.reader.ui.components.InkCard
import app.inkdark.reader.ui.components.OutlineButton
import app.inkdark.reader.ui.components.SwitchRow
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.update.InstallOutcome
import app.inkdark.reader.update.UpdateManager
import app.inkdark.reader.update.UpdatePhase
import app.inkdark.reader.update.formatUpdateSize
import kotlin.math.roundToInt

@Composable
fun UpdateCard(
    updateManager: UpdateManager,
    autoUpdate: Boolean,
    onAutoUpdateChange: (Boolean) -> Unit,
    onMessage: (String) -> Unit,
    onBeforeExternal: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by updateManager.state.collectAsState()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        if (updateManager.canInstallPackages()) {
            onBeforeExternal()
            when (updateManager.install()) {
                InstallOutcome.STARTED -> onMessage("Opening the system installer")
                InstallOutcome.NEEDS_PERMISSION -> onMessage("Allow “Install unknown apps” for InkDark, then tap Install update again")
                InstallOutcome.FAILED -> onMessage("Couldn't open the system installer")
            }
        } else {
            onMessage("Allow “Install unknown apps” for InkDark in system settings, then tap Install update")
        }
    }

    fun startInstall() {
        when (updateManager.install()) {
            InstallOutcome.STARTED -> {
                onBeforeExternal()
                onMessage("Opening the system installer")
            }
            InstallOutcome.NEEDS_PERMISSION -> {
                onBeforeExternal()
                runCatching { permissionLauncher.launch(updateManager.installPermissionIntent()) }
                    .onFailure { onMessage("Open system settings and allow “Install unknown apps” for InkDark") }
            }
            InstallOutcome.FAILED -> onMessage("Couldn't open the system installer")
        }
    }

    val release = state.release
    val statusText = when (state.phase) {
        UpdatePhase.IDLE -> "Check the official release channel for a newer signed version."
        UpdatePhase.CHECKING -> "Checking the official release channel…"
        UpdatePhase.UP_TO_DATE -> "InkDark ${BuildConfig.VERSION_NAME} is up to date."
        UpdatePhase.AVAILABLE -> if (release != null) {
            val size = formatUpdateSize(release.asset.size)
            "InkDark v${release.version} is available" + if (size.isNotEmpty()) " · $size" else ""
        } else {
            "A newer version is available"
        }
        UpdatePhase.DOWNLOADING -> if (release != null) "Downloading InkDark v${release.version}…" else "Downloading update…"
        UpdatePhase.VERIFYING -> "Verifying checksum and signing certificate…"
        UpdatePhase.READY -> if (release != null) "InkDark v${release.version} is verified and ready to install." else "Update is verified and ready to install."
        UpdatePhase.ERROR -> state.message ?: "Couldn't check for updates"
    }

    InkCard(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(InkColors.Teal.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.SystemUpdate,
                    contentDescription = null,
                    tint = InkColors.Teal,
                    modifier = Modifier.size(19.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "InkDark ${BuildConfig.VERSION_NAME}",
                    color = InkColors.Text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Official signed releases only",
                    color = InkColors.Muted,
                    fontSize = 11.5.sp,
                )
            }
        }

        Text(
            text = statusText,
            color = if (state.phase == UpdatePhase.ERROR) InkColors.Danger else InkColors.Text,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = if (state.phase == UpdatePhase.AVAILABLE || state.phase == UpdatePhase.READY) {
                FontWeight.SemiBold
            } else {
                FontWeight.Normal
            },
        )

        if (state.phase == UpdatePhase.DOWNLOADING) {
            val p = state.progress
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(InkColors.Stroke),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((p ?: 0.05f).coerceIn(0.03f, 1f))
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(InkColors.GradientStart, InkColors.GradientEnd))),
                )
            }
            if (p != null) {
                Text(
                    text = "${(p * 100f).roundToInt()}%",
                    color = InkColors.Muted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        } else if (state.phase == UpdatePhase.VERIFYING) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(InkColors.Stroke)
                    .padding(horizontal = 0.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(InkColors.GradientStart, InkColors.GradientEnd))),
                )
            }
        }

        when (state.phase) {
            UpdatePhase.IDLE -> {
                GradientButton(
                    text = "Check for updates",
                    icon = Icons.Rounded.Refresh,
                    onClick = { updateManager.checkNow() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            UpdatePhase.CHECKING -> {
                OutlineButton(
                    text = "Checking…",
                    icon = Icons.Rounded.Refresh,
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            UpdatePhase.UP_TO_DATE -> {
                OutlineButton(
                    text = "Check again",
                    icon = Icons.Rounded.Refresh,
                    onClick = { updateManager.checkNow() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            UpdatePhase.AVAILABLE -> {
                GradientButton(
                    text = "Download update",
                    icon = Icons.Rounded.Download,
                    onClick = { updateManager.download() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            UpdatePhase.DOWNLOADING -> {
                OutlineButton(
                    text = "Downloading…",
                    icon = Icons.Rounded.Download,
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            UpdatePhase.VERIFYING -> {
                OutlineButton(
                    text = "Verifying…",
                    icon = Icons.Rounded.SystemUpdate,
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            UpdatePhase.READY -> {
                GradientButton(
                    text = "Install update",
                    icon = Icons.Rounded.SystemUpdate,
                    onClick = { startInstall() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            UpdatePhase.ERROR -> {
                GradientButton(
                    text = if (state.retryDownload && release != null) "Retry download" else "Try again",
                    icon = Icons.Rounded.Refresh,
                    onClick = {
                        if (state.retryDownload && release != null) updateManager.download()
                        else updateManager.checkNow()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        SwitchRow(
            title = "Automatic update checks",
            subtitle = "Check quietly when you open InkDark, at most once every 6 hours. Updates are never installed without your approval.",
            checked = autoUpdate,
            onChange = onAutoUpdateChange,
        )

        Text(
            text = "Reading never uses the network. Only update checks and downloads contact the official release channel over HTTPS, and nothing about your documents or library is sent. Before installing, InkDark verifies the SHA-256 checksum, package name, version and that the package is signed by the same key as this app.",
            color = InkColors.Muted,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
        Text(
            text = if (state.lastCheckedAt > 0L) "Last checked ${relativeTime(state.lastCheckedAt)}" else "Not checked yet",
            color = InkColors.Faint,
            fontSize = 11.sp,
        )
    }
}
