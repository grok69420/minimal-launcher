package com.minimallauncher.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.minimallauncher.MainActivity

class AppBlockerService : Service() {

    companion object {
        private const val CHANNEL_ID = "launcher_blocker"
        private const val NOTIFICATION_ID = 1
        private const val POLL_INTERVAL_MS = 400L
        private const val PREFS_NAME = "AppBlocker"
        private const val FIRST_LOOKBACK_MS = 60 * 60 * 1000L
        private const val QUERY_OVERLAP_MS = 2000L
        private const val BLOCKED_APPS_KEY = "blockedApps"
        private const val BLOCKING_ENABLED_KEY = "blockingEnabled"

        private const val ACCENT = "#7C5CFF"
        private const val BG = "#0B0B10"
        private const val TEXT_DIM = "#8A8A99"
    }

    private lateinit var handler: Handler
    private lateinit var usageStatsManager: UsageStatsManager
    private lateinit var windowManager: WindowManager
    private var myPackageName: String = ""

    private var overlayView: View? = null
    private var overlayPackage: String? = null

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!polling) return
            try {
                checkAndBlock()
            } catch (e: RuntimeException) {
                // One bad tick (e.g. overlay permission revoked mid-use) must
                // not stop blocking for good; try again on the next tick.
            } finally {
                if (polling) handler.postDelayed(this, POLL_INTERVAL_MS)
            }
        }
    }

    // No app can be opened while the screen is off, so poll only while it
    // is on. Not gated on the lock screen: apps can show over it.
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = updatePolling()
    }
    private var receiverRegistered = false
    private var polling = false

    private fun updatePolling() {
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (BlockerPolicy.shouldPoll(power.isInteractive)) startPolling() else stopPolling()
    }

    private fun startPolling() {
        polling = true
        // Check at once (screen on, unlock, service restart): the user may be
        // opening a blocked app right now.
        handler.removeCallbacks(pollRunnable)
        handler.post(pollRunnable)
    }

    private fun stopPolling() {
        polling = false
        handler.removeCallbacks(pollRunnable)
    }

    override fun onCreate() {
        super.onCreate()
        handler = Handler(Looper.getMainLooper())
        usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        myPackageName = packageName
        createNotificationChannel()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        // Protected system broadcasts still reach a not-exported receiver.
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        updatePolling()
        return START_STICKY
    }

    private fun checkAndBlock() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(BLOCKING_ENABLED_KEY, true)) {
            removeOverlay()
            return
        }

        val foregroundPackage = getForegroundPackage() ?: return
        if (foregroundPackage == myPackageName) {
            removeOverlay()
            return
        }

        val blocked = prefs.getStringSet(BLOCKED_APPS_KEY, emptySet()) ?: emptySet()
        if (blocked.contains(foregroundPackage)) {
            showBlockOverlay(foregroundPackage)
        } else {
            removeOverlay()
        }
    }

    // Activities currently resumed: "package/class" -> (open instances, time
    // last resumed), kept across polls. Usage events only report changes, so
    // an app opened before this service (re)started, or one that comes back
    // from Recents, must be tracked here. Opening Recents resumes the launcher
    // without pausing the app; going back to the app then only pauses the
    // launcher, with no new resume event.
    // Counted per class, because two instances of one screen can overlap: a
    // new one resumes, then the old one stops or is finished. Every resume is
    // matched by exactly one pause, so stops are ignored.
    private class Resumed(var count: Int, var since: Long)
    private val resumed = HashMap<String, Resumed>()
    private var lastQueryEnd = 0L
    // Events can be recorded shortly after their time stamp, so each query
    // overlaps the last one; events already counted are skipped.
    private var seen = HashSet<String>()

    private fun getForegroundPackage(): String? {
        val now = System.currentTimeMillis()
        val start = if (lastQueryEnd == 0L) now - FIRST_LOOKBACK_MS else lastQueryEnd - QUERY_OVERLAP_MS
        val events = usageStatsManager.queryEvents(start, now)
        val event = UsageEvents.Event()
        val keepFrom = now - QUERY_OVERLAP_MS
        val nowSeen = HashSet<String>()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val type = event.eventType
            if (type != UsageEvents.Event.ACTIVITY_RESUMED && type != UsageEvents.Event.ACTIVITY_PAUSED) continue
            val id = "${event.timeStamp}/$type/${activityKey(event)}"
            if (event.timeStamp >= keepFrom) nowSeen.add(id)
            if (id in seen) continue
            when (type) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    val entry = resumed.getOrPut(activityKey(event)) { Resumed(0, 0L) }
                    entry.count++
                    entry.since = event.timeStamp
                }
                UsageEvents.Event.ACTIVITY_PAUSED -> {
                    val key = activityKey(event)
                    val entry = resumed[key] ?: continue
                    if (--entry.count <= 0) resumed.remove(key)
                }
            }
        }
        lastQueryEnd = now
        seen = nowSeen
        return resumed.maxByOrNull { it.value.since }?.key?.substringBefore('/')
    }

    private fun activityKey(event: UsageEvents.Event) = "${event.packageName}/${event.className}"

    // ---- Block overlay ----------------------------------------------------

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun labelFor(pkg: String): String {
        return try {
            val pm = packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            "This app"
        }
    }

    private fun showBlockOverlay(blockedPackage: String) {
        // Already covering this app — leave the existing overlay in place.
        if (overlayView != null && overlayPackage == blockedPackage) return
        if (overlayView != null) removeOverlay()

        val label = labelFor(blockedPackage)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor(BG))
            setPadding(dp(40), 0, dp(40), 0)
        }

        val icon = TextView(this).apply {
            text = "🔒" // lock
            textSize = 60f
            gravity = Gravity.CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        val title = TextView(this).apply {
            text = "Stay Focused"
            setTextColor(Color.WHITE)
            textSize = 30f
            setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL))
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, 0)
        }

        val subtitle = TextView(this).apply {
            text = "$label is blocked"
            setTextColor(Color.parseColor(TEXT_DIM))
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }

        val message = TextView(this).apply {
            text = "You set this app aside to protect your attention. Take a breath and get back to what matters."
            setTextColor(Color.parseColor(TEXT_DIM))
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(40))
        }

        val button = TextView(this).apply {
            text = "Return Home"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor(ACCENT))
            }
            setPadding(dp(48), dp(16), dp(48), dp(16))
            minHeight = dp(48)
            minWidth = dp(48)
            isFocusable = true
            setOnClickListener { goHomeAndClear() }
            // TalkBack announces it as a button.
            ViewCompat.setAccessibilityDelegate(this, object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = android.widget.Button::class.java.name
                }
            })
        }

        container.addView(icon)
        container.addView(title)
        container.addView(subtitle)
        container.addView(message)
        container.addView(button)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE
        )

        try {
            windowManager.addView(container, params)
            overlayView = container
            overlayPackage = blockedPackage
        } catch (e: Exception) {
            // Overlay permission not granted — fall back to bouncing home.
            overlayView = null
            overlayPackage = null
            bringLauncherToFront()
        }
    }

    private fun removeOverlay() {
        overlayView?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                // already detached
            }
        }
        overlayView = null
        overlayPackage = null
    }

    private fun goHomeAndClear() {
        removeOverlay()
        bringLauncherToFront()
    }

    private fun bringLauncherToFront() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // ignore — overlay already covers the blocked app
        }
    }

    // ---- Notification -----------------------------------------------------

    private fun buildNotification() =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Focus mode active")
            .setContentText("Distracting apps are being blocked")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Focus Mode",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Keeps distracting-app blocking active"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopPolling()
        if (receiverRegistered) {
            try {
                unregisterReceiver(screenReceiver)
            } catch (e: IllegalArgumentException) {
                // already unregistered
            }
            receiverRegistered = false
        }
        removeOverlay()
        super.onDestroy()
    }
}
