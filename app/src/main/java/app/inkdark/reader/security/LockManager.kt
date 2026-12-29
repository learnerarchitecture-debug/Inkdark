package app.inkdark.reader.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Decides when the lock screen shows: cold start, and after the app was backgrounded
 * for at least the configured auto-lock timeout. Deliberately ignores the one
 * background cycle caused by an external flow (SAF picker, share/export sheet).
 */
class LockManager(private val store: AppLockStore) {

    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked

    private var lastBackgroundAt = 0L
    private var skipNextCycle = false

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

    fun onForeground(timeoutSeconds: Int) {
        if (skipNextCycle) {
            // External flow was cancelled without ever backgrounding us.
            skipNextCycle = false
            lastBackgroundAt = 0L
            return
        }
        val since = lastBackgroundAt
        lastBackgroundAt = 0L
        if (!store.config.value.enabled || _locked.value) return
        if (since <= 0L) return
        val elapsed = System.currentTimeMillis() - since
        if (timeoutSeconds <= 0 || elapsed >= timeoutSeconds * 1000L) {
            _locked.value = true
        }
    }

    fun lockNow() {
        if (store.config.value.enabled) _locked.value = true
    }

    fun unlock() {
        _locked.value = false
        lastBackgroundAt = 0L
    }
}
