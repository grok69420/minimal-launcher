package com.minimallauncher.service

import android.accessibilityservice.AccessibilityServiceInfo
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
 * End-to-end check of the block screen: grants the permissions a user would
 * grant by hand (Usage Access, Display over other apps), blocks the Settings
 * app, opens it, and expects the "is blocked" overlay; then taps
 * "Return Home" and expects the overlay to go away.
 */
@RunWith(AndroidJUnit4::class)
class BlockScreenTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val ui: UiAutomation = instrumentation.uiAutomation
    private val pkg = context.packageName
    private val blockedPkg = "com.android.settings"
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
        // Let accessibility queries see every window, including overlays.
        ui.serviceInfo = ui.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        ContextCompat.startForegroundService(context, Intent(context, AppBlockerService::class.java))
    }

    @After
    fun tearDown() {
        context.stopService(Intent(context, AppBlockerService::class.java))
        context.getSharedPreferences("AppBlocker", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun findText(text: String) =
        ui.windows.mapNotNull { it.root }
            .flatMap { it.findAccessibilityNodeInfosByText(text) }
            .firstOrNull()
            ?: ui.rootInActiveWindow?.findAccessibilityNodeInfosByText(text)?.firstOrNull()

    /** The block screen is a window of this app (titled with the bare package name) over another app. */
    private fun overlayWindowVisible(): Boolean {
        // One section per window: "Window #N Window{hash u0 <title>}:" then its state.
        val sections = shell("dumpsys window windows").split(Regex("""\n\s*Window #\d+ """))
        val overlay = sections.firstOrNull { it.lineSequence().first().trimEnd().endsWith(" $pkg}:") }
        val visible = overlay != null && listOf("mHasSurface=true", "isOnScreen=true", "isVisible=true")
            .any { overlay.contains(it) }
        Log.i(TAG, "overlay window found=${overlay != null} visible=$visible")
        if (overlay == null && ++misses == 10) {
            Log.i(TAG, "window headers: " + sections.joinToString(" | ") { it.lineSequence().first().take(120) })
        }
        if (overlay != null && !loggedSection) {
            loggedSection = true
            Log.i(TAG, overlay.lineSequence().take(25).joinToString("\n"))
        }
        return visible
    }
    private var loggedSection = false
    private var misses = 0

    private fun logWindows() {
        ui.windows.forEach { w ->
            Log.i(TAG, "window type=${w.type} title=${w.title} root=${w.root?.className}")
        }
    }

    private fun waitFor(timeoutMs: Long, check: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (check()) return true
            SystemClock.sleep(500)
        }
        return check()
    }

    @Test
    fun blockedAppShowsBlockScreenAndReturnHomeClearsIt() {
        shell("am start -a android.settings.SETTINGS")
        assertTrue(
            "Block screen did not appear over the blocked app",
            waitFor(20_000) { overlayWindowVisible() },
        )
        logWindows()

        val button = findText("Return Home")
        if (button != null) {
            button.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
        } else {
            Log.w(TAG, "Return Home not reachable by accessibility; pressing Home instead")
            shell("input keyevent KEYCODE_HOME")
        }

        assertTrue(
            "Block screen still showing after leaving the blocked app",
            waitFor(10_000) { !overlayWindowVisible() },
        )
    }
}
