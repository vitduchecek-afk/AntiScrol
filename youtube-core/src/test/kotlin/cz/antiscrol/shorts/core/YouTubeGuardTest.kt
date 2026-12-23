package cz.antiscrol.shorts.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeGuardTest {
    private val guard = YouTubeGuard()
    private val feed = ui("results" to full())
    private val short = ui("reel_recycler" to full())
    private fun swipe(dy: Int) = Scroll("reel_recycler", null, FULL, 0, dy, -1, -1)

    @Test
    fun `a Short opened inside YouTube is closed with Back`() {
        guard.onForeground(App.LAUNCHER, 0)
        guard.onForeground(App.HERE, 100)
        assertNull(guard.look(feed, 200))
        assertEquals(Move.BACK, guard.look(short, 5_000))
        assertTrue(guard.stillThere(short))
        assertFalse(guard.stillThere(feed))
    }

    @Test
    fun `a linked Short plays and the next one is closed`() {
        guard.onForeground(App.OTHER, 0)
        guard.onForeground(App.HERE, 100)
        assertNull(guard.look(short, 500))
        assertNull(guard.onScroll(swipe(300), short, 3_000))
        assertEquals(Move.BACK, guard.onScroll(swipe(1_200), short, 3_100))
    }

    @Test
    fun `scrolling the feed means that the user is choosing`() {
        guard.onForeground(App.OTHER, 0)
        guard.onForeground(App.HERE, 100)
        assertNull(guard.onScroll(Scroll("results", null, FULL, 0, 400, 0, 3), feed, 1_000))
        assertEquals(Move.BACK, guard.look(short, 2_000))
    }

    @Test
    fun `the red line of a regular video is not a player and neither is a small one`() {
        guard.onForeground(App.HERE, 0)
        assertNull(guard.look(ui("reel_time_bar" to full(), "reel_recycler" to Element(Box(0, 1400, 1080, 2100))), 5_000))
    }
}
