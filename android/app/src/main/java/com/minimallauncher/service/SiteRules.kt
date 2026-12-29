package com.minimallauncher.service

/** Website and short-video rules for the accessibility service. Pure, so unit tested. */
object SiteRules {
    /** Websites of apps people often block. Blocking the app blocks its site too. */
    val APP_SITES: Map<String, List<String>> = mapOf(
        "com.instagram.android" to listOf("instagram.com"),
        "com.instagram.barcelona" to listOf("threads.net", "threads.com"),
        "com.google.android.youtube" to listOf("youtube.com", "youtu.be"),
        "com.facebook.katana" to listOf("facebook.com", "fb.com"),
        "com.twitter.android" to listOf("x.com", "twitter.com"),
        "com.reddit.frontpage" to listOf("reddit.com"),
        "com.zhiliaoapp.musically" to listOf("tiktok.com"),
        "com.ss.android.ugc.trill" to listOf("tiktok.com"),
        "com.snapchat.android" to listOf("snapchat.com"),
        "com.linkedin.android" to listOf("linkedin.com"),
        "com.pinterest" to listOf("pinterest.com"),
        "com.netflix.mediaclient" to listOf("netflix.com"),
        "com.discord" to listOf("discord.com"),
        "tv.twitch.android.app" to listOf("twitch.tv"),
        "com.twitch.android.app" to listOf("twitch.tv"),
        "com.tumblr" to listOf("tumblr.com"),
        "com.bereal.ft" to listOf("bere.al"),
    )

    /** The address bar of each supported browser. */
    val URL_BARS: Map<String, String> = mapOf(
        "com.android.chrome" to "com.android.chrome:id/url_bar",
        "com.chrome.beta" to "com.chrome.beta:id/url_bar",
        "com.brave.browser" to "com.brave.browser:id/url_bar",
        "com.microsoft.emmx" to "com.microsoft.emmx:id/url_bar",
        "com.sec.android.app.sbrowser" to "com.sec.android.app.sbrowser:id/location_bar_edit_text",
        "org.mozilla.firefox" to "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
        "com.duckduckgo.mobile.android" to "com.duckduckgo.mobile.android:id/omnibarTextInput",
    )

    /** Views that only appear in the short-video players. */
    val SHORTS_VIEWS: Map<String, List<String>> = mapOf(
        "com.google.android.youtube" to listOf(
            "com.google.android.youtube:id/reel_recycler",
            "com.google.android.youtube:id/reel_player_page_container",
        ),
        "com.instagram.android" to listOf(
            "com.instagram.android:id/clips_viewer_view_pager",
            "com.instagram.android:id/clips_viewer_container",
        ),
    )

    fun sitesFor(blockedApps: Collection<String>): Set<String> =
        blockedApps.flatMap { APP_SITES[it] ?: emptyList() }.toSet()

    /** The host in what an address bar shows, without www. or m. */
    fun hostOf(text: CharSequence?): String? {
        var t = text?.toString()?.trim()?.lowercase() ?: return null
        t = t.substringAfter("://")
        // The dot a full host name may end with opens the same site.
        var host = t.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':').trimEnd('.')
        // Words being searched for. A page's own address may hold spaces after the host.
        if (host.contains(' ') || !host.contains('.')) return null
        for (prefix in listOf("www.", "m.", "mobile.")) {
            if (host.startsWith(prefix)) host = host.removePrefix(prefix)
        }
        return host
    }

    fun matches(host: String?, sites: Set<String>): String? {
        if (host == null) return null
        return sites.firstOrNull { host == it || host.endsWith(".$it") }
    }
}
