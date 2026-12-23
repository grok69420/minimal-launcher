package com.minimallauncher.ui

import android.app.UiAutomation
import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.minimallauncher.service.saveDeviceScreenshot
import com.minimallauncher.service.skipGuide
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Grants permissions the way a person does, through Android's own screens. */
@RunWith(AndroidJUnit4::class)
class PermissionFlowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val ui: UiAutomation = instrumentation.uiAutomation
    private val pkg = context.packageName
    private val prefs = context.getSharedPreferences("AppBlocker", Context.MODE_PRIVATE)
    private var shot = 0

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
    private fun find(vararg labels: String): AccessibilityNodeInfo? {
        val matches = nodes().filter { node ->
            val label = (node.contentDescription ?: node.text)?.toString()?.trim().orEmpty()
            labels.any { label.startsWith(it, ignoreCase = true) }
        }
        return matches.firstOrNull { it.isVisibleToUser } ?: matches.firstOrNull()
    }

    /** Clicks the control with one of these labels, or the row around it. */
    private fun click(vararg labels: String) {
        waitUntil("No ${labels.joinToString(" or ")}") {
            var node = find(*labels)
            while (node != null && !node.isClickable) node = node.parent
            node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
        SystemClock.sleep(1_000)
        saveDeviceScreenshot(ui, context, "permissions", "%02d_%s".format(shot++, labels[0].filter(Char::isLetterOrDigit)))
    }

    private fun backToLauncher() {
        waitUntil("Back never reached the launcher") {
            if (ui.rootInActiveWindow?.packageName == pkg) return@waitUntil true
            shell("input keyevent KEYCODE_BACK")
            SystemClock.sleep(1_000)
            false
        }
    }

    private fun usageAccess() = shell("appops get $pkg GET_USAGE_STATS").contains("allow")

    private fun openPermissions() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n $pkg/.MainActivity")
        waitUntil("Home did not show", 30_000) { find("All apps") != null }
        click("Settings")
        click("Permissions and setup")
    }

    @Before
    fun setUp() {
        // Not "default": the tests install with -g, which grants the
        // permissions behind both, and "default" then means allowed.
        shell("appops set $pkg GET_USAGE_STATS ignore")
        shell("appops set $pkg SYSTEM_ALERT_WINDOW ignore")
        prefs.edit().clear().commit()
        skipGuide(context)
    }

    @After
    fun restore() {
        if (Build.VERSION.SDK_INT >= 35) shell("appops set $pkg ACCESS_RESTRICTED_SETTINGS allow")
        shell("appops set $pkg GET_USAGE_STATS allow")
        shell("appops set $pkg SYSTEM_ALERT_WINDOW allow")
        prefs.edit().clear().commit()
        shell("input keyevent KEYCODE_HOME")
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
}
