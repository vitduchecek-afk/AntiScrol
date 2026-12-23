package cz.antiscrol.shorts.core

import kotlin.math.abs

/** Which kind of app is in front. The launcher and AntiScrol itself never count as "a link". */
enum class App { YOUTUBE, LAUNCHER, OTHER }

enum class Verdict {
    /** No Shorts player on screen. */
    NONE,

    /** One Short opened by a link from another app. */
    ALLOWED,

    /** Shorts opened from inside YouTube. */
    CLOSE_INSIDE,

    /** The linked Short was swiped to the next one. */
    CLOSE_NEXT,
}

/**
 * Decides whether the Shorts player may stay open. Times are milliseconds of any monotonic clock.
 *
 * YouTube does not say where a Short was opened from. A link is recognised by what happens around
 * it: another app was in front, YouTube came up and showed the player without being tapped.
 */
class ShortsGuard {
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

    fun onForeground(app: App, now: Long) {
        if (app == App.YOUTUBE && foreground == App.OTHER) {
            linkUntil = now + LINK_WINDOW_MS
            startOver()
        }
        foreground = app
    }

    /** The user tapped or scrolled something in YouTube. */
    fun onTouch() {
        if (open) return
        linkUntil = NEVER
        permittedClosedAt = NEVER
    }

    /** Called with every look at the screen while YouTube is in front. */
    fun onPlayer(visible: Boolean, now: Long): Verdict {
        if (!visible) {
            if (open && verdict == Verdict.ALLOWED) permittedClosedAt = now
            open = false
            return Verdict.NONE
        }
        if (now <= linkUntil) {
            linkUntil = NEVER
            startOver()
            verdict = Verdict.ALLOWED
        } else if (!open) {
            val blinked = permittedClosedAt != NEVER && now - permittedClosedAt <= BLINK_MS
            verdict = if (blinked) Verdict.ALLOWED else Verdict.CLOSE_INSIDE
        }
        permittedClosedAt = NEVER
        open = true
        return verdict
    }

    /**
     * The player's list of Shorts moved by [deltaY] pixels (null when the system does not say)
     * and now shows the items [fromIndex]..[toIndex].
     */
    fun onPlayerScroll(deltaY: Int?, fromIndex: Int, toIndex: Int, height: Int): Verdict {
        if (!open || verdict != Verdict.ALLOWED) return Verdict.NONE
        val moved = if (deltaY != null) {
            travel += deltaY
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

    private fun startOver() {
        travel = 0
        firstPage = null
    }

    private companion object {
        const val NEVER = Long.MIN_VALUE
        const val LINK_WINDOW_MS = 10_000L
        const val BLINK_MS = 1_500L
    }
}
