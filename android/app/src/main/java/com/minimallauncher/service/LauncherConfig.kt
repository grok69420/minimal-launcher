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
    /** Apps also blocked while a mode is on, by mode. */
    val modeBlocks: Map<String, Set<String>> = emptyMap(),
    /** A mode picked by hand, and when it ends (0: when the user picks another). */
    val pickedMode: String? = null,
    val pickedUntil: Long = 0L,
    val clock12: Boolean = false,
    /** Block every app that isn't in essentialApps; see EssentialApps. */
    val essentialOnly: Boolean = false,
    val essentialApps: Set<String> = emptySet(),
) {
    fun scheduledMode(now: Long): String =
        FocusRules.scheduledMode(Calendar.getInstance().apply { timeInMillis = now }, modeSchedule)

    /** The picked mode while it lasts, otherwise the schedule's. Same rule as src/utils/modes.js. */
    fun currentMode(now: Long): String =
        pickedMode?.takeIf { pickedUntil == 0L || now < pickedUntil } ?: scheduledMode(now)

    /** When the current mode ends, or 0 if that isn't known. */
    fun modeEnds(now: Long): Long {
        if (pickedMode != null && now < pickedUntil) return pickedUntil
        val mode = currentMode(now)
        if (pickedMode != null && pickedUntil == 0L) return 0L
        val minute = 60_000L
        var at = now / minute * minute
        repeat(8 * 24 * 60) {
            at += minute
            if (scheduledMode(at) != mode) return at
        }
        return 0L
    }

    /**
     * Whether a focus timer or a strict mode is on. Not a strict mode picked by
     * hand without an end: the schedule never changes then, and strict mode would
     * lock itself in for good.
     */
    fun strictNow(now: Long, focusUntil: Long = 0L): Boolean =
        focusUntil > now || currentMode(now) in strictModes && !(pickedMode != null && pickedUntil == 0L)

    /** True if [next] would leave a strict mode, or block less, than this does now. */
    fun loosenedBy(next: LauncherConfig, now: Long): Boolean {
        val from = currentMode(now)
        val to = next.currentMode(now)
        return FocusRules.relaxes(strictModes, next.strictModes) ||
            modeSchedule != next.modeSchedule ||
            FocusRules.relaxesRules(rules, next.rules) ||
            FocusRules.relaxesEssentials(this, next) ||
            FocusRules.relaxesModeBlocks(modeBlocks, next.modeBlocks) ||
            (blockShorts && !next.blockShorts) ||
            (blockSites && !next.blockSites) ||
            (from != to && from in strictModes && to !in strictModes) ||
            (from != to && FocusRules.relaxes(modeBlocks[from] ?: emptySet(), next.modeBlocks[to] ?: emptySet()))
    }

    companion object {
        const val PREFS_NAME = "AppBlocker"
        const val BLOCKING_ENABLED_KEY = "blockingEnabled"
        const val SETTINGS_KEY = "setting.launcher"
        const val TEMP_BLOCKS_KEY = "tempBlocks"
        const val FOCUS_UNTIL_KEY = "focusUntil"
        const val FOCUS_NOTIFIED_KEY = "focusNotified"

        val MODES = FocusRules.scheduleModes + "free"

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
                            dailyMin = r.optInt("daily", 0),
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
                    modeBlocks = json.optJSONObject("modeBlocks")?.let { obj ->
                        MODES.associateWith { strings(obj, it) }.filterValues { it.isNotEmpty() }
                    } ?: emptyMap(),
                    pickedMode = json.optJSONObject("pickedMode")?.optString("mode")?.takeIf { it in MODES },
                    pickedUntil = json.optJSONObject("pickedMode")?.optLong("until", 0L) ?: 0L,
                    clock12 = json.optBoolean("clock12", false),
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

        /** The mode the launcher shows: Focus while a timer runs. */
        fun modeNow(prefs: SharedPreferences, now: Long): String =
            if (focusUntil(prefs) > now) "focus" else read(prefs).currentMode(now)

        /** Apps on the blocklists of the modes on now. */
        fun modeBlocksNow(prefs: SharedPreferences, now: Long): Set<String> {
            val config = read(prefs)
            return FocusRules.activeModes(config.currentMode(now), focusUntil(prefs) > now)
                .flatMapTo(HashSet()) { config.modeBlocks[it] ?: emptySet() }
        }

        /** Paused blocking comes back on during strict hours and focus timers. */
        fun isBlockingOn(prefs: SharedPreferences, now: Long): Boolean =
            prefs.getBoolean(BLOCKING_ENABLED_KEY, true) || isStrictNow(prefs, now)

        fun isStrictNow(prefs: SharedPreferences, now: Long = System.currentTimeMillis()): Boolean {
            return read(prefs).strictNow(now, focusUntil(prefs))
        }

        /**
         * A mode picked by hand lasts until the schedule next changes. In a new
         * time zone that is another moment. Strict modes never get shorter.
         */
        fun timeZoneChanged(prefs: SharedPreferences, now: Long) {
            val config = read(prefs)
            if (config.pickedMode == null || now >= config.pickedUntil) return
            val next = LauncherConfig(emptySet(), emptyMap(), modeSchedule = config.modeSchedule).modeEnds(now)
            if (next == 0L || config.strictNow(now) && next < config.pickedUntil) return
            prefs.edit().also { movePick(prefs, it, next) }.apply()
        }

        /** Puts another end time on the mode picked by hand. */
        fun movePick(prefs: SharedPreferences, edit: SharedPreferences.Editor, until: Long) {
            val json = JSONObject(prefs.getString(SETTINGS_KEY, null) ?: return)
            json.getJSONObject("pickedMode").put("until", until)
            edit.putString(SETTINGS_KEY, json.toString())
        }
    }
}
