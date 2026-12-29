package app.inkdark.reader.security

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/** Adds/clears FLAG_SECURE (blocks screenshots, screen recording and app-switcher previews). */
@Composable
fun ApplySecureFlag(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(enabled) {
        val window = view.context.findActivity()?.window
        if (window != null) {
            if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose { }
    }
}

/** Copies text to the clipboard and clears it again after the configured delay. */
object ClipboardGuard {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun copy(context: Context, label: String, text: String, clearAfterSeconds: Int) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        runCatching { cm.setPrimaryClip(ClipData.newPlainText(label, text)) }
        if (clearAfterSeconds > 0) {
            scope.launch {
                delay(clearAfterSeconds * 1000L)
                val current = runCatching { cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString() }.getOrNull()
                if (current == text) {
                    runCatching {
                        if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip()
                        else cm.setPrimaryClip(ClipData.newPlainText("", ""))
                    }
                }
            }
        }
    }

    /** Clears the clipboard immediately (used by the "Clear clipboard now" action). */
    fun clearNow(context: Context) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip()
            else cm.setPrimaryClip(ClipData.newPlainText("", ""))
        }
    }
}

fun promptBiometric(activity: FragmentActivity, onSuccess: () -> Unit, onError: (Int, String) -> Unit) {
    val executor = androidx.core.content.ContextCompat.getMainExecutor(activity)
    val callback = object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
            onSuccess()
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            onError(errorCode, errString.toString())
        }

        override fun onAuthenticationFailed() {
            // Single mismatch; the prompt stays open for another try.
        }
    }
    val prompt = androidx.biometric.BiometricPrompt(activity, executor, callback)
    val info = androidx.biometric.BiometricPrompt.PromptInfo.Builder()
        .setTitle("Unlock InkDark")
        .setSubtitle("Use your fingerprint or face")
        .setAllowedAuthenticators(
            androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK,
        )
        .setNegativeButtonText("Use PIN")
        .build()
    prompt.authenticate(info)
}
