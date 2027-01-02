package app.inkdark.reader

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleEventEffect
import app.inkdark.reader.automation.AutomationEngine
import app.inkdark.reader.core.ReaderKeys
import app.inkdark.reader.ui.navigation.InkDarkRoot
import app.inkdark.reader.ui.theme.InkDarkTheme
import app.inkdark.reader.ui.theme.resolveChromePalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Calendar

/** One-shot external open request (VIEW / SEND intent) waiting to be handled by the UI. */
data class PendingOpen(val id: Long, val intent: Intent)

class MainActivity : FragmentActivity() {

    private val _pendingOpen = MutableStateFlow<PendingOpen?>(null)
    val pendingOpen: StateFlow<PendingOpen?> = _pendingOpen
    private var intentSeq = 0L

    private val lifecycleObserver = LifecycleEventObserver { _, event ->
        val app = application as InkDarkApp
        when (event) {
            Lifecycle.Event.ON_STOP -> app.lockManager.onBackground()
            Lifecycle.Event.ON_START -> {
                val settings = app.prefs.settings.value
                val scheduleKey = AutomationEngine.lockScheduleWindowKey(settings, System.currentTimeMillis())
                app.lockManager.onForeground(settings.lockTimeoutSeconds, scheduleKey)
                app.automation.refreshBattery()
            }
            else -> Unit
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        // Tapjacking protection: ignore touches while another window is drawn on top.
        window.decorView.filterTouchesWhenObscured = true
        lifecycle.addObserver(lifecycleObserver)
        if (savedInstanceState == null) {
            handleIntent(intent)
        }
        val app = application as InkDarkApp
        setContent {
            val settings by app.prefs.settings.collectAsState()
            val battery by app.automation.battery.collectAsState()
            val readerTheme by app.automation.readerTheme.collectAsState()
            var now by remember { mutableStateOf(System.currentTimeMillis()) }
            LaunchedEffect(Unit) {
                while (true) {
                    delay(30_000)
                    now = System.currentTimeMillis()
                    app.automation.refreshBattery()
                }
            }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                now = System.currentTimeMillis()
                app.automation.refreshBattery()
            }
            val systemDark = isSystemInDarkTheme()
            // Chrome theme: manual app theme, overridden by night schedule, low battery or an
            // active reader rule (never persisted, so daytime restores the chosen theme).
            val effectiveTheme = remember(settings, battery, readerTheme, now, systemDark) {
                val cal = Calendar.getInstance().apply { timeInMillis = now }
                AutomationEngine.chromeTheme(
                    settings = settings,
                    dayOfWeek = cal.get(Calendar.DAY_OF_WEEK),
                    hour = cal.get(Calendar.HOUR_OF_DAY),
                    battery = battery,
                    readerOverride = readerTheme,
                )
            }
            val lightChrome = resolveChromePalette(effectiveTheme, systemDark).isLight
            DisposableEffect(lightChrome) {
                enableEdgeToEdge(
                    statusBarStyle = if (lightChrome) {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (lightChrome) {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    },
                )
                onDispose {}
            }
            InkDarkTheme(appTheme = effectiveTheme) {
                InkDarkRoot(activity = this)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /**
     * Volume keys are only forwarded to the open reader; the reader decides whether they page
     * based on the user's setting. No hardware key is remapped globally and no permission is
     * needed because InkDark is already the foreground activity.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (ReaderKeys.dispatch(keyCode)) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        lifecycle.removeObserver(lifecycleObserver)
        super.onDestroy()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        if (action == Intent.ACTION_MAIN) return
        _pendingOpen.value = PendingOpen(++intentSeq, intent)
    }

    fun consumePendingOpen(id: Long) {
        if (_pendingOpen.value?.id == id) _pendingOpen.value = null
    }
}
