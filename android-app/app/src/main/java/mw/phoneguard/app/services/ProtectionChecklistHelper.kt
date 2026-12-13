package mw.phoneguard.app.services

import android.Manifest
import android.accounts.AccountManager
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import mw.phoneguard.app.data.storage.TokenStore

data class ProtectionChecklistState(
    val hasBackgroundLocation: Boolean,
    val hasDeviceAdmin: Boolean,
    val isBatteryOptimizationDisabled: Boolean,
    val isAutoStartConfigured: Boolean,
    val hasSmsPermission: Boolean = false,
    val isFrpReady: Boolean = false,
    val isLockScreenSecure: Boolean = false,
    val hasGoogleAccount: Boolean = false,
    val hasAppPin: Boolean = false
) {
    val totalStepCount: Int = 7

    val isFullyProtected: Boolean
        get() = hasBackgroundLocation && hasDeviceAdmin && isBatteryOptimizationDisabled && isAutoStartConfigured && hasSmsPermission && isFrpReady && hasAppPin

    val completedStepCount: Int
        get() = (if (hasBackgroundLocation) 1 else 0) +
                (if (hasDeviceAdmin) 1 else 0) +
                (if (isBatteryOptimizationDisabled) 1 else 0) +
                (if (isAutoStartConfigured) 1 else 0) +
                (if (hasSmsPermission) 1 else 0) +
                (if (isFrpReady) 1 else 0) +
                (if (hasAppPin) 1 else 0)
}

object ProtectionChecklistHelper {

    fun getProtectionState(context: Context): ProtectionChecklistState {
        val hasBgLoc = isBackgroundLocationGranted(context)
        val hasAdmin = isDeviceAdminActive(context)
        val isBatteryDisabled = isIgnoringBatteryOptimizations(context)
        val isAutoStartDone = isAutoStartConfigured(context)
        val hasSms = isSmsPermissionGranted(context)
        val lockScreenSecure = isLockScreenSecure(context)
        val googleAccount = hasGoogleAccount(context)
        val frpReady = lockScreenSecure && googleAccount
        val appPinSet = TokenStore.get(context).hasAppPin()

        return ProtectionChecklistState(
            hasBackgroundLocation = hasBgLoc,
            hasDeviceAdmin = hasAdmin,
            isBatteryOptimizationDisabled = isBatteryDisabled,
            isAutoStartConfigured = isAutoStartDone,
            hasSmsPermission = hasSms,
            isFrpReady = frpReady,
            isLockScreenSecure = lockScreenSecure,
            hasGoogleAccount = googleAccount,
            hasAppPin = appPinSet
        )
    }

    fun isLockScreenSecure(context: Context): Boolean {
        val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            keyguardManager.isDeviceSecure
        } else {
            keyguardManager.isKeyguardSecure
        }
    }

    fun hasGoogleAccount(context: Context): Boolean {
        return try {
            val am = AccountManager.get(context)
            val googleAccounts = am.getAccountsByType("com.google")
            if (googleAccounts.isNotEmpty()) return true

            val allAccounts = am.accounts
            val hasGoogle = allAccounts.any {
                it.type.contains("google", ignoreCase = true) ||
                it.name.contains("@gmail.com", ignoreCase = true) ||
                it.name.contains("@googlemail.com", ignoreCase = true)
            }
            if (hasGoogle) return true

            // On Android 8.0+ (API 26+), AccountManager hides account lists from apps for privacy unless GET_ACCOUNTS runtime permission is granted.
            // If GMS (Google Play Services) is installed on an Android device, a Google account was required during setup or Play Store use.
            isGooglePlayServicesInstalled(context)
        } catch (e: Exception) {
            isGooglePlayServicesInstalled(context)
        }
    }

    private fun isGooglePlayServicesInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo("com.google.android.gms", 0)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun isFrpReady(context: Context): Boolean {
        return isLockScreenSecure(context) && hasGoogleAccount(context)
    }

    fun isSmsPermissionGranted(context: Context): Boolean {
        val send = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val receive = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
        val phoneState = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        return send && receive && phoneState
    }

    fun isBackgroundLocationGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            fine || coarse
        }
    }

    fun isDeviceAdminActive(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager ?: return false
        val adminComponent = ComponentName(context, PhoneGuardAdminReceiver::class.java)
        if (dpm.isAdminActive(adminComponent)) return true
        return try {
            dpm.activeAdmins?.any { it.packageName == context.packageName } == true
        } catch (_: Exception) {
            false
        }
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun isAutoStartConfigured(context: Context): Boolean {
        return TokenStore.get(context).isAutoStartAcknowledged()
    }

    fun markAutoStartAcknowledged(context: Context) {
        TokenStore.get(context).setAutoStartAcknowledged(true)
    }

    fun openBatteryOptimizationSettings(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            try {
                val fallbackIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                    if (context !is android.app.Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                context.startActivity(fallbackIntent)
            } catch (_: Exception) {}
        }
    }

    fun openDeviceAdminSettings(context: Context) {
        val adminComponent = ComponentName(context, PhoneGuardAdminReceiver::class.java)
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager

        if (dpm != null && dpm.isAdminActive(adminComponent)) {
            try {
                val intent = Intent("android.settings.DEVICE_ADMIN_SETTINGS")
                if (context !is android.app.Activity) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return
            } catch (_: Exception) {
                try {
                    val fallback = Intent(Settings.ACTION_SECURITY_SETTINGS)
                    if (context !is android.app.Activity) {
                        fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(fallback)
                    return
                } catch (_: Exception) {}
            }
        }

        try {
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "PhoneGuard needs Device Admin rights to detect wrong PIN attempts and secure your device."
                )
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            try {
                val fallbackIntent = Intent(Settings.ACTION_SECURITY_SETTINGS)
                if (context !is android.app.Activity) {
                    fallbackIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
            } catch (_: Exception) {}
        }
    }

    fun openSecuritySettings(context: Context) {
        val lockScreenSecure = isLockScreenSecure(context)
        val googleAccount = hasGoogleAccount(context)

        val targetAction = when {
            !lockScreenSecure -> Settings.ACTION_SECURITY_SETTINGS
            !googleAccount -> Settings.ACTION_ADD_ACCOUNT
            else -> Settings.ACTION_SECURITY_SETTINGS
        }

        try {
            val intent = Intent(targetAction).apply {
                if (targetAction == Settings.ACTION_ADD_ACCOUNT) {
                    putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google"))
                }
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            try {
                val fallbackIntent = Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                    if (context !is android.app.Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                context.startActivity(fallbackIntent)
            } catch (_: Exception) {}
        }
    }
}

