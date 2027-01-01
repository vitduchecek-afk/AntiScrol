package cz.antiscrol.shorts.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** YouTube only for what the user searched for. */
class OnlySearchTest {
    private val guard = YouTubeGuard(Shorts.NONE, Feed.FREE, onlySearch = true)
    private var now = 0L

    private val bar = tabs(0, "Domů", "Shorts", "Vytvořit", "Odběry", "Vy")
    private val home = FakeUi(listOf("youtube_logo" to small()), tabs = bar)
    private val subscriptions = FakeUi(tabs = tabs(3, "Domů", "Shorts", "Vytvořit", "Odběry", "Vy"))
    private val results = FakeUi(tabs = bar, hasBackArrow = true)
    private val video = ui("watch_player" to Element(Box(0, 60, 1080, 667)))
    private val miniature = "watch_player" to Element(Box(0, 2000, 300, 2150))
    private val list = Box(0, 700, 1080, 2274)

    private fun start(from: App = App.LAUNCHER) {
        guard.onForeground(from, now)
        guard.onForeground(App.HERE, now)
    }

    private fun see(ui: Ui, after: Long = 2_000): Move? {
        now += after
        return guard.look(ui, now)
    }

    private fun scroll(ui: Ui, dy: Int, from: Int = -1, id: String? = null): Move? {
        now += 100
        return guard.onScroll(Scroll(id, null, list, 0, dy, from, -1), ui, now)
    }

    private fun tap(label: String) = guard.onTap(label, now)

    @Test
    fun `pages with offered videos do not scroll`() {
        start()
        for (page in listOf(home, subscriptions)) {
            assertNull(see(page))
            assertEquals(Move(up = true), scroll(page, 400))
            guard.atTop()
            assertNull("a hand resting on it", scroll(page, 50))
        }
    }

    @Test
    fun `results end after about ten videos`() {
        start(); see(home); see(results)
        // 840 pixels are one video on this screen, and more than two of them are seen without scrolling.
        repeat(7) { assertNull("video $it", scroll(results, 840)) }
        val end = (8..12).first { scroll(results, 840) == Move(up = true) }
        assertTrue("$end", end in 8..10)
        guard.atTop()
        repeat(7) { assertNull("once more from the top", scroll(results, 840)) }
    }

    @Test
    fun `results are still results when their bar hides`() {
        val scrolled = FakeUi(tabs = bar)
        start(); see(home); see(results)
        assertNull(scroll(results, 800))
        assertNull(see(scrolled))
        repeat(3) { assertNull(scroll(scrolled, 800)) }
        assertNull("the chosen one plays", see(video))
        assertNull(see(scrolled))
        assertNull(scroll(scrolled, 800))
        assertNull(see(home))
        assertEquals("home again", Move(up = true), scroll(home, 400))
    }

    @Test
    fun `a video found by searching plays and nothing under it scrolls`() {
        start(); see(home); see(results)
        tap("Jak uvařit knedlíky - 12 minut - Kanál - přehrát video")
        assertNull(see(video))
        assertFalse(guard.stillThere(video))
        assertEquals(Move(up = true), scroll(video, 400))
        assertNull("the chat moves by itself", scroll(video, 900, id = "live_chat_list"))
        assertNull(see(video, 600_000))
    }

    @Test
    fun `an offered video is closed`() {
        start(); see(home)
        assertEquals(Move.BACK, see(video))
        assertTrue(guard.stillThere(video))
        assertFalse(guard.stillThere(home))
        assertNull(see(home + miniature))
        assertEquals("made large again", Move.BACK, see(video))
    }

    @Test
    fun `its small player is closed, too`() {
        start(); see(home); see(video)
        val close = "modern_miniplayer_close" to small()
        assertEquals(Move(tab = "modern_miniplayer_close", once = true), see(home + miniature + close))
        assertNull("once", see(home + miniature + close))
    }

    @Test
    fun `a video offered under the playing one is closed`() {
        start(); see(home); see(results); see(video); see(video)
        tap("Další video - 5 minut - Kanál - play video")
        assertEquals(Move.BACK, see(video, 200))
        assertTrue(guard.stillThere(video))
    }

    @Test
    fun `the tap may be announced only after the video has opened`() {
        start(); see(home); see(results); see(video)
        now += 50
        tap("Nalezené video - 12 minut - Kanál - přehrát video")
        assertNull("it is the found one", see(video, 50))
        see(home + miniature)
        assertNull("perhaps the small one", see(video))
        now += 50
        tap("Něco jiného - 3 minuty - přehrát video")
        assertEquals("but it was not", Move.BACK, see(video, 50))
    }

    @Test
    fun `other taps on the playing video do nothing`() {
        start(); see(results); see(video)
        for (label in listOf("To se mi líbí", "Přehrát", "Celá obrazovka", "Pozastavit video")) tap(label)
        assertNull(see(video, 200))
    }

    @Test
    fun `the found video may be made small and large again`() {
        start(); see(home); see(results); see(video)
        assertNull(see(home + miniature + ("modern_miniplayer_close" to small())))
        assertNull(see(video))
        see(home + miniature)
        tap("Něco jiného - 3 minuty - přehrát video")
        assertEquals("but another one may not", Move.BACK, see(video, 300))
    }

    @Test
    fun `a small player from before the guard started is left alone`() {
        start(); see(home + miniature)
        assertNull(see(video))
    }

    @Test
    fun `a video from a link plays`() {
        start(App.OTHER)
        assertNull(see(home, 300))
        assertNull(see(video, 1_000))
        assertNull(see(video, 60_000))
        start(App.LAUNCHER)
        assertNull("coming back to it", see(video))
    }

    @Test
    fun `but not one tapped after coming from another app`() {
        start(App.OTHER); see(home, 300)
        tap("Něco jiného - 3 minuty - přehrát video")
        assertEquals(Move.BACK, see(video, 300))
    }

    @Test
    fun `turning the phone does not close a found video`() {
        start(); see(home); see(results); see(video)
        assertNull(see(ui(), 200))
        assertNull(see(FakeUi(listOf("watch_player" to Element(Box(0, 0, 2400, 1080))), Box(0, 0, 2400, 1080)), 500))
    }

    @Test
    fun `Shorts are closed even when they were let play before`() {
        val free = YouTubeGuard(Shorts.FREE, Feed.FREE, onlySearch = true)
        free.onForeground(App.LAUNCHER, 0)
        free.onForeground(App.HERE, 10)
        free.look(home, 2_000)
        assertEquals(Move.BACK, free.look(ui("reel_recycler" to full()), 5_000))
    }

    @Test
    fun `without the choice nothing of this happens`() {
        val plain = YouTubeGuard()
        plain.onForeground(App.LAUNCHER, 0)
        plain.onForeground(App.HERE, 10)
        assertNull(plain.look(home, 2_000))
        assertNull(plain.look(video, 4_000))
        assertNull(plain.onScroll(Scroll(null, null, list, 0, 9_000, -1, -1), video, 5_000))
    }
}
