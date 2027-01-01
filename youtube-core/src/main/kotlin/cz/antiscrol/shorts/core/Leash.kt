package cz.antiscrol.shorts.core

import kotlin.math.abs

/**
 * Measures how far a list has gone from its top and says when it is too far.
 * @param screens how far is too far for [Feed.SHORT], in heights of the window
 */
class Leash(private val mode: Feed, private val screens: Double = SHORT) {
    /** Pixels from the top, as far as the system tells. */
    var travel = 0
        private set

    val isFree get() = mode == Feed.FREE

    /** @return true when the list should go back to its top */
    fun scrolled(scroll: Scroll, window: Box): Boolean {
        if (isFree) return false
        val dy = scroll.dy
        travel = when {
            scroll.y != null -> maxOf(0, scroll.y)
            // Only the first post is on screen. For a locked list even that is a movement.
            scroll.from == 0 && (mode == Feed.SHORT || dy == null) -> 0
            dy != null -> maxOf(0, travel + dy)
            scroll.from > 0 -> scroll.from * window.height / ITEMS_PER_SCREEN
            else -> travel
        }
        return isTooFar(window)
    }

    fun isTooFar(window: Box) = !isFree && travel >= window.height * if (mode == Feed.LOCKED) LOCKED else screens

    fun atTop() {
        travel = 0
    }

    companion object {
        /** In heights of the window. A hand resting on a locked list moves it a little, too. */
        private const val LOCKED = 0.08
        private const val SHORT = 2.0
        private const val ITEMS_PER_SCREEN = 2

        /** Rows of stories go sideways and small lists are menus or suggestions. */
        fun concerns(scroll: Scroll, window: Box) =
            scroll.box.height >= window.height * 0.5 && abs(scroll.dx ?: 0) <= abs(scroll.dy ?: 0)
    }
}
