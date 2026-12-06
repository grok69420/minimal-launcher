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
    /** Same schedule as src/utils/modes.js scheduledMode. */
    fun scheduledMode(dayOfWeek: Int, minuteOfDay: Int): String {
        val weekday = dayOfWeek in Calendar.MONDAY..Calendar.FRIDAY
        return when {
            minuteOfDay >= 22 * 60 + 30 || minuteOfDay < 7 * 60 -> "sleep"
            minuteOfDay >= 18 * 60 -> "evening"
            weekday && minuteOfDay >= 9 * 60 -> "focus"
            else -> "free"
        }
    }

    fun scheduledMode(cal: Calendar): String =
        scheduledMode(cal.get(Calendar.DAY_OF_WEEK), cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE))

    /** Strict: blocking can't be paused or loosened right now. */
    fun isStrict(strictModes: Set<String>, mode: String, focusUntil: Long, now: Long): Boolean =
        mode in strictModes || focusUntil > now

    /** True if going from old to new would unblock or relax anything. */
    fun relaxes(old: Set<String>, new: Set<String>): Boolean = !new.containsAll(old)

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
