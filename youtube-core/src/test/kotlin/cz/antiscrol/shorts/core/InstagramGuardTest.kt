package cz.antiscrol.shorts.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstagramGuardTest {
    private var guard = InstagramGuard()
    private var now = 0L

    private val selected = Element(Box(0, 2150, 216, 2274), selected = true)
    private val tab = Element(Box(0, 2150, 216, 2274))
    private fun onTab(name: String) = ui("feed_tab" to tab, "clips_tab" to tab, "search_tab" to tab, "direct_tab" to tab, "profile_tab" to tab) + (name to selected)

    private val feed = onTab("feed_tab") + ("row_feed_button_like" to small())
    private val reels = onTab("clips_tab") + ("clips_viewer_view_pager" to full())
    private val explore = onTab("search_tab") + ("explore_action_bar" to small())
    private val chat = ui("direct_thread_header" to small(), "message_list" to full())
    private val viewer = ui("clips_viewer_view_pager" to full())
    private val profile = onTab("feed_tab") + ("action_bar_button_back" to small())
    private val story = ui("reel_viewer_root" to full(), "row_thread_composer_edittext" to small())
    private val post = ui("action_bar_button_back" to small(), "row_feed_button_like" to small())

    private fun start(from: App = App.LAUNCHER) {
        guard.onForeground(from, now)
        guard.onForeground(App.HERE, now)
    }

    private fun see(ui: Ui, after: Long = 1_000): Move? {
        now += after
        return guard.look(ui, now)
    }

    private fun swipe(ui: Ui, dy: Int?, page: Int = -1, dx: Int = 0, after: Long = 1_000): Move? {
        now += after
        return guard.onScroll(Scroll("clips_viewer_view_pager", null, FULL, dx, dy, page, page), ui, now)
    }

    private fun scroll(ui: Ui, dy: Int?, from: Int = -1, dx: Int = 0, box: Box = FULL): Move? {
        now += 100
        guard.look(ui, now)
        return guard.onScroll(Scroll("android:list", null, box, dx, dy, from, from + 2), ui, now)
    }

    // ------------------------------------------------------------------ reels

    @Test
    fun `the Reels tab returns to the tab the user came from`() {
        start()
        assertNull(see(feed))
        assertEquals(Move(tab = "feed_tab"), see(reels))
        assertTrue(guard.stillThere(reels))
        assertFalse(guard.stillThere(feed))
        assertNull(see(onTab("profile_tab")))
        assertEquals(Move(tab = "profile_tab"), see(reels))
    }

    @Test
    fun `Instagram that opens on the Reels tab goes to the home tab`() {
        start()
        assertEquals(Move(tab = "feed_tab"), see(reels))
    }

    @Test
    fun `the Reels tab is no way around even after a link`() {
        start(App.OTHER)
        assertEquals(Move(tab = "feed_tab"), see(reels))
    }

    @Test
    fun `a reel from the feed is closed`() {
        start()
        see(feed)
        assertEquals(Move.BACK, see(viewer))
        assertTrue(guard.stillThere(viewer))
    }

    @Test
    fun `a moment of an unknown screen in between does not help it`() {
        start()
        see(feed)
        see(ui(), after = 100)
        assertEquals(Move.BACK, see(viewer, after = 200))
    }

    @Test
    fun `a reel from Explore is closed`() {
        start()
        see(explore)
        assertEquals(Move.BACK, see(viewer))
    }

    @Test
    fun `a reel from a message plays, the next one is closed`() {
        start()
        see(feed)
        see(chat)
        assertNull(see(viewer, after = 200))
        assertNull(see(viewer))
        assertNull(swipe(viewer, 300))
        assertNull(swipe(viewer, -300))
        assertNull(see(viewer))
        assertEquals(Move.BACK, swipe(viewer, 1_300))
        assertNull(see(chat))
        assertNull("and another message is fine again", see(viewer))
    }

    @Test
    fun `the inbox in the bottom bar counts as messages too`() {
        start()
        see(onTab("direct_tab"))
        assertNull(see(viewer))
    }

    @Test
    fun `a pager that reports only pages`() {
        start()
        see(chat)
        see(viewer)
        assertNull(swipe(viewer, null, page = 4))
        assertNull(swipe(viewer, null, page = 4))
        assertEquals(Move.BACK, swipe(viewer, null, page = 5))
    }

    @Test
    fun `a pager laid out sideways`() {
        start()
        see(chat)
        see(viewer)
        assertEquals(Move.BACK, swipe(viewer, 0, dx = 900))
    }

    @Test
    fun `jumping to the opened reel is not a swipe`() {
        start()
        see(chat)
        see(viewer)
        assertNull(swipe(viewer, 4_548, page = 2, after = 100))
        assertNull(swipe(viewer, 200, page = 2))
        assertEquals(Move.BACK, swipe(viewer, 1_100, page = 3))
    }

    @Test
    fun `a pager without a name inside the named one`() {
        start()
        see(chat)
        see(viewer)
        now += 1_000
        assertEquals(Move.BACK, guard.onScroll(Scroll(null, "clips_viewer_view_pager", FULL, 0, 2_000, -1, -1), viewer, now))
    }

    @Test
    fun `a reel from a link, a profile or a story plays`() {
        start(App.OTHER)
        assertNull("link", see(viewer))
        guard = InstagramGuard(); start(); see(feed); see(profile); see(profile)
        assertNull("profile", see(viewer))
        guard = InstagramGuard(); start(); see(feed); see(story); see(story)
        assertNull("story", see(viewer))
    }

    @Test
    fun `coming from another app does not open the feed's reels for long`() {
        start(App.OTHER)
        see(feed)
        see(feed, after = 3_000)
        assertEquals(Move.BACK, see(viewer))
    }

    @Test
    fun `yesterday's feed does not decide about a reel opened today`() {
        start()
        see(feed)
        guard.onForeground(App.LAUNCHER, now)
        guard.onForeground(App.HERE, now + 1_000)
        assertNull(see(viewer))
    }

    @Test
    fun `a new window of Instagram does not make it forget the feed`() {
        start()
        see(feed)
        guard.onForeground(App.HERE, now + 100)
        assertEquals(Move.BACK, see(viewer))
    }

    @Test
    fun `a sent reel is known by its reply bar`() {
        start()
        see(feed)
        assertNull(see(viewer + ("clips_sent_by" to small())))
    }

    @Test
    fun `leaving a sent reel and coming back`() {
        start()
        see(chat)
        see(viewer)
        guard.onForeground(App.LAUNCHER, now)
        guard.onForeground(App.HERE, now + 60_000)
        now += 60_000
        assertNull(see(viewer))
        assertEquals(Move.BACK, swipe(viewer, 1_300))
    }

    @Test
    fun `a small preview is not the player`() {
        start()
        assertNull(see(feed + ("clips_viewer_view_pager" to Element(Box(0, 600, 1080, 1500)))))
    }

    @Test
    fun `the player of the Reels tab stays alive behind other screens`() {
        val behind = "clips_viewer_view_pager" to full()
        start()
        see(feed)
        assertEquals(Move(tab = "feed_tab"), see(reels))
        assertFalse(guard.stillThere(onTab("feed_tab") + behind))
        assertNull("the feed is not loaded yet", see(onTab("feed_tab") + behind, after = 100))
        assertNull(see(feed + behind))
        assertNull(see(ui(behind), after = 100))
        assertNull("a screen without any known name", see(ui(behind)))
        assertNull(see(feed + behind))
        assertEquals("a second player is a real one", Move.BACK, see(viewer + behind))
        assertNull(see(feed + behind))
        assertNull(see(chat + behind))
        assertNull(see(viewer + behind))
        assertEquals(Move.BACK, swipe(viewer + behind, 1_300))
    }

    @Test
    fun `the player behind is noticed even when the guard starts late`() {
        val behind = "clips_viewer_view_pager" to full()
        start()
        assertNull(see(feed + behind))
        assertNull(see(chat + behind))
        assertNull(see(ui(behind)))
        assertNull("it went away", see(feed))
        assertEquals(Move.BACK, see(viewer))
    }

    @Test
    fun `a reel from the feed is closed even with the bottom bar on screen`() {
        start()
        see(feed)
        assertEquals(Move.BACK, see(onTab("feed_tab") + ("clips_viewer_view_pager" to full())))
    }

    // ------------------------------------------------------------------ feed

    @Test
    fun `the feed goes back to the top after a few posts`() {
        start()
        see(feed)
        assertNull(scroll(feed, 2_000))
        assertNull(scroll(feed, 2_000))
        assertEquals(Move(tab = "feed_tab", once = true), scroll(feed, 1_500))
        assertNull("the way up", scroll(feed, -3_000))
        assertNull(scroll(feed, 1_000))
    }

    @Test
    fun `scrolling up and down near the top does not add up`() {
        start()
        repeat(6) {
            assertNull(scroll(feed, 1_500))
            assertNull(scroll(feed, -1_500))
        }
    }

    @Test
    fun `the first item on screen means the top`() {
        start()
        scroll(feed, 4_000, from = 3)
        assertNull(scroll(feed, 10, from = 0))
        assertNull(scroll(feed, 4_000, from = 3))
    }

    @Test
    fun `old Androids tell only the items`() {
        start()
        assertNull(scroll(feed, null, from = 1))
        assertEquals(Move(tab = "feed_tab", once = true), scroll(feed, null, from = 5))
    }

    @Test
    fun `other lists are left alone`() {
        start()
        see(feed)
        val comments = feed + ("bottom_sheet_container" to full())
        for (screen in listOf(chat, profile, story, comments, onTab("direct_tab"), onTab("profile_tab"), ui())) {
            repeat(5) { assertNull(scroll(screen, 2_000)) }
        }
        repeat(9) { assertNull("the row of stories", scroll(feed, 0, dx = 900)) }
        repeat(9) { assertNull("a small list", scroll(feed, 900, box = Box(0, 0, 1080, 700))) }
    }

    // ------------------------------------------------------------------ Explore

    @Test
    fun `Explore goes back to the top, searching does not`() {
        start()
        scroll(explore, 3_000)
        assertEquals(Move(tab = "search_tab", once = true), scroll(explore, 3_000))
        val searching = explore + ("action_bar_search_edit_text" to small().copy(focused = true))
        repeat(5) { assertNull(scroll(searching, 3_000)) }
        repeat(5) { assertNull(scroll(explore + ("action_bar_button_back" to small()), 3_000)) }
    }

    @Test
    fun `posts opened from Explore do not go on forever`() {
        start()
        see(explore)
        assertNull(scroll(post, 3_000))
        assertEquals(Move(once = true), scroll(post, 3_000))
        guard = InstagramGuard(); start(); see(onTab("profile_tab"))
        repeat(5) { assertNull("a friend's posts", scroll(post, 3_000)) }
    }

    // ------------------------------------------------------------------ switches

    @Test
    fun `every part can be switched off`() {
        guard = InstagramGuard(InstagramGuard.Rules(reels = false, feed = false, explore = false))
        start()
        assertNull(see(reels))
        see(feed)
        assertNull(see(viewer))
        assertNull(swipe(viewer, 3_000))
        repeat(5) { assertNull(scroll(feed, 3_000)) }
        repeat(5) { assertNull(scroll(explore, 3_000)) }
    }
}
