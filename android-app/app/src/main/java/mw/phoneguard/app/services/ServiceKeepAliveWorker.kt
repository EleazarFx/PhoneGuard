package mw.phoneguard.app.services

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import mw.phoneguard.app.data.storage.TokenStore
import java.util.concurrent.TimeUnit

/**
 * Periodically checks whether PhoneGuardService is active and revives it if terminated by the OS.
 */
class ServiceKeepAliveWorker(
    private val appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val tokenStore = TokenStore.get(appContext)
        if (!tokenStore.hasUserSession() || !tokenStore.hasDeviceRegistered()) {
            Log.d(TAG, "User not signed in / device not registered — skipping keep-alive check")
            return Result.success()
        }

        Log.d(TAG, "Executing periodic keep-alive health check for PhoneGuardService")
        try {
            val intent = Intent(appContext, PhoneGuardService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(appContext, intent)
            } else {
                appContext.startService(intent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restart PhoneGuardService in KeepAliveWorker: ${e.message}", e)
        }

        return Result.success()
    }

    companion object {
        private const val TAG = "ServiceKeepAliveWorker"
        private const val UNIQUE_WORK_NAME = "PhoneGuardServiceKeepAlive"

        fun schedulePeriodic(context: Context) {
            try {
                val constraints = Constraints.Builder().build()
                val request = PeriodicWorkRequestBuilder<ServiceKeepAliveWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .build()

                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniquePeriodicWork(
                        UNIQUE_WORK_NAME,
                        ExistingPeriodicWorkPolicy.KEEP,
                        request
                    )
                Log.i(TAG, "Scheduled periodic keep-alive watchdog (15-min interval)")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to schedule KeepAliveWorker: ${e.message}", e)
            }
        }

        fun cancel(context: Context) {
            try {
                WorkManager.getInstance(context.applicationContext)
                    .cancelUniqueWork(UNIQUE_WORK_NAME)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to cancel KeepAliveWorker: ${e.message}", e)
            }
        }
    }
}
