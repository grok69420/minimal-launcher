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

    /** True if any app's rule gets weaker: a shorter pause, a later (or no) time reminder, a shorter block. */
    fun relaxesRules(old: Map<String, AppRule>, new: Map<String, AppRule>): Boolean = old.any { (pkg, was) ->
        val now = new[pkg] ?: AppRule()
        now.delaySec < was.delaySec ||
            now.exitBlockMin < was.exitBlockMin ||
            (was.timerMin > 0 && (now.timerMin == 0 || now.timerMin > was.timerMin))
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
