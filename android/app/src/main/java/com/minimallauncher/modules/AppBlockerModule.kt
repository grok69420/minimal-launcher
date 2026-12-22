package com.minimallauncher.modules

import android.app.AppOpsManager
import android.app.SearchManager
import android.app.TimePickerDialog
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.bridge.ReadableArray
import com.facebook.react.bridge.UiThreadUtil
import com.minimallauncher.service.AppBlockerService
import com.minimallauncher.service.FocusAccessibilityService
import com.minimallauncher.service.FocusRules
import com.minimallauncher.service.Grayscale
import com.minimallauncher.service.NotificationFilterService
import com.minimallauncher.service.LauncherConfig
import com.minimallauncher.security.PinSecurity
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

class AppBlockerModule(reactContext: ReactApplicationContext) :
    ReactContextBaseJavaModule(reactContext) {

    companion object {
        const val PREFS_NAME = "AppBlocker"
        const val BLOCKED_APPS_KEY = "blockedApps"
        const val BLOCKING_ENABLED_KEY = "blockingEnabled"
        const val PIN_HASH_KEY = "pinHash"
        const val PIN_FAILURES_KEY = "pinFailures"
        const val PIN_LOCK_KEY = "pinLock"
        const val PIN_RESET_KEY = "pinReset"
        const val SETTING_PREFIX = "setting."
        const val ERR_STRICT = "ERR_STRICT"
        const val STRICT_MESSAGE = "Blocking can't be loosened until strict mode or the focus timer ends."
    }

    override fun getName(): String = "AppBlockerModule"

    private val worker = Executors.newSingleThreadExecutor()

    override fun invalidate() {
        worker.shutdown()
        super.invalidate()
    }

    /** True only in the "full" build, whose manifest declares the helper services. */
    private fun helperFeatures(): Boolean = try {
        reactApplicationContext.packageManager.getServiceInfo(
            android.content.ComponentName(reactApplicationContext, FocusAccessibilityService::class.java),
            0,
        )
        true
    } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
        false
    }

    override fun getConstants(): Map<String, Any> = mapOf("helperFeatures" to helperFeatures())

    private fun prefs() =
        reactApplicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Prefer launching from the current activity; fall back to the app context
    // with NEW_TASK so settings screens still open if no activity is attached.
    private fun launchIntent(intent: Intent) {
        val activity = reactApplicationContext.currentActivity
        if (activity != null) {
            activity.startActivity(intent)
        } else {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            reactApplicationContext.startActivity(intent)
        }
    }

    // ---- Blocklist --------------------------------------------------------

    @ReactMethod
    fun getBlockedApps(promise: Promise) {
        val blocked = prefs().getStringSet(BLOCKED_APPS_KEY, emptySet()) ?: emptySet()
        val arr = Arguments.createArray()
        blocked.forEach { arr.pushString(it) }
        promise.resolve(arr)
    }

    @ReactMethod
    fun setBlockedApps(packages: ReadableArray, promise: Promise) {
        val toBlock = mutableSetOf<String>()
        for (i in 0 until packages.size()) {
            packages.getString(i)?.let { toBlock.add(it) }
        }
        val prefs = prefs()
        val old = prefs.getStringSet(BLOCKED_APPS_KEY, emptySet()) ?: emptySet()
        if (FocusRules.relaxes(old, toBlock) && LauncherConfig.isStrictNow(prefs)) {
            promise.reject(ERR_STRICT, STRICT_MESSAGE)
            return
        }
        prefs.edit().putStringSet(BLOCKED_APPS_KEY, toBlock).apply()
        promise.resolve(null)
    }

    @ReactMethod
    fun isBlockingEnabled(promise: Promise) {
        promise.resolve(prefs().getBoolean(BLOCKING_ENABLED_KEY, true))
    }

    @ReactMethod
    fun setBlockingEnabled(enabled: Boolean, promise: Promise) {
        if (!enabled && LauncherConfig.isStrictNow(prefs())) {
            promise.reject(ERR_STRICT, STRICT_MESSAGE)
            return
        }
        prefs().edit().putBoolean(BLOCKING_ENABLED_KEY, enabled).apply()
        if (enabled) startService()
        promise.resolve(null)
    }

    // ---- Service control --------------------------------------------------

    private fun startService() {
        val intent = Intent(reactApplicationContext, AppBlockerService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            reactApplicationContext.startForegroundService(intent)
        } else {
            reactApplicationContext.startService(intent)
        }
    }

    @ReactMethod
    fun startBlockerService(promise: Promise) {
        try {
            if (!AppBlockerService.isRunning) startService()
            val handler = Handler(Looper.getMainLooper())
            val deadline = SystemClock.uptimeMillis() + 3_000L
            handler.post(object : Runnable {
                override fun run() {
                    when {
                        AppBlockerService.isRunning -> promise.resolve(true)
                        SystemClock.uptimeMillis() >= deadline ->
                            promise.reject("ERR_SERVICE", "The blocking service did not start.")
                        else -> handler.postDelayed(this, 100L)
                    }
                }
            })
        } catch (e: Exception) {
            promise.reject("ERR_SERVICE", e)
        }
    }

    // ---- Permission: Usage Access ----------------------------------------

    private fun usageStatsGranted(): Boolean {
        val appOps = reactApplicationContext
            .getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            reactApplicationContext.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    @ReactMethod
    fun hasUsageStatsPermission(promise: Promise) {
        promise.resolve(usageStatsGranted())
    }

    @ReactMethod
    fun openUsageStatsSettings(promise: Promise) {
        try {
            launchIntent(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            promise.resolve(null)
        } catch (e: Exception) {
            promise.reject("ERR_SETTINGS", e)
        }
    }

    // ---- Permission: Display over other apps (overlay) -------------------

    private fun overlayGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(reactApplicationContext)
        } else {
            true
        }
    }

    @ReactMethod
    fun hasOverlayPermission(promise: Promise) {
        promise.resolve(overlayGranted())
    }

    @ReactMethod
    fun openOverlaySettings(promise: Promise) {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${reactApplicationContext.packageName}")
            )
            launchIntent(intent)
            promise.resolve(null)
        } catch (e: Exception) {
            promise.reject("ERR_SETTINGS", e)
        }
    }

    // ---- Permission: Notifications (Android 13+) -------------------------

    private fun notificationsGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                reactApplicationContext,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @ReactMethod
    fun hasNotificationPermission(promise: Promise) {
        promise.resolve(notificationsGranted())
    }

    @ReactMethod
    fun requestNotificationPermission(promise: Promise) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val activity = reactApplicationContext.currentActivity
                if (activity != null) {
                    ActivityCompat.requestPermissions(
                        activity,
                        arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                        1001
                    )
                } else {
                    // No activity — open the app's notification settings instead.
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, reactApplicationContext.packageName)
                    launchIntent(intent)
                }
            }
            promise.resolve(null)
        } catch (e: Exception) {
            promise.reject("ERR_NOTIF", e)
        }
    }

    // ---- Permission: Battery optimization exemption ----------------------

    private fun batteryOptIgnored(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = reactApplicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isIgnoringBatteryOptimizations(reactApplicationContext.packageName)
        } else {
            true
        }
    }

    @ReactMethod
    fun isBatteryOptimizationIgnored(promise: Promise) {
        promise.resolve(batteryOptIgnored())
    }

    @ReactMethod
    @android.annotation.SuppressLint("BatteryLife")
    fun requestIgnoreBatteryOptimization(promise: Promise) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val intent = Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${reactApplicationContext.packageName}")
                )
                launchIntent(intent)
            }
            promise.resolve(null)
        } catch (e: Exception) {
            promise.reject("ERR_BATTERY", e)
        }
    }

    // ---- Permission: Default launcher ------------------------------------

    private fun defaultLauncherGranted(): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME) }
        val res = reactApplicationContext.packageManager
            .resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        return res?.activityInfo?.packageName == reactApplicationContext.packageName
    }

    @ReactMethod
    fun isDefaultLauncher(promise: Promise) {
        promise.resolve(defaultLauncherGranted())
    }

    @ReactMethod
    fun openHomeSettings(promise: Promise) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                launchIntent(Intent(Settings.ACTION_HOME_SETTINGS))
            } else {
                launchIntent(Intent(Settings.ACTION_SETTINGS))
            }
            promise.resolve(null)
        } catch (e: Exception) {
            promise.reject("ERR_SETTINGS", e)
        }
    }

    // ---- Aggregate permission snapshot -----------------------------------

    @ReactMethod
    fun getPermissionStatus(promise: Promise) {
        val map = Arguments.createMap().apply {
            putBoolean("usageStats", usageStatsGranted())
            putBoolean("focusRunning", LauncherConfig.focusUntil(prefs()) > System.currentTimeMillis())
            putBoolean("overlay", overlayGranted())
            putBoolean("notifications", notificationsGranted())
            putBoolean("batteryOptIgnored", batteryOptIgnored())
            putBoolean("defaultLauncher", defaultLauncherGranted())
            putBoolean("accessibility", accessibilityGranted())
        }
        promise.resolve(map)
    }

    // ---- Security PIN -----------------------------------------------------

    @ReactMethod
    fun hasPin(promise: Promise) {
        promise.resolve(!prefs().getString(PIN_HASH_KEY, null).isNullOrEmpty())
    }

    @ReactMethod
    fun setPin(pin: String, promise: Promise) {
        prefs().edit()
            .putString(PIN_HASH_KEY, PinSecurity.hash(pin))
            .remove(PIN_FAILURES_KEY)
            .remove(PIN_LOCK_KEY)
            .remove(PIN_RESET_KEY)
            .apply()
        promise.resolve(true)
    }

    /**
     * Resolves true or false. After 5 wrong PINs in a row it rejects with
     * code ERR_PIN_LOCKED and the wait in milliseconds as the message, and
     * keeps rejecting until the wait is over.
     */
    @ReactMethod
    fun verifyPin(pin: String, promise: Promise) {
        val prefs = prefs()
        val now = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val boot = bootCount()
        val remaining = PinSecurity.remainingLockMs(
            PinSecurity.decodeLock(prefs.getString(PIN_LOCK_KEY, null)), now, elapsed, boot,
        )
        if (remaining > 0) {
            promise.reject("ERR_PIN_LOCKED", remaining.toString())
            return
        }
        val stored = prefs.getString(PIN_HASH_KEY, null)
        if (PinSecurity.verify(pin, stored)) {
            val edit = prefs.edit().remove(PIN_FAILURES_KEY).remove(PIN_LOCK_KEY).remove(PIN_RESET_KEY)
            // Upgrade PINs saved by older builds to the salted hash.
            if (PinSecurity.isLegacy(stored)) edit.putString(PIN_HASH_KEY, PinSecurity.hash(pin))
            edit.apply()
            promise.resolve(true)
            return
        }
        val failures = prefs.getInt(PIN_FAILURES_KEY, 0) + 1
        val lockMs = PinSecurity.lockDurationMs(failures)
        prefs.edit()
            .putInt(PIN_FAILURES_KEY, failures)
            .putString(
                PIN_LOCK_KEY,
                if (lockMs > 0) PinSecurity.encodeLock(PinSecurity.Lock(lockMs, now, elapsed, boot)) else null,
            )
            .apply()
        if (lockMs > 0) promise.reject("ERR_PIN_LOCKED", lockMs.toString())
        else promise.resolve(false)
    }

    // Changes on every reboot (API 24+); null where unavailable.
    private fun bootCount(): Int? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Settings.Global.getInt(reactApplicationContext.contentResolver, Settings.Global.BOOT_COUNT, -1)
                .takeIf { it >= 0 }
        } else {
            null
        }

    private fun forgetPin() {
        prefs().edit()
            .remove(PIN_HASH_KEY)
            .remove(PIN_FAILURES_KEY)
            .remove(PIN_LOCK_KEY)
            .remove(PIN_RESET_KEY)
            .apply()
    }

    @ReactMethod
    fun clearPin(promise: Promise) {
        forgetPin()
        promise.resolve(true)
    }

    // A forgotten PIN: removable a day after asking, long enough that it is
    // no quick way around a block. Null if nobody asked.
    private fun resetWait(): Long? {
        val asked = PinSecurity.decodeLock(prefs().getString(PIN_RESET_KEY, null)) ?: return null
        return PinSecurity.remainingLockMs(
            asked, System.currentTimeMillis(), SystemClock.elapsedRealtime(), bootCount(),
        )
    }

    @ReactMethod
    fun getPinReset(promise: Promise) {
        promise.resolve((resetWait() ?: -1L).toDouble())
    }

    /** Starts the wait, unless one is running. Resolves the ms left. */
    @ReactMethod
    fun startPinReset(promise: Promise) {
        if (resetWait() == null) {
            val asked = PinSecurity.Lock(
                PinSecurity.RESET_WAIT_MS, System.currentTimeMillis(), SystemClock.elapsedRealtime(), bootCount(),
            )
            prefs().edit().putString(PIN_RESET_KEY, PinSecurity.encodeLock(asked)).apply()
        }
        promise.resolve((resetWait() ?: 0L).toDouble())
    }

    @ReactMethod
    fun finishPinReset(promise: Promise) {
        if (resetWait() != 0L) {
            promise.reject("ERR_PIN_WAIT", "The wait isn't over yet.")
            return
        }
        forgetPin()
        promise.resolve(true)
    }

    // ---- Time in apps today -------------------------------------------------

    /** Resolves {package: ms in front since midnight}; empty without usage access. */
    @ReactMethod
    fun getUsageToday(promise: Promise) {
        // Reads the whole day's events: off the thread all native modules share.
        try {
            worker.execute { readUsageToday(promise) }
        } catch (e: RejectedExecutionException) {
            promise.reject("ERR_USAGE", e)
        }
    }

    private fun readUsageToday(promise: Promise) {
        try {
            val map = Arguments.createMap()
            if (usageStatsGranted()) {
                val now = System.currentTimeMillis()
                val midnight = java.util.Calendar.getInstance().apply {
                    timeInMillis = now
                    set(java.util.Calendar.HOUR_OF_DAY, 0)
                    set(java.util.Calendar.MINUTE, 0)
                    set(java.util.Calendar.SECOND, 0)
                    set(java.util.Calendar.MILLISECOND, 0)
                }.timeInMillis
                val manager = reactApplicationContext.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
                val events = manager.queryEvents(midnight, now)
                val event = UsageEvents.Event()
                val steps = mutableListOf<FocusRules.UsageStep>()
                while (events.hasNextEvent()) {
                    events.getNextEvent(event)
                    val kind = when (event.eventType) {
                        UsageEvents.Event.ACTIVITY_RESUMED -> FocusRules.RESUMED
                        UsageEvents.Event.ACTIVITY_PAUSED -> FocusRules.PAUSED
                        UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                        UsageEvents.Event.DEVICE_SHUTDOWN -> FocusRules.OFF
                        else -> continue
                    }
                    steps.add(
                        FocusRules.UsageStep(event.timeStamp, kind, event.packageName.orEmpty(), event.className.orEmpty()),
                    )
                }
                FocusRules.timeInFront(steps, midnight, now).forEach { (pkg, ms) -> map.putDouble(pkg, ms.toDouble()) }
            }
            promise.resolve(map)
        } catch (e: Exception) {
            promise.reject("ERR_USAGE", e)
        }
    }

    // ---- Launcher settings ------------------------------------------------
    // JSON strings owned by JS. Kept in the blocker's prefs so the service
    // can read the parts it needs.

    @ReactMethod
    fun getSetting(key: String, promise: Promise) {
        promise.resolve(prefs().getString(SETTING_PREFIX + key, null))
    }

    @ReactMethod
    fun setSetting(key: String, value: String?, promise: Promise) {
        val prefs = prefs()
        // Strict mode can't be switched off while it is running.
        if (key == "launcher" && LauncherConfig.isStrictNow(prefs)) {
            val old = LauncherConfig.read(prefs)
            val next = LauncherConfig.parse(value)
            if (old.loosenedBy(next, System.currentTimeMillis())) {
                promise.reject(ERR_STRICT, STRICT_MESSAGE)
                return
            }
        }
        val edit = prefs.edit()
        if (value == null) edit.remove(SETTING_PREFIX + key) else edit.putString(SETTING_PREFIX + key, value)
        edit.apply()
        promise.resolve(true)
    }

    // ---- Timed blocks and the focus timer ---------------------------------

    @ReactMethod
    fun blockFor(packageName: String, minutes: Int, promise: Promise) {
        val now = System.currentTimeMillis()
        LauncherConfig.addTempBlock(prefs(), packageName, now + minutes * 60_000L, now)
        startService()
        promise.resolve(null)
    }

    @ReactMethod
    fun clearTempBlock(packageName: String, promise: Promise) {
        val prefs = prefs()
        val now = System.currentTimeMillis()
        if (LauncherConfig.isStrictNow(prefs, now)) {
            promise.reject(ERR_STRICT, STRICT_MESSAGE)
            return
        }
        val next = LauncherConfig.tempBlocks(prefs, now) - packageName
        prefs.edit().putStringSet(LauncherConfig.TEMP_BLOCKS_KEY, FocusRules.encodeTemp(next)).apply()
        promise.resolve(null)
    }

    /** Resolves {package: blocked-until in ms} for timed blocks still running. */
    @ReactMethod
    fun getTempBlocks(promise: Promise) {
        val map = Arguments.createMap()
        LauncherConfig.tempBlocks(prefs(), System.currentTimeMillis())
            .forEach { (pkg, until) -> map.putDouble(pkg, until.toDouble()) }
        promise.resolve(map)
    }

    @ReactMethod
    fun startFocusTimer(minutes: Int, promise: Promise) {
        val until = System.currentTimeMillis() + minutes * 60_000L
        prefs().edit()
            .putLong(LauncherConfig.FOCUS_UNTIL_KEY, until)
            .putBoolean(LauncherConfig.FOCUS_NOTIFIED_KEY, false)
            .apply()
        startService()
        promise.resolve(until.toDouble())
    }

    /** Stopping early is refused when the user turned strict mode on. */
    @ReactMethod
    fun stopFocusTimer(promise: Promise) {
        val prefs = prefs()
        if (LauncherConfig.read(prefs).strictModes.isNotEmpty()) {
            promise.reject(ERR_STRICT, "Strict mode is on, so the focus timer runs to the end.")
            return
        }
        prefs.edit().putLong(LauncherConfig.FOCUS_UNTIL_KEY, 0L).apply()
        promise.resolve(null)
    }

    /** Resolves {focusUntil, strict}. focusUntil is 0 when no timer runs. */
    @ReactMethod
    fun getFocusState(promise: Promise) {
        val prefs = prefs()
        val now = System.currentTimeMillis()
        val until = LauncherConfig.focusUntil(prefs)
        promise.resolve(
            Arguments.createMap().apply {
                putDouble("focusUntil", if (until > now) until.toDouble() else 0.0)
                putBoolean("strict", LauncherConfig.isStrictNow(prefs, now))
            },
        )
    }

    // ---- Accessibility helper ----------------------------------------------

    private fun accessibilityGranted(): Boolean {
        val enabled = Settings.Secure.getString(
            reactApplicationContext.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val me = android.content.ComponentName(reactApplicationContext, FocusAccessibilityService::class.java)
        return enabled.split(':').any {
            android.content.ComponentName.unflattenFromString(it) == me
        }
    }

    @ReactMethod
    fun isAccessibilityEnabled(promise: Promise) {
        promise.resolve(accessibilityGranted())
    }

    @ReactMethod
    fun openAccessibilitySettings(promise: Promise) {
        try {
            launchIntent(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            promise.resolve(null)
        } catch (e: Exception) {
            promise.reject("ERR_SETTINGS", e)
        }
    }

    /** "phone", "always" or "portrait"; see MainActivity.orientationFor. */
    @ReactMethod
    fun setRotation(rotation: String, promise: Promise) {
        val activity = reactApplicationContext.currentActivity
        if (activity == null) {
            promise.resolve(false)
            return
        }
        activity.runOnUiThread {
            try {
                activity.requestedOrientation = com.minimallauncher.MainActivity.orientationFor(rotation)
                promise.resolve(true)
            } catch (e: Exception) {
                promise.reject("ERR_ROTATION", e)
            }
        }
    }

    /** Rejects ERR_NO_ACCESSIBILITY when the helper is off or Android is older than 9. */
    @ReactMethod
    fun lockScreen(promise: Promise) {
        val service = FocusAccessibilityService.instance
        if (service != null && service.lockScreen()) promise.resolve(true)
        else promise.reject("ERR_NO_ACCESSIBILITY", "Turn on the focus helper in Accessibility settings.")
    }

    // ---- Notification filter -------------------------------------------------

    private fun notificationAccessGranted(): Boolean =
        androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(reactApplicationContext)
            .contains(reactApplicationContext.packageName)

    @ReactMethod
    fun isNotificationAccessEnabled(promise: Promise) {
        promise.resolve(notificationAccessGranted())
    }

    @ReactMethod
    fun openNotificationAccessSettings(promise: Promise) {
        try {
            launchIntent(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            promise.resolve(null)
        } catch (e: Exception) {
            promise.reject("ERR_SETTINGS", e)
        }
    }

    /** Resolves the hidden notifications as a JSON string, newest first. */
    @ReactMethod
    fun getFilteredNotifications(promise: Promise) {
        promise.resolve(prefs().getString(NotificationFilterService.FILTERED_KEY, "[]"))
    }

    @ReactMethod
    fun clearFilteredNotifications(promise: Promise) {
        prefs().edit().remove(NotificationFilterService.FILTERED_KEY).apply()
        promise.resolve(null)
    }

    // ---- Time picker --------------------------------------------------------

    /** Android's clock dialog. Resolves minutes after midnight, or -1 if cancelled. */
    @ReactMethod
    fun pickTime(minute: Int, clock12: Boolean, promise: Promise) {
        val activity = reactApplicationContext.currentActivity
        if (activity == null) {
            promise.resolve(-1)
            return
        }
        UiThreadUtil.runOnUiThread {
            try {
                // OK sets the time and then dismisses; Cancel only dismisses.
                var picked = -1
                TimePickerDialog(
                    activity,
                    { _, h, m -> picked = h * 60 + m },
                    minute / 60,
                    minute % 60,
                    !clock12,
                ).apply {
                    setOnDismissListener { promise.resolve(picked) }
                    show()
                }
            } catch (e: Exception) {
                promise.reject("ERR_TIME", e)
            }
        }
    }

    // ---- Touch feedback ---------------------------------------------------

    /**
     * A short vibration through the current screen's view, which needs no
     * permission and follows the user's touch vibration setting.
     */
    @ReactMethod
    fun haptic(kind: String) {
        val effect = if (kind == "reject" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        UiThreadUtil.runOnUiThread {
            reactApplicationContext.currentActivity?.window?.decorView?.performHapticFeedback(effect)
        }
    }

    // ---- Grayscale --------------------------------------------------------

    /** Whether the one-time adb grant for grayscale has been done. */
    @ReactMethod
    fun canSetGrayscale(promise: Promise) {
        promise.resolve(Grayscale.canWrite(reactApplicationContext))
    }

    @ReactMethod
    fun setGrayscale(on: Boolean, promise: Promise) {
        if (Grayscale.set(reactApplicationContext, on)) promise.resolve(true)
        else promise.reject("ERR_GRAYSCALE", "Grayscale needs a one-time permission from a computer.")
    }

    // ---- System default apps ----------------------------------------------

    @ReactMethod
    fun openDefault(kind: String, promise: Promise) {
        val intents = when (kind) {
            "clock" -> listOf(Intent(AlarmClock.ACTION_SHOW_ALARMS))
            "phone" -> listOf(Intent(Intent.ACTION_DIAL))
            "camera" -> listOf(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            "websearch" -> listOf(
                Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, ""),
                Intent(Intent.ACTION_ASSIST),
            )
            else -> return promise.reject("ERR_KIND", "Unknown kind: $kind")
        }
        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                reactApplicationContext.startActivity(intent)
                promise.resolve(null)
                return
            } catch (e: ActivityNotFoundException) {
                // try the next one
            }
        }
        promise.reject("ERR_LAUNCH", "No app for $kind")
    }

    // ---- Launch an app ----------------------------------------------------

    @ReactMethod
    fun launchApp(packageName: String, promise: Promise) {
        try {
            val intent = reactApplicationContext.packageManager
                .getLaunchIntentForPackage(packageName)
                ?: return promise.reject("ERR_LAUNCH", "App not found: $packageName")
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            reactApplicationContext.startActivity(intent)
            promise.resolve(null)
        } catch (e: Exception) {
            promise.reject("ERR_LAUNCH", e)
        }
    }
}
