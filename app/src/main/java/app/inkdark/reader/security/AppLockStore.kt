package app.inkdark.reader.security

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

const val LOCK_PIN_MIN = 4
const val LOCK_PIN_MAX = 6

data class LockConfig(
    val enabled: Boolean = false,
    val pinLength: Int = 0,
    val biometricEnabled: Boolean = false,
    val failedAttempts: Int = 0,
    val lockoutUntil: Long = 0L,
)

sealed interface VerifyResult {
    data object Ok : VerifyResult
    data class Wrong(val attemptsLeft: Int) : VerifyResult
    data class Locked(val remainingMs: Long) : VerifyResult
}

/**
 * Stores the app-lock PIN as a salted PBKDF2-HMAC-SHA256 hash in app-private storage.
 * The PIN itself never touches disk. Failed attempts trigger an exponential lockout.
 */
class AppLockStore(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences("inkdark_lock", Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(load())
    val config: StateFlow<LockConfig> = _config

    private fun load(): LockConfig {
        val enabled = sp.getBoolean("enabled", false) && sp.contains("pin_hash")
        return LockConfig(
            enabled = enabled,
            pinLength = sp.getInt("pin_length", 0),
            biometricEnabled = sp.getBoolean("biometric_enabled", false) && enabled,
            failedAttempts = sp.getInt("failed_attempts", 0),
            lockoutUntil = sp.getLong("lockout_until", 0L),
        )
    }

    private fun persist(cfg: LockConfig) {
        _config.value = cfg
        sp.edit()
            .putBoolean("enabled", cfg.enabled)
            .putInt("pin_length", cfg.pinLength)
            .putBoolean("biometric_enabled", cfg.biometricEnabled)
            .putInt("failed_attempts", cfg.failedAttempts)
            .putLong("lockout_until", cfg.lockoutUntil)
            .apply()
    }

    fun setPin(pin: String) {
        require(pin.length in LOCK_PIN_MIN..LOCK_PIN_MAX) { "PIN must be $LOCK_PIN_MIN-$LOCK_PIN_MAX digits" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(pin, salt)
        sp.edit()
            .putString("pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("pin_hash", Base64.encodeToString(hash, Base64.NO_WRAP))
            .putInt("failed_attempts", 0)
            .putLong("lockout_until", 0L)
            .apply()
        persist(_config.value.copy(enabled = true, pinLength = pin.length, failedAttempts = 0, lockoutUntil = 0L))
    }

    fun disable() {
        sp.edit().clear().apply()
        _config.value = LockConfig()
    }

    fun setBiometricEnabled(enabled: Boolean) {
        persist(_config.value.copy(biometricEnabled = enabled && _config.value.enabled))
    }

    fun resetFailures() {
        if (_config.value.failedAttempts == 0 && _config.value.lockoutUntil == 0L) return
        persist(_config.value.copy(failedAttempts = 0, lockoutUntil = 0L))
    }

    fun lockoutRemainingMs(now: Long = System.currentTimeMillis()): Long =
        (_config.value.lockoutUntil - now).coerceAtLeast(0L)

    fun verify(pin: String): VerifyResult {
        val cfg = _config.value
        if (!cfg.enabled) return VerifyResult.Ok
        val remaining = cfg.lockoutUntil - System.currentTimeMillis()
        if (remaining > 0) return VerifyResult.Locked(remaining)
        val saltB64 = sp.getString("pin_salt", null) ?: return VerifyResult.Wrong(LOCK_PIN_MIN)
        val hashB64 = sp.getString("pin_hash", null) ?: return VerifyResult.Wrong(LOCK_PIN_MIN)
        val salt = runCatching { Base64.decode(saltB64, Base64.NO_WRAP) }.getOrNull() ?: return VerifyResult.Wrong(LOCK_PIN_MIN)
        val expected = runCatching { Base64.decode(hashB64, Base64.NO_WRAP) }.getOrNull() ?: return VerifyResult.Wrong(LOCK_PIN_MIN)
        val candidate = derive(pin, salt)
        return if (MessageDigest.isEqual(candidate, expected)) {
            resetFailures()
            VerifyResult.Ok
        } else {
            val attempts = cfg.failedAttempts + 1
            val lockMs = if (attempts >= 5) {
                // Clamp the shift so a long brute-force grind can never overflow Long and
                // silently disable the lockout (60_000L shl 48 wraps negative).
                val exponent = (attempts - 5).coerceIn(0, 20)
                minOf(60_000L shl exponent, 600_000L)
            } else 0L
            val lockUntil = if (lockMs > 0) System.currentTimeMillis() + lockMs else 0L
            persist(cfg.copy(failedAttempts = attempts, lockoutUntil = lockUntil))
            if (lockMs > 0) VerifyResult.Locked(lockMs) else VerifyResult.Wrong(5 - attempts)
        }
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    companion object {
        private const val PBKDF2_ITERATIONS = 60_000
    }
}
