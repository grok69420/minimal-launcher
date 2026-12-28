package com.minimallauncher.ui

import android.app.Activity
import android.app.Instrumentation.ActivityMonitor
import android.app.Instrumentation.ActivityResult
import android.app.NotificationManager
import android.app.UiAutomation
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.minimallauncher.service.saveDeviceScreenshot
import com.minimallauncher.service.skipGuide
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Grants permissions the way a person does, through Android's own screens.
 * Needs a phone where notifications were never allowed or refused, so
 * run_device_tests.sh installs the app without "-g" for this class.
 */
@RunWith(AndroidJUnit4::class)
class PermissionFlowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val ui: UiAutomation = instrumentation.uiAutomation
    private val pkg = context.packageName
    private val prefs = context.getSharedPreferences("AppBlocker", Context.MODE_PRIVATE)
    private var shot = 0
    private var monitor: ActivityMonitor? = null

    private fun shell(cmd: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(cmd)).bufferedReader().use { it.readText() }

    private fun nodes(): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null) return
            out.add(n)
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        if (Build.VERSION.SDK_INT >= 34) ui.clearCache()
        walk(ui.rootInActiveWindow)
        return out
    }

    private fun waitUntil(what: String, ms: Long = 15_000, check: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        while (!check()) {
            if (SystemClock.uptimeMillis() > end) {
                saveDeviceScreenshot(ui, context, "permissions", "%02d_FAILED".format(shot++))
                throw AssertionError("$what. On screen: " + nodes().mapNotNull { it.contentDescription ?: it.text })
            }
            SystemClock.sleep(200)
        }
    }

    /** Prefers what is on screen: the hidden app list has a "Settings" too. */
    private fun findAll(vararg labels: String) = nodes().filter { node ->
        val label = (node.contentDescription ?: node.text)?.toString()?.trim().orEmpty()
        labels.any { label.startsWith(it, ignoreCase = true) }
    }.sortedByDescending { it.isVisibleToUser }

    private fun find(vararg labels: String) = findAll(*labels).firstOrNull()

    /** Clicks the control with one of these labels, or the row around it. */
    private fun click(vararg labels: String) {
        waitUntil("No ${labels.joinToString(" or ")}") {
            // Skips plain text: "Allowing … may reduce battery life" is above "Allow".
            findAll(*labels).firstNotNullOfOrNull { match ->
                generateSequence(match) { it.parent }.firstOrNull { it.isClickable }
            }?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
        SystemClock.sleep(1_000)
        saveDeviceScreenshot(ui, context, "permissions", "%02d_%s".format(shot++, labels[0].filter(Char::isLetterOrDigit)))
    }

    private fun backToLauncher() {
        waitUntil("Back never reached the launcher", 20_000) {
            if (ui.rootInActiveWindow?.packageName == pkg) return@waitUntil true
            shell("input keyevent KEYCODE_BACK")
            // Settings can take a while to go away. A second Back would then
            // reach the launcher and leave its Permissions screen.
            val end = SystemClock.uptimeMillis() + 4_000
            while (ui.rootInActiveWindow?.packageName != pkg && SystemClock.uptimeMillis() < end) SystemClock.sleep(200)
            false
        }
    }

    /** Answers the app's own requests to open a screen; null lets Android open it. */
    private fun intercept(answer: (Intent) -> ActivityResult?) {
        monitor = object : ActivityMonitor() {
            override fun onStartActivity(intent: Intent): ActivityResult? = answer(intent)
        }.also(instrumentation::addMonitor)
    }

    /** Behaves like a phone that doesn't have these screens. */
    private fun without(missing: (Intent) -> Boolean) = intercept {
        if (missing(it)) throw ActivityNotFoundException("Not on this phone: $it")
        null
    }

    private fun waitForSettings(what: String) = waitUntil("$what did not open") {
        ui.rootInActiveWindow?.packageName == "com.android.settings"
    }

    private fun batteryExempt() =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(pkg)

    private fun usageAccess() = shell("appops get $pkg GET_USAGE_STATS").contains("allow")

    private fun openPermissions() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n $pkg/.MainActivity")
        // The closed app list has the phone's own "Settings", so wait until the
        // launcher's button is on screen before looking for it.
        waitUntil("Home did not show", 30_000) {
            find("All apps")?.isVisibleToUser == true && find("Settings")?.isVisibleToUser == true
        }
        click("Settings")
        click("Permissions and setup")
    }

    @Before
    fun setUp() {
        // Not "default": the tests install with -g, which grants the
        // permissions behind both, and "default" then means allowed.
        shell("appops set $pkg GET_USAGE_STATS ignore")
        shell("appops set $pkg SYSTEM_ALERT_WINDOW ignore")
        shell("dumpsys deviceidle whitelist -$pkg")
        prefs.edit().clear().commit()
        skipGuide(context)
    }

    @After
    fun restore() {
        monitor?.let(instrumentation::removeMonitor)
        shell("dumpsys deviceidle whitelist -$pkg")
        if (Build.VERSION.SDK_INT >= 35) shell("appops set $pkg ACCESS_RESTRICTED_SETTINGS allow")
        shell("appops set $pkg GET_USAGE_STATS allow")
        shell("appops set $pkg SYSTEM_ALERT_WINDOW allow")
        prefs.edit().clear().commit()
        shell("input keyevent KEYCODE_HOME")
        // Home opens a moment after the key press. If the next test starts the
        // launcher while that is going on, the phone's own home ends up on top.
        val home = context.packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY,
        )?.activityInfo?.packageName
        val end = SystemClock.uptimeMillis() + 5_000
        while (ui.rootInActiveWindow?.packageName != home && SystemClock.uptimeMillis() < end) SystemClock.sleep(100)
        SystemClock.sleep(500)
    }

    @Test
    fun usageAccessOpensOnThisAppsOwnSwitch() {
        if (Build.VERSION.SDK_INT >= 35) shell("appops set $pkg ACCESS_RESTRICTED_SETTINGS allow")
        openPermissions()
        click("Grant Usage Access")
        click("Permit usage access", "Allow usage")
        waitUntil("Usage access was not granted") { usageAccess() }
        backToLauncher()
        waitUntil("The launcher missed the grant") { find("Usage Access granted") != null }
    }

    /** What a phone does when the app was installed from a browser. */
    @Test
    @SdkSuppress(minSdkVersion = 35)
    fun unlockStepsLiftTheRestriction() {
        shell("appops set $pkg ACCESS_RESTRICTED_SETTINGS deny")
        openPermissions()
        waitUntil("The unlock steps are missing") { find("If Android says") != null }
        click("Grant Usage Access")
        click("Permit usage access", "Allow usage")
        click("Close", "OK")
        assertTrue("Android did not refuse", !usageAccess())
        backToLauncher()
        click("Open App info")
        click("More options")
        click("Allow restricted settings")
        backToLauncher()
        click("Grant Usage Access")
        click("Permit usage access", "Allow usage")
        waitUntil("Usage access is still refused") { usageAccess() }
    }

    /**
     * run_device_tests.sh installs the app the way a browser does, then
     * unlocks it and updates it the same way: only the first may be refused.
     */
    @Test
    @SdkSuppress(minSdkVersion = 35)
    fun unlockSurvivesBrowserUpdates() {
        val source = InstrumentationRegistry.getArguments().getString("installSource")
        assumeTrue("Only runs when the script picks an install source", source != null)
        openPermissions()
        click("Grant Usage Access")
        click("Permit usage access", "Allow usage")
        if (source == "browser") {
            click("Close", "OK")
            assertTrue("Android did not refuse a browser install", !usageAccess())
        } else {
            waitUntil("Android refused an app that was unlocked before the update") { usageAccess() }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun defaultLauncherIsAskedOverTheApp() {
        openPermissions()
        click("Grant Set as Default Launcher")
        waitUntil("Android's home app question did not open") {
            ui.rootInActiveWindow?.packageName?.endsWith("permissioncontroller") == true
        }
        backToLauncher()
        waitUntil("The answer should lead back here") { find("Grant Set as Default Launcher") != null }
    }

    /** Android ignores a third request, so the button has to open the settings. */
    @Test
    @SdkSuppress(minSdkVersion = 33)
    fun refusedNotificationsOpenTheirSettings() {
        val allowed = { context.getSystemService(NotificationManager::class.java).areNotificationsEnabled() }
        assertTrue("Install the app without -g for this test", !allowed())
        openPermissions()
        repeat(2) {
            click("Grant Notifications")
            click("Don’t allow", "Don't allow")
            backToLauncher()
        }
        click("Grant Notifications")
        waitForSettings("Notification settings")
        click("All Minimal Launcher notifications")
        waitUntil("Notifications are still off") { allowed() }
        backToLauncher()
        waitUntil("The launcher missed the grant") { find("Notifications granted") != null }
    }

    @Test
    fun batteryIsAllowedInOneDialog() {
        openPermissions()
        click("Grant Ignore Battery Optimization")
        click("Allow")
        waitUntil("The battery exemption was not given") { batteryExempt() }
        backToLauncher()
        waitUntil("The launcher missed the grant") { find("Ignore Battery Optimization granted") != null }
    }

    @Test
    fun batteryListOpensWithoutTheDialog() {
        without { it.action == Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS }
        openPermissions()
        click("Grant Ignore Battery Optimization")
        waitForSettings("The battery list")
    }

    @Test
    fun listsOpenWithoutThisAppsOwnPages() {
        without { it.data?.scheme == "package" }
        openPermissions()
        click("Grant Usage Access")
        waitForSettings("The usage access list")
        backToLauncher()
        click("Grant Display Over Other Apps")
        waitForSettings("The overlay list")
    }

    /** Android closes the question at once after "don't ask again". */
    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun homeSettingsOpenWhenAndroidWontAsk() {
        intercept {
            if (it.action == "android.app.role.action.REQUEST_ROLE") ActivityResult(Activity.RESULT_CANCELED, null) else null
        }
        openPermissions()
        click("Grant Set as Default Launcher")
        waitUntil("The home app settings did not open") { ui.rootInActiveWindow?.packageName != pkg && ui.rootInActiveWindow != null }
    }
}
