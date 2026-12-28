package com.minimallauncher.service

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import android.telecom.TelecomManager

/**
 * "Essential apps only": every app with a launcher icon is blocked unless the
 * user picked it. Apps installed later are blocked too, because the list says
 * what is allowed, not what is blocked.
 */
object EssentialApps {
    // Emergency and call screens, by name: no intent reliably finds them.
    private val EMERGENCY = setOf(
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.emergency",
        "com.google.android.apps.safetyhub",
    )

    /**
     * Apps that stay open whatever the user picks: calls, ringing alarms,
     * Android's settings, the system file picker (essential apps use it to
     * attach files) and home apps.
     */
    fun alwaysAllowed(context: Context): Set<String> {
        val pm = context.packageManager
        val out = EMERGENCY.toMutableSet()
        out.add(context.packageName)
        val telecom = context.getSystemService(TelecomManager::class.java)
        telecom?.defaultDialerPackage?.let { out.add(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) telecom?.systemDialerPackage?.let { out.add(it) }
        val intents = listOf(
            Intent(AlarmClock.ACTION_SHOW_ALARMS),
            Intent(Settings.ACTION_SETTINGS),
            Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),
        )
        for (intent in intents) {
            pm.queryIntentActivities(intent, 0).forEach { out.add(it.activityInfo.packageName) }
        }
        return out + homeApps(context)
    }

    fun homeApps(context: Context): Set<String> = context.packageManager
        .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
        .mapTo(HashSet()) { it.activityInfo.packageName }

    /** True if essential apps only is on and leaves this app out. */
    fun blocks(context: Context, config: LauncherConfig, pkg: String): Boolean {
        if (!config.essentialOnly || pkg in config.essentialApps) return false
        // Screens of packages without an icon (installers, share sheets,
        // sign-in pages) belong to Android or to the app that opened them.
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        if (context.packageManager.queryIntentActivities(launcher, 0).isEmpty()) return false
        return pkg !in alwaysAllowed(context)
    }
}
