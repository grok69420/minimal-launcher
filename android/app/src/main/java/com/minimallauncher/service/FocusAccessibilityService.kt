package com.minimallauncher.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/**
 * Optional helper the user turns on in Android's Accessibility settings.
 * It locks the screen on a double tap, leaves short-video players, and
 * leaves websites of blocked apps. It only listens to the apps named in
 * res/xml/focus_accessibility.xml and reads nothing else.
 */
class FocusAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: FocusAccessibilityService? = null
            private set

        private const val ACTION_GAP_MS = 1500L
    }

    private var lastAction = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onInterrupt() {}

    /** True if the screen was locked. Needs Android 9. */
    fun lockScreen(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        val now = System.currentTimeMillis()
        if (now - lastAction < ACTION_GAP_MS) return
        val prefs = getSharedPreferences(LauncherConfig.PREFS_NAME, Context.MODE_PRIVATE)
        val config = LauncherConfig.read(prefs)
        if (!config.blockShorts && !config.blockSites) return
        val enabled = prefs.getBoolean("blockingEnabled", true) || LauncherConfig.focusUntil(prefs) > now
        if (!enabled) return
        val root = rootInActiveWindow ?: return

        if (config.blockShorts) {
            val ids = SiteRules.SHORTS_VIEWS[pkg]
            if (ids != null && ids.any { hasView(root, it) }) {
                lastAction = now
                performGlobalAction(GLOBAL_ACTION_BACK)
                toast("Short videos are blocked")
                return
            }
        }

        if (config.blockSites) {
            val barId = SiteRules.URL_BARS[pkg] ?: return
            val bar = find(root, barId).firstOrNull() ?: return
            // Skip while the user is typing in the address bar.
            if (bar.isFocused) return
            val blocked = (prefs.getStringSet("blockedApps", emptySet()) ?: emptySet()) +
                (config.modeBlocks[LauncherConfig.modeNow(prefs, now)] ?: emptySet()) +
                LauncherConfig.tempBlocks(prefs, now).keys
            val host = SiteRules.hostOf(bar.text)
            val site = SiteRules.matches(host, SiteRules.sitesFor(blocked))
                ?: SiteRules.APP_SITES.entries.firstNotNullOfOrNull { (app, sites) ->
                    SiteRules.matches(host, sites.toSet())?.takeIf { EssentialApps.blocks(this, config, app) }
                }
                ?: return
            lastAction = now
            performGlobalAction(GLOBAL_ACTION_HOME)
            toast("$site is blocked")
        }
    }

    private fun hasView(root: AccessibilityNodeInfo, id: String): Boolean =
        find(root, id).any { it.isVisibleToUser }

    // Android itself can throw here when the app's window changes meanwhile
    // (seen on Android 15 with Chrome). The next event looks again.
    private fun find(root: AccessibilityNodeInfo, id: String): List<AccessibilityNodeInfo> =
        try {
            root.findAccessibilityNodeInfosByViewId(id) ?: emptyList()
        } catch (e: RuntimeException) {
            emptyList()
        }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }
}
