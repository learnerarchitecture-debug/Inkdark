package app.inkdark.reader.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import app.inkdark.reader.core.AppTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Process-lifetime automation observations: battery/charging state, screen-off events and the
 * app-chrome theme requested by an open reader rule. Uses only sticky broadcasts and dynamically
 * registered system broadcasts, so no manifest permission or receiver is added.
 */
class AutomationRuntime(context: Context) {

    private val appContext = context.applicationContext
    private val _battery = MutableStateFlow(readBattery(null))
    val battery: StateFlow<BatteryState> = _battery

    /** App theme requested by the reader currently in front (custom rule action). */
    private val readerThemes = LinkedHashMap<Any, AppTheme>()
    private val _readerTheme = MutableStateFlow<AppTheme?>(null)
    val readerTheme: StateFlow<AppTheme?> = _readerTheme

    /** Invoked when the screen turns off; wired to the clipboard privacy schedule. */
    var onScreenOff: (() -> Unit)? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED,
                Intent.ACTION_POWER_CONNECTED,
                Intent.ACTION_POWER_DISCONNECTED -> {
                    _battery.value = if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                        readBattery(intent)
                    } else {
                        readBattery(null)
                    }
                }
                Intent.ACTION_SCREEN_OFF -> onScreenOff?.invoke()
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                appContext,
                receiver,
                filter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
    }

    fun refreshBattery() {
        _battery.value = readBattery(null)
    }

    fun setReaderTheme(owner: Any, theme: AppTheme?) {
        if (theme == null) readerThemes.remove(owner) else readerThemes[owner] = theme
        _readerTheme.value = readerThemes.values.lastOrNull()
    }

    fun clearReaderTheme(owner: Any) {
        readerThemes.remove(owner)
        _readerTheme.value = readerThemes.values.lastOrNull()
    }

    private fun readBattery(sticky: Intent?): BatteryState {
        val intent = sticky ?: runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return BatteryState()
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val percent = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else null
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val charging = plugged != 0 ||
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return BatteryState(percent = percent, charging = charging)
    }
}
