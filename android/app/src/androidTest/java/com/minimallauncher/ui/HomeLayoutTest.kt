package com.minimallauncher.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.minimallauncher.service.saveDeviceScreenshot
import com.minimallauncher.service.skipGuide
import org.junit.After
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * The home screen fits the screen in portrait and landscape: every text sits
 * inside the side margins and no two texts overlap. Saves a screenshot of
 * each orientation to the qa folder.
 */
@RunWith(AndroidJUnit4::class)
class HomeLayoutTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val ui: UiAutomation = instrumentation.uiAutomation
    private val context = instrumentation.targetContext
    private val pkg = context.packageName
    private val density = context.resources.displayMetrics.density

    private fun shell(cmd: String): String {
        val pfd: ParcelFileDescriptor = ui.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    private data class Item(val text: String, val box: Rect)

    private fun texts(): List<Item> {
        val out = mutableListOf<Item>()
        fun walk(node: AccessibilityNodeInfo?) {
            if (node == null || !node.isVisibleToUser) return
            val t = node.text?.toString()
            if (!t.isNullOrBlank() && node.childCount == 0) {
                val r = Rect()
                node.getBoundsInScreen(r)
                out.add(Item(t, r))
            }
            for (i in 0 until node.childCount) walk(node.getChild(i))
        }
        walk(ui.rootInActiveWindow)
        return out
    }

    private fun waitFor(timeoutMs: Long, check: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (check()) return true
            SystemClock.sleep(300)
        }
        return check()
    }

    private fun onHome() = texts().any { it.text.equals("All apps", ignoreCase = true) }

    private fun goHome() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("am start -W -n $pkg/.MainActivity")
        // A font size change restarts the activity, and React Native takes a
        // while to come back on a slow emulator.
        if (waitFor(30_000) { onHome() }) return
        shell("input keyevent KEYCODE_BACK")
        shell("input keyevent KEYCODE_HOME")
        if (!waitFor(15_000) { onHome() }) {
            saveDeviceScreenshot(ui, context, "home", "not_shown")
            val top = shell("dumpsys activity activities").lineSequence()
                .firstOrNull { "ResumedActivity" in it }?.trim()
            fail("Home screen did not show. Top: $top")
        }
    }

    @Before
    fun startOnHome() {
        // Lets the test see the status and navigation bar windows.
        ui.serviceInfo = ui.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        skipGuide(instrumentation.targetContext)
        goHome()
    }

    /** Status and navigation bars on screen now. */
    private fun systemBars(): List<Rect> = runCatching {
        ui.windows.filter { it.type == AccessibilityWindowInfo.TYPE_SYSTEM }.map { w ->
            Rect().also { w.getBoundsInScreen(it) }
        }.filter { !it.isEmpty && it.width() > 0 && it.height() > 0 }
    }.getOrDefault(emptyList())

    @After
    fun restoreRotation() {
        shell("settings put system font_scale 1.0")
        shell("settings put system user_rotation 0")
        if (Build.VERSION.SDK_INT >= 29) shell("wm fixed-to-user-rotation default")
        shell("settings put system accelerometer_rotation 1")
    }

    private fun checkFits(name: String) {
        SystemClock.sleep(1_500)
        val window = Rect()
        ui.rootInActiveWindow?.getBoundsInScreen(window)
        val items = texts()
        saveDeviceScreenshot(ui, context, "home", name)
        val margin = (12 * density).toInt()
        val problems = mutableListOf<String>()
        items.forEach {
            if (it.box.left < window.left + margin || it.box.right > window.right - margin) {
                problems.add("\"${it.text}\" touches the screen edge (${it.box}, window $window)")
            }
        }
        for (i in items.indices) for (j in i + 1 until items.size) {
            val a = items[i].box
            val b = items[j].box
            val overlap = Rect()
            // A few pixels of shared line box are fine; real overlaps are bigger.
            if (overlap.setIntersect(a, b) && overlap.width() > 4 && overlap.height() > 4) {
                problems.add("\"${items[i].text}\" overlaps \"${items[j].text}\"")
            }
        }
        val bars = systemBars()
        items.forEach { item ->
            bars.forEach { bar ->
                val o = Rect()
                if (o.setIntersect(item.box, bar) && o.width() > 4 && o.height() > 4) {
                    problems.add("\"${item.text}\" is under a system bar ($bar)")
                }
            }
        }
        if (problems.isNotEmpty()) fail("$name: " + problems.joinToString("; "))
    }

    @Test
    fun portraitFits() {
        checkFits("portrait")
    }

    /** Large system text, like the phone in the bug report. */
    @Test
    fun portraitLargeTextFits() {
        shell("settings put system font_scale 1.3")
        SystemClock.sleep(2_000)
        goHome()
        checkFits("portrait_large_text")
        shell("settings put system font_scale 1.0")
        SystemClock.sleep(2_000)
        goHome()
    }

    @Test
    fun landscapeFits() {
        shell("settings put system accelerometer_rotation 0")
        if (Build.VERSION.SDK_INT >= 29) shell("wm fixed-to-user-rotation enabled")
        shell("settings put system user_rotation 1")
        val turned = waitFor(5_000) {
            val r = Rect()
            ui.rootInActiveWindow?.getBoundsInScreen(r)
            r.width() > r.height()
        }
        if (!turned) fail("The home screen did not turn to landscape")
        if (!waitFor(10_000) { onHome() }) fail("Home screen did not show in landscape")
        checkFits("landscape")
    }

    /** After a flight the clock shows the new local time without a restart. */
    @Test
    fun clockFollowsTheTimeZone() {
        val before = shell("getprop persist.sys.timezone").trim()
        fun shows(zone: String): Boolean {
            val now = System.currentTimeMillis()
            val clocks = listOf("HH:mm", "h:mm").flatMap { pattern ->
                val format = SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone(zone) }
                listOf(format.format(Date(now)), format.format(Date(now - 60_000)))
            }
            return texts().any { it.text in clocks }
        }
        try {
            // Half an hour off every whole-hour zone, so the minutes differ as well.
            for (zone in listOf("Asia/Kolkata", "America/New_York")) {
                shell("su 0 cmd alarm set-timezone $zone")
                assumeTrue("The test can't set this phone's time zone", waitFor(3_000) {
                    shell("getprop persist.sys.timezone").trim() == zone
                })
                if (!waitFor(30_000) { shows(zone) }) {
                    saveDeviceScreenshot(ui, context, "home", "time_zone")
                    fail("Home does not show the time in $zone: ${texts().map { it.text }}")
                }
            }
        } finally {
            shell("su 0 cmd alarm set-timezone ${before.ifEmpty { "GMT" }}")
        }
    }
}
