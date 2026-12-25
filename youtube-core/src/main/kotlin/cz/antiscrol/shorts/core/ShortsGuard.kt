package cz.antiscrol.shorts.core

import kotlin.math.abs

/** Which app is in front: [HERE] is the guarded one. The launcher and AntiScrol itself never count as "a link". */
enum class App { HERE, LAUNCHER, OTHER }

enum class Verdict {
    /** No player of short videos on screen. */
    NONE,

    /** One video opened by a link from another app (or otherwise invited). */
    ALLOWED,

    /** Opened from inside the app. */
    CLOSE_INSIDE,

    /** The permitted video was swiped to the next one. */
    CLOSE_NEXT,
}

/**
 * Decides whether a player of short videos may stay open. Times are milliseconds of any monotonic clock.
 *
 * The app does not say where a Short was opened from. A link is recognised by what happens around
 * it: another app was in front, the guarded one came up and showed the player without being tapped.
 *
 * @param pager the player is a pager that names its current page and may jump to it while opening
 */
class ShortsGuard(private val pager: Boolean = false) {
    private var foreground: App? = null

    /** Until when a player that appears is taken for the linked one. */
    private var linkUntil = NEVER
    private var open = false
    private var verdict = Verdict.NONE

    /** When a permitted player disappeared; it may come back shortly after (loading, rotation). */
    private var permittedClosedAt = NEVER

    /** Sum of the player's scrolling since the permitted Short opened. */
    private var travel = 0
    private var firstPage: Int? = null
    private var openedAt = NEVER

    fun onForeground(app: App, now: Long) {
        if (app == App.HERE && foreground == App.OTHER) {
            linkUntil = now + LINK_WINDOW_MS
            startOver()
        }
        foreground = app
    }

    /** The user tapped or scrolled something in the app. */
    fun onTouch() {
        if (open) return
        linkUntil = NEVER
        permittedClosedAt = NEVER
    }

    /** The permitted video was left for the endless rest without swiping. */
    fun onRest() {
        if (open && verdict == Verdict.ALLOWED) verdict = Verdict.CLOSE_NEXT
    }

    /**
     * Called with every look at the screen while the app is in front.
     * @param invited a player that has just opened may stay even without a link
     */
    fun onPlayer(visible: Boolean, now: Long, invited: Boolean = false): Verdict {
        if (!visible) {
            if (open && verdict == Verdict.ALLOWED) permittedClosedAt = now
            open = false
            return Verdict.NONE
        }
        if (now <= linkUntil) {
            linkUntil = NEVER
            startOver()
            openedAt = now
            verdict = Verdict.ALLOWED
        } else if (!open) {
            val blinked = permittedClosedAt != NEVER && now - permittedClosedAt <= BLINK_MS
            verdict = if (blinked || invited) Verdict.ALLOWED else Verdict.CLOSE_INSIDE
            if (!blinked) startOver()
            openedAt = now
        }
        permittedClosedAt = NEVER
        open = true
        return verdict
    }

    /**
     * The player's list of Shorts moved by [deltaY] pixels (null when the system does not say)
     * and now shows the items [fromIndex]..[toIndex].
     */
    fun onPlayerScroll(deltaY: Int?, fromIndex: Int, toIndex: Int, height: Int, now: Long = NEVER): Verdict {
        if (!open || verdict != Verdict.ALLOWED) return Verdict.NONE
        val moved = if (pager) {
            pageTurned(deltaY ?: 0, fromIndex.takeIf { it >= 0 && it == toIndex }, height, now)
        } else if (deltaY != null) {
            // While opening, the player may move to its first video by itself.
            if (now == NEVER || now - openedAt >= SETTLE_MS) travel += deltaY
            height > 0 && abs(travel) >= height / 2
        } else {
            val settled = fromIndex >= 0 && fromIndex == toIndex
            if (settled && firstPage == null) firstPage = fromIndex
            settled && fromIndex != firstPage
        }
        if (!moved) return Verdict.NONE
        verdict = Verdict.CLOSE_NEXT
        return verdict
    }

    private fun pageTurned(delta: Int, page: Int?, height: Int, now: Long): Boolean {
        val opening = now - openedAt < SETTLE_MS
        if (page != null && (opening || firstPage == null)) firstPage = page
        if (opening) return false
        travel += delta
        return (page != null && page != firstPage) || (height > 0 && abs(travel) >= height / 2)
    }

    private fun startOver() {
        travel = 0
        firstPage = null
    }

    private companion object {
        const val NEVER = Long.MIN_VALUE
        const val LINK_WINDOW_MS = 10_000L
        const val BLINK_MS = 1_500L
        const val SETTLE_MS = 500L
    }
}
