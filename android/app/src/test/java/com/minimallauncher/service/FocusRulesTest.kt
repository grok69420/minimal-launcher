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
        assertTrue(FocusRules.isStrict(setOf("focus"), "focus", 0, 100))
        assertFalse(FocusRules.isStrict(setOf("focus"), "evening", 0, 100))
        assertTrue(FocusRules.isStrict(emptySet(), "free", 200, 100))
        assertFalse(FocusRules.isStrict(emptySet(), "free", 50, 100))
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
}
