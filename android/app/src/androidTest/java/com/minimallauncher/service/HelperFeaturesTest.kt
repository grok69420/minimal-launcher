package com.minimallauncher.service

import android.app.UiAutomation
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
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
            SystemClock.sleep(500)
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
            if (id != null || !text.isNullOrEmpty()) sb.append("  ".repeat(depth)).append(id).append(" '").append(text).append("'\n")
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
    fun notificationFilterHidesAppsNotAllowed() {
        // Posting a test notification from the shell needs Android 10.
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        settings("""{"notifFilter":"always","notifAllowed":[]}""")
        shell("cmd notification allow_listener $listener")
        SystemClock.sleep(3_000)
        shell("cmd notification post -t FilterTest FilterTest hidden_by_filter")
        assertTrue(
            "Filtered notification was not saved for later",
            waitFor(10_000) { filteredText().contains("hidden_by_filter") },
        )
        assertTrue(
            "Filtered notification still showing",
            waitFor(5_000) { !shell("dumpsys notification --noredact").contains("hidden_by_filter") },
        )
    }

    @Test
    fun notificationFilterKeepsAllowedApps() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        settings("""{"notifFilter":"always","notifAllowed":["com.android.shell"]}""")
        shell("cmd notification allow_listener $listener")
        SystemClock.sleep(3_000)
        shell("cmd notification post -t AllowTest AllowTest kept_by_filter")
        SystemClock.sleep(5_000)
        assertFalse("Allowed app's notification was hidden", filteredText().contains("kept_by_filter"))
        assertTrue(
            "Allowed app's notification is missing",
            shell("dumpsys notification --noredact").contains("kept_by_filter"),
        )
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
        shell("am start -a android.intent.action.VIEW -d $url -p com.android.chrome")
        assertTrue("Chrome did not open", waitFor(15_000) { topPackage() == "com.android.chrome" })
    }

    @Test
    fun blockedAppsWebsiteIsLeftInChrome() {
        assumeTrue(context.packageManager.getLaunchIntentForPackage("com.android.chrome") != null)
        try {
            openInChrome("https://www.youtube.com/")
            val left = waitFor(25_000) { topPackage() != "com.android.chrome" }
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
            SystemClock.sleep(10_000)
            assertTrue("An allowed website was closed", topPackage() == "com.android.chrome")
        } finally {
            shell("am clear-debug-app")
        }
    }

    // ---- Double tap to lock on the home screen ----

    private fun tap(x: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            e.source = InputDevice.SOURCE_TOUCHSCREEN
            ui.injectInputEvent(e, true)
            e.recycle()
        }
    }

    private fun screenOn(): Boolean = shell("dumpsys power").contains("mWakefulness=Awake")

    @Test
    fun doubleTapOnHomeLocksPhone() {
        // Locking from an app needs Android 9.
        assumeTrue(Build.VERSION.SDK_INT >= 28)
        settings("""{"doubleTapLock":true}""")
        enableHelper()
        // Start the home screen afresh, so it reads the setting written above.
        context.startActivity(
            context.packageManager.getLaunchIntentForPackage(pkg)!!
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        assertTrue("Launcher home did not open", waitFor(15_000) { topPackage() == pkg })
        SystemClock.sleep(5_000)
        val m = context.resources.displayMetrics
        // Empty space to the right, between the clock and the app list.
        val x = m.widthPixels * 0.85f
        val y = m.heightPixels * 0.30f
        tap(x, y)
        SystemClock.sleep(120)
        tap(x, y)
        val locked = waitFor(8_000) { !screenOn() }
        assertTrue("Double tap on home did not lock the phone. " +
            (if (locked) "" else dumpWindow("Home after double tap at $x,$y")), locked)
    }
}
