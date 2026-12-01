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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end check of the per-app rules: the "take a breath" pause before an
 * app opens, and the "time's up" prompt when an app's timer runs out. Uses
 * the phone's Back and Home buttons the way a user would.
 */
@RunWith(AndroidJUnit4::class)
class FocusPromptTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val ui: UiAutomation = instrumentation.uiAutomation
    private val pkg = context.packageName
    private val TAG = "FocusPromptTest"
    private val appPkg: String by lazy {
        listOf(
            "com.android.chrome", "com.google.android.deskclock", "com.android.deskclock",
            "com.google.android.calculator", "com.android.calculator2",
            "com.google.android.contacts", "com.android.contacts", "com.android.camera2",
        ).first { context.packageManager.getLaunchIntentForPackage(it) != null }
            .also { Log.i(TAG, "rule on $it") }
    }

    private fun shell(cmd: String): String {
        val pfd: ParcelFileDescriptor = ui.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    private fun start(rule: String) {
        shell("appops set $pkg GET_USAGE_STATS allow")
        shell("appops set $pkg SYSTEM_ALERT_WINDOW allow")
        if (Build.VERSION.SDK_INT >= 33) shell("pm grant $pkg android.permission.POST_NOTIFICATIONS")
        context.getSharedPreferences("AppBlocker", Context.MODE_PRIVATE).edit()
            .putStringSet("blockedApps", emptySet())
            .putBoolean("blockingEnabled", true)
            .putString("setting.launcher", """{"appRules":{"$appPkg":$rule}}""")
            .commit()
        ContextCompat.startForegroundService(context, Intent(context, AppBlockerService::class.java))
    }

    @Before
    fun wake() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("input keyevent KEYCODE_HOME")
    }

    @After
    fun tearDown() {
        context.stopService(Intent(context, AppBlockerService::class.java))
        context.getSharedPreferences("AppBlocker", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** Share of screen pixels in the prompts' orange (#FF5A1F). */
    private fun orangeShare(): Double {
        val shot = ui.takeScreenshot() ?: return 0.0
        var hits = 0
        var total = 0
        for (y in 0 until shot.height step 16) for (x in 0 until shot.width step 16) {
            val c = shot.getPixel(x, y)
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            if (Math.abs(r - 0xFF) <= 6 && Math.abs(g - 0x5A) <= 6 && Math.abs(b - 0x1F) <= 6) hits++
            total++
        }
        shot.recycle()
        return hits.toDouble() / total
    }

    private fun promptVisible(): Boolean {
        val share = orangeShare()
        Log.i(TAG, "orange share=${"%.2f".format(share)}")
        return share > 0.4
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

    private fun launchApp() {
        context.startActivity(
            context.packageManager.getLaunchIntentForPackage(appPkg)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    @Test
    fun pauseBeforeOpeningShowsAndBackGoesHome() {
        start("""{"delay":10}""")
        SystemClock.sleep(1_000)
        launchApp()
        assertTrue("Pause screen did not appear over the app", waitFor(20_000) { promptVisible() })
        shell("input keyevent KEYCODE_BACK")
        assertTrue("Back on the pause screen did not leave the app", waitFor(8_000) { topPackage() != appPkg && !promptVisible() })
        launchApp()
        assertTrue("Pause screen did not appear when the app was opened again", waitFor(20_000) { promptVisible() })
    }

    @Test
    fun timesUpPromptAppearsWhenTimerEnds() {
        start("""{"timer":1}""")
        SystemClock.sleep(1_000)
        launchApp()
        SystemClock.sleep(10_000)
        assertFalse("Time's up showed before the timer ran out", promptVisible())
        assertTrue("Time's up screen did not appear after the 1 minute timer", waitFor(80_000) { promptVisible() })
        shell("input keyevent KEYCODE_BACK")
        assertTrue("Back on time's up did not leave the app", waitFor(8_000) { topPackage() != appPkg && !promptVisible() })
    }
}
