package cz.antiscrol.shorts.core

/**
 * One Short from a link always plays. What happens to those opened inside YouTube is up to [shorts].
 * The home page may have a [Leash]. With [onlySearch] nothing can be browsed and no other Shorts play.
 */
class YouTubeGuard(shorts: Shorts = Shorts.NONE, feed: Feed = Feed.FREE, onlySearch: Boolean = false) : AppGuard {
    private val shorts = if (onlySearch) Shorts.NONE else shorts
    private val search = if (onlySearch) OnlySearch() else null
    private val player = ShortsGuard()
    private val home = HomeFeed(feed)
    private var last = Verdict.NONE

    /** When the button that opens endless Shorts was pressed. */
    private var tabAt: Long? = null

    /** Since when the app has been showing something else than Shorts. */
    private var browsingSince: Long? = null
    private var front: App? = null

    override fun onForeground(app: App, now: Long) {
        player.onForeground(app, now)
        search?.onForeground(app, now)
        if (front != app) browsingSince = null
        front = app
    }

    override fun onTouch() {
        player.onTouch()
        home.onTouch()
    }

    override fun onTap(label: String, now: Long) {
        if (label.trim() == SHORTS_TAB) {
            tabAt = now
            player.onRest()
        } else {
            tabAt = null
        }
        search?.onTap(label, now)
        onTouch()
    }

    override fun look(ui: Ui, now: Long): Move? {
        if (search == null) home.look(ui)
        if (shorts == Shorts.FREE) return null
        val visible = isShort(ui)
        last = player.onPlayer(visible, now, invited = shorts == Shorts.ONE && isChosen(now))
        if (!visible && browsingSince == null) browsingSince = now
        return back(last) ?: if (visible) null else search?.look(ui, now)
    }

    /** Come across and tapped, not served by the Shorts button or by YouTube starting where it was left. */
    private fun isChosen(now: Long): Boolean {
        val served = tabAt?.let { now - it < TAB_MS } == true
        val browsing = browsingSince?.let { now - it >= BROWSING_MS } == true
        return browsing && !served
    }

    override fun onScroll(scroll: Scroll, ui: Ui, now: Long): Move? {
        if (scroll.isOf(PLAYER_IDS)) {
            return back(player.onPlayerScroll(scroll.dy, scroll.from, scroll.to, scroll.box.height, now))
        }
        if ((scroll.dy ?: 0) != 0) player.onTouch()
        return if (search != null) search.onScroll(scroll, ui) else home.onScroll(scroll, ui)
    }

    override fun atTop() = search?.atTop() ?: home.atTop()

    override fun stillThere(ui: Ui) = isShort(ui) || search?.isUnwanted(ui) == true

    override fun describe() = "player=$last ${search ?: home}"

    private fun isShort(ui: Ui) = PLAYER_IDS.any(ui::fullScreen)

    private fun back(verdict: Verdict) =
        if (verdict == Verdict.CLOSE_INSIDE || verdict == Verdict.CLOSE_NEXT) Move.BACK else null

    private companion object {
        /** Exist only in the Shorts player. ("reel_time_bar" does not: regular videos have it too.) */
        val PLAYER_IDS = listOf("reel_recycler", "reel_player_page_container", "reel_watch_fragment_root", "reel_watch_player")

        /** The same in every language. */
        const val SHORTS_TAB = "Shorts"
        const val TAB_MS = 4_000L
        const val BROWSING_MS = 1_500L
    }
}
