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
    fun promptsUseTheHomeScreenColours() {
        assertEquals("#1E1030", Palette.of("modes", "sleep").bg)
        assertEquals("#000000", Palette.of("black", "focus").bg)
        assertEquals("#FF5A1F", Palette.of("unknown", "unknown").bg)
    }
}
