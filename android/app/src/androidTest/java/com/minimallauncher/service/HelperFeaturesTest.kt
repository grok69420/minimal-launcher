package com.minimallauncher.service

import android.app.UiAutomation
import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end checks of the optional helpers: the notification filter, the
 * accessibility helper leaving websites of blocked apps, and double tap to
 * lock on the home screen.
 */
@RunWith(AndroidJUnit4::class)
class HelperFeaturesTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    // Keep the app's own accessibility service running while the test drives the phone.
    private val ui: UiAutomation =
        instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private val pkg = context.packageName
    private val TAG = "HelperFeaturesTest"
    private val a11y = "$pkg/com.minimallauncher.service.FocusAccessibilityService"
    private val listener = "$pkg/com.minimallauncher.service.NotificationFilterService"
    private val prefs get() = context.getSharedPreferences("AppBlocker", Context.MODE_PRIVATE)

    private fun shell(cmd: String): String {
        val pfd: ParcelFileDescriptor = ui.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    private fun waitFor(timeoutMs: Long, check: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (check()) return true
            SystemClock.sleep(200)
        }
        return check()
    }

    private fun topPackage(): String? {
        val line = shell("dumpsys activity activities").lineSequence().firstOrNull {
            it.contains("topResumedActivity") || it.contains("mResumedActivity")
        } ?: return null
        return Regex("""u0 ([\w.]+)/""").find(line)?.groupValues?.get(1)
    }

    /** Logs the visible window's views, to see what a failing test was looking at. */
    private fun dumpWindow(label: String): String {
        val sb = StringBuilder()
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 25) return
            val id = n.viewIdResourceName
            val text = n.text?.toString()?.take(60)
            if (id != null || !text.isNullOrEmpty()) sb.append("  ".repeat(depth)).append(id).append(" '").append(text).append("' ")
                .append(Rect().also { n.getBoundsInScreen(it) }.toShortString()).append(if (n.isVisibleToUser) "" else " hidden").append("\n")
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(ui.rootInActiveWindow, 0)
        return "$label top=${topPackage()}\n$sb"
    }

    private fun settings(json: String) {
        prefs.edit().clear().putString("setting.launcher", json).putBoolean("blockingEnabled", true).commit()
    }

    @Before
    fun wake() {
        // The helpers are only in the "full" build; skip on the plain release build.
        val hasHelpers = try {
            context.packageManager.getServiceInfo(ComponentName(pkg, FocusAccessibilityService::class.java.name), 0)
            true
        } catch (e: Exception) {
            false
        }
        assumeTrue(hasHelpers)
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("input keyevent KEYCODE_HOME")
    }

    @After
    fun tearDown() {
        shell("settings delete secure enabled_accessibility_services")
        if (Build.VERSION.SDK_INT >= 27) shell("cmd notification disallow_listener $listener")
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        prefs.edit().clear().commit()
    }

    private fun enableHelper() {
        shell("settings put secure enabled_accessibility_services $a11y")
        shell("settings put secure accessibility_enabled 1")
        assertTrue("Accessibility helper did not start", waitFor(10_000) { FocusAccessibilityService.instance != null })
    }

    // ---- Notification filter ----

    private fun filteredText(): String = prefs.getString(NotificationFilterService.FILTERED_KEY, "") ?: ""

    @Test
    fun notificationFilterHidesOnlyAppsNotAllowed() {
        // Posting a test notification from the shell needs Android 10.
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        fun showing(text: String) = shell("dumpsys notification --noredact").contains(text)
        settings("""{"notifFilter":"always","notifAllowed":[]}""")
        shell("cmd notification allow_listener $listener")
        SystemClock.sleep(3_000)
        shell("cmd notification post -t FilterTest FilterTest hidden_by_filter")
        assertTrue(
            "Filtered notification was not saved for later",
            waitFor(10_000) { filteredText().contains("hidden_by_filter") },
        )
        assertTrue("Filtered notification still showing", waitFor(5_000) { !showing("hidden_by_filter") })

        settings("""{"notifFilter":"always","notifAllowed":["com.android.shell"]}""")
        shell("cmd notification post -t AllowTest AllowTest kept_by_filter")
        assertTrue("Allowed app's notification is missing", waitFor(5_000) { showing("kept_by_filter") })
        // The filter is running, as the first half showed: it acts within moments.
        SystemClock.sleep(2_000)
        assertFalse("Allowed app's notification was hidden", filteredText().contains("kept_by_filter"))
        assertTrue("Allowed app's notification went away. Filtered: ${filteredText()}", showing("kept_by_filter"))
        shell("cmd notification unpost AllowTest")
    }

    // ---- Accessibility helper: websites of blocked apps ----

    private fun openInChrome(url: String) {
        // Skip Chrome's first-run screens, which hide the address bar.
        shell("sh -c 'echo \"_ --disable-fre --no-default-browser-check --no-first-run\" > /data/local/tmp/chrome-command-line'")
        shell("am set-debug-app --persistent com.android.chrome")
        shell("am force-stop com.android.chrome")
        settings("""{"blockSites":true}""")
        prefs.edit().putStringSet("blockedApps", setOf("com.google.android.youtube")).commit()
        enableHelper()
        val view = "am start -a android.intent.action.VIEW -d $url -p com.android.chrome"
        shell(view)
        assertTrue("Chrome did not open", waitFor(15_000) { topPackage() == "com.android.chrome" })
        // Some phones ignore the flags above: tap through Chrome's first-run screens, then open the page again.
        if (skipChromeFirstRun()) shell(view)
    }

    private fun chromeNode(id: String): AccessibilityNodeInfo? =
        ui.rootInActiveWindow?.findAccessibilityNodeInfosByViewId("com.android.chrome:id/$id")?.firstOrNull()

    private fun skipChromeFirstRun(): Boolean {
        val buttons = listOf("terms_accept", "signin_fre_dismiss_button", "negative_button", "button_secondary", "ack_button")
        var tapped = false
        val end = SystemClock.uptimeMillis() + 30_000
        while (SystemClock.uptimeMillis() < end && chromeNode("url_bar") == null) {
            val b = buttons.firstNotNullOfOrNull { chromeNode(it) }
            if (b != null) {
                b.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                tapped = true
            }
            SystemClock.sleep(1_500)
        }
        return tapped
    }

    @Test
    fun blockedAppsWebsiteIsLeftInChrome() {
        assumeTrue(context.packageManager.getLaunchIntentForPackage("com.android.chrome") != null)
        try {
            openInChrome("https://www.youtube.com/")
            val left = waitFor(25_000) {
                // Chrome can put its one-time notifications question over the page.
                chromeNode("negative_button")?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                topPackage() != "com.android.chrome"
            }
            assertTrue("youtube.com stayed open in Chrome although YouTube is blocked. " +
                (if (left) "" else dumpWindow("Chrome still open")), left)
            Log.i(TAG, "after leaving site top=${topPackage()}")
        } finally {
            shell("am clear-debug-app")
        }
    }

    @Test
    fun otherWebsitesStayOpenInChrome() {
        assumeTrue(context.packageManager.getLaunchIntentForPackage("com.android.chrome") != null)
        try {
            openInChrome("https://www.wikipedia.org/")
            val shown = waitFor(20_000) {
                // Chrome can put its one-time notifications question over the page.
                chromeNode("negative_button")?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                chromeNode("url_bar")?.text?.contains("wikipedia.org") == true
            }
            assertTrue("Chrome did not show the address. " + (if (shown) "" else dumpWindow("Chrome")), shown)
            // The helper looks at every change on screen, so it has seen the address by then.
            SystemClock.sleep(3_000)
            assertTrue("An allowed website was closed", topPackage() == "com.android.chrome")
        } finally {
            shell("am clear-debug-app")
        }
    }

    // ---- Double tap to lock on the home screen ----

    private fun doubleTap(x: Float, y: Float) = touchApp(
        instrumentation,
        Touch(MotionEvent.ACTION_DOWN, x, y, 0),
        Touch(MotionEvent.ACTION_UP, x, y, 40),
        Touch(MotionEvent.ACTION_DOWN, x, y, 160),
        Touch(MotionEvent.ACTION_UP, x, y, 200),
    )

    /** A point on the home screen that no button, clock or app name covers. */
    private fun emptySpot(): Pair<Float, Float> {
        val taken = mutableListOf<Rect>()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null) return
            if (n.isVisibleToUser && (n.isClickable || n.text != null)) taken += Rect().also { n.getBoundsInScreen(it) }
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(ui.rootInActiveWindow)
        val m = context.resources.displayMetrics
        val big = m.widthPixels * m.heightPixels * 0.8
        val buttons = taken.filter { it.width().toDouble() * it.height() < big }
        // Screen edges come last: with gesture navigation they are back-swipe
        // zones, where Android may not pass a tap to the app.
        for (xs in listOf(listOf(0.9f, 0.75f, 0.5f, 0.25f, 0.1f), listOf(0.97f, 0.03f)))
            for (fy in (6..36).map { it / 40f }) for (fx in xs) {
                val x = m.widthPixels * fx
                val y = m.heightPixels * fy
                if (buttons.none { Rect(it).apply { inset(-20, -20) }.contains(x.toInt(), y.toInt()) }) return x to y
            }
        throw AssertionError("No empty space on the home screen. " + dumpWindow("Home"))
    }

    private fun screenOn(): Boolean = shell("dumpsys power").contains("mWakefulness=Awake")

    @Test
    fun doubleTapOnHomeLocksPhone() {
        // Locking from an app needs Android 9.
        assumeTrue(Build.VERSION.SDK_INT >= 28)
        settings("""{"doubleTapLock":true}""")
        enableHelper()
        // Start the home screen afresh, so it reads the setting written above.
        // Started from the shell: Android may block an activity start from the
        // test process while another app is in front.
        val main = context.packageManager.getLaunchIntentForPackage(pkg)!!.component!!.flattenToShortString()
        shell("am start -W --activity-clear-task -n $main")
        val opened = waitFor(30_000) { topPackage() == pkg }
        assertTrue("Launcher home did not open. " + (if (opened) "" else dumpWindow("After start")), opened)
        SystemClock.sleep(2_000)
        // The home screen may still be loading its settings: try a few times.
        var locked = false
        var x = 0f
        var y = 0f
        for (attempt in 1..3) {
            emptySpot().let { x = it.first; y = it.second }
            doubleTap(x, y)
            locked = waitFor(5_000) { !screenOn() }
            if (locked) break
        }
        assertTrue("Double tap on home did not lock the phone. " +
            (if (locked) "" else dumpWindow("Home after double tap at $x,$y")), locked)
    }
}
