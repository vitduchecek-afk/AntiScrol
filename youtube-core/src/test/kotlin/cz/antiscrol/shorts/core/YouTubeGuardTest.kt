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

    // ------------------------------------------------------------------ one Short

    private val one = YouTubeGuard(Shorts.ONE)

    private fun browse(from: App = App.LAUNCHER) {
        one.onForeground(from, 0)
        one.onForeground(App.HERE, 100)
        for (t in 200L..3_000 step 400) assertNull(one.look(feed, t))
    }

    @Test
    fun `a Short come across on the home page plays, the next one does not`() {
        browse()
        one.onTap("Kočka, 2 mil. zhlédnutí – přehrát Short", 3_100)
        assertNull(one.look(short, 3_500))
        assertNull("the player settling", one.onScroll(swipe(2_274), short, 3_600))
        one.onTap("To se mi líbí", 9_000)
        assertNull(one.look(short, 60_000))
        assertEquals(Move.BACK, one.onScroll(swipe(1_200), short, 61_000))
        assertNull(one.look(feed, 62_000))
    }

    @Test
    fun `later another one may be chosen`() {
        browse()
        assertNull(one.look(short, 3_500))
        one.onScroll(swipe(1_200), short, 5_000)
        assertNull(one.look(feed, 6_000))
        assertNull(one.look(short, 9_000))
        assertEquals(Move.BACK, one.onScroll(swipe(1_200), short, 10_000))
    }

    @Test
    fun `the Shorts button is not a choice`() {
        browse()
        one.onTap("Shorts", 3_100)
        assertEquals(Move.BACK, one.look(short, 3_500))
        assertNull(one.look(feed, 4_000))
        one.onTap("Kočka", 4_500)
        assertNull("chosen right after", one.look(short, 4_900))
        one.onTap("Shorts", 8_000)
        assertEquals("pressed under a playing Short", Move.BACK, one.look(short, 8_200))
    }

    @Test
    fun `YouTube starting in Shorts is not a choice`() {
        one.onForeground(App.LAUNCHER, 0)
        one.onForeground(App.HERE, 100)
        assertNull(one.look(feed, 300))
        assertEquals(Move.BACK, one.look(short, 900))
    }

    @Test
    fun `a linked one plays as before and without a limit nothing is closed`() {
        one.onForeground(App.OTHER, 0)
        one.onForeground(App.HERE, 100)
        assertNull(one.look(short, 500))
        assertEquals(Move.BACK, one.onScroll(swipe(1_200), short, 3_000))
        val free = YouTubeGuard(Shorts.FREE)
        free.onForeground(App.HERE, 0)
        free.onTap("Shorts", 10)
        assertNull(free.look(short, 5_000))
        assertNull(free.onScroll(swipe(1_200), short, 6_000))
    }
}
