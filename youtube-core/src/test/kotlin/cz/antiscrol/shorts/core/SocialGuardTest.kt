package cz.antiscrol.shorts.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialGuardTest {
    private var now = 0L
    private val up = Move(tab = Move.FIRST_TAB, up = true)
    private val home = FakeUi(tabs = tabs(0))
    private val search = FakeUi(tabs = tabs(1))
    private val nothing = FakeUi()

    private fun AppGuard.start(from: App = App.LAUNCHER) = apply {
        onForeground(from, now)
        onForeground(App.HERE, now)
    }

    private fun AppGuard.see(ui: Ui, after: Long = 1_000): Move? {
        now += after
        return look(ui, now)
    }

    private fun AppGuard.scroll(ui: Ui, dy: Int, box: Box = FULL): Move? {
        now += 100
        return onScroll(Scroll(null, null, box, 0, dy, -1, -1), ui, now)
    }

    // ------------------------------------------------------------------ the home page

    @Test
    fun `a short feed goes back to the top after two screens`() {
        val guard = SocialGuard.onlyFeed(Feed.SHORT).start()
        guard.see(home)
        assertNull(guard.scroll(home, 2_400))
        assertEquals(up, guard.scroll(home, 2_400))
        guard.atTop()
        assertNull(guard.scroll(home, 2_400))
    }

    @Test
    fun `a locked feed does not move at all`() {
        val guard = SocialGuard.onlyFeed(Feed.LOCKED).start()
        guard.see(home)
        assertNull("a trembling hand", guard.scroll(home, 60))
        assertEquals(up, guard.scroll(home, 200))
        assertNull("the way back", guard.scroll(home, -200))
    }

    @Test
    fun `a free feed is free`() {
        val guard = SocialGuard.onlyFeed(Feed.FREE).start()
        guard.see(home)
        repeat(9) { assertNull(guard.scroll(home, 2_000)) }
    }

    @Test
    fun `other tabs and pages with a back arrow are left alone`() {
        val guard = SocialGuard.onlyFeed(Feed.LOCKED).start()
        guard.see(search)
        assertNull(guard.scroll(search, 3_000))
        val post = FakeUi(tabs = tabs(0), hasBackArrow = true)
        guard.see(home); guard.see(post)
        assertNull(guard.scroll(post, 3_000))
        assertNull("no tabs seen yet", SocialGuard.onlyFeed(Feed.LOCKED).start().scroll(nothing, 3_000))
    }

    @Test
    fun `the tabs may hide while scrolling`() {
        val guard = SocialGuard.onlyFeed(Feed.SHORT).start()
        guard.see(home)
        assertNull(guard.scroll(home, 1_000))
        guard.see(nothing)
        assertNull(guard.scroll(nothing, 2_000))
        guard.onTouch()
        assertEquals("a like does not leave the page", up, guard.scroll(nothing, 2_000))
    }

    @Test
    fun `comments opened over the feed are left alone`() {
        val guard = SocialGuard.onlyFeed(Feed.SHORT).start()
        guard.see(home)
        guard.scroll(home, 2_000)
        guard.onTouch()
        repeat(5) { assertNull(guard.scroll(nothing, 2_000, box = Box(0, 300, 1080, 2274))) }
    }

    // ------------------------------------------------------------------ Facebook

    private val reel = Element(FULL, label = "Reel")
    private val player = FakeUi(labels = listOf(reel))
    private fun facebook(selected: Int) = FakeUi(tabs = tabs(selected, "Home, tab 1 of 6", "Reels, tab 2 of 6", "Friends, tab 3 of 6"))

    @Test
    fun `Facebook's Reels tab returns home`() {
        val guard = SocialGuard.facebook(Rules()).start()
        assertNull(guard.see(facebook(0)))
        assertEquals(Move(tab = Move.FIRST_TAB), guard.see(facebook(1)))
        assertTrue(guard.stillThere(facebook(1)))
        assertFalse(guard.stillThere(facebook(0)))
        assertNull(guard.see(facebook(2)))
    }

    @Test
    fun `a reel from the Facebook feed is closed, one from a link plays alone`() {
        val guard = SocialGuard.facebook(Rules()).start()
        guard.see(facebook(0))
        assertEquals(Move.BACK, guard.see(player))
        guard.see(facebook(0))
        guard.start(App.OTHER)
        assertNull(guard.see(player))
        assertNull(guard.see(player))
        assertNull(guard.scroll(player, 300))
        assertEquals(Move.BACK, guard.scroll(player, 1_500))
    }

    @Test
    fun `a label inside the feed is not a player`() {
        val guard = SocialGuard.facebook(Rules()).start()
        assertNull(guard.see(FakeUi(tabs = facebook(0).tabs, labels = listOf(Element(Box(0, 900, 1080, 1700), label = "Reel")))))
    }

    @Test
    fun `reels allowed, feed locked`() {
        val guard = SocialGuard.facebook(Rules(facebookReels = false, facebookFeed = Feed.LOCKED)).start()
        assertNull(guard.see(facebook(1)))
        assertNull(guard.see(player))
        guard.see(facebook(0))
        assertEquals(up, guard.scroll(facebook(0), 900))
    }

    // ------------------------------------------------------------------ LinkedIn

    private fun linkedin(selected: Int) = FakeUi(tabs = tabs(selected, "Home", "Video", "My Network", "Notifications", "Jobs"))

    @Test
    fun `LinkedIn's posts and its Video tab have a choice each`() {
        val guard = SocialGuard.linkedin(Rules(linkedinFeed = Feed.LOCKED)).start()
        assertNull(guard.see(linkedin(0)))
        assertEquals(up, guard.scroll(linkedin(0), 900))
        assertEquals(Move(tab = Move.FIRST_TAB), guard.see(linkedin(1)))
        assertNull(guard.see(linkedin(2)))
        assertNull(guard.scroll(linkedin(2), 9_000))
        val videos = SocialGuard.linkedin(Rules(linkedinVideos = false)).start()
        assertNull(videos.see(linkedin(1)))
        assertNull("videos allowed", videos.scroll(linkedin(1), 9_000))
    }

    // ------------------------------------------------------------------ Snapchat, YouTube

    @Test
    fun `Spotlight is closed`() {
        val guard = SocialGuard.snapchat(Rules()).start()
        assertNull(guard.see(nothing))
        assertEquals(Move.BACK, guard.see(ui("spotlight_container" to full())))
    }

    @Test
    fun `YouTube's home page has a leash of its own`() {
        val guard = YouTubeGuard(shorts = false, feed = Feed.LOCKED).start()
        assertNull(guard.see(home))
        assertEquals(up, guard.scroll(home, 900))
        assertNull(guard.see(ui("reel_recycler" to full())))
        assertNull(YouTubeGuard().start().apply { see(home) }.scroll(home, 9_000))
    }

    @Test
    fun `a locked Instagram stays with the stories`() {
        val feed = ui("feed_tab" to Element(Box(0, 2150, 216, 2274), selected = true))
        val guard = InstagramGuard(feed = Feed.LOCKED).start()
        guard.see(feed)
        val scroll = Scroll("list", null, FULL, 0, 400, 0, 2)
        assertEquals(Move(tab = "feed_tab", up = true), guard.onScroll(scroll, feed, now))
        assertEquals("a container of sheets that is always there", Move(tab = "feed_tab", up = true),
            guard.onScroll(scroll, feed + ("bottom_sheet_container" to full()), now))
        guard.atTop()
        assertNull(guard.onScroll(scroll.copy(dy = 50), feed, now))
    }

    @Test
    fun `Instagram without known names of tabs is still recognised by the first one`() {
        val guard = InstagramGuard(feed = Feed.LOCKED).start()
        guard.see(home)
        assertEquals(Move(tab = "feed_tab", up = true), guard.scroll(home, 900))
        guard.see(search)
        assertNull(guard.scroll(search, 900))
    }
}
