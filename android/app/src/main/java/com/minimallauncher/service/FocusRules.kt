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

    /**
     * The modes whose own blocklists apply. A focus timer adds Focus to the
     * current mode; it must not open what that mode blocks.
     */
    fun activeModes(mode: String, timerRunning: Boolean): Set<String> =
        if (timerRunning) setOf(mode, "focus") else setOf(mode)

    /**
     * True if the phone's clock was changed between two looks: [wallMs] passed
     * on it, but [elapsedMs] on the clock nobody can set. Two seconds is where
     * Android starts to move past usage events too.
     */
    fun clockMoved(wallMs: Long, elapsedMs: Long): Boolean = kotlin.math.abs(wallMs - elapsedMs) > 2_000L

    /**
     * A deadline after the phone's clock moved by [moved]: as much time left as
     * before, and one that had passed stays passed. No timer runs for more than a
     * day, so if more seemed left, the old clock was the wrong one (a phone that
     * started with a flat clock battery) and the deadline is right as it is.
     */
    fun moveDeadline(until: Long, moved: Long, now: Long): Long {
        val left = until - (now - moved)
        return when {
            left > DAY_MS -> until
            left > 0 -> until + moved
            else -> minOf(until, now)
        }
    }

    private const val DAY_MS = 24 * 60 * 60_000L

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
    /** A screen was closed, also by a crash that skipped its pause. */
    const val STOPPED = 4

    /**
     * Time each app was in front between [from] and [until]. Only one app
     * counts at a time, so overlapping or missing events never count twice.
     * When that one closes and an earlier one never did, the earlier one is in
     * front again: on some phones Recents opens and closes over an app that way.
     * [steps] may start before [from]; that time isn't counted.
     */
    fun timeInFront(steps: List<UsageStep>, from: Long, until: Long): Map<String, Long> {
        val out = HashMap<String, Long>()
        var open: UsageStep? = null
        val under = mutableListOf<UsageStep>()
        fun same(a: UsageStep, b: UsageStep) = a.pkg == b.pkg && a.screen == b.screen
        fun close(at: Long) {
            open?.let {
                val spent = at - maxOf(from, it.time)
                if (spent > 0) out[it.pkg] = (out[it.pkg] ?: 0L) + spent
            }
            open = null
        }
        var first = true
        steps.forEach { step ->
            when (step.kind) {
                RESUMED -> {
                    open?.let { if (!same(it, step)) under.add(it) }
                    under.removeAll { same(it, step) }
                    close(step.time)
                    open = step
                }
                PAUSED -> {
                    // Already open at the start of the period.
                    if (first) open = step.copy(time = from)
                    under.removeAll { same(it, step) }
                    if (open?.let { same(it, step) } == true) {
                        close(step.time)
                        open = under.removeLastOrNull()?.copy(time = step.time)
                    }
                }
                STOPPED -> under.removeAll { same(it, step) }
                else -> { close(step.time); under.clear() }
            }
            if (step.kind != STOPPED) first = false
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
