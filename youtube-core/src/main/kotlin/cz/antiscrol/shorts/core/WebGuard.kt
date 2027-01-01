package cz.antiscrol.shorts.core

/**
 * The same rules for the same sites opened in a browser, recognised by the address.
 *
 * A short video from a link in another app plays; the next one has another address and is closed.
 */
class WebGuard(private val rules: Rules) : AppGuard {
    /** What a page is. [SHOW] is endless videos and nothing else or a closed site, so it is closed even from a link. */
    private enum class Page { VIDEO, SHOW, FEED, EXPLORE, OTHER }

    private class Site(
        val name: String,
        val feed: Leash = Leash(Feed.FREE),
        val explore: Leash = Leash(Feed.FREE),
        val closeVideos: Boolean = false,
        /** One video chosen on another page of the browser may play. */
        val one: Boolean = false,
        /** Only videos that were searched for play. */
        val onlySearch: Boolean = false,
        val page: (String) -> Page,
    )

    private val sites = SITES.map { it(rules) }
    private val player = ShortsGuard()
    private var verdict = Verdict.NONE

    /** The last address seen: browsers hide it while the page is being scrolled. */
    private var address: String? = null
    private var allowed: String? = null

    /** The video at [address], the last one that was searched for or linked, and whether this one was not. */
    private var video: String? = null
    private var sought: String? = null
    private var unsought = false

    /**
     * The browser has shown nothing but [Page.SHOW] since it was opened from the home screen,
     * or since Back left it because of such a page.
     */
    private var starting = false
    private var front: App? = null

    /** Since when something other than a video has been open. */
    private var elsewhere: Long? = null

    override fun onForeground(app: App, now: Long) {
        player.onForeground(app, now)
        if (app == App.HERE && front == App.LAUNCHER) starting = true
        front = app
        if (app != App.HERE) {
            address = null
            video = null
            unsought = false
            elsewhere = null
        }
    }

    /** Taps are no sign here: opening a link from a message also ends with one. */
    override fun onTouch() = Unit

    override fun look(ui: Ui, now: Long): Move? {
        ui.address?.let(::onAddress)
        val site = site()
        val page = site?.let(::page) ?: Page.OTHER
        if (page != Page.SHOW && address != null) starting = false
        if (unsought) {
            verdict = Verdict.CLOSE_INSIDE
            return Move.BACK
        }
        if (site == null || page != Page.SHOW && !site.closeVideos) {
            verdict = player.onPlayer(false, now)
            noLinkSince(now)
            return null
        }
        if (page == Page.SHOW) {
            verdict = Verdict.CLOSE_INSIDE
            // With nowhere to go back to, Back leaves the browser, and it would start here again.
            return if (starting) Move(tab = TABS) else Move.BACK.also { starting = true }
        }
        verdict = player.onPlayer(page == Page.VIDEO, now, invited = site.one && elsewhere != null)
        if (page != Page.VIDEO) {
            noLinkSince(now)
            allowed = null
            return null
        }
        if (verdict == Verdict.ALLOWED) {
            if (allowed == null) allowed = address
            if (allowed != address) verdict = Verdict.CLOSE_NEXT
        }
        return if (verdict == Verdict.ALLOWED) null else Move.BACK
    }

    /** The previous page or a redirect may show for a moment before the video from a link does. */
    private fun noLinkSince(now: Long) {
        if (address == null) return
        val since = elsewhere ?: now.also { elsewhere = it }
        if (now - since >= NO_LINK_MS) player.onTouch()
    }

    override fun onScroll(scroll: Scroll, ui: Ui, now: Long): Move? {
        ui.address?.let(::onAddress)
        val site = site() ?: return null
        val leash = leash(site) ?: return null
        if (!Leash.concerns(scroll, ui.window) || !leash.scrolled(scroll, ui.window)) return null
        return Move(up = true)
    }

    override fun atTop() {
        site()?.let(::leash)?.atTop()
    }

    override fun stillThere(ui: Ui): Boolean {
        ui.address?.let(::onAddress)
        val here = address
        val site = site() ?: return false
        if (unsought) return true
        return when (page(site)) {
            Page.SHOW -> {
                // A list of tabs has no address, and what was there before does not matter any more.
                if (ui.address == null) address = null
                ui.address != null
            }
            Page.VIDEO -> site.closeVideos && here != allowed
            else -> false
        }
    }

    /** Only the names of the guarded sites; what else the user reads is not our business. */
    override fun describe() = site().let { "site=${it?.name} page=${it?.let(::page)} player=$verdict" }

    // ------------------------------------------------------------------ addresses

    private fun onAddress(shown: String) {
        val new = normal(shown)
        val playing = VIDEO.find(shown)?.groupValues?.get(1)
        // Another page starts at its top.
        if (new == address && (playing == null || playing == video)) return
        val offered = site()?.onlySearch == true && OFFERS.containsMatchIn(address.orEmpty())
        address = new
        video = playing
        unsought = site()?.onlySearch == true && playing != null && playing != sought && offered
        if (playing != null && !unsought) sought = playing
        atTop()
    }

    private fun site(): Site? {
        val host = address?.substringBefore('/') ?: return null
        return sites.firstOrNull { it.name == host }
    }

