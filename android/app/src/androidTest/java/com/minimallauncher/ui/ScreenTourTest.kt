package com.minimallauncher.ui

import android.app.UiAutomation
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.accessibilityservice.AccessibilityServiceInfo
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.minimallauncher.service.saveDeviceScreenshot
import com.minimallauncher.service.skipGuide
import com.minimallauncher.service.testApp
import org.junit.After
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Walks through every screen and sheet under hard conditions (double-size
 * text, a small 360x640dp phone, landscape). Each step must find the control
 * it needs on screen, so a button pushed off the edge fails the test. Saves a
 * screenshot of every stop, and a list of small touch targets, to qa/.
 */
@RunWith(AndroidJUnit4::class)
class ScreenTourTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val ui: UiAutomation = instrumentation.uiAutomation
    private val pkg = context.packageName
    private val blockedPkg by lazy { testApp(context) }
    private val prefs = context.getSharedPreferences("AppBlocker", Context.MODE_PRIVATE)
    private val problems = mutableListOf<String>()
    private val notes = linkedSetOf<String>()
    private var tour = ""
    private var shot = 0
    private var slowTaps = false

    private fun shell(cmd: String): String {
        val pfd: ParcelFileDescriptor = ui.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    private class Node(val label: String, val box: Rect, val clickable: Boolean, val editable: Boolean)

    private fun nodes(): List<Node> {
        val out = mutableListOf<Node>()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null || !n.isVisibleToUser) return
            val r = Rect().also { n.getBoundsInScreen(it) }
            val label = (n.contentDescription ?: n.text)?.toString().orEmpty()
            if (label.isNotBlank() || n.isClickable) out.add(Node(label, r, n.isClickable, n.isEditable))
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        // Android can keep serving an old copy of the screen after it changed.
        if (Build.VERSION.SDK_INT >= 34) ui.clearCache()
        walk(ui.rootInActiveWindow)
        return out
    }

    private fun window() = Rect().also { ui.rootInActiveWindow?.getBoundsInScreen(it) }

    /** On screen, and tall enough there to be tapped. */
    private fun find(label: String): Node? {
        val dp = context.resources.displayMetrics.density
        // Leave out the bottom edge: taps there go to the navigation bar.
        val win = window().apply { bottom -= (32 * dp).toInt() }
        return nodes().filter { it.label.trim().startsWith(label, ignoreCase = true) }
            .sortedByDescending { it.clickable || it.editable }.firstOrNull {
            val seen = Rect(it.box)
            seen.intersect(win) && seen.height() > 12 * dp
        }
    }

    private fun waitFor(ms: Long = 5_000, check: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) {
            if (check()) return true
            SystemClock.sleep(100)
        }
        return check()
    }

    /** Waits until nothing on screen has moved for a moment. */
    private fun settle(atLeast: Long) {
        SystemClock.sleep(atLeast)
        val end = SystemClock.uptimeMillis() + 1_500
        var last = emptyList<String>()
        while (SystemClock.uptimeMillis() < end) {
            val now = nodes().map { "${it.label} ${it.box}" }
            if (now.isNotEmpty() && now == last) return
            last = now
            SystemClock.sleep(150)
        }
    }

    /** A finger tap, without starting the slow `input` command. */
    private fun press(x: Int, y: Int) {
        // On Android 15 this can start to take seconds for every tap and stay
        // that way for the whole run; the command doesn't.
        if (slowTaps) {
            shell("input tap $x $y")
            return
        }
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x.toFloat(), y.toFloat(), 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            ui.injectInputEvent(event, true)
            event.recycle()
            if (action == MotionEvent.ACTION_DOWN) SystemClock.sleep(50)
        }
        val took = SystemClock.uptimeMillis() - down
        slowTaps = took > 4_000
        if (slowTaps) Log.w("ScreenTourTest", "a tap took $took ms, using the input command from here")
    }

    private fun swipe(from: Double, to: Double, ms: Int = 400) {
        val w = window()
        val x = w.centerX()
        shell("input swipe $x ${(w.top + w.height() * from).toInt()} $x ${(w.top + w.height() * to).toInt()} $ms")
        settle(200)
    }

    private fun shoot(name: String) {
        settle(0)
        saveDeviceScreenshot(ui, context, "tour_$tour", "%02d_%s".format(shot++, name))
        val dp = context.resources.displayMetrics.density
        val win = window()
        nodes().filter { it.clickable && it.box.width() > 0 }.forEach {
            val cut = it.box.top <= win.top || it.box.bottom >= win.bottom
            if (!cut && (it.box.height() < 43 * dp || it.box.width() < 43 * dp)) {
                notes.add("$name: \"${it.label}\" is ${(it.box.width() / dp).toInt()}x${(it.box.height() / dp).toInt()}dp")
            }
        }
    }

    /** Taps a control, scrolling to it if needed. */
    private fun tap(label: String, scroll: Boolean = false, from: Double = 0.75): Boolean {
        waitFor(if (scroll) 700 else 5_000) { find(label) != null }
        var tries = 0
        while (scroll && find(label) == null && tries++ < 24) swipe(from, from - 0.35)
        val node = find(label)
        if (node == null) {
            problems.add("\"$label\" can't be reached")
            saveDeviceScreenshot(ui, context, "tour_$tour", "%02d_MISSING_%s".format(shot++, label.filter(Char::isLetterOrDigit)))
            return false
        }
        val seen = Rect(node.box).also { it.intersect(window()) }
        press(seen.centerX(), seen.centerY())
        settle(400)
        return true
    }

    private fun expect(label: String) {
        if (!waitFor { find(label) != null }) problems.add("\"$label\" isn't on screen")
    }

    /** The control can be seen while the keyboard is up. */
    private fun aboveKeyboard(label: String) {
        SystemClock.sleep(1_000)
        // Sideways, the keyboard brings its own full-screen text field.
        if (window().let { it.width() > it.height() }) return
        expect(label)
        val keyboard = runCatching {
            ui.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                ?.let { w -> Rect().also { w.getBoundsInScreen(it) } }
        }.getOrNull() ?: return
        val win = window()
        val box = find(label)?.box ?: return
        // The keyboard's window can cover the whole screen, so compare with
        // the half of the screen a keyboard never reaches.
        if (box.bottom > maxOf(keyboard.top, win.top + win.height() / 2)) problems.add("\"$label\" is behind the keyboard")
    }

    private fun back() {
        shell("input keyevent KEYCODE_BACK")
        settle(400)
    }

    private fun home() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n $pkg/.MainActivity")
        if (!waitFor(30_000) { find("All apps") != null }) {
            saveDeviceScreenshot(ui, context, "tour_$tour", "no_home")
            problems.add("home did not show")
        }
        settle(300)
    }

    @Before
    fun setUp() {
        ui.serviceInfo = ui.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        shell("appops set $pkg GET_USAGE_STATS allow")
        shell("appops set $pkg SYSTEM_ALERT_WINDOW allow")
        if (Build.VERSION.SDK_INT >= 33) shell("pm grant $pkg android.permission.POST_NOTIFICATIONS")
        prefs.edit().clear().putStringSet("blockedApps", setOf(blockedPkg)).commit()
        skipGuide(context)
    }

    @After
    fun restore() {
        shell("settings put system font_scale 1.0")
        shell("wm size reset")
        shell("wm density reset")
        shell("settings put system user_rotation 0")
        if (Build.VERSION.SDK_INT >= 29) shell("wm fixed-to-user-rotation default")
        shell("settings put system accelerometer_rotation 1")
        prefs.edit().clear().commit()
        SystemClock.sleep(1_000)
    }

    private fun openSettings(entry: String) {
        home(); tap("Settings"); tap(entry, scroll = true)
    }

    private fun walk(name: String) {
        tour = name
        SystemClock.sleep(1_500)
        home(); shoot("home")

        if (tap("Focus mode:")) {
            expect("Focus mode"); shoot("modes")
            tap("Focus for 50 minutes", scroll = true)
            shoot("timer_running")
            tap("Focus mode:"); tap("Stop the timer early", scroll = true)
            back()
        }
        if (tap("Focus mode:")) { tap("Sleep", scroll = true); shoot("home_sleep") }

        home(); tap("Settings"); expect("Blocklist"); shoot("settings")
        if (tap("Setup guide", scroll = true)) {
            expect("Set up blocking"); shoot("guide_1"); tap("Set up blocking")
            expect("Choose apps to block"); expect("Skip setup"); shoot("guide_2"); tap("Choose apps to block")
            // The buttons below stay put, so scroll from above them.
            if (tap("Choose apps", scroll = true, from = 0.55)) { shoot("guide_pick"); tap("Save apps") }
            shoot("guide_3"); back()
            expect("Let it block"); tap("Choose apps to block"); tap("Set as home app")
            expect("Finish setup"); shoot("guide_4"); tap("Finish setup")
            expect("Blocklist")
        }
        openSettings("Distractions"); shoot("settings_distractions")
        if (tap("Time today", scroll = true)) { shoot("time_today"); back() }
        openSettings("Look"); shoot("settings_look")
        if (tap("12-hour clock", scroll = true)) {
            home(); shoot("home_12h"); openSettings("Look"); tap("12-hour clock", scroll = true)
        }
        // Back leaves the page for the list of settings.
        back(); expect("Blocklist")

        home(); tap("All apps"); expect("Search apps"); shoot("apps")
        if (tap("Options for")) {
            shoot("app_sheet")
            if (tap("Rename", scroll = true)) { aboveKeyboard("New name"); aboveKeyboard("Save name"); shoot("app_rename"); back() }
            back()
        }
        home(); tap("All apps")
        if (tap("Search apps")) { shell("input text zzzz"); shoot("search_none") }

        openSettings("Home screen"); expect("Home screen apps"); shoot("settings_home")
        if (tap("Hidden apps", scroll = true)) {
            shoot("picker"); expect("Save apps")
            // Scrolling back up inside the list must not close the sheet.
            swipe(0.8, 0.55); swipe(0.8, 0.55); swipe(0.6, 0.75)
            expect("Save apps"); shoot("picker_scrolled")
            back()
        }
        openSettings("Blocking"); shoot("settings_blocking")
        if (tap("Mode schedule", scroll = true)) {
            shoot("schedule")
            if (tap("Sleep end time", scroll = true)) { expect("OK"); shoot("schedule_time"); tap("OK") }
            tap("Save schedule", scroll = true)
        }
        tap("Strict mode", scroll = true); shoot("strict"); back()

        openSettings("Blocklist"); expect("Blocking enabled"); shoot("blocklist")
        if (tap("Blocklist: Sleep", scroll = true)) {
            shoot("blocklist_sleep"); tap("Blocklist: Always", scroll = true)
            // Back to the top, however far down the lists were.
            repeat(6) { swipe(0.3, 0.8) }
        }
        if (tap("Set up PIN lock", scroll = true)) {
            expect("1"); expect("0"); expect("Cancel"); shoot("pin")
            "12".forEach { tap(it.toString()) }
            shoot("pin_typed"); tap("Cancel")
        }
        // With a PIN set, the schedule asks for it, and it can be reset.
        prefs.edit().putString("pinHash", "none").commit()
        openSettings("Blocklist"); expect("Enter your PIN"); expect("Forgot PIN?"); shoot("pin_verify")
        if (tap("Forgot PIN?")) { expect("Start the wait"); shoot("pin_forgot"); tap("Start the wait"); expect("Can be removed in") }
        prefs.edit().remove("pinHash").remove("pinReset").commit()

        home(); tap("Settings"); tap("Permissions and setup", scroll = true)
        expect("Blocking active"); shoot("permissions")
        swipe(0.8, 0.3); shoot("permissions_end")
        home(); tap("Settings"); tap("Permissions and setup", scroll = true)
        if (tap("Test blocking")) {
            shoot("test_picker")
            val label = context.packageManager.getApplicationLabel(
                context.packageManager.getApplicationInfo(blockedPkg, 0)).toString()
            tap(label)
            if (waitFor(25_000) { overlayUp() }) {
                SystemClock.sleep(500); shoot("block_screen")
                expect("Return Home")
            } else problems.add("block screen did not show")
            home(); tap("Settings"); tap("Permissions and setup", scroll = true)
            expect("Did you see"); shoot("permissions_check"); tap("I saw it", scroll = true)
        }

        // The pause screen shown before an app with a delay rule opens.
        prefs.edit().putStringSet("blockedApps", emptySet())
            .putString("setting.launcher", """{"appRules":{"$blockedPkg":{"delay":20}}}""").commit()
        home()
        context.startActivity(context.packageManager.getLaunchIntentForPackage(blockedPkg)!!
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        if (waitFor(25_000) { overlayUp() }) { expect("Open "); shoot("pause_screen") }
        else problems.add("pause screen did not show")
        home()

        val report = (problems.map { "PROBLEM $it" } + notes.map { "SMALL $it" }).joinToString("\n")
        context.getExternalFilesDir("qa")?.let { File(it, "tour_$name.txt").writeText(report) }
        if (problems.isNotEmpty()) fail("$name: ${problems.joinToString("; ")}")
    }

    private fun overlayUp() = find("Return Home") != null || find("Take a breath") != null 

    @Test
    fun normal() = walk("normal")

    @Test
    fun doubleSizeText() {
        shell("settings put system font_scale 2.0")
        walk("text2x")
    }

    @Test
    fun smallPhone() {
        // The system keeps its go-home gesture area at the phone's real size, so at
        // this pretend size it takes taps and swipes meant for the app. Use buttons.
        val gestures = shell("settings get secure navigation_mode").trim() == "2"
        if (gestures) shell("cmd overlay enable-exclusive --category $NAV_BAR.threebutton")
        try {
            shell("wm size 720x1280")
            shell("wm density 320")
            walk("small")
        } finally {
            if (gestures) shell("cmd overlay enable-exclusive --category $NAV_BAR.gestural")
        }
    }

    @Test
    fun landscape() {
        shell("settings put system accelerometer_rotation 0")
        if (Build.VERSION.SDK_INT >= 29) shell("wm fixed-to-user-rotation enabled")
        shell("settings put system user_rotation 1")
        walk("landscape")
    }

    private companion object {
        const val NAV_BAR = "com.android.internal.systemui.navbar"
    }
}
