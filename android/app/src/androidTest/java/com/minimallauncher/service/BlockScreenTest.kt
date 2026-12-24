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
import org.junit.Rule
import org.junit.rules.TestName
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
    private lateinit var blockedPkg: String
    private val homePkg by lazy {
        context.packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            0,
        )?.activityInfo?.packageName ?: error("Could not resolve the device’s Home activity.")
    }
    private val TAG = "BlockScreenTest"

    @get:Rule
    val testName = TestName()

    private fun shell(cmd: String): String {
        val pfd: ParcelFileDescriptor = ui.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    @Before
    fun setUp() {
        blockedPkg = testApp(context).also { Log.i(TAG, "blocking $it") }
        shell("appops set $pkg GET_USAGE_STATS allow")
        shell("appops set $pkg SYSTEM_ALERT_WINDOW allow")
        if (Build.VERSION.SDK_INT >= 33) shell("pm grant $pkg android.permission.POST_NOTIFICATIONS")
        context.getSharedPreferences("AppBlocker", Context.MODE_PRIVATE).edit()
            .putStringSet("blockedApps", setOf(blockedPkg))
            .putBoolean("blockingEnabled", true)
            .putString("setting.launcher", "{}")
            .commit()
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("input keyevent KEYCODE_HOME")
        // The key event is delivered asynchronously. Without this wait it
        // could land after the test opens the blocked app and send it home.
        checkDevice("Home screen did not open in setUp", waitFor(5_000) { topPackage() == homePkg })
        ContextCompat.startForegroundService(context, Intent(context, AppBlockerService::class.java))
    }

    @After
    fun tearDown() {
        context.stopService(Intent(context, AppBlockerService::class.java))
        context.getSharedPreferences("AppBlocker", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** Window state of the block screen (a window titled with the bare package name), or null. */
    private fun overlaySection(): String? =
        overlayWindow(shell("dumpsys window windows"), pkg)

    /** Share of screen pixels in the block screen's background colour (Palette.BG). */
    private fun blockColourShare(): Double {
        val shot = ui.takeScreenshot() ?: return 0.0
        var hits = 0
        var total = 0
        for (y in 0 until shot.height step 16) for (x in 0 until shot.width step 16) {
            val c = shot.getPixel(x, y)
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            if (Math.abs(r - 0x0B) <= 4 && Math.abs(g - 0x1F) <= 4 && Math.abs(b - 0x19) <= 4) hits++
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

    private fun topPackage(): String? = foregroundPackage(shell("dumpsys activity activities"))

    private fun checkDevice(message: String, result: Boolean) {
        if (!result) {
            val activity = shell("dumpsys activity activities").lineSequence()
                .filter { "ResumedActivity" in it }.joinToString("\n")
            Log.e(TAG, "$message. Foreground records:\n$activity\nOverlay window:\n${overlaySection()}")
            saveDeviceScreenshot(ui, context, TAG, testName.methodName)
        }
        assertTrue(message, result)
    }

    private fun blockedAppCovered(): Boolean = topPackage() == blockedPkg && overlayWindowVisible()

    private fun key(name: String) {
        Log.i(TAG, "pressing $name")
        shell("input keyevent $name")
    }

    private fun openBlockedApp() {
        launchBlockedApp()
        checkDevice("Block screen did not appear over the blocked app", waitFor(20_000) { blockedAppCovered() })
    }

    private fun launchBlockedApp() {
        // From the shell, like a tap on its icon. Android ignores an app that
        // opens another one from the background just after Home was pressed.
        val component = context.packageManager.getLaunchIntentForPackage(blockedPkg)!!.component!!
        shell("am start -n ${component.flattenToShortString()} -a android.intent.action.MAIN -c android.intent.category.LAUNCHER")
    }

    private fun assertBlockedAppCovered(afterAction: String) {
        val end = SystemClock.uptimeMillis() + 5_000
        var known = false
        var uncoveredSince: Long? = null
        while (SystemClock.uptimeMillis() < end) {
            val top = topPackage()
            val now = SystemClock.uptimeMillis()
            if (top != null) known = true
            if (top == blockedPkg && !overlayWindowVisible()) {
                val since = uncoveredSince ?: now
                uncoveredSince = since
                checkDevice("Blocked app stayed uncovered after $afterAction", now - since < 1_500)
            } else if (top != null) {
                uncoveredSince = null
            }
            SystemClock.sleep(250)
        }
        checkDevice("No foreground activity could be identified after $afterAction", known)
        checkDevice("Blocked app was uncovered at the end of $afterAction", uncoveredSince == null)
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
        assertBlockedAppCovered("Recents")
        // Pick the blocked app again from Recents (it is the most recent task).
        key("KEYCODE_APP_SWITCH")
        assertBlockedAppCovered("Recents twice (switch back)")
        openBlockedApp()
    }

    /** Blocker (re)started while the blocked app is already open, e.g. after
     *  Android restarted the service: the app must still get covered. */
    @Test
    fun blockedAppAlreadyOpenWhenBlockerStartsIsCovered() {
        // Let the service started in setUp reach startForeground first:
        // stopping it earlier makes Android kill the app.
        checkDevice("Blocker did not start in setUp", waitFor(5_000) { AppBlockerService.isRunning })
        context.stopService(Intent(context, AppBlockerService::class.java))
        checkDevice("Blocker did not stop", waitFor(5_000) { !AppBlockerService.isRunning && overlayWindowGone() })
        launchBlockedApp()
        checkDevice("Test app was not foreground before blocker restart", waitFor(10_000) { topPackage() == blockedPkg })
        ContextCompat.startForegroundService(context, Intent(context, AppBlockerService::class.java))
        // Emulators can record the app's start up to about 22 s late.
        checkDevice("Block screen did not cover an app that was already open", waitFor(40_000) { blockedAppCovered() })
    }

    @Test
    fun homeButtonLeavesBlockedAppAndClearsBlockScreen() {
        openBlockedApp()
        key("KEYCODE_HOME")
        checkDevice("Home did not reach the launcher with the block screen cleared", waitFor(10_000) {
            topPackage() == homePkg && overlayWindowGone()
        })
    }

    private fun saveSettings(json: String) =
        context.getSharedPreferences("AppBlocker", Context.MODE_PRIVATE).edit()
            .putStringSet("blockedApps", emptySet())
            .putString("setting.launcher", json)
            .commit()

    /** An app on one mode's own list is covered while that mode is on, and only then. */
    @Test
    fun modeBlocklistCoversTheApp() {
        val list = """"modeBlocks":{"evening":["$blockedPkg"]}"""
        saveSettings("""{"pickedMode":{"mode":"evening","until":0},$list}""")
        openBlockedApp()
        saveSettings("""{"pickedMode":{"mode":"free","until":0},$list}""")
        checkDevice("Block screen stayed after the mode ended", waitFor(10_000) {
            topPackage() == blockedPkg && overlayWindowGone()
        })
    }

    /** Essential apps only: an app the user didn't pick is covered, and opens once picked. */
    @Test
    fun essentialOnlyCoversAppsLeftOut() {
        blockedPkg = testApp(context, except = EssentialApps.alwaysAllowed(context))
        saveSettings("""{"essentialOnly":true,"essentialApps":[]}""")
        openBlockedApp()
        saveSettings("""{"essentialOnly":true,"essentialApps":["$blockedPkg"]}""")
        checkDevice("Block screen stayed over an essential app", waitFor(10_000) {
            topPackage() == blockedPkg && overlayWindowGone()
        })
    }

    /** Android's settings always open, so nobody gets locked out of their phone. */
    @Test
    fun essentialOnlyLeavesAndroidSettingsOpen() {
        saveSettings("""{"essentialOnly":true,"essentialApps":[]}""")
        val intent = Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val settingsPkg = context.packageManager.resolveActivity(intent, 0)!!.activityInfo.packageName
        // setUp's Home press can still land after this opens Settings (Home was
        // already on top, so setUp had nothing to wait for): then open it again.
        checkDevice("Settings did not open", waitFor(20_000) {
            if (topPackage() != settingsPkg) {
                context.startActivity(intent)
                SystemClock.sleep(3_000)
            }
            topPackage() == settingsPkg
        })
        // Emulators can take about 22 s to report an opened app. Once the blocker
        // has seen Settings in front, it has also decided whether to cover it.
        checkDevice("The blocker did not notice Settings", waitFor(40_000) {
            AppBlockerService.lastChecked == settingsPkg
        })
        val covered = waitFor(2_000) { overlaySection() != null }
        checkDevice("Block screen covered Android's settings", !covered && topPackage() == settingsPkg)
    }
}
