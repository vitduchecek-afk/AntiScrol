package cz.antiscrol.shorts.guard

import cz.antiscrol.shorts.core.AppGuard
import cz.antiscrol.shorts.core.Feed
import cz.antiscrol.shorts.core.InstagramGuard
import cz.antiscrol.shorts.core.Rules
import cz.antiscrol.shorts.core.Shorts
import cz.antiscrol.shorts.core.SocialGuard
import cz.antiscrol.shorts.core.WebGuard
import cz.antiscrol.shorts.core.YouTubeGuard

/** The apps that can be guarded. All packages are listed in the manifest, too. */
enum class Guarded(val title: String, vararg val packages: String) {
    INSTAGRAM("Instagram", "com.instagram.android"),
    YOUTUBE("YouTube", "com.google.android.youtube"),
    FACEBOOK("Facebook", "com.facebook.katana"),
    X("X", "com.twitter.android", "com.x.android"),
    THREADS("Threads", "com.instagram.barcelona"),
    SNAPCHAT("Snapchat", "com.snapchat.android"),
    LINKEDIN("LinkedIn", "com.linkedin.android"),
    PINTEREST("Pinterest", "com.pinterest"),
    BLUESKY("Bluesky", "xyz.blueskyweb.app"),
    TUMBLR("Tumblr", "com.tumblr"),
    NINEGAG("9GAG", "com.ninegag.android.app"),
    ;

    /** Null when nothing in the app is limited. */
    fun guard(rules: Rules): AppGuard? = when (this) {
        INSTAGRAM -> InstagramGuard(rules.reels, rules.instagramFeed, rules.explore)
            .takeIf { rules.reels || rules.instagramFeed != Feed.FREE || rules.explore != Feed.FREE }
        YOUTUBE -> YouTubeGuard(rules.shorts, rules.youtubeFeed).takeIf { rules.shorts != Shorts.FREE || rules.youtubeFeed != Feed.FREE }
        FACEBOOK -> SocialGuard.facebook(rules).takeIf { rules.facebookReels || rules.facebookFeed != Feed.FREE }
        X -> onlyFeed(rules.xFeed)
        THREADS -> onlyFeed(rules.threadsFeed)
        SNAPCHAT -> SocialGuard.snapchat(rules).takeIf { rules.spotlight }
        LINKEDIN -> SocialGuard.linkedin(rules).takeIf { rules.linkedinVideos || rules.linkedinFeed != Feed.FREE }
        PINTEREST -> onlyFeed(rules.pinterestFeed)
        BLUESKY -> onlyFeed(rules.blueskyFeed)
        TUMBLR -> onlyFeed(rules.tumblrFeed)
        NINEGAG -> onlyFeed(rules.ninegagFeed)
    }

    private fun onlyFeed(feed: Feed) = if (feed == Feed.FREE) null else SocialGuard.onlyFeed(feed)

    companion object {
        /** Browsers and the names of their address bars. */
        val BROWSERS: Map<String, List<String>> = buildMap {
            val chromium = listOf("url_bar")
            for (name in listOf("com.android.chrome", "com.chrome.beta", "com.microsoft.emmx", "com.brave.browser", "com.vivaldi.browser")) {
                put(name, chromium)
            }
            put("com.sec.android.app.sbrowser", listOf("location_bar_edit_text", "custom_tab_toolbar_url_bar_text"))
            put("org.mozilla.firefox", listOf("mozac_browser_toolbar_url_view", "ADDRESSBAR_URL_BOX"))
            put("com.opera.browser", listOf("url_field"))
            put("com.duckduckgo.mobile.android", listOf("omnibarTextInput"))
        }

        /** Where Android and makers of phones let the user switch off or remove an app. Watched only while the lock holds. */
        val SETTINGS = setOf(
            "com.android.settings",
            // "This app has full access to the device", with a button to take it away.
            "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            "com.samsung.accessibility", "com.samsung.android.lool", "com.samsung.android.sm",
            "com.miui.securitycenter", "com.huawei.systemmanager", "com.hihonor.systemmanager",
            "com.coloros.safecenter", "com.oplus.safecenter", "com.oplus.battery",
        )

        fun guards(rules: Rules): Map<String, AppGuard> = buildMap {
            if (!rules.enabled) return@buildMap
            for (app in Guarded.entries) for (name in app.packages) app.guard(rules)?.let { put(name, it) }
            if (rules.web) BROWSERS.keys.forEach { put(it, WebGuard(rules)) }
        }
    }
}
