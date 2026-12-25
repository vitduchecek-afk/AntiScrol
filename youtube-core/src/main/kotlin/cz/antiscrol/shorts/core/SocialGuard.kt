package cz.antiscrol.shorts.core

/**
 * An app with one endless page behind the first tab and perhaps a player of short videos.
 *
 * @param playerIds names of the player, where the app has any
 * @param playerLabels what a screen reader calls the player, where it has not
 * @param videoTabs beginnings of labels of the tab that is nothing but videos
 */
class SocialGuard(
    private val closeVideos: Boolean,
    feed: Feed,
    private val playerIds: List<String> = emptyList(),
    private val playerLabels: List<String> = emptyList(),
    private val videoTabs: List<String> = emptyList(),
) : AppGuard {
    private val player = ShortsGuard(pager = true)
    private val home = HomeFeed(feed)
    private var verdict = Verdict.NONE

    override fun onForeground(app: App, now: Long) = player.onForeground(app, now)

    override fun onTouch() {
        player.onTouch()
        home.onTouch()
    }

    override fun look(ui: Ui, now: Long): Move? {
        home.look(ui)
        if (!closeVideos) return null
        if (isVideoTab(ui)) {
            verdict = player.onPlayer(false, now)
            return Move(tab = Move.FIRST_TAB)
        }
        verdict = player.onPlayer(isPlayer(ui), now)
        return back()
    }

    override fun onScroll(scroll: Scroll, ui: Ui, now: Long): Move? {
        if (closeVideos && verdict == Verdict.ALLOWED) {
            if (!scroll.box.fills(ui.window)) return null
            val next = player.onPlayerScroll(scroll.dy, scroll.from, scroll.to, scroll.box.height, now)
            if (next == Verdict.CLOSE_NEXT) verdict = next
            return back()
        }
        if ((scroll.dy ?: 0) != 0) player.onTouch()
        return home.onScroll(scroll, ui)
    }

    override fun atTop() = home.atTop()

    override fun stillThere(ui: Ui) = isPlayer(ui) || isVideoTab(ui)

    override fun describe() = "player=$verdict $home"

    private fun back() = if (verdict == Verdict.CLOSE_INSIDE || verdict == Verdict.CLOSE_NEXT) Move.BACK else null

    private fun isPlayer(ui: Ui) =
        playerIds.any(ui::fullScreen) || playerLabels.any { l -> ui.labelled(l).any { it.box.fills(ui.window) } }

    private fun isVideoTab(ui: Ui) = videoTabs.isNotEmpty() &&
        ui.tabs.any { tab -> tab.selected && videoTabs.any { tab.label.startsWith(it, ignoreCase = true) } }

    companion object {
        /** Facebook removes the names of its elements, but describes its tabs and the player. */
        fun facebook(rules: Rules) = SocialGuard(
            closeVideos = rules.facebookReels,
            feed = rules.facebookFeed,
            playerLabels = listOf("Reel"),
            videoTabs = listOf("Reels", "Video", "Watch"),
        )

        fun snapchat(rules: Rules) =
            SocialGuard(closeVideos = rules.spotlight, feed = Feed.FREE, playerIds = listOf("spotlight_container"))

        /** Videos have a tab of their own there. */
        fun linkedin(rules: Rules) =
            SocialGuard(closeVideos = rules.linkedinVideos, feed = rules.linkedinFeed, videoTabs = listOf("Video", "Videa"))

        fun onlyFeed(feed: Feed) = SocialGuard(closeVideos = false, feed = feed)
    }
}
