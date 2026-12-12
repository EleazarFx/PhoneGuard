package mw.phoneguard.app.services

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import mw.phoneguard.app.MainActivity
import mw.phoneguard.app.data.local.EventEntity
import mw.phoneguard.app.data.local.PhoneGuardDatabase
import mw.phoneguard.app.data.storage.TokenStore
import mw.phoneguard.app.data.sync.SyncManager

class PhoneGuardService : Service() {

    private val TAG = "PhoneGuardService"
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var locationTickerJob: Job? = null

    private var alertModeManager: AlertModeManager? = null
    private var snatchGuard: SnatchGuard? = null
    private var simReceiver: BroadcastReceiver? = null
    private var subscriptionListener: SubscriptionManager.OnSubscriptionsChangedListener? = null
    private var screenStateReceiver: ScreenStateReceiver? = null
    private var airplaneReceiver: BroadcastReceiver? = null

    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var offlineAutoLockJob: Job? = null
    private var isNetworkAvailable = true

    private val isSimChecking = java.util.concurrent.atomic.AtomicBoolean(false)
    private var lastSimAlertTimestamp = 0L

    var currentTrackingMode: TrackingMode = TrackingMode.NORMAL
        private set

    companion object {
        private const val CHANNEL_ID = "phoneguard_service"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START_ALERT_MODE = "mw.phoneguard.app.START_ALERT_MODE"
        const val ACTION_STOP_ALERT_MODE = "mw.phoneguard.app.STOP_ALERT_MODE"
        const val ACTION_TRIGGER_DECOY = "mw.phoneguard.app.TRIGGER_DECOY"
        const val ACTION_BOOT = "mw.phoneguard.app.BOOT"
        const val ACTION_SCREEN_LOCKED = "mw.phoneguard.app.SCREEN_LOCKED"
        const val ACTION_SCREEN_UNLOCKED = "mw.phoneguard.app.SCREEN_UNLOCKED"
        const val ACTION_NOT_UNLOCKED = "mw.phoneguard.app.NOT_UNLOCKED"
        const val ACTION_UNLOCKED = "mw.phoneguard.app.UNLOCKED"
        const val ACTION_FORCE_SIM_CHECK = "mw.phoneguard.app.FORCE_SIM_CHECK"
        const val ACTION_FORCE_WRONG_PIN = "mw.phoneguard.app.FORCE_WRONG_PIN"
        const val ACTION_OFFLINE_AUTOLOCK_CHANGED = "mw.phoneguard.app.OFFLINE_AUTOLOCK_CHANGED"

        const val ACTION_SET_TRACKING_MODE = "mw.phoneguard.app.SET_TRACKING_MODE"
        const val EXTRA_TRACKING_MODE = "mw.phoneguard.app.EXTRA_TRACKING_MODE"

        fun notifyOfflineAutoLockChanged(context: Context) {
            val intent = Intent(context, PhoneGuardService::class.java).apply {
                action = ACTION_OFFLINE_AUTOLOCK_CHANGED
            }
            safelyStartService(context, intent)
        }

        fun start(context: Context) {
            val intent = Intent(context, PhoneGuardService::class.java)
            safelyStartService(context, intent)
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, PhoneGuardService::class.java))
            } catch (e: Exception) {
                Log.e("PhoneGuardService", "Failed to stop service: ${e.message}", e)
            }
        }

        fun startOnBoot(context: Context) {
            val intent = Intent(context, PhoneGuardService::class.java).apply {
                action = ACTION_BOOT
            }
            safelyStartService(context, intent)
        }

        fun setAlertMode(context: Context, armed: Boolean) {
            val intent = Intent(context, PhoneGuardService::class.java).apply {
                action = if (armed) ACTION_START_ALERT_MODE else ACTION_STOP_ALERT_MODE
            }
            safelyStartService(context, intent)
        }

        fun setTrackingMode(context: Context, mode: TrackingMode) {
            val intent = Intent(context, PhoneGuardService::class.java).apply {
                action = ACTION_SET_TRACKING_MODE
                putExtra(EXTRA_TRACKING_MODE, mode.name)
            }
            safelyStartService(context, intent)
        }

        fun triggerDecoy(context: Context) {
            val intent = Intent(context, PhoneGuardService::class.java).apply {
                action = ACTION_TRIGGER_DECOY
            }
            safelyStartService(context, intent)
        }

        fun forceSimCheck(context: Context) {
            val intent = Intent(context, PhoneGuardService::class.java).apply {
                action = ACTION_FORCE_SIM_CHECK
            }
            safelyStartService(context, intent)
        }

        fun forceWrongPinTrigger(context: Context) {
            val intent = Intent(context, PhoneGuardService::class.java).apply {
                action = ACTION_FORCE_WRONG_PIN
            }
            safelyStartService(context, intent)
        }

        private fun safelyStartService(context: Context, intent: Intent) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.e("PhoneGuardService", "Failed to start service (action=${intent.action}): ${e.message}", e)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "Service onCreate — initializing Adaptive Protection")
        ServiceLogger.log(TAG, "Service onCreate — initializing Adaptive Protection")

        val storedModeName = TokenStore.get(applicationContext).getTrackingModeName()
        currentTrackingMode = try { TrackingMode.valueOf(storedModeName) } catch (_: Exception) { TrackingMode.NORMAL }

        createNotificationChannel()
        startForegroundWithTypes()
        registerSimReceiver()
        registerScreenStateReceiver()
        registerAirplaneModeReceiver()
        registerNetworkCallback()
        handleSimStateAsync()
        startAdaptiveLocationTicker()

        val tokenStore = TokenStore.get(applicationContext)
        if (tokenStore.isAlertModeArmed()) {
            val keyguardManager = getSystemService(KEYGUARD_SERVICE) as? KeyguardManager
            val isLocked = keyguardManager?.isDeviceLocked == true || keyguardManager?.isKeyguardLocked == true
            if (isLocked) {
                Log.i(TAG, "Alert Mode armed + locked — starting motion detection")
                startAlertMode()
            } else {
                Log.i(TAG, "Alert Mode armed but unlocked — motion detection standby")
                stopAlertMode()
            }
        } else {
            stopAlertMode()
        }

        updateCommandPollSchedule()
        ServiceKeepAliveWorker.schedulePeriodic(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i(TAG, "onStartCommand (action=${intent?.action})")
        ServiceLogger.log(TAG, "onStartCommand (action=${intent?.action})")

        startForegroundWithTypes()
        handleSimStateAsync()
        updateCommandPollSchedule()

        when (intent?.action) {
            ACTION_SET_TRACKING_MODE -> {
                val modeName = intent.getStringExtra(EXTRA_TRACKING_MODE) ?: TrackingMode.NORMAL.name
                val newMode = try { TrackingMode.valueOf(modeName) } catch (_: Exception) { TrackingMode.NORMAL }
                updateTrackingMode(newMode)
            }

            ACTION_BOOT -> {
                Log.w(TAG, "!!! DEVICE BOOT / RESTART DETECTED !!!")
                ServiceLogger.log(TAG, "DEVICE BOOT / RESTART DETECTED")
                val tokenStore = TokenStore.get(applicationContext)
                val deviceId = tokenStore.getDeviceId()
                if (deviceId != null) {
                    queueEvent(deviceId, "restart")
                }
            }

            ACTION_START_ALERT_MODE -> {
                val tokenStore = TokenStore.get(applicationContext)
                if (tokenStore.isAlertModeArmed()) {
                    val keyguardManager = getSystemService(KEYGUARD_SERVICE) as? KeyguardManager
                    val isLocked = keyguardManager?.isDeviceLocked == true || keyguardManager?.isKeyguardLocked == true
                    if (isLocked) {
                        startAlertMode()
                    } else {
                        stopAlertMode()
                    }
                }
            }

            ACTION_STOP_ALERT_MODE -> stopAlertMode()

            ACTION_FORCE_SIM_CHECK -> handleSimStateAsync()

            ACTION_OFFLINE_AUTOLOCK_CHANGED -> evaluateOfflineAutoLockTrigger()

            ACTION_FORCE_WRONG_PIN -> {
                Log.w(TAG, "Force wrong-PIN trigger executed")
                val tokenStore = TokenStore.get(applicationContext)
                val deviceId = tokenStore.getDeviceId() ?: "debug_device"
                queueEvent(deviceId, "wrong_pin")
                updateTrackingMode(TrackingMode.SUSPICIOUS)
            }

            ACTION_NOT_UNLOCKED -> {
                val tokenStore = TokenStore.get(applicationContext)
                if (tokenStore.isAlertModeArmed()) {
                    val keyguardManager = getSystemService(KEYGUARD_SERVICE) as? KeyguardManager
                    val isLocked = keyguardManager?.isDeviceLocked == true || keyguardManager?.isKeyguardLocked == true
                    if (isLocked && alertModeManager == null) {
                        startAlertMode()
                    }
                }
            }

            ACTION_UNLOCKED -> {
                if (alertModeManager != null) {
                    stopAlertMode()
                }
                snatchGuard?.stop()
                snatchGuard = null
                if (currentTrackingMode != TrackingMode.NORMAL) {
                    Log.i(TAG, "Device unlocked by owner — restoring tracking mode to NORMAL")
                    updateTrackingMode(TrackingMode.NORMAL)
                }
            }

            ACTION_TRIGGER_DECOY -> showDecoyFullScreen(applicationContext)
        }

        return START_STICKY
    }

    private fun startForegroundWithTypes() {
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                var types = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    types = types or android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    types = types or android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                }
                startForeground(NOTIFICATION_ID, notification, types)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start foreground service with types: ${e.message}", e)
            try {
                startForeground(NOTIFICATION_ID, notification)
            } catch (fallbackEx: Exception) {
                Log.e(TAG, "Fallback startForeground failed: ${fallbackEx.message}", fallbackEx)
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        Log.w(TAG, "PhoneGuardService onTaskRemoved — task cleared from recents. Scheduling restart alarm.")
        ServiceLogger.log(TAG, "Task removed — scheduling restart")

        try {
            val restartIntent = Intent(applicationContext, PhoneGuardService::class.java).apply {
                action = ACTION_BOOT
            }
            val pendingIntent = PendingIntent.getService(
                applicationContext,
                1,
                restartIntent,
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
            )
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as? android.app.AlarmManager
            alarmManager?.set(
                android.app.AlarmManager.RTC_WAKEUP,
                System.currentTimeMillis() + 1000L,
                pendingIntent
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule restart alarm on task removed: ${e.message}", e)
        }
    }

    private fun updateTrackingMode(newMode: TrackingMode) {
        if (currentTrackingMode == newMode) return
        val oldMode = currentTrackingMode
        currentTrackingMode = newMode
        TokenStore.get(applicationContext).saveTrackingModeName(newMode.name)
        Log.i(TAG, "Tracking mode changed: $oldMode -> $newMode (${newMode.description})")
        ServiceLogger.log(TAG, "Tracking mode updated to ${newMode.name}")

        updateForegroundNotification()
        restartAdaptiveLocationTicker()
    }

    private fun showDecoyFullScreen(context: Context) {
        try {
            val channelId = "phoneguard_urgent"
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    channelId,
                    "PhoneGuard Security Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Urgent security alerts and decoy lockouts"
                    enableVibration(true)
                }
                notificationManager.createNotificationChannel(channel)
            }

            val decoyIntent = Intent(context, DecoyShutdownActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val fullScreenPendingIntent = PendingIntent.getActivity(
                context,
                0,
                decoyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentTitle("Security Warning")
                .setContentText("Unauthorized threat detected. Securing device...")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setFullScreenIntent(fullScreenPendingIntent, true)
                .setAutoCancel(true)
                .build()

            notificationManager.notify(9999, notification)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to trigger full-screen decoy: ${e.message}", e)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        Log.w(TAG, "Service onDestroy — stopping receivers and timers")
        snatchGuard?.stop()
        snatchGuard = null
        stopAlertMode()
        unregisterSimReceiver()
        unregisterScreenStateReceiver()
        unregisterAirplaneModeReceiver()
        unregisterNetworkCallback()
        serviceScope.cancel()
        super.onDestroy()
    }

    // ─────────────────────────────────────────────────────────
    // Foreground Notification
    // ─────────────────────────────────────────────────────────

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AntiTheft is protecting your device",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows when PhoneGuard AntiTheft is actively protecting this phone"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val (title, text, priority) = when (currentTrackingMode) {
            TrackingMode.NORMAL -> Triple(
                "AntiTheft is protecting your device",
                "Normal Mode · Low-Power 15-min location check",
                NotificationCompat.PRIORITY_LOW
            )
            TrackingMode.SUSPICIOUS -> Triple(
                "PhoneGuard · SUSPICIOUS ACTIVITY",
                "High Accuracy 30s GPS Tracking active",
                NotificationCompat.PRIORITY_HIGH
            )
            TrackingMode.THEFT -> Triple(
                "PhoneGuard · THEFT TRACKING ACTIVE",
                "Live 15s GPS & Evidence Capture active",
                NotificationCompat.PRIORITY_MAX
            )
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setPriority(priority)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun updateForegroundNotification() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    // ─────────────────────────────────────────────────────────
    // SIM Change Receiver & Handler
    // ─────────────────────────────────────────────────────────

    private fun registerSimReceiver() {
        if (simReceiver != null) return

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                Log.d(TAG, "SIM Broadcast received: action=${intent?.action}")
                handleSimStateAsync()
            }
        }

        val filter = IntentFilter().apply {
            addAction("android.intent.action.SIM_STATE_CHANGED")
            addAction("android.telephony.action.SIM_CARD_STATE_CHANGED")
            addAction("android.telephony.action.SIM_APPLICATION_STATE_CHANGED")
            addAction("android.telephony.action.DEFAULT_SUBSCRIPTION_CHANGED")
            addAction("android.telephony.action.DEFAULT_DATA_SUBSCRIPTION_CHANGED")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(receiver, filter)
        }
        simReceiver = receiver

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val sm = getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
                if (sm != null) {
                    val listener = object : SubscriptionManager.OnSubscriptionsChangedListener() {
                        override fun onSubscriptionsChanged() {
                            Log.d(TAG, "SubscriptionManager.onSubscriptionsChanged triggered")
                            handleSimStateAsync()
                        }
                    }
                    sm.addOnSubscriptionsChangedListener(listener)
                    subscriptionListener = listener
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not register OnSubscriptionsChangedListener: ${e.message}")
        }
    }

    private fun unregisterSimReceiver() {
        simReceiver?.let {
            try { unregisterReceiver(it) } catch (_: Exception) {}
            simReceiver = null
        }
        subscriptionListener?.let { listener ->
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    val sm = getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
                    sm?.removeOnSubscriptionsChangedListener(listener)
                }
            } catch (_: Exception) {}
            subscriptionListener = null
        }
    }

    private fun registerScreenStateReceiver() {
        if (screenStateReceiver != null) return
        val receiver = ScreenStateReceiver()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(receiver, filter)
        }
        screenStateReceiver = receiver
    }

    private fun unregisterScreenStateReceiver() {
        screenStateReceiver?.let {
            try { unregisterReceiver(it) } catch (_: Exception) {}
            screenStateReceiver = null
        }
    }

    private fun registerAirplaneModeReceiver() {
        if (airplaneReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_AIRPLANE_MODE_CHANGED) {
                    val isAirplaneModeOn = intent.getBooleanExtra("state", false)
                    if (isAirplaneModeOn) {
                        serviceScope.launch {
                            val tokenStore = TokenStore.get(applicationContext)
                            val deviceId = tokenStore.getDeviceId() ?: "unknown_device"
                            val db = PhoneGuardDatabase.get(applicationContext)
                            var event = EventEntity(
                                deviceId = deviceId,
                                type = "tamper",
                                timestamp = System.currentTimeMillis(),
                                captureStatus = "pending_capture"
                            )
                            event = EvidenceCapturer(applicationContext).captureAndAttachEvidence(event, capturePhoto = false)
                            db.eventDao().upsert(event)
                            Log.w(TAG, "Logged airplane mode tamper event")
                        }
                        updateTrackingMode(TrackingMode.SUSPICIOUS)
                    }
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_AIRPLANE_MODE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(receiver, filter)
        }
        airplaneReceiver = receiver
    }

    private fun unregisterAirplaneModeReceiver() {
        airplaneReceiver?.let {
            try { unregisterReceiver(it) } catch (_: Exception) {}
            airplaneReceiver = null
        }
    }

    private fun handleSimStateAsync() {
        if (!isSimChecking.compareAndSet(false, true)) {
            Log.d(TAG, "SIM check already in progress — suppressing duplicate check request")
            return
        }
        serviceScope.launch(Dispatchers.IO) {
            try {
                for (attempt in 1..8) {
                    val simDetails = SimHelper.extractSimDetails(applicationContext)
                    if (simDetails.isLoaded()) {
                        handleSimStateWithDetails(simDetails)
                        return@launch
                    }
                    if (attempt < 8) {
                        Log.d(TAG, "SIM card details not loaded yet (attempt $attempt/8). Retrying in 4s...")
                        delay(4000L)
                    }
                }
                Log.w(TAG, "SIM card details unavailable after 8 boot attempts")
            } catch (e: Exception) {
                Log.e(TAG, "Error in handleSimState: ${e.message}", e)
            } finally {
                isSimChecking.set(false)
            }
        }
    }

    private suspend fun handleSimStateWithDetails(simDetails: SimDetails) {
        val tokenStore = TokenStore.get(applicationContext)
        val deviceId = tokenStore.getDeviceId() ?: return

        if (!tokenStore.hasOriginalSimIdentity()) {
            tokenStore.saveOriginalSimIdentity(
                simDetails.operators,
                simDetails.countries,
                simDetails.codes,
                simDetails.subscriptions
            )
            tokenStore.saveSimIdentity(
                simDetails.operatorName,
                simDetails.countryIso,
                simDetails.operatorCode,
                simDetails.subscriptionId
            )
            Log.i(TAG, "Original SIM identity baseline established: codes=${simDetails.codes}, subs=${simDetails.subscriptions}")
            return
        }

        val originalCodes = tokenStore.getOriginalSimCodes() ?: emptySet()
        val originalOperators = tokenStore.getOriginalSimOperators() ?: emptySet()
        val originalSubscriptions = tokenStore.getOriginalSimSubscriptions() ?: emptySet()

        val originalSubEntries = originalSubscriptions.filter { 
            it.startsWith("subId:") || it.startsWith("cardId:") || it.startsWith("cardStr:") || it.startsWith("iccid:") 
        }.toSet()

        var hasUnauthorizedSim = false
        if (simDetails.simList.isNotEmpty() && originalSubEntries.isNotEmpty()) {
            for (sim in simDetails.simList) {
                val simSubEntries = sim.entries.filter { 
                    it.startsWith("subId:") || it.startsWith("cardId:") || it.startsWith("cardStr:") || it.startsWith("iccid:") 
                }.toSet()

                val isSimTrusted = simSubEntries.isNotEmpty() && simSubEntries.intersect(originalSubEntries).isNotEmpty()
                if (!isSimTrusted) {
                    Log.w(TAG, "Active SIM in slot ${sim.slotIndex} (subId=${sim.subId}, carrier=${sim.carrierName}) is NOT in trusted baseline: $simSubEntries")
                    hasUnauthorizedSim = true
                    break
                }
            }
        }

        val matchesCode = simDetails.codes.isNotEmpty() && originalCodes.isNotEmpty() &&
                simDetails.codes.intersect(originalCodes).isNotEmpty()
        val matchesOperator = simDetails.operators.isNotEmpty() && originalOperators.isNotEmpty() &&
                simDetails.operators.intersect(originalOperators).isNotEmpty()

        val matchesOriginal = if (originalSubEntries.isNotEmpty() && simDetails.simList.isNotEmpty()) {
            !hasUnauthorizedSim
        } else if (simDetails.simList.isEmpty()) {
            // No active SIM inserted or detected — suppress false foreign SIM alert
            true
        } else {
            matchesCode || matchesOperator
        }

        Log.d(TAG, "SIM Check: simCount=${simDetails.simList.size}, hasUnauthorizedSim=$hasUnauthorizedSim, matchesOriginal=$matchesOriginal, originalSubEntries=$originalSubEntries")

        if (matchesOriginal) {
            val lastAlerted = tokenStore.getLastAlertedSimCodes()
            if (lastAlerted != null) {
                tokenStore.clearLastAlertedSimCodes()
            }
            if (currentTrackingMode == TrackingMode.SUSPICIOUS) {
                Log.i(TAG, "Trusted SIM state confirmed — restoring tracking mode to NORMAL")
                updateTrackingMode(TrackingMode.NORMAL)
            }
            tokenStore.saveSimIdentity(
                simDetails.operatorName,
                simDetails.countryIso,
                simDetails.operatorCode,
                simDetails.subscriptionId
            )
            Log.d(TAG, "SIM matches trusted original identity: ${simDetails.codes}")
            return
        }

        val currentSignature = simDetails.codes + simDetails.subscriptions
        val lastAlerted = tokenStore.getLastAlertedSimCodes()
        val now = System.currentTimeMillis()

        if ((lastAlerted != null && lastAlerted == currentSignature) || (now - lastSimAlertTimestamp < 60_000L)) {
            Log.d(TAG, "Foreign SIM change already alerted for signature $currentSignature (cooldown active)")
            return
        }

        // Reserve signature & timestamp IMMEDIATELY before starting location fetch or SMS dispatch to prevent race conditions
        lastSimAlertTimestamp = now
        tokenStore.saveLastAlertedSimCodes(currentSignature)

        Log.w(TAG, "!!! FOREIGN SIM CHANGE DETECTED !!! Escalating to SUSPICIOUS mode.")
        queueEvent(deviceId, "sim_change")
        updateTrackingMode(TrackingMode.SUSPICIOUS)

        val deviceName = "${Build.MANUFACTURER.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }} ${Build.MODEL}"
        val opInfo = if (simDetails.operatorName.isNotBlank()) "${simDetails.operatorName} (${simDetails.operatorCode})"
                     else if (simDetails.operatorCode.isNotBlank()) simDetails.operatorCode
                     else "Foreign SIM"

        val location = withTimeoutOrNull(8000L) {
            AdaptiveLocationManager.fetchLocation(applicationContext)
        } ?: AdaptiveLocationManager.fallbackLocationManager(applicationContext)

        val mapsLink = AdaptiveLocationManager.formatMapsUrl(location)

        val alertMessage = "PhoneGuard ALERT: Foreign SIM inserted! Device: $deviceName. SIM: $opInfo. Loc: $mapsLink"

        var smsSent = false
        for (attempt in 1..3) {
            smsSent = SmsSender.sendAlertToTrustedContacts(applicationContext, alertMessage, bypassRateLimit = true)
            if (smsSent) break
            Log.w(TAG, "SMS dispatch attempt $attempt failed (cellular network registering?). Retrying in 4s...")
            delay(4000L)
        }

        if (smsSent) {
            tokenStore.saveSimIdentity(
                simDetails.operatorName,
                simDetails.countryIso,
                simDetails.operatorCode,
                simDetails.subscriptionId
            )
            Log.i(TAG, "Unauthorized SIM change SMS alert dispatched successfully")
        } else {
            Log.e(TAG, "Failed to dispatch SIM change alert SMS after 3 attempts — clearing alert signature for retry")
            tokenStore.clearLastAlertedSimCodes()
            lastSimAlertTimestamp = 0L
        }

        triggerDecoy(applicationContext)
    }

    private fun getActiveSubscriptionId(): String {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val sm = getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? android.telephony.SubscriptionManager
                if (sm != null) {
                    @Suppress("MissingPermission")
                    val activeList = sm.activeSubscriptionInfoList
                    if (!activeList.isNullOrEmpty()) {
                        return activeList.joinToString(",") { sub ->
                            val carrier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) sub.carrierId else sub.simSlotIndex
                            "${sub.subscriptionId}:$carrier"
                        }
                    }
                }
            }
        } catch (_: Exception) {}
        return ""
    }

    private fun queueEvent(deviceId: String, type: String) {
        serviceScope.launch {
            try {
                val db = PhoneGuardDatabase.get(applicationContext)
                var event = EventEntity(
                    deviceId = deviceId,
                    type = type,
                    timestamp = System.currentTimeMillis(),
                    captureStatus = "pending_capture",
                    clientSeq = System.currentTimeMillis()
                )
                event = EvidenceCapturer(applicationContext).captureAndAttachEvidence(event)
                db.eventDao().upsert(event)
                SyncManager(applicationContext).syncPendingEvents()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to queue $type event", e)
            }
        }
    }

    fun startAlertMode() {
        if (alertModeManager != null) return
        alertModeManager = AlertModeManager(applicationContext) {
            onMotionDetected()
        }.also { it.start() }

        updateNotificationToArmed()
    }

    fun stopAlertMode() {
        snatchGuard?.stop()
        snatchGuard = null
        alertModeManager?.stop()
        alertModeManager = null
        updateNotificationToNormal()
    }

    private fun onMotionDetected() {
        val tokenStore = TokenStore.get(applicationContext)
        val deviceId = tokenStore.getDeviceId() ?: return

        Log.w(TAG, "Motion detected — queuing snatch event and escalating to SUSPICIOUS mode")
        updateTrackingMode(TrackingMode.SUSPICIOUS)

        serviceScope.launch {
            try {
                val db = PhoneGuardDatabase.get(applicationContext)
                var event = EventEntity(
                    deviceId = deviceId,
                    type = "snatch",
                    timestamp = System.currentTimeMillis(),
                    captureStatus = "pending_capture",
                    clientSeq = System.nanoTime()
                )
                event = EvidenceCapturer(applicationContext).captureAndAttachEvidence(event)
                db.eventDao().upsert(event)
                SyncManager(applicationContext).syncPendingEvents()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to queue snatch event", e)
            }
        }

        if (snatchGuard == null) {
            snatchGuard = SnatchGuard(applicationContext).also { it.start() }
        }
    }

    private fun restartAdaptiveLocationTicker() {
        locationTickerJob?.cancel()
        locationTickerJob = null
        startAdaptiveLocationTicker()
    }

    private fun startAdaptiveLocationTicker() {
        if (locationTickerJob?.isActive == true) return
        locationTickerJob = serviceScope.launch {
            while (isActive) {
                val mode = currentTrackingMode
                try {
                    val tokenStore = TokenStore.get(applicationContext)
                    val deviceId = tokenStore.getDeviceId()

                    if (deviceId != null && (tokenStore.isPeriodicLocationEnabled() || mode != TrackingMode.NORMAL)) {
                        val location = AdaptiveLocationManager.fetchLocation(applicationContext, mode)
                        val checkResult = AdaptiveLocationManager.evaluateLocationMovement(location, mode, applicationContext)

                        when (checkResult) {
                            is LocationCheckResult.Dispatch -> {
                                var event = EventEntity(
                                    deviceId = deviceId,
                                    type = "location_ping",
                                    timestamp = System.currentTimeMillis(),
                                    captureStatus = "adaptive_${mode.name.lowercase()}",
                                    clientSeq = System.currentTimeMillis()
                                )

                                val capturePhoto = mode == TrackingMode.THEFT
                                event = EvidenceCapturer(applicationContext).captureAndAttachEvidence(event, capturePhoto = capturePhoto)

                                val db = PhoneGuardDatabase.get(applicationContext)
                                db.eventDao().upsert(event)
                                Log.i(TAG, "Adaptive Location Ping [${mode.name}]: lat=${event.lat}, lng=${event.lng}, moved=${"%.1f".format(checkResult.distanceMovedMeters)}m")

                                val syncSuccess = try {
                                    SyncManager(applicationContext).syncPendingEvents()
                                    true
                                } catch (e: Exception) {
                                    Log.e(TAG, "Sync error on location ping: ${e.message}")
                                    false
                                }

                                // Fallback SMS if internet/server fails during Suspicious or Theft Mode
                                if (!syncSuccess && mode != TrackingMode.NORMAL) {
                                    if (snatchGuard?.isAlarmActive == true && mode == TrackingMode.SUSPICIOUS) {
                                        Log.i(TAG, "SnatchGuard active — suppressing adaptive location fallback SMS to prevent duplicate alert")
                                    } else {
                                        val mapsUrl = AdaptiveLocationManager.formatMapsUrl(location)
                                        val deviceName = "${Build.MANUFACTURER.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }} ${Build.MODEL}"
                                        val batteryStr = event.battery?.let { "$it%" } ?: "Unknown"
                                        val smsMessage = "PhoneGuard ALERT (${mode.name}): Device: $deviceName. Bat: $batteryStr. Loc: $mapsUrl"
                                        Log.w(TAG, "Dispatching offline fallback SMS location alert to emergency contacts")
                                        SmsSender.sendAlertToTrustedContacts(applicationContext, smsMessage, bypassRateLimit = (mode == TrackingMode.THEFT))
                                    }
                                }
                            }

                            is LocationCheckResult.Stationary -> {
                                Log.d(TAG, "Location stationary: ${checkResult.reason}. Suppressing redundant GPS update.")
                            }

                            is LocationCheckResult.PermissionDenied -> {
                                Log.w(TAG, "Adaptive location skipped: missing location permissions")
                            }

                            is LocationCheckResult.LocationUnavailable -> {
                                Log.w(TAG, "Adaptive location unavailable from Fused/Legacy providers")
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Adaptive Location Ticker error: ${e.message}", e)
                }

                delay(mode.intervalMs)
            }
        }
    }

    private fun updateNotificationToArmed() {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("PhoneGuard · Alert Mode Armed")
            .setContentText("Motion detection active (${currentTrackingMode.description})")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()

        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun updateNotificationToNormal() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    // ─────────────────────────────────────────────────────────
    // Offline Auto-Lock Network Monitoring
    // ─────────────────────────────────────────────────────────

    private fun registerNetworkCallback() {
        if (networkCallback != null) return
        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (connectivityManager == null) return

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                Log.i(TAG, "Network connection available")
                isNetworkAvailable = true
                cancelOfflineAutoLockTimer()
            }

            override fun onLost(network: Network) {
                Log.w(TAG, "Network connection lost")
                isNetworkAvailable = false
                evaluateOfflineAutoLockTrigger()
            }

            override fun onUnavailable() {
                Log.w(TAG, "Network connection unavailable")
                isNetworkAvailable = false
                evaluateOfflineAutoLockTrigger()
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                connectivityManager?.registerDefaultNetworkCallback(callback)
            } else {
                val builder = NetworkRequest.Builder()
                connectivityManager?.registerNetworkCallback(builder.build(), callback)
            }
            networkCallback = callback

            @Suppress("DEPRECATION")
            val activeNetwork = connectivityManager?.activeNetworkInfo
            @Suppress("DEPRECATION")
            isNetworkAvailable = activeNetwork != null && activeNetwork.isConnected
            if (!isNetworkAvailable) {
                evaluateOfflineAutoLockTrigger()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register network callback: ${e.message}")
        }
    }

    private fun unregisterNetworkCallback() {
        networkCallback?.let {
            try {
                connectivityManager?.unregisterNetworkCallback(it)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to unregister network callback: ${e.message}")
            }
            networkCallback = null
        }
        cancelOfflineAutoLockTimer()
    }

    private fun cancelOfflineAutoLockTimer() {
        offlineAutoLockJob?.cancel()
        offlineAutoLockJob = null
    }

    private fun evaluateOfflineAutoLockTrigger() {
        val tokenStore = TokenStore.get(applicationContext)
        if (!tokenStore.isOfflineAutoLockEnabled()) {
            cancelOfflineAutoLockTimer()
            return
        }

        if (isNetworkAvailable) {
            cancelOfflineAutoLockTimer()
            return
        }

        if (offlineAutoLockJob?.isActive == true) {
            return
        }

        val timeoutMinutes = tokenStore.getOfflineAutoLockTimeoutMinutes()
        val timeoutMs = timeoutMinutes * 60 * 1000L
        Log.w(TAG, "Device offline while Offline Auto-Lock enabled. Starting $timeoutMinutes minute countdown.")

        offlineAutoLockJob = serviceScope.launch {
            delay(timeoutMs)
            if (!isNetworkAvailable && tokenStore.isOfflineAutoLockEnabled()) {
                executeOfflineLockdown()
            }
        }
    }

    private fun executeOfflineLockdown() {
        Log.w(TAG, "Offline Auto-Lock triggered after timeout! Locking device...")
        ServiceLogger.log(TAG, "Offline Auto-Lock triggered — locking device")

        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val adminComponent = ComponentName(applicationContext, PhoneGuardAdminReceiver::class.java)

        if (dpm != null && dpm.isAdminActive(adminComponent)) {
            try {
                dpm.lockNow()
                Log.i(TAG, "Device screen locked via DevicePolicyManager.lockNow()")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to lock device via DPM: ${e.message}")
            }
        } else {
            Log.e(TAG, "DeviceAdmin not active; cannot lock screen")
        }

        updateTrackingMode(TrackingMode.SUSPICIOUS)

        serviceScope.launch {
            try {
                val tokenStore = TokenStore.get(applicationContext)
                val deviceId = tokenStore.getDeviceId() ?: "unknown_device"
                val db = PhoneGuardDatabase.get(applicationContext)
                var event = EventEntity(
                    deviceId = deviceId,
                    type = "offline_autolock",
                    timestamp = System.currentTimeMillis(),
                    captureStatus = "pending_capture"
                )
                event = EvidenceCapturer(applicationContext).captureAndAttachEvidence(event, capturePhoto = false)
                db.eventDao().upsert(event)
                Log.w(TAG, "Logged offline_autolock tamper event")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to log offline_autolock event: ${e.message}")
            }
        }
    }

    private fun updateCommandPollSchedule() {
        val keyguardManager = getSystemService(KEYGUARD_SERVICE) as? KeyguardManager
        val isLocked = keyguardManager?.isDeviceLocked == true || keyguardManager?.isKeyguardLocked == true
        if (isLocked) {
            CommandPollWorker.schedule60sPoll(applicationContext)
        } else {
            CommandPollWorker.cancel60sPoll(applicationContext)
            CommandPollWorker.schedulePeriodicPoll(applicationContext)
        }
    }
}
