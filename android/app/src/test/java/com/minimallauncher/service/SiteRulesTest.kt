package com.minimallauncher.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SiteRulesTest {
    @Test
    fun readsTheHostFromAnAddressBar() {
        assertEquals("instagram.com", SiteRules.hostOf("https://www.instagram.com/reels/abc"))
        assertEquals("youtube.com", SiteRules.hostOf("m.youtube.com/watch?v=1"))
        assertEquals("reddit.com", SiteRules.hostOf("reddit.com"))
        assertEquals("example.com", SiteRules.hostOf("http://example.com:8080/x"))
        assertEquals("youtube.com", SiteRules.hostOf("youtube.com./shorts"))
        assertEquals("youtube.com", SiteRules.hostOf("youtube.com/results?search_query=cute cats"))
        assertNull(SiteRules.hostOf("cute cats"))
        assertNull(SiteRules.hostOf("what is x.com"))
        assertNull(SiteRules.hostOf(""))
        assertNull(SiteRules.hostOf("localhost"))
        assertNull(SiteRules.hostOf(null))
    }

    @Test
    fun matchesSitesAndTheirSubdomainsOnly() {
        val sites = SiteRules.sitesFor(listOf("com.instagram.android", "com.twitter.android", "a.unknown"))
        assertEquals(setOf("instagram.com", "x.com", "twitter.com"), sites)
        assertEquals("instagram.com", SiteRules.matches("help.instagram.com", sites))
        assertEquals("x.com", SiteRules.matches("x.com", sites))
        assertNull(SiteRules.matches("notinstagram.com", sites))
        assertNull(SiteRules.matches("box.com", sites))
    }
}
