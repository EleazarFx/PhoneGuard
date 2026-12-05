package mw.phoneguard.app.services

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import mw.phoneguard.app.data.storage.TokenStore

/**
 * Tracks screen state to keep the Alert Mode motion sensor active
 * whenever the phone is NOT unlocked.
 *
 * Rules:
 *  - SCREEN_OFF      → not unlocked → start monitoring
 *  - SCREEN_ON       → check KeyguardManager:
 *                       locked   → keep monitoring
 *                       unlocked → stop monitoring
 *  - USER_PRESENT    → real unlock → stop monitoring
 *  - BOOT_COMPLETED  → check current lock state → monitor if locked
 */
class ScreenStateReceiver : BroadcastReceiver() {

    private val TAG = "PhoneGuardScreenState"

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        Log.d(TAG, "Received: $action")

        when (action) {
            Intent.ACTION_SCREEN_OFF -> {
                val store = TokenStore.get(context.applicationContext)
                store.saveLockTime(System.currentTimeMillis())
                Log.d(TAG, "Lock time recorded")

                // Not unlocked → monitor motion
                notifyService(context, PhoneGuardService.ACTION_NOT_UNLOCKED)
            }

            Intent.ACTION_SCREEN_ON -> {
                val kgm = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                val isLocked = kgm?.isDeviceLocked() == true || kgm?.isKeyguardLocked == true
                Log.d(TAG, "Screen on. isLocked=$isLocked")

                if (isLocked) {
                    // Screen on but still locked → keep monitoring
                    notifyService(context, PhoneGuardService.ACTION_NOT_UNLOCKED)
                } else {
                    // Screen on and already unlocked → stop monitoring
                    notifyService(context, PhoneGuardService.ACTION_UNLOCKED)
                }
            }

            Intent.ACTION_USER_PRESENT -> {
                Log.d(TAG, "User present (real unlock)")
                notifyService(context, PhoneGuardService.ACTION_UNLOCKED)
                handleUnlockDelay(context)
            }

            Intent.ACTION_BOOT_COMPLETED -> {
                // After reboot: check if phone is currently locked
                val kgm = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                val isLocked = kgm?.isDeviceLocked() == true || kgm?.isKeyguardLocked == true
                Log.d(TAG, "Boot completed. isLocked=$isLocked")

                if (isLocked) {
                    notifyService(context, PhoneGuardService.ACTION_NOT_UNLOCKED)
                } else {
                    notifyService(context, PhoneGuardService.ACTION_UNLOCKED)
                }
            }
        }
    }

    private fun notifyService(context: Context, action: String) {
        try {
            val serviceIntent = Intent(context, PhoneGuardService::class.java).apply {
                this.action = action
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                androidx.core.content.ContextCompat.startForegroundService(context, serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
            Log.d(TAG, "Sent $action to service")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to notify service: ${e.message}", e)
        }
    }

    private fun handleUnlockDelay(context: Context) {
        val store = TokenStore.get(context.applicationContext)
        store.resetPinFailedAttempts()
        val lockTime = store.getLockTime()
        if (lockTime != 0L) {
            val elapsed = System.currentTimeMillis() - lockTime
            Log.d(TAG, "Device unlocked after ${elapsed}ms")
            store.clearLockTime()
        }
    }
}