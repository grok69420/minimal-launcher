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
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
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

        /** Length of a minute of an app's timer and daily limit. Device tests shorten it. */
        @Volatile
        internal var minuteMs = 60_000L

        /** The app in front when the blocker last looked, for device tests. */
        @Volatile
        internal var lastChecked: String? = null
            private set

        private const val CHANNEL_ID = "launcher_blocker"
        private const val NOTIFICATION_ID = 1
        // Long enough for a slow phone to show the block screen.
        private const val HIDDEN_AFTER_MS = 4_000L
        private const val POLL_INTERVAL_MS = 400L
        private const val PREFS_NAME = "AppBlocker"
        private const val FIRST_LOOKBACK_MS = 60 * 60 * 1000L
        private const val QUERY_OVERLAP_MS = 60_000L
        private const val BLOCKED_APPS_KEY = "blockedApps"

        private val MODE_NAMES = mapOf("focus" to "Focus", "evening" to "Evening", "sleep" to "Sleep", "free" to "Free time")
        private const val KIND_BLOCK = "block"
        private const val KIND_DELAY = "delay"
        private const val KIND_TIME_UP = "timeUp"
        private const val KIND_DAILY = "daily"
        private const val DAILY_REREAD_MS = 30_000L
    }

    private lateinit var handler: Handler

    // Asks Android which app is in front. That reads a minute of usage events,
    // several times a second, and now and then takes long enough (37 ms on an
    // Android 15 emulator) to skip frames if the main thread waits for it.
    private lateinit var usageThread: HandlerThread
    private lateinit var usageHandler: Handler
    private lateinit var usageStatsManager: UsageStatsManager
    private lateinit var windowManager: WindowManager
    private var myPackageName: String = ""

    private var overlayView: View? = null
    private var overlayPackage: String? = null
    private var overlayKind: String? = null

    /**
     * The app in front, how long it was used today if it has a daily limit, and
     * the other apps on screen with it in split screen.
     */
    private class Foreground(val pkg: String?, val usedTodayMs: Long, val beside: Set<String>)

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!polling) return
            val round = pollRound
            usageHandler.post {
                val foreground = try {
                    val front = getForegroundPackage()
                    Result.success(Foreground(front, front?.let { usedToday(it) } ?: 0L, beside))
                } catch (e: RuntimeException) {
                    Result.failure(e)
                }
                handler.post { finishPoll(round, foreground) }
            }
        }
    }

    // Goes up whenever polling starts or stops, so an answer that was asked for
    // before that is dropped and never leaves two polls running side by side.
    private var pollRound = 0

    private fun finishPoll(round: Int, foreground: Result<Foreground>) {
        if (!polling || round != pollRound) return
        try {
            val front = foreground.getOrThrow()
            checkAndBlock(front.pkg, front.usedTodayMs, front.beside)
            lastChecked = front.pkg
        } catch (e: RuntimeException) {
            // One bad tick (e.g. overlay permission revoked mid-use) must
            // not stop blocking for good; try again on the next tick.
        } finally {
            if (polling) handler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
        }
    }

    // No app can be opened while the screen is off, so poll only while it
    // is on. Not gated on the lock screen: apps can show over it.
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_TIME_CHANGED) ClockGuard.check(context) else updatePolling()
        }
    }
    private var receiverRegistered = false
    private var polling = false

    private fun updatePolling() {
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (BlockerPolicy.shouldPoll(power.isInteractive)) startPolling() else stopPolling()
    }

    private fun startPolling() {
        polling = true
        pollRound++
        session.screenOn(SystemClock.elapsedRealtime())
        // Time with the screen off is not time in the app.
        usageHandler.post { dailyRead = null }
        // Check at once (screen on, unlock, service restart): the user may be
        // opening a blocked app right now.
        handler.removeCallbacks(pollRunnable)
        handler.post(pollRunnable)
    }

    private fun stopPolling() {
        polling = false
        pollRound++
        session.screenOff(SystemClock.elapsedRealtime())
        handler.removeCallbacks(pollRunnable)
    }

    override fun onCreate() {
        super.onCreate()
        handler = Handler(Looper.getMainLooper())
        usageThread = HandlerThread("foreground-app").apply { start() }
        usageHandler = Handler(usageThread.looper)
        usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        myPackageName = packageName
        createNotificationChannel()
        FocusTimerEnd.createChannel(this)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_CHANGED)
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
    private val session = AppSession()

    // Whether the current app was really open, not only behind a prompt.
    private var appOpened = false

    // Screens that sit briefly on top of an app (permission prompts) must
    // not count as leaving it. Not "android": that is also the "choose a
    // home app" picker Home opens before a default launcher is set, and the
    // block screen must not stay over it.
    private val passThrough = setOf(
        "com.android.systemui",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
    )

    private fun checkAndBlock(foregroundPackage: String?, usedTodayMs: Long, beside: Set<String>) {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ClockGuard.check(this)
        val now = System.currentTimeMillis()
        FocusTimerEnd.notifyIfDone(this, now)
        val config = LauncherConfig.read(prefs)
        if (foregroundPackage != null && foregroundPackage !in passThrough) {
            applyGrayscale(config, foregroundPackage)
        }
        val paused = !LauncherConfig.isBlockingOn(prefs, now)
        if (paused != shownPaused) {
            shownPaused = paused
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification())
        }
        if (paused) {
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

        val always = prefs.getStringSet(BLOCKED_APPS_KEY, emptySet()) ?: emptySet()
        val inMode = LauncherConfig.modeBlocksNow(prefs, now)
        val timed = LauncherConfig.tempBlocks(prefs, now)
        if (FocusRules.isBlocked(foregroundPackage, always + inMode, timed, now)) {
            removeTimerBar()
            if (overlayPackage != foregroundPackage || overlayKind != KIND_BLOCK) {
                showBlockOverlay(foregroundPackage, blockReason(prefs, config, foregroundPackage, always, timed, now))
            }
            return
        }
        if (outsideEssentials(config, foregroundPackage)) {
            removeTimerBar()
            if (overlayPackage != foregroundPackage || overlayKind != KIND_BLOCK) {
                showBlockOverlay(foregroundPackage, blockReason(prefs, config, foregroundPackage, always, timed, now))
            }
            return
        }

        // Split screen: tapping the other half doesn't tell us anything, so a
        // blocked app there is covered as well.
        val other = if (foregroundPackage in homeApps) null else beside.firstOrNull {
            it != myPackageName && it !in passThrough && it !in homeApps &&
                (FocusRules.isBlocked(it, always + inMode, timed, now) || EssentialApps.blocks(this, config, it))
        }
        if (other != null) {
            removeTimerBar()
            if (overlayPackage != other || overlayKind != KIND_BLOCK) {
                showBlockOverlay(other, blockReason(prefs, config, other, always, timed, now))
            }
            return
        }

        val rule = config.rules[foregroundPackage] ?: AppRule()
        if (FocusRules.dailyLimitReached(rule.dailyMin, usedTodayMs, minuteMs)) {
            removeTimerBar()
            showDailyLimitOverlay(foregroundPackage, rule.dailyMin)
            return
        }
        if (rule.delaySec > 0 && delayPassed != foregroundPackage) {
            showDelayOverlay(foregroundPackage, rule.delaySec)
            return
        }
        if (rule.timerMin > 0) {
            val elapsed = session.elapsed(SystemClock.elapsedRealtime(), rule.timerMin * minuteMs)
            if (elapsed >= session.limitMs) {
                removeTimerBar()
                showTimeUpOverlay(foregroundPackage, elapsed)
                return
            }
            appOpened = true
            removeOverlay()
            showTimerBar(FocusRules.timerFraction(elapsed, session.limitMs))
            return
        }
        appOpened = true
        removeTimerBar()
        removeOverlay()
    }

    // Android's settings hold a stand-in home screen too, but are an app here.
    private val homeApps by lazy {
        val settings = Intent(android.provider.Settings.ACTION_SETTINGS).resolveActivity(packageManager)
        EssentialApps.homeApps(this) - setOfNotNull(settings?.packageName)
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
        // Not after only seeing a prompt: trying a blocked app must not start
        // its wait all over again.
        if (left != null && left != myPackageName && appOpened) {
            val exit = config.rules[left]?.exitBlockMin ?: 0
            if (exit > 0) LauncherConfig.addTempBlock(prefs, left, now + exit * 60_000L, now)
        }
        currentApp = next
        delayPassed = null
        appOpened = false
        session.reset()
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
    private class Resumed(var count: Int, var since: Long, var pausedAt: Long = 0L, var goneAt: Long = 0L)
    // Everything from here to getForegroundPackage is used on usageThread only.
    private val resumed = HashMap<String, Resumed>()
    private var lastQueryEnd = 0L
    private var lastQueryElapsed = 0L
    private var lastTop: String? = null
    private var lastTopKey: String? = null
    private var beside = emptySet<String>()
    // Events can be recorded long after their time stamp (seen on Android
    // 13 and 14 emulators: up to about 22 s, so an app opened just before the
    // blocker started was never covered), so each query overlaps the last one by
    // QUERY_OVERLAP_MS; events already counted are skipped.
    private var seen = HashSet<String>()

    private fun getForegroundPackage(): String? {
        val now = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        // The phone's clock was changed, and Android moves the times of past
        // events along with it. Look back afresh: carrying on from the old time
        // would see nothing until the clock got there again.
        var before: String? = null
        if (lastQueryEnd != 0L && FocusRules.clockMoved(now - lastQueryEnd, elapsed - lastQueryElapsed)) {
            before = lastTopKey
            resumed.clear()
            seen = HashSet()
            lastQueryEnd = 0L
        }
        lastQueryElapsed = elapsed
        val start = if (lastQueryEnd == 0L) now - FIRST_LOOKBACK_MS else lastQueryEnd - QUERY_OVERLAP_MS
        val events = usageStatsManager.queryEvents(start, now)
        val event = UsageEvents.Event()
        val keepFrom = now - QUERY_OVERLAP_MS
        val nowSeen = HashSet<String>()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val type = event.eventType
            if (type !in setOf(
                    UsageEvents.Event.ACTIVITY_RESUMED,
                    UsageEvents.Event.ACTIVITY_PAUSED,
                    UsageEvents.Event.ACTIVITY_STOPPED,
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                )
            ) continue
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
                // Only for split screen: such an entry is not on screen any more,
                // even if its pause was never reported (a crash).
                UsageEvents.Event.ACTIVITY_STOPPED -> resumed[activityKey(event)]?.goneAt = event.timeStamp
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> resumed.values.forEach { it.goneAt = event.timeStamp }
            }
        }
        // Nothing since: the app in front then still is.
        if (before != null && resumed.isEmpty()) resumed[before] = Resumed(1, now)
        val first = lastQueryEnd == 0L
        lastQueryEnd = now
        seen = nowSeen
        val clean = resumed.filter { it.value.pausedAt <= it.value.since }.ifEmpty { resumed }
        lastTopKey = clean.maxByOrNull { it.value.since }?.key
        val top = lastTopKey?.substringBefore('/')
        // Android pauses the app you leave before it resumes the next one, so two
        // apps resumed at once are both on screen.
        beside = clean.filter { it.value.pausedAt <= it.value.since && it.value.goneAt < it.value.since }
            .mapTo(HashSet()) { it.key.substringBefore('/') }.apply { remove(top) }
        if (first || top != lastTop) {
            android.util.Log.i("AppBlockerService", "foreground=$top resumed=" +
                resumed.entries.sortedBy { it.value.since }.joinToString { "${it.key}x${it.value.count}@${now - it.value.since}ms" })
            lastTop = top
        }
        return top
    }

    private class DailyRead(val pkg: String, val usedMs: Long, val at: Long, val day: Long)
    private var dailyRead: DailyRead? = null

    /**
     * Time in [pkg] today, or 0 if it has no daily limit. Reads the day's
     * events when the app comes to the front and every DAILY_REREAD_MS after;
     * in between it adds the time since, because the app is still in front.
     */
    private fun usedToday(pkg: String): Long {
        val rule = LauncherConfig.read(getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)).rules[pkg]
        if (rule == null || rule.dailyMin <= 0) {
            dailyRead = null
            return 0L
        }
        val now = System.currentTimeMillis()
        val day = UsageToday.midnight(now)
        val read = dailyRead?.takeIf { it.pkg == pkg && it.day == day && now - it.at in 0 until DAILY_REREAD_MS }
            ?: DailyRead(pkg, UsageToday.read(usageStatsManager, now)[pkg] ?: 0L, now, day).also { dailyRead = it }
        return read.usedMs + now - read.at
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

    private fun clock(at: Long, clock12: Boolean): String =
        java.text.SimpleDateFormat(if (clock12) "h:mm a" else "HH:mm", java.util.Locale.US).format(java.util.Date(at))

    /** Why the app is blocked, and until when if that is known. */
    private fun blockReason(
        prefs: android.content.SharedPreferences,
        config: LauncherConfig,
        pkg: String,
        always: Set<String>,
        timed: Map<String, Long>,
        now: Long,
    ): String {
        val label = labelFor(pkg)
        if (pkg in always) return "$label is blocked. You set it aside to protect your attention."
        val current = config.currentMode(now)
        val timer = LauncherConfig.focusUntil(prefs)
        // The timer adds Focus to the current mode. If both block the app, the current mode is named.
        val byCurrent = pkg in (config.modeBlocks[current] ?: emptySet())
        val byMode = byCurrent || pkg in LauncherConfig.modeBlocksNow(prefs, now)
        val mode = if (byCurrent) current else "focus"
        val modeEnds = when {
            !byMode -> 0L
            !byCurrent -> timer
            else -> config.modeEnds(now).let { if (it != 0L && current == "focus") maxOf(it, timer) else it }
        }
        val until = maxOf(modeEnds, timed[pkg] ?: 0L)
        if (!byMode && until <= now) return "$label isn’t one of your essential apps. You can change them in the launcher’s blocklist."
        // A mode without a known end outlasts any timed block.
        if (byMode && modeEnds == 0L || until <= now) return "$label is blocked while ${MODE_NAMES[mode]} is on."
        // The mode after this one may block the app too, so promise nothing more for a mode.
        return if (byMode && modeEnds >= until) "$label is blocked while ${MODE_NAMES[mode]} is on, until ${clock(until, config.clock12)}."
        else "$label is blocked until ${clock(until, config.clock12)}."
    }

    private fun showBlockOverlay(blockedPackage: String, reason: String) {
        // Already covering this app: leave the existing overlay in place.
        if (overlayView != null && overlayPackage == blockedPackage && overlayKind == KIND_BLOCK) return
        showPrompt(blockedPackage, KIND_BLOCK) { box ->
            box.addView(promptText("Stay focused.", 40f, true, 0))
            box.addView(promptText(reason, 18f, false, 16))
            box.addView(spacer(48))
            box.addView(pillButton("Return Home", true) { goHomeAndClear() })
        }
        leaveIfHidden()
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

    // ---- Full-screen prompts: block, mindful pause, time's up ---------------

    private fun overlayType() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
    }

    private fun pillButton(label: String, primary: Boolean, onClick: () -> Unit) = TextView(this).apply {
        text = label
        setTextColor(Color.parseColor(if (primary) Palette.BG else Palette.GOLD))
        textSize = 17f
        if (primary) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            cornerRadius = dp(28).toFloat()
            if (primary) setColor(Color.parseColor(Palette.GOLD)) else setStroke(dp(1), Color.parseColor(Palette.GOLD))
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

    /** The app's title font; the phone's serif if it can't be read. */
    private val titleFont by lazy {
        runCatching { Typeface.createFromAsset(assets, "fonts/Marcellus.ttf") }.getOrDefault(Typeface.SERIF)
    }

    /** A full-screen prompt over an app. Back goes home, so nobody gets stuck. */
    private fun showPrompt(pkg: String, kind: String, build: (LinearLayout) -> Unit) {
        if (overlayView != null && overlayPackage == pkg && overlayKind == kind) return
        if (overlayView != null) removeOverlay()
        // Scrolls, so the buttons stay reachable with large text or on a
        // phone held sideways.
        val container = object : ScrollView(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP) goHomeAndClear()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            isFillViewport = true
            setBackgroundColor(Color.parseColor(Palette.BG))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(36), dp(48), dp(36), dp(48))
        }
        build(box)
        container.addView(box)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE
        ).apply {
            // Cover the whole screen, so none of the app shows behind the
            // status bar, the navigation bar or the camera cutout.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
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

    /**
     * Android's settings, and any app that asks for it, make Android hide other
     * apps' windows while they are on screen. A window that is hidden never gets
     * the focus: then leave the app instead of covering it.
     */
    private fun leaveIfHidden() {
        val shown = overlayView ?: return
        var focused = shown.hasWindowFocus()
        shown.viewTreeObserver.addOnWindowFocusChangeListener { focused = focused || it }
        handler.postDelayed({ if (!focused && overlayView === shown) goHomeAndClear() }, HIDDEN_AFTER_MS)
    }

    private fun promptText(text: String, size: Float, title: Boolean, topDp: Int) = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor(if (title) Palette.TEXT else Palette.DIM))
        textSize = size
        if (title) {
            typeface = titleFont
            // With large text on a narrow phone, shrink rather than break a word in two.
            val room = resources.displayMetrics.widthPixels - dp(72)
            val longest = text.split(" ").maxOf { paint.measureText(it) }
            if (longest > room) setTextSize(TypedValue.COMPLEX_UNIT_PX, this.textSize * room / longest)
        }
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
            box.addView(promptText("Do you want to open $label right now?", 18f, false, 16))
            box.addView(spacer(48))
            box.addView(pillButton("Go home", true) { goHomeAndClear() })
            box.addView(spacer(12))
            val open = pillButton("Open $label in $seconds", false) {}
            open.isEnabled = false
            open.alpha = 0.5f
            box.addView(open)
            var left = seconds
            val tick = object : Runnable {
                override fun run() {
                    if (!box.isAttachedToWindow) return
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
            box.addView(promptText("You've spent $minutes min in $label.", 18f, false, 16))
            box.addView(spacer(48))
            box.addView(pillButton("Close $label", true) { goHomeAndClear() })
            box.addView(spacer(12))
            box.addView(pillButton("5 more minutes", false) {
                session.extend(SystemClock.elapsedRealtime(), 5 * 60_000L)
                removeOverlay()
            })
        }
    }

    private fun showDailyLimitOverlay(pkg: String, limitMin: Int) {
        if (overlayKind == KIND_DAILY && overlayPackage == pkg) return
        val label = labelFor(pkg)
        showPrompt(pkg, KIND_DAILY) { box ->
            box.addView(promptText("That’s all for today.", 40f, true, 0))
            box.addView(promptText(
                "You’ve used your ${FocusRules.limitText(limitMin)} in $label. Your time starts over at midnight.", 18f, false, 16,
            ))
            box.addView(spacer(48))
            box.addView(pillButton("Return Home", true) { goHomeAndClear() })
        }
        leaveIfHidden()
    }

    // ---- In-app timer bar ---------------------------------------------------

    private var timerBar: View? = null
    private var timerFill: View? = null

    private fun showTimerBar(fraction: Float) {
        if (timerBar == null) {
            val bar = android.widget.FrameLayout(this).apply {
                setBackgroundColor(Color.parseColor("#66000000"))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
            val fill = View(this).apply {
                setBackgroundColor(Color.parseColor(Palette.GOLD))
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
                // Android 12 and newer drop touches under a more solid overlay.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    alpha = getSystemService(InputManager::class.java)?.maximumObscuringOpacityForTouch ?: 0.8f
                }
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

    // What the ongoing notification says now.
    private var shownPaused = false

    private fun buildNotification() =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(if (shownPaused) "Blocking paused" else "Blocking is on")
            .setContentText(
                if (shownPaused) "Blocked apps can be opened" else "Apps on your blocklist are being blocked",
            )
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
        isRunning = false
        lastChecked = null
        stopPolling()
        usageThread.quitSafely()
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
