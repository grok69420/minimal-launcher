package com.minimallauncher.service

import android.content.SharedPreferences
import org.json.JSONObject
import java.util.Calendar

/**
 * The parts of the launcher settings (saved by JS as JSON) that blocking
 * needs, plus the timed blocks and focus timer that native code owns.
 */
class LauncherConfig(
    val strictModes: Set<String>,
    val rules: Map<String, AppRule>,
    val blockShorts: Boolean = false,
    val blockSites: Boolean = false,
    /** "off", "always" or "apps". */
    val grayscale: String = "off",
    val grayApps: Set<String> = emptySet(),
    /** "off", "always" or "focus" (focus and sleep hours, or a focus timer). */
    val notifFilter: String = "off",
    val notifAllowed: Set<String> = emptySet(),
) {
    companion object {
        const val PREFS_NAME = "AppBlocker"
        const val SETTINGS_KEY = "setting.launcher"
        const val TEMP_BLOCKS_KEY = "tempBlocks"
        const val FOCUS_UNTIL_KEY = "focusUntil"
        const val FOCUS_NOTIFIED_KEY = "focusNotified"

        private var cachedRaw: String? = null
        private var cached = LauncherConfig(emptySet(), emptyMap())

        fun read(prefs: SharedPreferences): LauncherConfig {
            val raw = prefs.getString(SETTINGS_KEY, null)
            if (raw == cachedRaw) return cached
            cached = parse(raw)
            cachedRaw = raw
            return cached
        }

        fun parse(raw: String?): LauncherConfig {
            if (raw.isNullOrEmpty()) return LauncherConfig(emptySet(), emptyMap())
            return try {
                val json = JSONObject(raw)
                val strict = mutableSetOf<String>()
                json.optJSONArray("strictModes")?.let { arr ->
                    for (i in 0 until arr.length()) strict.add(arr.optString(i))
                }
                val rules = mutableMapOf<String, AppRule>()
                json.optJSONObject("appRules")?.let { obj ->
                    obj.keys().forEach { pkg ->
                        val r = obj.optJSONObject(pkg) ?: return@forEach
                        rules[pkg] = AppRule(
                            delaySec = r.optInt("delay", 0),
                            timerMin = r.optInt("timer", 0),
                            exitBlockMin = r.optInt("exitBlock", 0),
                        )
                    }
                }
                LauncherConfig(
                    strict,
                    rules,
                    blockShorts = json.optBoolean("blockShorts", false),
                    blockSites = json.optBoolean("blockSites", false),
                    grayscale = json.optString("grayscale", "off"),
                    grayApps = strings(json, "grayApps"),
                    notifFilter = json.optString("notifFilter", "off"),
                    notifAllowed = strings(json, "notifAllowed"),
                )
            } catch (e: Exception) {
                LauncherConfig(emptySet(), emptyMap())
            }
        }

        private fun strings(json: JSONObject, key: String): Set<String> {
            val out = mutableSetOf<String>()
            json.optJSONArray(key)?.let { arr ->
                for (i in 0 until arr.length()) out.add(arr.optString(i))
            }
            return out
        }

        fun tempBlocks(prefs: SharedPreferences, now: Long): Map<String, Long> =
            FocusRules.activeTemp(FocusRules.decodeTemp(prefs.getStringSet(TEMP_BLOCKS_KEY, null)), now)

        fun addTempBlock(prefs: SharedPreferences, pkg: String, until: Long, now: Long) {
            val next = FocusRules.addTemp(tempBlocks(prefs, now), pkg, until, now)
            prefs.edit().putStringSet(TEMP_BLOCKS_KEY, FocusRules.encodeTemp(next)).apply()
        }

        fun focusUntil(prefs: SharedPreferences): Long = prefs.getLong(FOCUS_UNTIL_KEY, 0L)

        fun isStrictNow(prefs: SharedPreferences, now: Long = System.currentTimeMillis()): Boolean =
            FocusRules.isStrict(
                read(prefs).strictModes,
                FocusRules.scheduledMode(Calendar.getInstance()),
                focusUntil(prefs),
                now,
            )
    }
}
