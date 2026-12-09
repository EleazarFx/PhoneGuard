package mw.phoneguard.app.services

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import mw.phoneguard.app.data.storage.TokenStore

object AppSessionManager {
    private const val SESSION_TIMEOUT_MS = 15_000L // 15 seconds in background triggers UI lock
    private const val MAX_FAILED_ATTEMPTS = 5
    private const val LOCKOUT_DURATION_MS = 30_000L // 30 seconds lockout after 5 consecutive failed attempts

    private val _isUnlocked = MutableStateFlow(true)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    private var lastBackgroundTimestamp: Long = 0L

    fun touch() {
        lastBackgroundTimestamp = System.currentTimeMillis()
    }

    fun checkExpiry() {
        if (lastBackgroundTimestamp > 0L) {
            val elapsed = System.currentTimeMillis() - lastBackgroundTimestamp
            if (elapsed >= SESSION_TIMEOUT_MS) {
                _isUnlocked.value = false
            }
        }
    }

    fun lock() {
        _isUnlocked.value = false
    }

    fun unlock(pin: String, context: Context): Boolean {
        if (getRemainingLockoutSeconds(context) > 0L) {
            return false
        }
        val tokenStore = TokenStore.get(context)
        val storedPin = tokenStore.getAppPin()

        if (!storedPin.isNullOrEmpty() && storedPin == pin) {
            tokenStore.resetPinFailedAttempts()
            _isUnlocked.value = true
            return true
        } else {
            val attempts = tokenStore.incrementPinFailedAttempts()
            if (attempts >= MAX_FAILED_ATTEMPTS) {
                tokenStore.savePinLockoutUntil(System.currentTimeMillis() + LOCKOUT_DURATION_MS)
            }
            return false
        }
    }

    fun getRemainingLockoutSeconds(context: Context): Long {
        val tokenStore = TokenStore.get(context)
        val lockoutUntil = tokenStore.getPinLockoutUntil()
        val now = System.currentTimeMillis()
        return if (lockoutUntil > now) {
            (lockoutUntil - now) / 1000L + 1L
        } else {
            0L
        }
    }

    fun clear() {
        _isUnlocked.value = true
        lastBackgroundTimestamp = 0L
    }
}
