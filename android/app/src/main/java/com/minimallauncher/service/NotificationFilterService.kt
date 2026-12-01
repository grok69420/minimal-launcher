package com.minimallauncher.service

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Hides notifications from apps the user didn't allow, and keeps a short
 * list of them to read later in the launcher. Calls, alarms and ongoing
 * notifications (music, navigation) are never hidden.
 */
class NotificationFilterService : NotificationListenerService() {

    companion object {
        const val FILTERED_KEY = "filteredNotifications"
        private const val MAX_KEPT = 50
        private val ALWAYS_ALLOWED = setOf(
            "android",
            "com.android.systemui",
            "com.android.phone",
            "com.android.server.telecom",
            "com.google.android.dialer",
            "com.samsung.android.dialer",
            "com.android.dialer",
        )

        fun shouldHide(
            filter: String,
            strictMode: Boolean,
            pkg: String,
            allowed: Set<String>,
            category: String?,
            ongoing: Boolean,
            ownPackage: String,
        ): Boolean {
            val active = filter == "always" || (filter == "focus" && strictMode)
            if (!active || ongoing || pkg == ownPackage || pkg in ALWAYS_ALLOWED || pkg in allowed) return false
            return category != Notification.CATEGORY_CALL && category != Notification.CATEGORY_ALARM
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val prefs = getSharedPreferences(LauncherConfig.PREFS_NAME, Context.MODE_PRIVATE)
        val config = LauncherConfig.read(prefs)
        if (config.notifFilter == "off") return
        val now = System.currentTimeMillis()
        val focusTime = FocusRules.scheduledMode(Calendar.getInstance()) in setOf("focus", "sleep") ||
            LauncherConfig.focusUntil(prefs) > now
        val n = sbn.notification ?: return
        if (!shouldHide(config.notifFilter, focusTime, sbn.packageName, config.notifAllowed, n.category, sbn.isOngoing, packageName)) return
        try {
            cancelNotification(sbn.key)
        } catch (e: SecurityException) {
            return
        }
        // Group summaries carry no message of their own.
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras
        val entry = JSONObject().apply {
            put("pkg", sbn.packageName)
            put("title", extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: "")
            put("text", extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: "")
            put("time", sbn.postTime)
        }
        synchronized(NotificationFilterService::class.java) {
            val old = try {
                JSONArray(prefs.getString(FILTERED_KEY, "[]"))
            } catch (e: Exception) {
                JSONArray()
            }
            val next = JSONArray().put(entry)
            for (i in 0 until minOf(old.length(), MAX_KEPT - 1)) next.put(old.get(i))
            prefs.edit().putString(FILTERED_KEY, next.toString()).apply()
        }
    }
}
