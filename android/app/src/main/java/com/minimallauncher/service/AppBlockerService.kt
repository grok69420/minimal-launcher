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
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.minimallauncher.MainActivity

class AppBlockerService : Service() {

    companion object {
        @Volatile
        var isRunning = false
            private set

        private const val CHANNEL_ID = "launcher_blocker"
        private const val NOTIFICATION_ID = 1
        private const val POLL_INTERVAL_MS = 400L
        private const val PREFS_NAME = "AppBlocker"
        private const val FIRST_LOOKBACK_MS = 60 * 60 * 1000L
        private const val QUERY_OVERLAP_MS = 60_000L
        private const val BLOCKED_APPS_KEY = "blockedApps"
        private const val BLOCKING_ENABLED_KEY = "blockingEnabled"

        private const val ACCENT = "#7C5CFF"
        private const val BG = "#0B0B10"
        private const val TEXT_DIM = "#8A8A99"
        private const val ORANGE = "#FF5A1F"
        private const val INK = "#141414"
        private const val DONE_CHANNEL_ID = "launcher_focus_done"
        private const val DONE_NOTIFICATION_ID = 2
        private const val KIND_BLOCK = "block"
        private const val KIND_DELAY = "delay"
        private const val KIND_TIME_UP = "timeUp"
    }

    private lateinit var handler: Handler
    private lateinit var usageStatsManager: UsageStatsManager
    private lateinit var windowManager: WindowManager
    private var myPackageName: String = ""

