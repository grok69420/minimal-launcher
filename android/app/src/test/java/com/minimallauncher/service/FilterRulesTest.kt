package com.minimallauncher.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterRulesTest {
    private fun hide(filter: String, strict: Boolean, pkg: String, category: String? = null, ongoing: Boolean = false) =
        NotificationFilterService.shouldHide(filter, strict, pkg, setOf("ok.app"), category, ongoing, "me")

    @Test
    fun hidesOnlyWhatTheUserDidNotAllow() {
        assertTrue(hide("always", false, "x.social"))
        assertFalse(hide("always", false, "ok.app"))
        assertFalse(hide("always", false, "me"))
        assertFalse(hide("off", true, "x.social"))
        assertFalse(hide("focus", false, "x.social"))
        assertTrue(hide("focus", true, "x.social"))
    }

    @Test
    fun neverHidesCallsAlarmsOrOngoing() {
        assertFalse(hide("always", true, "x.voip", category = "call"))
        assertFalse(hide("always", true, "x.clock", category = "alarm"))
        assertFalse(hide("always", true, "x.music", ongoing = true))
        assertFalse(hide("always", true, "com.android.systemui"))
    }

    @Test
    fun grayscaleFollowsTheSetting() {
        assertEquals(true, Grayscale.wanted("always", emptySet(), "a"))
        assertEquals(true, Grayscale.wanted("apps", setOf("a"), "a"))
        assertEquals(false, Grayscale.wanted("apps", setOf("a"), "b"))
        assertNull(Grayscale.wanted("off", setOf("a"), "a"))
    }
}
