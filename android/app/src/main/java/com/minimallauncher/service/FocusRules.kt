package com.minimallauncher.service

import java.util.Calendar

/** What the user set for one app. All 0 means no rule. */
data class AppRule(
    /** Seconds to wait on a pause screen before the app opens. */
    val delaySec: Int = 0,
    /** Minutes before a "time's up" reminder; a progress bar shows meanwhile. */
    val timerMin: Int = 0,
    /** Minutes the app stays blocked after the user leaves it. */
    val exitBlockMin: Int = 0,
    /** Minutes the app may be used per day; it is blocked from then until midnight. */
    val dailyMin: Int = 0,
)

/** Blocking rules that don't touch Android, so they are unit tested. */
object FocusRules {
    data class ScheduleSlot(val start: Int, val end: Int) {
        val overnight: Boolean get() = start > end
    }

    val scheduleModes = listOf("sleep", "evening", "focus")

    // Calendar.SUNDAY is 1. The settings array uses 0 for Sunday.
    val defaultSchedule = (Calendar.SUNDAY..Calendar.SATURDAY).map { day ->
        mapOf(
            "focus" to if (day in Calendar.MONDAY..Calendar.FRIDAY) ScheduleSlot(540, 1080) else null,
            "evening" to ScheduleSlot(1080, 1350),
            "sleep" to ScheduleSlot(1350, 420),
        )
    }

    /** Same wall-clock rules as src/utils/modes.js. */
    fun scheduledMode(
        dayOfWeek: Int,
        minuteOfDay: Int,
        schedule: List<Map<String, ScheduleSlot?>> = defaultSchedule,
    ): String {
        val today = schedule[dayOfWeek - Calendar.SUNDAY]
        val yesterday = schedule[(dayOfWeek - Calendar.SUNDAY + 6) % 7]
        for (mode in scheduleModes) {
            val slot = today[mode]
            if (slot != null && minuteOfDay >= slot.start && (slot.overnight || minuteOfDay < slot.end)) {
                return mode
            }
            val previous = yesterday[mode]
            if (previous != null && previous.overnight && minuteOfDay < previous.end) return mode
        }
        return "free"
    }

    fun scheduledMode(cal: Calendar, schedule: List<Map<String, ScheduleSlot?>>): String =
        scheduledMode(cal.get(Calendar.DAY_OF_WEEK), cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE), schedule)

    /** Strict: blocking can't be paused or loosened right now. */
    fun isStrict(strictModes: Set<String>, mode: String, focusUntil: Long, now: Long): Boolean =
        mode in strictModes || focusUntil > now

    /** True if going from old to new would unblock or relax anything. */
    fun relaxes(old: Set<String>, new: Set<String>): Boolean = !new.containsAll(old)

    /** True if any app's rule gets weaker: a shorter pause, a later (or no) time reminder or daily limit, a shorter block. */
    fun relaxesRules(old: Map<String, AppRule>, new: Map<String, AppRule>): Boolean = old.any { (pkg, was) ->
        val now = new[pkg] ?: AppRule()
        now.delaySec < was.delaySec ||
            now.exitBlockMin < was.exitBlockMin ||
            laterLimit(was.timerMin, now.timerMin) ||
            laterLimit(was.dailyMin, now.dailyMin)
    }

    private fun laterLimit(was: Int, now: Int): Boolean = was > 0 && (now == 0 || now > was)

    fun dailyLimitReached(limitMin: Int, usedMs: Long, minuteMs: Long = 60_000L): Boolean =
        limitMin > 0 && usedMs >= limitMin * minuteMs

    /** A daily limit in words, like duration() in src/utils/usage.js: 45 min, 1 h 30 min. */
    fun limitText(minutes: Int): String = when {
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0 -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }

    /** True if new settings would let an app through that essential apps only blocks now. */
    fun relaxesEssentials(old: LauncherConfig, new: LauncherConfig): Boolean =
        old.essentialOnly && (!new.essentialOnly || relaxes(new.essentialApps, old.essentialApps))

    /** True if any mode's own blocklist loses an app. */
    fun relaxesModeBlocks(old: Map<String, Set<String>>, new: Map<String, Set<String>>): Boolean =
        old.any { (mode, was) -> relaxes(was, new[mode] ?: emptySet()) }

    /** One activity opening or closing; [kind] is a RESUMED, PAUSED or OFF below. */
    data class UsageStep(val time: Long, val kind: Int, val pkg: String = "", val screen: String = "")

    const val RESUMED = 1
    const val PAUSED = 2
    /** Screen off or phone shut down: nothing is being used. */
    const val OFF = 3

    /**
     * Time each app was in front between [from] and [until]. Only one app
     * counts at a time, so overlapping or missing events never count twice.
     * [steps] may start before [from]; that time isn't counted.
     */
    fun timeInFront(steps: List<UsageStep>, from: Long, until: Long): Map<String, Long> {
        val out = HashMap<String, Long>()
        var open: UsageStep? = null
        fun close(at: Long) {
            open?.let {
                val spent = at - maxOf(from, it.time)
                if (spent > 0) out[it.pkg] = (out[it.pkg] ?: 0L) + spent
            }
            open = null
        }
        steps.forEachIndexed { i, step ->
            when (step.kind) {
                RESUMED -> { close(step.time); open = step }
                PAUSED -> {
                    // Already open at the start of the period.
                    if (i == 0) open = step.copy(time = from)
                    if (open?.pkg == step.pkg && open?.screen == step.screen) close(step.time)
                }
                else -> close(step.time)
            }
        }
        close(until)
        return out
    }

    // Timed blocks are kept as "package|until" strings in a string set.
    fun decodeTemp(entries: Set<String>?): Map<String, Long> =
        (entries ?: emptySet()).mapNotNull { e ->
            val i = e.lastIndexOf('|')
            if (i <= 0) return@mapNotNull null
            val until = e.substring(i + 1).toLongOrNull() ?: return@mapNotNull null
            e.substring(0, i) to until
        }.toMap()

    fun encodeTemp(map: Map<String, Long>): Set<String> = map.map { (p, t) -> "$p|$t" }.toSet()

    /** Drops expired timed blocks. */
    fun activeTemp(map: Map<String, Long>, now: Long): Map<String, Long> = map.filterValues { it > now }

    /** Adds a timed block; never shortens one already running. */
    fun addTemp(map: Map<String, Long>, pkg: String, until: Long, now: Long): Map<String, Long> {
        val next = activeTemp(map, now).toMutableMap()
        next[pkg] = maxOf(until, next[pkg] ?: 0L)
        return next
    }

    fun isBlocked(pkg: String, blocked: Set<String>, temp: Map<String, Long>, now: Long): Boolean =
        pkg in blocked || (temp[pkg] ?: 0L) > now

    /** How full the in-app timer bar is, 0 to 1. */
    fun timerFraction(elapsedMs: Long, limitMs: Long): Float =
        if (limitMs <= 0) 0f else (elapsedMs.toFloat() / limitMs).coerceIn(0f, 1f)
}
