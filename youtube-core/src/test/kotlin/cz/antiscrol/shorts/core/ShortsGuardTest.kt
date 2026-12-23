package cz.antiscrol.shorts.core

import cz.antiscrol.shorts.core.Verdict.ALLOWED
import cz.antiscrol.shorts.core.Verdict.CLOSE_INSIDE
import cz.antiscrol.shorts.core.Verdict.CLOSE_NEXT
import cz.antiscrol.shorts.core.Verdict.NONE
import org.junit.Assert.assertEquals
import org.junit.Test

class ShortsGuardTest {
    private val guard = ShortsGuard()
    private val height = 2200

    private fun openFromLink(at: Long = 1000) {
        guard.onForeground(App.OTHER, at - 500)
        guard.onForeground(App.YOUTUBE, at)
        assertEquals(ALLOWED, guard.onPlayer(true, at + 700))
    }

    private fun scroll(deltaY: Int?, from: Int = -1, to: Int = from) = guard.onPlayerScroll(deltaY, from, to, height)

    @Test fun `short opened inside YouTube is closed`() {
        guard.onForeground(App.LAUNCHER, 0)
        guard.onForeground(App.YOUTUBE, 1000)
        assertEquals(NONE, guard.onPlayer(false, 1500))
        guard.onTouch()
        assertEquals(CLOSE_INSIDE, guard.onPlayer(true, 60_000))
        assertEquals("keeps asking until it is gone", CLOSE_INSIDE, guard.onPlayer(true, 61_000))
        assertEquals(NONE, guard.onPlayer(false, 61_500))
    }

    @Test fun `YouTube starting straight into Shorts from the home screen is closed`() {
        guard.onForeground(App.LAUNCHER, 0)
        guard.onForeground(App.YOUTUBE, 1000)
        assertEquals(CLOSE_INSIDE, guard.onPlayer(true, 1500))
    }

    @Test fun `short that is already open when the guard starts is closed`() {
        guard.onForeground(App.YOUTUBE, 0)
        assertEquals(CLOSE_INSIDE, guard.onPlayer(true, 100))
    }

    @Test fun `short from a link plays for as long as wanted`() {
        openFromLink()
        assertEquals(ALLOWED, guard.onPlayer(true, 600_000))
    }

    @Test fun `tapping like or comments does not close the linked short`() {
        openFromLink()
        guard.onTouch()
        assertEquals(ALLOWED, guard.onPlayer(true, 5000))
    }

    @Test fun `tap in the feed right after coming from another app is not a link`() {
        guard.onForeground(App.OTHER, 0)
        guard.onForeground(App.YOUTUBE, 1000)
        guard.onPlayer(false, 1500)
        guard.onTouch()
        assertEquals(CLOSE_INSIDE, guard.onPlayer(true, 3000))
    }

    @Test fun `late short after coming from another app is not a link`() {
        guard.onForeground(App.OTHER, 0)
        guard.onForeground(App.YOUTUBE, 1000)
        assertEquals(CLOSE_INSIDE, guard.onPlayer(true, 12_000))
    }

    @Test fun `next short closes, in both directions`() {
        openFromLink()
        assertEquals(NONE, scroll(500))
        assertEquals(CLOSE_NEXT, scroll(700))
        assertEquals("stays closed even if scrolled back", CLOSE_NEXT, guard.onPlayer(true, 3000))
        guard.onPlayer(false, 4000)
        openFromLink(10_000)
        assertEquals(CLOSE_NEXT, scroll(-1200))
    }

    @Test fun `half-finished swipe that snaps back is fine`() {
        openFromLink()
        repeat(5) {
            assertEquals(NONE, scroll(900))
            assertEquals(NONE, scroll(-900))
        }
        assertEquals(ALLOWED, guard.onPlayer(true, 9000))
    }

    @Test fun `without scroll distances the page number is used`() {
        openFromLink()
        assertEquals(NONE, scroll(null, 0))
        assertEquals(NONE, scroll(null, 0, 1))
        assertEquals(NONE, scroll(null, 0))
        assertEquals(CLOSE_NEXT, scroll(null, 1))
    }

    @Test fun `link gives exactly one short`() {
        openFromLink()
        guard.onPlayer(false, 3000)
        guard.onTouch()
        assertEquals(CLOSE_INSIDE, guard.onPlayer(true, 4000))
    }

    @Test fun `closed next short does not reopen on the old permission`() {
        openFromLink()
        scroll(1500)
        guard.onPlayer(false, 2500)
        assertEquals(CLOSE_INSIDE, guard.onPlayer(true, 2700))
    }

    @Test fun `player that blinks while loading keeps its permission`() {
        openFromLink(1000)
        assertEquals(NONE, guard.onPlayer(false, 2000))
        assertEquals(ALLOWED, guard.onPlayer(true, 2800))
    }

    @Test fun `leaving a linked short and coming back keeps it`() {
        openFromLink()
        guard.onForeground(App.LAUNCHER, 5000)
        guard.onForeground(App.YOUTUBE, 60_000)
        assertEquals(ALLOWED, guard.onPlayer(true, 60_100))
        assertEquals(CLOSE_NEXT, scroll(1200))
    }

    @Test fun `half a swipe before leaving still counts after coming back`() {
        openFromLink()
        scroll(1000)
        guard.onForeground(App.LAUNCHER, 5000)
        guard.onForeground(App.YOUTUBE, 6000)
        guard.onPlayer(true, 6100)
        assertEquals(CLOSE_NEXT, scroll(200))
    }

    @Test fun `second link while the first short is open starts over`() {
        openFromLink()
        scroll(1000)
        openFromLink(20_000)
        assertEquals(NONE, scroll(1000))
    }

    @Test fun `windows of YouTube itself do not renew the permission`() {
        guard.onForeground(App.OTHER, 0)
        guard.onForeground(App.YOUTUBE, 1000)
        guard.onForeground(App.YOUTUBE, 9000)
        assertEquals(CLOSE_INSIDE, guard.onPlayer(true, 15_000))
    }

    @Test fun `scrolling is ignored when no permitted short is open`() {
        assertEquals(NONE, scroll(5000))
        guard.onForeground(App.YOUTUBE, 0)
        guard.onPlayer(true, 10)
        assertEquals(NONE, scroll(5000))
    }
}
