package com.minimallauncher.service

import android.app.UiAutomation
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end check of the block screen on a real Android build: grants the
 * permissions a user would grant by hand (Usage Access, Display over other
 * apps), blocks an installed app, opens it, and uses the phone's navigation
 * buttons (Back, Recents, Home) the way a user trying to get around the block
 * would. The blocked app must never be on screen without the block screen.
 */
@RunWith(AndroidJUnit4::class)
class BlockScreenTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val ui: UiAutomation = instrumentation.uiAutomation
    private val pkg = context.packageName
    // Not Settings: Android hides other apps' overlays on its Settings
    // screens on purpose, so the block screen can never cover Settings.
    private val blockedPkg: String by lazy {
        listOf(
            "com.android.chrome", "com.google.android.deskclock", "com.android.deskclock",
            "com.google.android.calculator", "com.android.calculator2",
            "com.google.android.contacts", "com.android.contacts", "com.android.camera2",
        ).first { context.packageManager.getLaunchIntentForPackage(it) != null }
            .also { Log.i(TAG, "blocking $it") }
    }
    private val TAG = "BlockScreenTest"

    private fun shell(cmd: String): String {
        val pfd: ParcelFileDescriptor = ui.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    @Before
    fun setUp() {
        shell("appops set $pkg GET_USAGE_STATS allow")
        shell("appops set $pkg SYSTEM_ALERT_WINDOW allow")
        if (Build.VERSION.SDK_INT >= 33) shell("pm grant $pkg android.permission.POST_NOTIFICATIONS")
        context.getSharedPreferences("AppBlocker", Context.MODE_PRIVATE).edit()
            .putStringSet("blockedApps", setOf(blockedPkg))
            .putBoolean("blockingEnabled", true)
            .commit()
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("input keyevent KEYCODE_HOME")
        ContextCompat.startForegroundService(context, Intent(context, AppBlockerService::class.java))
    }

    @After
    fun tearDown() {
        context.stopService(Intent(context, AppBlockerService::class.java))
        context.getSharedPreferences("AppBlocker", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** Window state of the block screen (a window titled with the bare package name), or null. */
    private fun overlaySection(): String? =
        shell("dumpsys window windows").split(Regex("""\n\s*Window #\d+ """))
            .firstOrNull { it.lineSequence().first().trimEnd().endsWith(" $pkg}:") }

    /** Share of screen pixels in the block screen's background colour (#0B0B10). */
    private fun blockColourShare(): Double {
        val shot = ui.takeScreenshot() ?: return 0.0
        var hits = 0
        var total = 0
        for (y in 0 until shot.height step 16) for (x in 0 until shot.width step 16) {
            val c = shot.getPixel(x, y)
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            if (Math.abs(r - 0x0B) <= 4 && Math.abs(g - 0x0B) <= 4 && Math.abs(b - 0x10) <= 4) hits++
            total++
        }
        shot.recycle()
        return hits.toDouble() / total
    }

    /** Block screen window exists and is actually drawn on screen. */
    private fun overlayWindowVisible(): Boolean {
        val section = overlaySection()
        val share = if (section != null) blockColourShare() else 0.0
        val visible = section != null && share > 0.4
        Log.i(TAG, "overlay window found=${section != null} colourShare=${"%.2f".format(share)} visible=$visible")
        if (section != null && !visible && ++misses % 10 == 0) {
            Log.i(TAG, section.lineSequence().filter { "Draw" in it || "shown" in it || "Visib" in it }.joinToString("\n"))
        }
        return visible
    }

    private fun overlayWindowGone(): Boolean = overlaySection() == null
    private var misses = 0

    private fun waitFor(timeoutMs: Long, check: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (check()) return true
            SystemClock.sleep(500)
        }
        return check()
    }

    /** Package of the activity the user is looking at, from the activity manager. */
    private fun topPackage(): String? {
        val dump = shell("dumpsys activity activities")
        val line = dump.lineSequence().firstOrNull {
            it.contains("topResumedActivity") || it.contains("mResumedActivity")
        } ?: return null
        return Regex("""u0 ([\w.]+)/""").find(line)?.groupValues?.get(1)
    }

    private fun key(name: String) {
        Log.i(TAG, "pressing $name")
        shell("input keyevent $name")
    }

    private fun openBlockedApp() {
        launchBlockedApp()
        assertTrue(
            "Block screen did not appear over the blocked app",
            waitFor(20_000) { overlayWindowVisible() },
        )
    }

    private fun launchBlockedApp() {
        val intent = context.packageManager.getLaunchIntentForPackage(blockedPkg)!!
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    /** The blocked app must never be on screen without the block screen over it. */
    private fun assertBlockedAppCovered(afterAction: String) {
        // Give the blocker a few poll ticks to react, then check for a while.
        SystemClock.sleep(2_000)
        val end = SystemClock.uptimeMillis() + 5_000
        while (SystemClock.uptimeMillis() < end) {
            val top = topPackage()
            if (top == blockedPkg) {
                assertTrue(
                    "Blocked app usable without block screen after $afterAction",
                    waitFor(3_000) { overlayWindowVisible() },
                )
            }
            SystemClock.sleep(500)
        }
        Log.i(TAG, "after $afterAction top=${topPackage()} overlay=${overlayWindowVisible()}")
    }

    @Test
    fun backButtonDoesNotUnblockApp() {
        openBlockedApp()
        key("KEYCODE_BACK")
        assertBlockedAppCovered("Back")
        key("KEYCODE_BACK")
        assertBlockedAppCovered("second Back")
    }

    @Test
    fun recentsButtonDoesNotUnblockApp() {
        openBlockedApp()
        key("KEYCODE_APP_SWITCH")
        SystemClock.sleep(1_500)
        assertBlockedAppCovered("Recents")
        // Pick the blocked app again from Recents (it is the most recent task).
        key("KEYCODE_APP_SWITCH")
        assertBlockedAppCovered("Recents twice (switch back)")
        launchBlockedApp()
        assertTrue("Block screen did not come back when reopening the blocked app",
            waitFor(20_000) { overlayWindowVisible() })
    }

    /** Blocker (re)started while the blocked app is already open, e.g. after
     *  Android restarted the service: the app must still get covered. */
    @Test
    fun blockedAppAlreadyOpenWhenBlockerStartsIsCovered() {
        // Let the service started in setUp reach startForeground first:
        // stopping it earlier makes Android kill the app.
        SystemClock.sleep(2_000)
        context.stopService(Intent(context, AppBlockerService::class.java))
        launchBlockedApp()
        SystemClock.sleep(3_000)
        ContextCompat.startForegroundService(context, Intent(context, AppBlockerService::class.java))
        assertTrue(
            "Block screen did not cover an app that was already open",
            waitFor(20_000) { overlayWindowVisible() },
        )
    }

    @Test
    fun homeButtonLeavesBlockedAppAndClearsBlockScreen() {
        openBlockedApp()
        key("KEYCODE_HOME")
        assertTrue(
            "Block screen still showing after Home",
            waitFor(10_000) { overlayWindowGone() },
        )
        assertTrue("Blocked app still in front after Home", topPackage() != blockedPkg)
    }
}
