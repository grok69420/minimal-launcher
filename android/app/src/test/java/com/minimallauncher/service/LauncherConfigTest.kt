package com.minimallauncher.service

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** What the blocker makes of the saved settings, timed blocks and focus timer. */
class LauncherConfigTest {
    // Monday 30 Nov 2026, 10:00: focus hours, until 18:00.
    private val now = Calendar.getInstance().apply { clear(); set(2026, 10, 30, 10, 0) }.timeInMillis
    private val hour = 3_600_000L

    private fun saved(json: String, vararg more: Pair<String, Any?>) =
        FakePrefs(LauncherConfig.SETTINGS_KEY to json, *more)

    @Test
    fun readsEverySettingTheBlockerUses() {
        val c = LauncherConfig.parse(
            """{"strictModes":["focus"],"appRules":{"a":{"delay":5,"timer":10,"exitBlock":15,"daily":30},"b":7},
                "blockShorts":true,"blockSites":true,"grayscale":"apps","grayApps":["g"],"notifFilter":"focus",
                "notifAllowed":["n"],"clock12":true,"essentialOnly":true,"essentialApps":["e"]}""",
        )
        assertEquals(setOf("focus"), c.strictModes)
        assertEquals(mapOf("a" to AppRule(delaySec = 5, timerMin = 10, exitBlockMin = 15, dailyMin = 30)), c.rules)
        assertTrue(c.blockShorts && c.blockSites && c.clock12 && c.essentialOnly)
        assertEquals("apps", c.grayscale)
        assertEquals(setOf("g"), c.grayApps)
        assertEquals("focus", c.notifFilter)
        assertEquals(setOf("n"), c.notifAllowed)
        assertEquals(setOf("e"), c.essentialApps)
    }

    @Test
    fun missingOrBrokenSettingsGiveTheDefaults() {
        for (raw in listOf(null, "", "{}", "not json")) {
            val c = LauncherConfig.parse(raw)
            assertEquals(emptySet<String>(), c.strictModes)
            assertEquals(emptyMap<String, AppRule>(), c.rules)
            assertFalse(c.blockShorts || c.blockSites || c.clock12 || c.essentialOnly)
            assertEquals("off", c.grayscale)
            assertEquals("off", c.notifFilter)
            assertNull(c.pickedMode)
            assertEquals("focus", c.currentMode(now))
        }
    }

    @Test
    fun aChangedSettingIsSeenAtOnce() {
        val prefs = saved("""{"clock12":true}""")
        assertTrue(LauncherConfig.read(prefs).clock12)
        assertTrue(LauncherConfig.read(prefs) === LauncherConfig.read(prefs))
        prefs.edit().putString(LauncherConfig.SETTINGS_KEY, "{}").apply()
        assertFalse(LauncherConfig.read(prefs).clock12)
    }

    @Test
    fun pausedBlockingComesBackInStrictHoursAndFocusTimers() {
        val paused = LauncherConfig.BLOCKING_ENABLED_KEY to false
        assertTrue(LauncherConfig.isBlockingOn(saved("{}"), now))
        assertFalse(LauncherConfig.isBlockingOn(saved("{}", paused), now))
        assertTrue(LauncherConfig.isBlockingOn(saved("""{"strictModes":["focus"]}""", paused), now))
        assertFalse(LauncherConfig.isBlockingOn(saved("""{"strictModes":["sleep"]}""", paused), now))
        fun timer(until: Long) = saved("{}", paused, LauncherConfig.FOCUS_UNTIL_KEY to until)
        assertTrue(LauncherConfig.isBlockingOn(timer(now + 1), now))
        assertFalse(LauncherConfig.isBlockingOn(timer(now), now))
    }

    @Test
    fun aTimerShowsFocusOnlyWhileItRuns() {
        val evening = now + 9 * hour
        val prefs = saved("{}", LauncherConfig.FOCUS_UNTIL_KEY to evening + 1)
        assertEquals("focus", LauncherConfig.modeNow(prefs, evening))
        assertEquals("evening", LauncherConfig.modeNow(prefs, evening + 1))
    }

    @Test
    fun timedBlocksAreSavedAndEndByThemselves() {
        val prefs = saved("{}")
        LauncherConfig.addTempBlock(prefs, "a", now + hour, now)
        LauncherConfig.addTempBlock(prefs, "b", now + 2 * hour, now)
        assertEquals(mapOf("a" to now + hour, "b" to now + 2 * hour), LauncherConfig.tempBlocks(prefs, now))
        assertEquals(mapOf("b" to now + 2 * hour), LauncherConfig.tempBlocks(prefs, now + hour))
    }

    @Test
    fun strictModeSeesEssentialAppsAndOtherModesListsShrink() {
        val old = LauncherConfig.parse("""{"essentialOnly":true,"essentialApps":["a"],"modeBlocks":{"sleep":["x"]}}""")
        fun loosens(json: String) = old.loosenedBy(LauncherConfig.parse(json), now)
        assertFalse(loosens("""{"essentialOnly":true,"essentialApps":["a"],"modeBlocks":{"sleep":["x"]}}"""))
        assertTrue(loosens("""{"essentialOnly":true,"essentialApps":["a","b"],"modeBlocks":{"sleep":["x"]}}"""))
        assertTrue(loosens("""{"modeBlocks":{"sleep":["x"]}}"""))
        assertTrue(loosens("""{"essentialOnly":true,"essentialApps":["a"]}"""))
        assertFalse(loosens("""{"essentialOnly":true,"essentialApps":[],"modeBlocks":{"sleep":["x"]}}"""))
        assertFalse(LauncherConfig.parse("{}").loosenedBy(old, now))
    }

    @Test
    fun aStrictModeCanBeSwappedForAStrictOneOnly() {
        val old = LauncherConfig.parse("""{"strictModes":["focus","sleep"]}""")
        fun pick(mode: String) =
            LauncherConfig.parse("""{"strictModes":["focus","sleep"],"pickedMode":{"mode":"$mode","until":0}}""")
        assertTrue(old.loosenedBy(pick("free"), now))
        assertFalse(old.loosenedBy(pick("sleep"), now))
    }

    // ---- A new time zone moves the moment the schedule next changes ----

    private fun afterFlight(mode: String, until: Long, strict: String = ""): Long {
        val prefs = saved("""{"strictModes":[$strict],"pickedMode":{"mode":"$mode","until":$until}}""")
        LauncherConfig.timeZoneChanged(prefs, now)
        return JSONObject(prefs.getString(LauncherConfig.SETTINGS_KEY, null)!!).getJSONObject("pickedMode").getLong("until")
    }

    @Test
    fun aPickedModeEndsWithTheScheduleOfTheNewTimeZone() {
        val change = now + 8 * hour // 18:00
        assertEquals(change, afterFlight("free", now + hour))
        assertEquals(change, afterFlight("free", now + 12 * hour))
        // Over already, or without an end: nothing to move.
        assertEquals(now - hour, afterFlight("free", now - hour))
        assertEquals(0L, afterFlight("free", 0))
    }

    @Test
    fun aStrictPickedModeNeverGetsShorter() {
        assertEquals(now + 12 * hour, afterFlight("free", now + 12 * hour, "\"free\""))
        assertEquals(now + 8 * hour, afterFlight("free", now + hour, "\"free\""))
    }
}
