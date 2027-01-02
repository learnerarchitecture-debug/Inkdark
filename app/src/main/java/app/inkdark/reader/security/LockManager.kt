package app.inkdark.reader.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Decides when the lock screen shows: cold start, after the app was backgrounded for at least
 * the configured auto-lock timeout, and once per privacy-schedule window (if enabled).
 * Deliberately ignores the one background cycle caused by an external flow (SAF picker,
 * share/export sheet).
 */
class LockManager(private val store: AppLockStore) {

    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked

    private var lastBackgroundAt = 0L
    private var skipNextCycle = false
    /** Window key last seen by [syncSchedule] / [onForeground]; null when outside schedule. */
    private var scheduleWindowKey: Long? = null
    /** Window key the user already unlocked in, so a schedule locks once per window. */
    private var unlockedWindowKey: Long? = null

    /** Call once at process start: a cold launch with lock enabled always starts locked. */
    fun initOnLaunch() {
        if (store.config.value.enabled) _locked.value = true
    }

    /** Call right before launching a SAF intent / share sheet so returning doesn't lock. */
    fun beginExternalFlow() {
        skipNextCycle = true
    }

    fun onBackground() {
        if (skipNextCycle) {
            skipNextCycle = false
            return
        }
        lastBackgroundAt = System.currentTimeMillis()
    }

    fun onForeground(timeoutSeconds: Int, scheduleKey: Long? = null) {
        scheduleWindowKey = scheduleKey
        if (skipNextCycle) {
            // External flow was cancelled without ever backgrounding us.
            skipNextCycle = false
            lastBackgroundAt = 0L
            return
        }
        val since = lastBackgroundAt
        lastBackgroundAt = 0L
        if (!store.config.value.enabled || _locked.value) return
        if (scheduleKey != null && unlockedWindowKey != scheduleKey) {
            _locked.value = true
            return
        }
        if (since <= 0L) return
        val elapsed = System.currentTimeMillis() - since
        if (timeoutSeconds <= 0 || elapsed >= timeoutSeconds * 1000L) {
            _locked.value = true
        }
    }

    /**
     * Periodic/resume sync called while the UI is alive. Locks as soon as a privacy-schedule
     * window starts (even mid-session), once per window.
     */
    fun syncSchedule(scheduleKey: Long?) {
        scheduleWindowKey = scheduleKey
        if (scheduleKey == null) return
        if (!store.config.value.enabled || _locked.value) return
        if (unlockedWindowKey != scheduleKey) _locked.value = true
    }

    fun lockNow() {
        if (store.config.value.enabled) _locked.value = true
    }

    fun unlock() {
        _locked.value = false
        lastBackgroundAt = 0L
        scheduleWindowKey?.let { unlockedWindowKey = it }
    }
}
