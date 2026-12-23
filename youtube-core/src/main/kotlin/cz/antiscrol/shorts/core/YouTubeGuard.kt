package cz.antiscrol.shorts.core

/** Shorts opened inside YouTube are closed; one from a link plays. */
class YouTubeGuard : AppGuard {
    private val player = ShortsGuard()
    private var last = Verdict.NONE

    override fun onForeground(app: App, now: Long) = player.onForeground(app, now)

    override fun onTouch() = player.onTouch()

    override fun look(ui: Ui, now: Long): Move? {
        last = player.onPlayer(stillThere(ui), now)
        return back(last)
    }

    override fun onScroll(scroll: Scroll, ui: Ui, now: Long): Move? {
        if (scroll.isOf(PLAYER_IDS)) {
            return back(player.onPlayerScroll(scroll.dy, scroll.from, scroll.to, scroll.box.height))
        }
        if ((scroll.dy ?: 0) != 0) player.onTouch()
        return null
    }

    override fun stillThere(ui: Ui) = PLAYER_IDS.any(ui::fullScreen)

    override fun describe() = "player=$last"

    private fun back(verdict: Verdict) =
        if (verdict == Verdict.CLOSE_INSIDE || verdict == Verdict.CLOSE_NEXT) Move.BACK else null

    private companion object {
        /** Exist only in the Shorts player. ("reel_time_bar" does not: regular videos have it too.) */
        val PLAYER_IDS = listOf("reel_recycler", "reel_player_page_container", "reel_watch_fragment_root", "reel_watch_player")
    }
}
