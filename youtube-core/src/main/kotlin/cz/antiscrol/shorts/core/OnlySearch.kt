package cz.antiscrol.shorts.core

/**
 * YouTube only for what the user searched for. Results may be scrolled past about ten videos, the
 * home page, other tabs and whatever lies under a playing video not at all. A video opened from
 * there is closed; a found one and one from a link play.
 *
 * YouTube does not say how a video was opened, so that is told by the page seen before it and by
 * what was tapped. When neither is clear, the video plays.
 */
internal class OnlySearch {
    /** [OFFER] is the home page and the other tabs, [INNER] results of a search or a page opened from another one. */
    private enum class Page { OFFER, INNER }

    private val offer = Leash(Feed.LOCKED)
    private val results = Leash(Feed.SHORT, TEN_VIDEOS)
    private val under = Leash(Feed.LOCKED)
    private var pulled: Leash? = null

    private var front: App? = null
    private var page: Page? = null
    private var tab = -1

    /** Nothing but a video was seen since YouTube came to the front. */
    private var fresh = true
    private var linkUntil = NEVER

    /** When an offered video was tapped. */
    private var offeredAt = NEVER

    private var open = false
    private var openedAt = NEVER

    /** Was the last video all right? Its small player may be made large again. Null before the first one. */
    private var allowed: Boolean? = null
    private var smallClosed = false

    fun onForeground(app: App, now: Long) {
        if (app == App.HERE && front != App.HERE) {
            fresh = true
            offeredAt = NEVER
            linkUntil = if (front == App.OTHER) now + LINK_MS else NEVER
        }
        front = app
    }

    fun onTap(label: String, now: Long) {
        linkUntil = NEVER
        // The system may announce a tap only after the video has opened. Then it was made on the page before.
        val under = open && now - openedAt > LATE_MS
        if ((under || page == Page.OFFER) && ROW.containsMatchIn(label.trim())) offeredAt = now
    }

    fun look(ui: Ui, now: Long): Move? {
        if (!isVideo(ui)) {
            open = false
            see(ui)
            return closeSmall(ui)
        }
        val offered = offeredAt != NEVER && now - offeredAt <= TAP_MS
        if (!open) {
            val sought = fresh || now <= linkUntil || page != Page.OFFER
            allowed = !offered && (sought || allowed == true)
            under.atTop()
            smallClosed = false
            openedAt = now
        } else if (offered) {
            allowed = false
            smallClosed = false
        }
        open = true
        offeredAt = NEVER
        linkUntil = NEVER
        return if (allowed == false) Move.BACK else null
    }

    fun onScroll(scroll: Scroll, ui: Ui): Move? {
        if (!Leash.concerns(scroll, ui.window) || scroll.isChat()) return null
        val leash = leash(ui) ?: return null
        if (!leash.scrolled(scroll, ui.window)) return null
        // Another page may have opened since the last look.
        if (!isVideo(ui)) see(ui)
        if (leash(ui) !== leash) return null
        pulled = leash
        return Move(up = true)
    }

    fun atTop() {
        pulled?.atTop()
    }

    /** An unwanted video is on screen. */
    fun isUnwanted(ui: Ui) = allowed == false && isVideo(ui)

    override fun toString() = "only search: page=$page video=${if (open) "open" else "no"} allowed=$allowed"

    // ------------------------------------------------------------------ pages

    private fun leash(ui: Ui) = when {
        isVideo(ui) -> under
        page == Page.OFFER -> offer
        page == Page.INNER -> results
        else -> null
    }

    private fun see(ui: Ui) {
        // A small player that was there before the first video seen belongs to one nobody judged.
        if (allowed == null && ui.has(PLAYER)) allowed = true
        val tabs = ui.tabs
        val selected = tabs.indexOfFirst { it.selected }
        val now = when {
            ui.hasBackArrow || SEARCH.any(ui::has) -> Page.INNER
            tabs.isEmpty() -> return
            // The bar with the arrow hides while the results are being scrolled. The tabs stay.
            page == Page.INNER && results.travel > 0 && selected == tab && !ui.has(LOGO) -> Page.INNER
            else -> Page.OFFER
        }
        fresh = false
        if (selected >= 0) tab = selected
        if (ui.has(TYPING) || now != page) {
            results.atTop()
            offer.atTop()
        }
        page = now
    }

    private fun closeSmall(ui: Ui): Move? {
        if (allowed != false || smallClosed || !ui.has(CLOSE_SMALL)) return null
        smallClosed = true
        return Move(tab = CLOSE_SMALL, once = true)
    }

    private fun isVideo(ui: Ui) = ui.find(PLAYER).any { it.box.width >= ui.window.width * 0.9 }

    /** A live chat moves by itself. */
    private fun Scroll.isChat() = id?.contains("chat") == true || parentId?.contains("chat") == true

    private companion object {
        const val PLAYER = "watch_player"
        const val LOGO = "youtube_logo"
        const val TYPING = "search_edit_text"
        const val CLOSE_SMALL = "modern_miniplayer_close"
        val SEARCH = listOf(TYPING, "search_query")

        /** What a screen reader says at the end of a row with a video. */
        val ROW = Regex("(play video|přehrát video)$", RegexOption.IGNORE_CASE)

        const val NEVER = Long.MIN_VALUE
        const val LINK_MS = 10_000L
        const val TAP_MS = 5_000L
        const val LATE_MS = 1_000L
    }
}

/** In heights of the window: two or three videos are seen at once. */
internal const val TEN_VIDEOS = 3.2
