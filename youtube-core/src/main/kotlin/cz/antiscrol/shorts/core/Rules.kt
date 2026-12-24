package cz.antiscrol.shorts.core

/** How far a page of posts may be scrolled. */
enum class Feed {
    /** As far as the user likes. */
    FREE,

    /** About two screens, then back to the top. */
    SHORT,

    /** Not at all. */
    LOCKED,
}

/** Everything the user can choose. A video is closed when its rule is true. */
data class Rules(
    val enabled: Boolean = true,
    val reels: Boolean = true,
    val instagramFeed: Feed = Feed.SHORT,
    val explore: Feed = Feed.SHORT,
    val shorts: Boolean = true,
    val youtubeFeed: Feed = Feed.FREE,
    val facebookReels: Boolean = true,
    val facebookFeed: Feed = Feed.SHORT,
    val xFeed: Feed = Feed.SHORT,
    val threadsFeed: Feed = Feed.SHORT,
    val spotlight: Boolean = true,
    val linkedinVideos: Boolean = true,
    val linkedinFeed: Feed = Feed.SHORT,
    val pinterestFeed: Feed = Feed.SHORT,
    val blueskyFeed: Feed = Feed.SHORT,
    val tumblrFeed: Feed = Feed.SHORT,
    val ninegagFeed: Feed = Feed.SHORT,
    /** The same rules for the same sites in a browser, and TikTok there. */
    val web: Boolean = true,
)
