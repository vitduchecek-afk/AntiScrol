package cz.antiscrol.shorts

import android.content.Context
import android.content.SharedPreferences
import cz.antiscrol.shorts.core.Feed
import cz.antiscrol.shorts.core.Rules
import cz.antiscrol.shorts.core.Shorts

/** Stored only on the phone, shared by the screen and the service. */
class Prefs(context: Context) {
    val store: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var rules: Rules
        get() = Rules().run {
            Rules(
                enabled = flag("enabled", enabled),
                reels = flag("reels", reels),
                // Before version 1.0 these two were switches.
                instagramFeed = feed("instagramFeed", if (flag("feed", true)) instagramFeed else Feed.FREE),
                explore = feed("instagramExplore", if (flag("explore", true)) explore else Feed.FREE),
                // Before version 1.1 this was a switch.
                shorts = Shorts.entries.firstOrNull { it.name == store.getString("shortsMode", null) }
                    ?: if (flag("shorts", true)) shorts else Shorts.FREE,
                youtubeFeed = feed("youtubeFeed", youtubeFeed),
                facebookReels = flag("facebookReels", facebookReels),
                facebookFeed = feed("facebookFeed", facebookFeed),
                xFeed = feed("xFeed", xFeed),
                threadsFeed = feed("threadsFeed", threadsFeed),
                spotlight = flag("spotlight", spotlight),
                linkedinVideos = flag("linkedinVideos", linkedinVideos),
                linkedinFeed = feed("linkedinFeed", linkedinFeed),
                pinterestFeed = feed("pinterestFeed", pinterestFeed),
                blueskyFeed = feed("blueskyFeed", blueskyFeed),
                tumblrFeed = feed("tumblrFeed", tumblrFeed),
                ninegagFeed = feed("ninegagFeed", ninegagFeed),
                web = flag("web", web),
                closed = store.getStringSet("closed", null)?.toSet() ?: closed,
                onlySearch = flag("onlySearch", onlySearch),
            )
        }
        set(value) = store.edit()
            .putBoolean("enabled", value.enabled)
            .putBoolean("reels", value.reels)
            .putString("instagramFeed", value.instagramFeed.name)
            .putString("instagramExplore", value.explore.name)
            .putString("shortsMode", value.shorts.name)
            .putString("youtubeFeed", value.youtubeFeed.name)
            .putBoolean("facebookReels", value.facebookReels)
            .putString("facebookFeed", value.facebookFeed.name)
            .putString("xFeed", value.xFeed.name)
            .putString("threadsFeed", value.threadsFeed.name)
            .putBoolean("spotlight", value.spotlight)
            .putBoolean("linkedinVideos", value.linkedinVideos)
            .putString("linkedinFeed", value.linkedinFeed.name)
            .putString("pinterestFeed", value.pinterestFeed.name)
            .putString("blueskyFeed", value.blueskyFeed.name)
            .putString("tumblrFeed", value.tumblrFeed.name)
            .putString("ninegagFeed", value.ninegagFeed.name)
            .putBoolean("web", value.web)
            .putStringSet("closed", value.closed)
            .putBoolean("onlySearch", value.onlySearch)
            .apply()

    private fun flag(key: String, default: Boolean) = store.getBoolean(key, default)
    private fun feed(key: String, default: Feed) = Feed.entries.firstOrNull { it.name == store.getString(key, null) } ?: default
}