    private var overlayView: View? = null
    private var overlayPackage: String? = null
    private var overlayKind: String? = null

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
        try {
            startForeground(NOTIFICATION_ID, buildNotification())
            isRunning = true
        } catch (_: RuntimeException) {
            isRunning = false
            stopSelf(startId)
            return START_NOT_STICKY
        }
        updatePolling()
        return START_STICKY
    }

    // What the user is doing in the current app, for the per-app rules.
    private var currentApp: String? = null
    private var delayPassed: String? = null
    private var sessionStart = 0L
    private var sessionLimitMs = 0L

    // Screens that sit briefly on top of an app (permission prompts) must
    // not count as leaving it. Not "android": that is also the "choose a
    // home app" picker Home opens before a default launcher is set, and the
    // block screen must not stay over it.
    private val passThrough = setOf(
        "com.android.systemui",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
    )

    private fun checkAndBlock() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        notifyFocusDone(prefs, now)
        val focusRunning = LauncherConfig.focusUntil(prefs) > now
        val config = LauncherConfig.read(prefs)
        val foregroundPackage = getForegroundPackage()
        if (foregroundPackage != null && foregroundPackage !in passThrough) {
            applyGrayscale(config, foregroundPackage)
        }
        if (!prefs.getBoolean(BLOCKING_ENABLED_KEY, true) && !focusRunning) {
            currentApp = null
            removeOverlay()
            removeTimerBar()
            return
        }

        if (foregroundPackage == null || foregroundPackage in passThrough) return
        if (foregroundPackage != currentApp) onAppChanged(prefs, config, foregroundPackage, now)
        if (foregroundPackage == myPackageName) {
            removeOverlay()
            removeTimerBar()
            return
        }

        val blocked = prefs.getStringSet(BLOCKED_APPS_KEY, emptySet()) ?: emptySet()
        if (FocusRules.isBlocked(foregroundPackage, blocked, LauncherConfig.tempBlocks(prefs, now), now)) {
            removeTimerBar()
            showBlockOverlay(foregroundPackage)
            return
        }
        if (outsideEssentials(config, foregroundPackage)) {
            removeTimerBar()
            showBlockOverlay(foregroundPackage, "It isn’t one of your essential apps. You can change them in the launcher’s blocklist.")
            return
        }

        val rule = config.rules[foregroundPackage] ?: AppRule()
        if (rule.delaySec > 0 && delayPassed != foregroundPackage) {
            showDelayOverlay(foregroundPackage, rule.delaySec)
            return
        }
        if (rule.timerMin > 0) {
            if (sessionLimitMs == 0L) {
                sessionStart = now
                sessionLimitMs = rule.timerMin * 60_000L
            }
            val elapsed = now - sessionStart
            if (elapsed >= sessionLimitMs) {
                removeTimerBar()
                showTimeUpOverlay(foregroundPackage, elapsed)
                return
            }
            removeOverlay()
            showTimerBar(FocusRules.timerFraction(elapsed, sessionLimitMs))
            return
        }
        removeTimerBar()
        removeOverlay()
    }

    // Asked again only when the app or the settings change, not on every poll.
    private var essentialsKey: Pair<LauncherConfig, String>? = null
    private var essentialsBlock = false

    private fun outsideEssentials(config: LauncherConfig, pkg: String): Boolean {
        val key = essentialsKey
        if (key == null || key.first !== config || key.second != pkg) {
            essentialsBlock = EssentialApps.blocks(this, config, pkg)
            essentialsKey = config to pkg
        }
        return essentialsBlock
    }

    private fun onAppChanged(prefs: android.content.SharedPreferences, config: LauncherConfig, next: String, now: Long) {
        val left = currentApp
        if (left != null && left != myPackageName) {
            val exit = config.rules[left]?.exitBlockMin ?: 0
            if (exit > 0) LauncherConfig.addTempBlock(prefs, left, now + exit * 60_000L, now)
        }
        currentApp = next
        delayPassed = null
        sessionStart = 0L
        sessionLimitMs = 0L
    }

    // Last grayscale state this service set, so the setting is only written
    // when it changes.
    private var grayApplied: Boolean? = null

    private fun applyGrayscale(config: LauncherConfig, foreground: String) {
        val wanted = Grayscale.wanted(config.grayscale, config.grayApps, foreground)
        if (wanted == null) {
            // Switched off in the launcher: undo what this service did.
            if (grayApplied == true) Grayscale.set(this, false)
            grayApplied = null
            return
        }
        if (wanted == grayApplied) return
        if (Grayscale.set(this, wanted)) grayApplied = wanted
    }

    private fun notifyFocusDone(prefs: android.content.SharedPreferences, now: Long) {
        val until = LauncherConfig.focusUntil(prefs)
        if (until == 0L || until > now || prefs.getBoolean(LauncherConfig.FOCUS_NOTIFIED_KEY, true)) return
        prefs.edit().putBoolean(LauncherConfig.FOCUS_NOTIFIED_KEY, true).apply()
        val notification = NotificationCompat.Builder(this, DONE_CHANNEL_ID)
            .setContentTitle("Focus session done")
            .setContentText("Nice work. Take a short break.")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            getSystemService(NotificationManager::class.java)?.notify(DONE_NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            // notifications not allowed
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
    // Some launchers (Android 14 Recents) resume twice without a pause, so a
    // count can stay above zero after the app has left. An entry paused after
    // its last resume therefore only counts as the foreground when no entry
    // without such a pause is left.
    private class Resumed(var count: Int, var since: Long, var pausedAt: Long = 0L)
    private val resumed = HashMap<String, Resumed>()
    private var lastQueryEnd = 0L
    private var lastTop: String? = null
    // Events can be recorded long after their time stamp (seen on Android
    // 13 and 14 emulators: up to about 22 s, so an app opened just before the
    // blocker started was never covered), so each query overlaps the last one by
    // QUERY_OVERLAP_MS; events already counted are skipped.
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
                    if (--entry.count <= 0) resumed.remove(key) else entry.pausedAt = maxOf(entry.pausedAt, event.timeStamp)
                }
            }
        }
        val first = lastQueryEnd == 0L
        lastQueryEnd = now
        seen = nowSeen
        val clean = resumed.filter { it.value.pausedAt <= it.value.since }.ifEmpty { resumed }
        val top = clean.maxByOrNull { it.value.since }?.key?.substringBefore('/')
        if (first || top != lastTop) {
            android.util.Log.i("AppBlockerService", "foreground=$top resumed=" +
                resumed.entries.sortedBy { it.value.since }.joinToString { "${it.key}x${it.value.count}@${now - it.value.since}ms" })
            lastTop = top
        }
        return top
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

    private fun showBlockOverlay(
        blockedPackage: String,
        reason: String = "You set this app aside to protect your attention. Take a breath and get back to what matters.",
    ) {
        // Already covering this app — leave the existing overlay in place.
        if (overlayView != null && overlayPackage == blockedPackage && overlayKind == KIND_BLOCK) return
        if (overlayView != null) removeOverlay()

        val label = labelFor(blockedPackage)

        // Back on the block screen does the same as Return Home, so the
        // phone's Back button never leaves the user stuck.
        val container = object : LinearLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP) goHomeAndClear()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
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
            text = reason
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
            overlayKind = KIND_BLOCK
            // Android 13+ with predictive back sends Back here instead of
            // as a key event.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val callback = OnBackInvokedCallback { goHomeAndClear() }
                container.findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    callback,
                )
            }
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
        overlayKind = null
    }

    private fun goHomeAndClear() {
        removeOverlay()
        bringLauncherToFront()
    }

    private fun bringLauncherToFront() {
        // A Home intent, so the launcher also returns to its home screen
        // instead of whatever screen it was last left on.
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_HOME)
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

    // ---- Mindful pause and time's-up screens --------------------------------

    private fun overlayType() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
    }

    private fun pillButton(label: String, primary: Boolean, onClick: () -> Unit) = TextView(this).apply {
        text = label
        setTextColor(Color.parseColor(if (primary) ORANGE else INK))
        textSize = 17f
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            cornerRadius = dp(28).toFloat()
            if (primary) setColor(Color.parseColor(INK)) else setStroke(dp(2), Color.parseColor(INK))
        }
        setPadding(dp(24), dp(16), dp(24), dp(16))
        minHeight = dp(56)
        isFocusable = true
        setOnClickListener { onClick() }
        ViewCompat.setAccessibilityDelegate(this, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = android.widget.Button::class.java.name
            }
        })
    }

    /** A full-screen orange prompt over an app. Back goes home. */
    private fun showPrompt(pkg: String, kind: String, build: (LinearLayout) -> Unit) {
        if (overlayView != null && overlayPackage == pkg && overlayKind == kind) return
        if (overlayView != null) removeOverlay()
        val container = object : LinearLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP) goHomeAndClear()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor(ORANGE))
            setPadding(dp(32), 0, dp(32), 0)
        }
        build(container)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE
        )
        try {
            windowManager.addView(container, params)
            overlayView = container
            overlayPackage = pkg
            overlayKind = kind
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                container.findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    OnBackInvokedCallback { goHomeAndClear() },
                )
            }
        } catch (e: Exception) {
            overlayView = null
            overlayPackage = null
            overlayKind = null
            bringLauncherToFront()
        }
    }

    private fun promptText(text: String, size: Float, bold: Boolean, topDp: Int) = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor(INK))
        textSize = size
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(topDp), 0, 0)
    }

    private fun spacer(heightDp: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(heightDp))
    }

    private fun showDelayOverlay(pkg: String, seconds: Int) {
        if (overlayKind == KIND_DELAY && overlayPackage == pkg) return
        val label = labelFor(pkg)
        showPrompt(pkg, KIND_DELAY) { box ->
            box.addView(promptText("Take a breath.", 40f, true, 0))
            box.addView(promptText("Do you want to open $label right now?", 18f, false, 12))
            box.addView(spacer(40))
            box.addView(pillButton("Go home", true) { goHomeAndClear() })
            box.addView(spacer(12))
            val open = pillButton("Open $label in $seconds", false) {}
            open.isEnabled = false
            open.alpha = 0.5f
            box.addView(open)
            var left = seconds
            val tick = object : Runnable {
                override fun run() {
                    if (overlayView !== box) return
                    left--
                    if (left > 0) {
                        open.text = "Open $label in $left"
                        handler.postDelayed(this, 1000)
                    } else {
                        open.text = "Open $label"
                        open.isEnabled = true
                        open.alpha = 1f
                        open.setOnClickListener {
                            delayPassed = pkg
                            removeOverlay()
                        }
                    }
                }
            }
            handler.postDelayed(tick, 1000)
        }
    }

    private fun showTimeUpOverlay(pkg: String, elapsedMs: Long) {
        val label = labelFor(pkg)
        val minutes = (elapsedMs / 60_000L).coerceAtLeast(1)
        showPrompt(pkg, KIND_TIME_UP) { box ->
            box.addView(promptText("Time's up.", 40f, true, 0))
            box.addView(promptText("You've spent $minutes min in $label.", 18f, false, 12))
            box.addView(spacer(40))
            box.addView(pillButton("Close $label", true) { goHomeAndClear() })
            box.addView(spacer(12))
            box.addView(pillButton("5 more minutes", false) {
                sessionLimitMs += 5 * 60_000L
                removeOverlay()
            })
        }
    }

    // ---- In-app timer bar ---------------------------------------------------

    private var timerBar: View? = null
    private var timerFill: View? = null

    private fun showTimerBar(fraction: Float) {
        if (timerBar == null) {
            val bar = android.widget.FrameLayout(this).apply {
                setBackgroundColor(Color.parseColor("#33141414"))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
            val fill = View(this).apply {
                setBackgroundColor(Color.parseColor(ORANGE))
                pivotX = 0f
            }
            bar.addView(fill, android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            ))
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                dp(4),
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP
                // Just below the status bar, which draws over app overlays.
                y = statusBarHeight()
            }
            try {
                windowManager.addView(bar, params)
                timerBar = bar
                timerFill = fill
            } catch (e: Exception) {
                return
            }
        }
        timerFill?.scaleX = fraction
    }

    @android.annotation.SuppressLint("DiscouragedApi", "InternalInsetResource")
    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun removeTimerBar() {
        timerBar?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                // already detached
            }
        }
        timerBar = null
        timerFill = null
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
            val done = NotificationChannel(
                DONE_CHANNEL_ID,
                "Focus timer",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Tells you when a focus session ends"
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(done)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isRunning = false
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
        removeTimerBar()
        super.onDestroy()
    }
}