    private fun page(site: Site): Page {
        val path = "/" + address.orEmpty().substringAfter('/', "")
        if (site.name !in rules.closed) return site.page(path)
        // Signing in to other sites.
        return if ("oauth" in path) Page.OTHER else Page.SHOW
    }

    private fun leash(site: Site) = when (page(site)) {
        Page.FEED -> site.feed
        Page.EXPLORE -> site.explore
        else -> null
    }?.takeUnless { it.isFree }

    companion object {
        private const val NO_LINK_MS = 4_000L

        /** The button with the number of tabs in Chrome and its relatives. */
        private const val TABS = "tab_switcher_button"

        private val VIDEO = Regex("/watch\\?(?:.*&)?v=([\\w-]+)")

        /** Pages of YouTube that offer videos nobody searched for. */
        private val OFFERS = Regex("^youtube\\.com($|/(feed|watch|playlist|channel|c|user|@[^/]*)(/|$))")
        private val PREFIXES = listOf("www.", "m.", "mobile.", "web.", "old.", "new.", "vm.")
        /** It has an address for every country: cz.pinterest.com, pinterest.co.uk. */
        private val PINTEREST = Regex("([a-z]{2}\\.)?pinterest\\.(com|[a-z]{2}|com?\\.[a-z]{2})")
        private val SAME = mapOf("twitter.com" to "x.com", "threads.net" to "threads.com", "youtu.be" to "youtube.com")

        /** "https://www.Instagram.com/reels/?hl=cs" becomes "instagram.com/reels". */
        fun normal(address: String): String {
            val plain = address.trim().substringAfter("://").substringBefore('?').substringBefore('#').trimEnd('/')
            var host = plain.substringBefore('/').substringBefore(':').lowercase()
            PREFIXES.firstOrNull(host::startsWith)?.let { host = host.removePrefix(it) }
            host = SAME[host] ?: if (PINTEREST.matches(host)) "pinterest.com" else host
            return if ('/' in plain) host + "/" + plain.substringAfter('/') else host
        }

        private fun under(path: String, vararg folders: String) = folders.any { path == it || path.startsWith("$it/") }

        private val SITES: List<(Rules) -> Site> = listOf(
            { r ->
                Site("instagram.com", Leash(r.instagramFeed), Leash(r.explore), r.reels) { path ->
                    when {
                        under(path, "/reel", "/reels") || "/reel/" in path -> Page.VIDEO
                        path == "/" -> Page.FEED
                        under(path, "/explore") -> Page.EXPLORE
                        else -> Page.OTHER
                    }
                }
            },
            { r ->
                if (r.onlySearch) Site("youtube.com", Leash(Feed.LOCKED), Leash(Feed.SHORT, TEN_VIDEOS), closeVideos = true, onlySearch = true) { path ->
                    if (under(path, "/shorts")) Page.VIDEO else if (path == "/results") Page.EXPLORE else Page.FEED
                } else Site("youtube.com", Leash(r.youtubeFeed), closeVideos = r.shorts != Shorts.FREE, one = r.shorts == Shorts.ONE) { path ->
                    if (under(path, "/shorts")) Page.VIDEO else if (path == "/") Page.FEED else Page.OTHER
                }
            },
            { r ->
                Site("facebook.com", Leash(r.facebookFeed), closeVideos = r.facebookReels) { path ->
                    when {
                        under(path, "/reel", "/reels") -> Page.VIDEO
                        path == "/" || path == "/home.php" -> Page.FEED
                        else -> Page.OTHER
                    }
                }
            },
            { r -> Site("x.com", Leash(r.xFeed)) { if (it == "/" || it == "/home") Page.FEED else Page.OTHER } },
            { r -> Site("threads.com", Leash(r.threadsFeed)) { if (it == "/" || it == "/for_you") Page.FEED else Page.OTHER } },
            // A single post is at /feed/update/…
            { r -> Site("linkedin.com", Leash(r.linkedinFeed)) { if (it == "/" || it == "/feed") Page.FEED else Page.OTHER } },
            { r -> Site("pinterest.com", Leash(r.pinterestFeed)) { if (it == "/" || it == "/homefeed") Page.FEED else Page.OTHER } },
            { r -> Site("bsky.app", Leash(r.blueskyFeed)) { if (it == "/") Page.FEED else Page.OTHER } },
            { r -> Site("tumblr.com", Leash(r.tumblrFeed)) { if (it == "/" || under(it, "/dashboard", "/explore")) Page.FEED else Page.OTHER } },
            { r ->
                Site("9gag.com", Leash(r.ninegagFeed)) { path ->
                    if (path == "/" || under(path, "/home", "/hot", "/trending", "/fresh", "/top", "/shuffle")) Page.FEED else Page.OTHER
                }
            },
            { r -> Site("snapchat.com", closeVideos = r.spotlight) { if (under(it, "/spotlight")) Page.VIDEO else Page.OTHER } },
            {
                Site("tiktok.com", closeVideos = true) { path ->
                    when {
                        path == "/" || under(path, "/foryou", "/following", "/friends", "/explore", "/live") -> Page.SHOW
                        "/video/" in path || "/photo/" in path -> Page.VIDEO
                        else -> Page.OTHER
                    }
                }
            },
        )
    }
}
