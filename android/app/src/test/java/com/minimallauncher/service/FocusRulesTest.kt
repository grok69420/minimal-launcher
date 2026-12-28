package com.minimallauncher.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class FocusRulesTest {
    @Test
    fun scheduleMatchesTheJsSchedule() {
        assertEquals("focus", FocusRules.scheduledMode(Calendar.MONDAY, 9 * 60))
        assertEquals("free", FocusRules.scheduledMode(Calendar.SATURDAY, 10 * 60))
        assertEquals("evening", FocusRules.scheduledMode(Calendar.SUNDAY, 18 * 60))
        assertEquals("sleep", FocusRules.scheduledMode(Calendar.TUESDAY, 22 * 60 + 30))
        assertEquals("sleep", FocusRules.scheduledMode(Calendar.TUESDAY, 6 * 60 + 59))
        assertEquals("free", FocusRules.scheduledMode(Calendar.FRIDAY, 8 * 60))
    }

    @Test
    fun overnightSlotCarriesOverFromItsStartDay() {
        val schedule = FocusRules.defaultSchedule.toMutableList()
        schedule[0] = schedule[0] + ("sleep" to FocusRules.ScheduleSlot(1320, 600))
        schedule[1] = schedule[1] + ("focus" to FocusRules.ScheduleSlot(480, 660))
        assertEquals("sleep", FocusRules.scheduledMode(Calendar.MONDAY, 599, schedule))
        assertEquals("focus", FocusRules.scheduledMode(Calendar.MONDAY, 600, schedule))
        assertEquals("free", FocusRules.scheduledMode(Calendar.MONDAY, 660, schedule))
    }

    @Test
    fun strictDuringStrictModesOrARunningTimer() {
        assertTrue(config(setOf("focus"), picked = "focus", until = noon + hour).strictNow(noon))
        assertFalse(config(setOf("focus")).strictNow(noon))
        assertTrue(config().strictNow(noon, focusUntil = noon + 1))
        assertFalse(config().strictNow(noon, focusUntil = noon - 1))
    }

    @Test
    fun removingAnythingRelaxes() {
        assertTrue(FocusRules.relaxes(setOf("a", "b"), setOf("a")))
        assertFalse(FocusRules.relaxes(setOf("a"), setOf("a", "b")))
    }

    @Test
    fun essentialsRelaxWhenTurnedOffOrWidened() {
        fun config(on: Boolean, vararg apps: String) =
            LauncherConfig(emptySet(), emptyMap(), essentialOnly = on, essentialApps = apps.toSet())
        assertTrue(FocusRules.relaxesEssentials(config(true, "a"), config(false, "a")))
        assertTrue(FocusRules.relaxesEssentials(config(true, "a"), config(true, "a", "b")))
        assertFalse(FocusRules.relaxesEssentials(config(true, "a", "b"), config(true, "a")))
        assertFalse(FocusRules.relaxesEssentials(config(false), config(true, "a")))
    }

    @Test
    fun timedBlocksRoundTripAndExpire() {
        val map = mapOf("com.x.y" to 500L, "a" to 50L)
        assertEquals(map, FocusRules.decodeTemp(FocusRules.encodeTemp(map)))
        assertEquals(mapOf("com.x.y" to 500L), FocusRules.activeTemp(map, 100))
        assertTrue(FocusRules.isBlocked("com.x.y", emptySet(), map, 100))
        assertFalse(FocusRules.isBlocked("a", emptySet(), map, 100))
        assertTrue(FocusRules.isBlocked("a", setOf("a"), map, 100))
        assertEquals(emptyMap<String, Long>(), FocusRules.decodeTemp(setOf("bad", "|1", "x|y")))
    }

    @Test
    fun addingATimedBlockNeverShortensIt() {
        val map = mapOf("a" to 900L)
        assertEquals(900L, FocusRules.addTemp(map, "a", 300, 100)["a"])
        assertEquals(1200L, FocusRules.addTemp(map, "a", 1200, 100)["a"])
    }

    @Test
    fun timerFractionIsClamped() {
        assertEquals(0.5f, FocusRules.timerFraction(30, 60), 0.001f)
        assertEquals(1f, FocusRules.timerFraction(90, 60), 0.001f)
        assertEquals(0f, FocusRules.timerFraction(10, 0), 0.001f)
    }

    @Test
    fun strictModeSeesWeakerAppRules() {
        val old = mapOf("a" to AppRule(delaySec = 10, timerMin = 10, exitBlockMin = 15))
        fun relaxed(rule: AppRule) = FocusRules.relaxesRules(old, mapOf("a" to rule))
        assertFalse(relaxed(AppRule(10, 10, 15)))
        assertFalse(relaxed(AppRule(20, 5, 30)))
        assertTrue(relaxed(AppRule(5, 10, 15)))
        assertTrue(relaxed(AppRule(10, 15, 15)))
        assertTrue(relaxed(AppRule(10, 0, 15)))
        assertTrue(relaxed(AppRule(10, 10, 5)))
        assertTrue(FocusRules.relaxesRules(old, emptyMap()))
        assertFalse(FocusRules.relaxesRules(emptyMap(), old))
    }

    @Test
    fun dailyLimitBlocksOnceUsedUpAndOnlyRelaxesWhenRaised() {
        assertFalse(FocusRules.dailyLimitReached(0, 1_000_000_000))
        assertFalse(FocusRules.dailyLimitReached(30, 30 * 60_000L - 1))
        assertTrue(FocusRules.dailyLimitReached(30, 30 * 60_000L))
        val old = mapOf("a" to AppRule(dailyMin = 30))
        assertTrue(FocusRules.relaxesRules(old, mapOf("a" to AppRule(dailyMin = 45))))
        assertTrue(FocusRules.relaxesRules(old, emptyMap()))
        assertFalse(FocusRules.relaxesRules(old, mapOf("a" to AppRule(dailyMin = 15))))
        assertEquals("45 min", FocusRules.limitText(45))
        assertEquals("1 h", FocusRules.limitText(60))
        assertEquals("1 h 30 min", FocusRules.limitText(90))
    }

    private fun step(time: Long, kind: Int, pkg: String = "") = FocusRules.UsageStep(time, kind, pkg, "Main")

    @Test
    fun timeInFrontCountsOneAppAtATime() {
        val steps = listOf(
            step(10, FocusRules.PAUSED, "early"), // open since before the period
            step(10, FocusRules.RESUMED, "a"),
            step(30, FocusRules.RESUMED, "b"), // a's pause arrives late
            step(35, FocusRules.PAUSED, "a"),
            step(50, FocusRules.OFF),
            step(80, FocusRules.RESUMED, "a"),
        )
        assertEquals(mapOf("early" to 10L, "a" to 40L, "b" to 20L), FocusRules.timeInFront(steps, 0, 100))
        assertEquals(emptyMap<String, Long>(), FocusRules.timeInFront(emptyList(), 0, 100))
    }

    @Test
    fun timeBeforeThePeriodIsNotCounted() {
        val steps = listOf(
            step(10, FocusRules.RESUMED, "early"),
            step(40, FocusRules.PAUSED, "early"),
            step(60, FocusRules.RESUMED, "a"), // still open when the period starts at 100
        )
        assertEquals(mapOf("a" to 50L), FocusRules.timeInFront(steps, 100, 150))
    }

    // Sunday 1 Nov 2026, 12:00 in the machine's own time zone: free time.
    private val noon = Calendar.getInstance().apply { clear(); set(2026, 10, 1, 12, 0) }.timeInMillis
    private val hour = 3_600_000L

    private fun config(
        strict: Set<String> = emptySet(),
        picked: String? = null,
        until: Long = 0L,
        blocks: Map<String, Set<String>> = emptyMap(),
    ) = LauncherConfig(strict, emptyMap(), modeBlocks = blocks, pickedMode = picked, pickedUntil = until)

    @Test
    fun pickedModeLastsUntilItsEnd() {
        assertEquals("free", config().currentMode(noon))
        assertEquals(noon + 6 * hour, config().modeEnds(noon))
        val picked = config(picked = "focus", until = noon + hour)
        assertEquals("focus", picked.currentMode(noon))
        assertEquals(noon + hour, picked.modeEnds(noon))
        assertEquals("free", picked.currentMode(noon + hour))
        assertEquals("focus", config(picked = "focus").currentMode(noon + 100 * hour))
        assertEquals(0L, config(picked = "focus").modeEnds(noon))
    }

    @Test
    fun strictModeHoldsThePickedModeAndModeBlocklists() {
        val strict = config(setOf("focus"), "focus", noon + hour, mapOf("focus" to setOf("a")))
        assertTrue(strict.loosenedBy(config(setOf("focus"), blocks = strict.modeBlocks), noon))
        assertTrue(strict.loosenedBy(config(setOf("focus"), "focus", noon + hour), noon))
        assertFalse(strict.loosenedBy(config(setOf("focus"), "focus", noon + hour, mapOf("focus" to setOf("a", "b"))), noon))
    }

    @Test
    fun aFocusTimerAddsToTheModeItRunsIn() {
        assertEquals(setOf("sleep"), FocusRules.activeModes("sleep", false))
        assertEquals(setOf("sleep", "focus"), FocusRules.activeModes("sleep", true))
        assertEquals(setOf("focus"), FocusRules.activeModes("focus", true))
    }

    @Test
    fun aChangedClockIsNoticedBothWays() {
        assertFalse(FocusRules.clockMoved(400, 410))
        assertFalse(FocusRules.clockMoved(3_600_000, 3_600_500)) // polling paused for an hour
        assertTrue(FocusRules.clockMoved(-2 * hour, 400))
        assertTrue(FocusRules.clockMoved(2 * hour, 400))
    }

    @Test
    fun screenOffTimeIsNotTimeInTheApp() {
        val session = AppSession()
        assertEquals(0L, session.elapsed(100, 600))
        assertEquals(600L, session.limitMs)
        session.screenOn(200) // screen was never off
        session.screenOff(300)
        session.screenOff(350)
        session.screenOn(5_000)
        assertEquals(300L, session.elapsed(5_100, 600))
    }

    @Test
    fun moreTimeCountsFromWhenItIsAskedFor() {
        val session = AppSession()
        session.elapsed(0, 100)
        // The reminder stayed open far longer than the extra time.
        session.extend(1_000, 50)
        assertTrue(session.elapsed(1_040, 100) < session.limitMs)
        assertTrue(session.elapsed(1_050, 100) >= session.limitMs)
        session.reset()
        assertEquals(0L, session.elapsed(2_000, 100))
        assertEquals(100L, session.limitMs)
    }

    @Test
    fun aModePickedWithoutAnEndIsNotStrict() {
        assertTrue(config(setOf("evening"), picked = "evening", until = noon + hour).strictNow(noon))
        // The schedule never ends it, so strict mode could never be left again.
        assertFalse(config(setOf("evening"), picked = "evening").strictNow(noon))
        assertFalse(config(setOf("focus"), picked = "evening", until = noon + hour).strictNow(noon))
    }

    @Test
    fun aDeadlineKeepsItsTimeLeftWhenTheClockIsChanged() {
        // Two hours forward with one hour left, and two hours back.
        assertEquals(noon + 3 * hour, FocusRules.moveDeadline(noon + hour, 2 * hour, noon + 2 * hour))
        assertEquals(noon - hour, FocusRules.moveDeadline(noon + hour, -2 * hour, noon - 2 * hour))
        // Over since an hour: setting the clock back doesn't start it again.
        assertEquals(noon - 2 * hour, FocusRules.moveDeadline(noon - hour, -2 * hour, noon - 2 * hour))
        // The phone started in 1970 and then learned the time.
        assertEquals(noon + hour, FocusRules.moveDeadline(noon + hour, noon, noon))
    }

    @Test
    fun timeGoesOnAfterRecentsClosesOverAnApp() {
        val steps = listOf(
            step(0, FocusRules.RESUMED, "a"),
            step(20, FocusRules.RESUMED, "recents"),
            step(30, FocusRules.PAUSED, "recents"),
        )
        assertEquals(mapOf("a" to 90L, "recents" to 10L), FocusRules.timeInFront(steps, 0, 100))
        // a crashed under Recents: it isn't in front again.
        val crashed = steps.toMutableList().apply { add(2, step(25, FocusRules.STOPPED, "a")) }
        assertEquals(mapOf("a" to 20L, "recents" to 10L), FocusRules.timeInFront(crashed, 0, 100))
    }
}
