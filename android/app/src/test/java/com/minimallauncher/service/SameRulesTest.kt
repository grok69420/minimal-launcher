package com.minimallauncher.service

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar

/**
 * The launcher (JS) and the blocker each work out modes and blocks from the
 * same saved settings. Runs the cases that __tests__/sameRules.test.js runs on
 * the launcher.
 */
class SameRulesTest {
    private val cases = JSONObject(
        generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "__tests__/shared/blocking-cases.json") }.first { it.exists() }.readText(),
    )

    private fun each(list: String, check: (JSONObject, String) -> Unit) {
        val all = cases.getJSONArray(list)
        assertTrue(all.length() > 0)
        for (i in 0 until all.length()) all.getJSONObject(i).let { check(it, it.getString("name")) }
    }

    private fun time(at: JSONArray): Long = Calendar.getInstance().apply {
        clear()
        set(at.getInt(0), at.getInt(1) - 1, at.getInt(2), at.getInt(3), at.getInt(4))
    }.timeInMillis

    /** Saved settings, with a readable end time of the picked mode turned into milliseconds. */
    private fun raw(settings: JSONObject?): String {
        val picked = settings?.optJSONObject("pickedMode")
        picked?.optJSONArray("until")?.let { picked.put("until", time(it)) }
        return (settings ?: JSONObject()).toString()
    }

    private fun prefs(case: JSONObject) = FakePrefs(LauncherConfig.SETTINGS_KEY to raw(case.optJSONObject("settings")))

    @Test
    fun sameMode() = each("modes") { case, name ->
        val now = time(case.getJSONArray("at"))
        assertEquals(name, case.getString("mode"), LauncherConfig.modeNow(prefs(case), now))
    }

    @Test
    fun sameBlocks() = each("blocks") { case, name ->
        val now = time(case.getJSONArray("at"))
        val prefs = prefs(case)
        if (case.getBoolean("timer")) prefs.edit().putLong(LauncherConfig.FOCUS_UNTIL_KEY, now + 1).apply()
        val blocked = case.getJSONArray("blocked").let { list -> (0 until list.length()).map(list::getString).toSet() }
        assertEquals(name, blocked, LauncherConfig.modeBlocksNow(prefs, now))
    }

    @Test
    fun sameLoosening() = each("loosens") { case, name ->
        val now = time(JSONArray("[2026, 11, 30, 10, 0]"))
        val from = case.getJSONObject("from")
        val to = JSONObject(from.toString())
        case.getJSONObject("patch").let { patch -> patch.keys().forEach { to.put(it, patch.get(it)) } }
        val loosens = LauncherConfig.parse(raw(from)).loosenedBy(LauncherConfig.parse(raw(to)), now)
        assertEquals(name, case.getBoolean("loosens"), loosens)
    }
}
