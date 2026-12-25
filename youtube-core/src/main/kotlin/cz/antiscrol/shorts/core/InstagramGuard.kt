package cz.antiscrol.shorts.core

import kotlin.math.abs

/**
 * What a person sent or the user looked up stays; what the algorithm picks does not go on forever.
 *
 * - The Reels tab returns to the tab the user came from.
 * - A reel from the feed or Explore is closed. From a message, a link, a profile or a story it plays,
 *   and swiping to the next one closes it. All of them share one player.
 * - The feed and Explore stay, but they go back to the top, see [Leash].
 *
 * When a screen is not recognised it is left alone.
 */
class InstagramGuard(
    private val reels: Boolean = true,
    feed: Feed = Feed.SHORT,
    explore: Feed = Feed.SHORT,
) : AppGuard {
    private enum class Place { FEED, EXPLORE, EXPLORE_POSTS, REELS, MESSAGES, OTHER }

    private val player = ShortsGuard(pager = true)
    private var verdict = Verdict.NONE
    private var foreground: App? = null

    /** Where the user is now, and since when. Null: nothing seen yet. */
    private var place: Place? = null
    private var placeSince = 0L

    /** The place a reel would be opened from. An unknown screen counts only after a while. */
    private var origin: Place? = null
    private var firstSeen: Long? = null
    private var lastTab = FEED_TAB

    /**
     * Instagram keeps the player of the Reels tab alive behind other screens and may call it visible.
     * This many players are on screen without the user watching any.
     */
    private var behind = 0

    private val leashes = mapOf(
        Place.FEED to Leash(feed),
        Place.EXPLORE to Leash(explore),
        // Posts under the one that was opened; seeing that one is fine.
        Place.EXPLORE_POSTS to Leash(if (explore == Feed.LOCKED) Feed.SHORT else explore),
    )

    override fun onForeground(app: App, now: Long) {
        // Instagram's own screens report themselves too; those change nothing.
        if (app == foreground) return
        foreground = app
        player.onForeground(app, now)
        if (app == App.HERE) {
            place = null
            origin = null
            firstSeen = null
        }
    }

    override fun onTouch() = player.onTouch()

    override fun look(ui: Ui, now: Long): Move? {
        val tab = selectedTab(ui)
        if (tab == REELS_TAB) {
            verdict = player.onPlayer(false, now)
            behind = players(ui)
            arrive(Place.REELS, now)
            return if (reels) Move(tab = lastTab) else null
        }
        if (tab != null) lastTab = tab

        val players = players(ui)
        if (players < behind || (players > 0 && isKnown(ui, tab))) behind = players
        val viewer = players > behind
        if (viewer && place == Place.OTHER && now - placeSince >= UNKNOWN_MS) origin = Place.OTHER
        if (reels) {
            verdict = player.onPlayer(viewer, now, invited = viewer && isInvited(ui))
            if (verdict == Verdict.CLOSE_INSIDE || verdict == Verdict.CLOSE_NEXT) return Move.BACK
        }
        if (viewer) return null

        arrive(placeOf(ui, tab), now)
        // Instagram has been showing something else for a while: what opens now is not a link.
        val seen = firstSeen ?: now.also { firstSeen = it }
        if (now - seen >= NO_LINK_MS) player.onTouch()
        return null
    }

    private fun isInvited(ui: Ui) = when (origin) {
        Place.FEED, Place.EXPLORE, Place.EXPLORE_POSTS, Place.REELS -> SENT_REEL.any(ui::has)
        Place.MESSAGES, Place.OTHER, null -> true
    }

    private fun arrive(now: Place, at: Long) {
        if (now != place) {
            place = now
            placeSince = at
            if (now == Place.EXPLORE_POSTS && origin != Place.EXPLORE_POSTS) leashes.getValue(now).atTop()
        }
        if (now != Place.OTHER || at - placeSince >= UNKNOWN_MS) origin = now
    }

    override fun onScroll(scroll: Scroll, ui: Ui, now: Long): Move? {
        if (scroll.isOf(VIEWER)) return onPlayerScroll(scroll, now)
        val here = place ?: return null
        val leash = leashes[here] ?: return null
        if (!Leash.concerns(scroll, ui.window) || !leash.scrolled(scroll, ui.window)) return null
        // The last look may be a moment old, so make sure before touching anything.
        if (placeOf(ui, selectedTab(ui)) != here) return null
        // Comments or the share sheet over the feed scroll too.
        if (!scroll.isOf(FEED_LIST) && SHEET.any(ui::has)) {
            leash.atTop()
            return null
        }
        return when (here) {
            Place.FEED -> Move(tab = FEED_TAB, up = true)
            Place.EXPLORE -> Move(tab = SEARCH_TAB, up = true)
            else -> Move(once = true).also { leash.atTop() }
        }
    }

    override fun atTop() {
        leashes[place]?.atTop()
    }

    private fun onPlayerScroll(scroll: Scroll, now: Long): Move? {
        if (!reels) return null
        val dx = scroll.dx ?: 0
        val sideways = abs(dx) > abs(scroll.dy ?: 0)
        val (delta, size) = if (sideways) dx to scroll.box.width else scroll.dy to scroll.box.height
        val next = player.onPlayerScroll(delta, scroll.from, scroll.to, size, now)
        if (next != Verdict.CLOSE_NEXT) return null
        verdict = next
        return Move.BACK
    }

    override fun stillThere(ui: Ui) = selectedTab(ui).let { tab ->
        tab == REELS_TAB || (players(ui) > behind && !isKnown(ui, tab))
    }

    override fun describe() = "place=$place from=$origin tab=$lastTab player=$verdict behind=$behind"

    // ------------------------------------------------------------------ the screen

    private fun players(ui: Ui) = VIEWER.maxOf { id -> ui.find(id).count { it.box.fills(ui.window) } }

    /** Something that can never be seen together with the player is on screen. */
    private fun isKnown(ui: Ui, tab: String?) = when (tab) {
        FEED_TAB -> (FEED + POST).any(ui::has)
        SEARCH_TAB -> SEARCH.any(ui::has)
        else -> false
    } || MESSAGES.any(ui::has) || PROFILE.any(ui::has)

    private fun selectedTab(ui: Ui) = TABS.firstOrNull { tab -> ui.find(tab).any { it.selected } }
        // Should the names change, the home tab is still the first one.
        ?: FEED_TAB.takeIf { TABS.none(ui::has) && ui.tabs.firstOrNull()?.selected == true && !ui.hasBackArrow }

    private fun placeOf(ui: Ui, tab: String?): Place = when {
        // Stories first: their reply field has the same name as the one in messages.
        STORY.any(ui::has) -> Place.OTHER
        tab == MESSAGES_TAB || MESSAGES.any(ui::has) -> Place.MESSAGES
        ui.has(BACK_BUTTON) || PROFILE.any(ui::has) ->
            if ((origin == Place.EXPLORE || origin == Place.EXPLORE_POSTS) && POST.any(ui::has)) Place.EXPLORE_POSTS else Place.OTHER
        tab == FEED_TAB -> Place.FEED
        tab == SEARCH_TAB && ui.find(SEARCH_FIELD).none { it.focused } -> Place.EXPLORE
        else -> Place.OTHER
    }

    private companion object {
        const val FEED_TAB = "feed_tab"
        const val REELS_TAB = "clips_tab"
        const val SEARCH_TAB = "search_tab"
        const val MESSAGES_TAB = "direct_tab"
        val TABS = listOf(FEED_TAB, REELS_TAB, SEARCH_TAB, MESSAGES_TAB, "profile_tab")

        /** The player of reels. (In Instagram's names "reel" means a story and "clips" a reel.) */
        val VIEWER = listOf("clips_viewer_view_pager", "clips_view_pager", "clips_viewer_pager")

        /** Only on a reel opened from a message. */
        val SENT_REEL = listOf("clips_sent_by", "reel_viewer_message_composer")
        val STORY = listOf("reel_viewer_root", "reel_viewer_media_container")
        val SHEET = listOf("bottom_sheet_container", "layout_comment_thread_edittext")
        val MESSAGES = listOf(
            "direct_thread_header",
            "message_list",
            "direct_inbox_action_bar",
            "direct_inbox_recycler_view",
            "inbox_refreshable_thread_list_recyclerview",
        )
        const val BACK_BUTTON = "action_bar_button_back"
        val PROFILE = listOf("profile_header_container", "profile_header_full_name", "row_profile_header")
        val FEED = listOf("main_feed_action_bar", "title_logo", "reels_tray_container")
        val FEED_LIST = listOf("list")
        val SEARCH = listOf("explore_action_bar", "grid_card_layout_container")
        val POST = listOf("row_feed_button_like", "row_feed_photo_profile_name", "row_feed_profile_header")
        const val SEARCH_FIELD = "action_bar_search_edit_text"

        const val UNKNOWN_MS = 800L
        const val NO_LINK_MS = 2_500L
    }
}
