package com.minimallauncher.service

import android.content.SharedPreferences
import org.json.JSONArray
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
    val modeSchedule: List<Map<String, FocusRules.ScheduleSlot?>> = FocusRules.defaultSchedule,
    /** Block every app that isn't in essentialApps; see EssentialApps. */
    val essentialOnly: Boolean = false,
    val essentialApps: Set<String> = emptySet(),
) {
    fun scheduledMode(now: Long): String =
        FocusRules.scheduledMode(Calendar.getInstance().apply { timeInMillis = now }, modeSchedule)

    companion object {
        const val PREFS_NAME = "AppBlocker"
        const val SETTINGS_KEY = "setting.launcher"
        const val TEMP_BLOCKS_KEY = "tempBlocks"
        const val FOCUS_UNTIL_KEY = "focusUntil"
        const val FOCUS_NOTIFIED_KEY = "focusNotified"

        private var cachedRaw: String? = null
        private var cached = LauncherConfig(emptySet(), emptyMap())

        @Synchronized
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
                    modeSchedule = parseSchedule(json.optJSONArray("modeSchedule")),
                    essentialOnly = json.optBoolean("essentialOnly", false),
                    essentialApps = strings(json, "essentialApps"),
                )
            } catch (e: Exception) {
                LauncherConfig(emptySet(), emptyMap())
            }
        }

        private fun parseSchedule(days: JSONArray?): List<Map<String, FocusRules.ScheduleSlot?>> {
            if (days == null || days.length() != 7) return FocusRules.defaultSchedule
            return FocusRules.defaultSchedule.mapIndexed { index, defaults ->
                val day = days.optJSONObject(index) ?: return@mapIndexed defaults
                FocusRules.scheduleModes.associateWith { mode ->
                    if (day.has(mode) && day.isNull(mode)) null
                    else parseSlot(day.optJSONArray(mode)) ?: defaults[mode]
                }
            }
        }

        private fun parseSlot(slot: JSONArray?): FocusRules.ScheduleSlot? {
            if (slot == null || slot.length() != 2) return null
            val start = (slot.opt(0) as? Number)?.toDouble() ?: return null
            val end = (slot.opt(1) as? Number)?.toDouble() ?: return null
            if (start % 1 != 0.0 || end % 1 != 0.0 || start == end) return null
            if (start.toInt() !in 0..1439 || end.toInt() !in 0..1439) return null
            return FocusRules.ScheduleSlot(start.toInt(), end.toInt())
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

        fun isStrictNow(prefs: SharedPreferences, now: Long = System.currentTimeMillis()): Boolean {
            val config = read(prefs)
            return FocusRules.isStrict(config.strictModes, config.scheduledMode(now), focusUntil(prefs), now)
        }
    }
}
