package cz.antiscrol.shorts.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebGuardTest {
    private var guard = WebGuard(Rules())
    private var now = 0L

    private fun start(from: App = App.LAUNCHER) {
        guard.onForeground(from, now)
        guard.onForeground(App.HERE, now)
    }

    private fun see(address: String?): Move? {
        now += 1_000
        return guard.look(FakeUi(address = address), now)
    }

    private fun scroll(address: String?, y: Int): Move? {
        now += 100
        return guard.onScroll(Scroll(null, null, FULL, null, null, -1, -1, y), FakeUi(address = address), now)
    }

    @Test
    fun `addresses are compared without decorations`() {
        assertEquals("instagram.com/reels", WebGuard.normal("https://www.Instagram.com/reels/?hl=cs"))
        assertEquals("youtube.com/shorts/aBc", WebGuard.normal("m.youtube.com/shorts/aBc#x"))
        assertEquals("x.com/home", WebGuard.normal("mobile.twitter.com/home"))
        assertEquals("instagram.com", WebGuard.normal("instagram.com"))
    }

    @Test
    fun `endless videos in a browser are closed`() {
        start()
        for (page in listOf("instagram.com/reels/abc/", "m.youtube.com/shorts/abc", "facebook.com/reel/1", "tiktok.com/@a/video/1", "tiktok.com", "tiktok.com/foryou", "snapchat.com/spotlight")) {
            assertNull(see("seznam.cz"))
            assertEquals(page, Move.BACK, see(page))
            assertTrue(page, guard.stillThere(FakeUi(address = page)))
            assertFalse(page, guard.stillThere(FakeUi(address = "seznam.cz")))
        }
    }

    @Test
    fun `everything else is left alone`() {
        start()
        for (page in listOf("youtube.com/watch?v=1", "instagram.com/direct/inbox", "instagram.com/kamarad", "facebook.com/messages", "tiktok.com/@kamarad", "x.com/kamarad/status/1", "notinstagram.com/reels", "seznam.cz/instagram.com/reels", "idnes.cz")) {
            assertNull(page, see(page))
            repeat(4) { assertNull(page, scroll(page, 9_000)) }
        }
    }

    @Test
    fun `one video from a link plays, the next does not`() {
        start(App.OTHER)
        assertNull(see("youtube.com/shorts/one"))
        assertNull(see(null))
        assertNull(see("youtube.com/shorts/one"))
        assertFalse(guard.stillThere(FakeUi(address = "youtube.com/shorts/one")))
        assertEquals(Move.BACK, see("youtube.com/shorts/two"))
        assertTrue(guard.stillThere(FakeUi(address = "youtube.com/shorts/two")))
        assertNull("back at the first one", see("youtube.com/shorts/one"))
    }

    @Test
    fun `one Short chosen in the browser plays when that is allowed`() {
        guard = WebGuard(Rules(shorts = Shorts.ONE)); start()
        repeat(6) { assertNull(see("youtube.com")) }
        assertNull(see("youtube.com/shorts/one"))
        assertEquals(Move.BACK, see("youtube.com/shorts/two"))
        assertNull(see("youtube.com"))
        assertEquals("Reels have no such choice", Move.BACK, see("instagram.com/reels/abc"))
    }

    @Test
    fun `the page from before may show for a moment`() {
        start(App.OTHER)
        assertNull(see("seznam.cz"))
        assertNull(see("youtube.com/shorts/one"))
        start(App.LAUNCHER); start(App.OTHER)
        repeat(6) { assertNull(see("seznam.cz")) }
        assertEquals("chosen in the browser", Move.BACK, see("youtube.com/shorts/one"))
    }

    @Test
    fun `TikTok's own feed is closed even from a link`() {
        start(App.OTHER)
        assertEquals(Move.BACK, see("tiktok.com/foryou"))
    }

    @Test
    fun `feeds in a browser have the same leash`() {
        start()
        see("instagram.com")
        assertNull(scroll("instagram.com", 3_000))
        assertEquals(Move(up = true), scroll(null, 5_000))
        guard = WebGuard(Rules(xFeed = Feed.LOCKED, facebookFeed = Feed.FREE)); start()
        see("x.com/home")
        assertEquals(Move(up = true), scroll(null, 500))
        see("facebook.com")
        assertNull(scroll(null, 50_000))
    }

    @Test
    fun `the feeds of the other sites`() {
        for (page in listOf("www.linkedin.com/feed/", "cz.pinterest.com", "pinterest.co.uk", "www.pinterest.com/", "bsky.app", "www.tumblr.com/dashboard", "9gag.com/trending", "threads.net")) {
            guard = WebGuard(Rules()); start(); see(page)
            assertEquals(page, Move(up = true), scroll(null, 9_000))
        }
        for (page in listOf("linkedin.com/in/kamarad", "linkedin.com/feed/update/urn:li:activity:1", "cz.pinterest.com/pin/1", "notpinterest.com", "pinterest.com.zly.cz", "bsky.app/profile/kamarad", "9gag.com/gag/1", "reddit.com")) {
            guard = WebGuard(Rules()); start(); see(page)
            assertNull(page, scroll(null, 9_000))
        }
    }

    @Test
    fun `a browser may tell only the distance and every page starts at its top`() {
        start()
        fun move(dy: Int): Move? = guard.onScroll(Scroll(null, null, FULL, 0, dy, -1, -1), FakeUi(), now)
        see("x.com/home")
        assertNull(move(4_000))
        see("x.com/kamarad"); see("x.com/home")
        assertNull(move(4_000))
        assertEquals(Move(up = true), move(1_000))
    }

    @Test
    fun `an address from before is forgotten after leaving the browser`() {
        start()
        see("instagram.com")
        start(App.OTHER)
        assertNull(scroll(null, 50_000))
    }

    // ------------------------------------------------------------------ closed sites

    private val stay = Move(tab = "tab_switcher_button")

    @Test
    fun `a closed site does not open at all`() {
        guard = WebGuard(Rules(closed = setOf("youtube.com", "facebook.com"))); start()
        for (page in listOf("m.youtube.com", "youtube.com/watch?v=1", "youtu.be/abc", "facebook.com/messages")) {
            assertNull(see("seznam.cz"))
            assertEquals(page, Move.BACK, see(page))
            assertTrue(page, guard.stillThere(FakeUi(address = page)))
        }
        assertNull("the others are as before", see("instagram.com/direct/inbox"))
        start(App.OTHER)
        assertEquals("even from a link", Move.BACK, see("youtube.com/watch?v=1"))
    }

    @Test
    fun `signing in with a closed site works`() {
        guard = WebGuard(Rules(closed = setOf("facebook.com"))); start(); see("rohlik.cz")
        assertNull(see("m.facebook.com/v17.0/dialog/oauth?client_id=1"))
    }

    @Test
    fun `a browser that starts with a closed site shows its tabs instead`() {
        guard = WebGuard(Rules(closed = setOf("youtube.com"))); start(App.LAUNCHER)
        assertEquals("Back would only leave the browser, again and again", stay, see("m.youtube.com/watch?v=1"))
        assertFalse("the list of tabs has no address", guard.stillThere(FakeUi()))
        assertNull(see(null))
        assertNull(see("seznam.cz"))
        assertEquals(Move.BACK, see("youtube.com"))
    }

    @Test
    fun `a browser left because of a closed site shows its tabs the next time`() {
        guard = WebGuard(Rules(closed = setOf("youtube.com"))); start(App.OTHER)
        assertEquals(Move.BACK, see("youtube.com"))
        start(App.OTHER)
        assertEquals(stay, see("youtube.com"))
        assertNull(see("seznam.cz"))
        start(App.OTHER)
        assertEquals(Move.BACK, see("youtube.com"))
    }

    // ------------------------------------------------------------------ YouTube only for searching

    private fun onlySearch(from: App = App.LAUNCHER) {
        guard = WebGuard(Rules(onlySearch = true, shorts = Shorts.FREE)); start(from)
    }

    @Test
    fun `in the browser only the results scroll, for a while`() {
        for (page in listOf("m.youtube.com", "m.youtube.com/feed/subscriptions", "m.youtube.com/@kanal", "m.youtube.com/watch?v=1")) {
            onlySearch(App.OTHER); see(page)
            assertEquals(page, Move(up = true), scroll(null, 400))
        }
        onlySearch(); see("m.youtube.com/results?search_query=knedliky")
        assertNull(scroll(null, 6_000))
        assertEquals(Move(up = true), scroll(null, 8_500))
        assertNull("other sites are as before", see("idnes.cz"))
        assertNull(scroll(null, 50_000))
    }

    @Test
    fun `in the browser only a found video plays`() {
        onlySearch()
        see("m.youtube.com")
        assertEquals("offered on the home page", Move.BACK, see("m.youtube.com/watch?v=aaa"))
        assertTrue(guard.stillThere(FakeUi(address = "m.youtube.com/watch?v=aaa")))
        assertNull(see("m.youtube.com"))
        assertNull(see("m.youtube.com/results?search_query=knedliky"))
        assertNull(see("m.youtube.com/watch?v=bbb&pp=1"))
        assertNull(see("m.youtube.com/watch?v=bbb&t=10"))
        assertEquals("offered under it", Move.BACK, see("m.youtube.com/watch?v=ccc"))
        assertNull("back at the found one", see("m.youtube.com/watch?v=bbb"))
        assertEquals("Shorts, too", Move.BACK, see("m.youtube.com/shorts/x"))
    }

    @Test
    fun `in the browser a video from elsewhere plays`() {
        onlySearch(App.OTHER)
        assertNull(see("youtu.be/aaa"))
        assertNull(see("m.youtube.com/watch?v=aaa"))
        onlySearch(); see("google.com/search?q=x")
        assertNull(see("m.youtube.com/watch?v=aaa"))
    }
}
