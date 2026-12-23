package cz.antiscrol.shorts.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenReaderTest {
    private val window = Box(0, 0, 1080, 2400)

    /** Builds a flat node list; each call returns the index to use as a parent. */
    private class Tree {
        val nodes = mutableListOf<UiNode>()
        fun add(parent: Int, box: Box, id: String? = null, label: String? = null, visible: Boolean = true, scrollable: Boolean = false): Int {
            nodes += UiNode(id, label, box, visible, scrollable, parent)
            return nodes.lastIndex
        }
    }

    private fun read(obstacles: List<Box> = emptyList(), build: Tree.() -> Unit): Screen =
        ScreenReader.read(Tree().apply(build).nodes, window, obstacles)

    private fun Tree.root() = add(-1, window)
    private fun Tree.list(root: Int) = add(root, Box(0, 300, 1080, 2200), id = "results", scrollable = true)
    private fun Tree.bottomBar(root: Int): Int {
        val bar = add(root, Box(0, 2200, 1080, 2340), id = "pivot_bar", scrollable = true)
        for ((i, name) in listOf("Domů", "Shorts", "Vytvořit", "Odběry", "Vy").withIndex()) {
            val item = add(bar, Box(i * 216, 2200, i * 216 + 216, 2340), label = name)
            add(item, Box(i * 216 + 60, 2290, i * 216 + 150, 2330), label = name)
        }
        return bar
    }

    /** Header plus a 2×2 grid of cards starting at [top]; ends at top + 1500. */
    private fun Tree.shelf(list: Int, top: Int, suffix: String = "– přehrát Short") {
        add(list, Box(40, top, 300, top + 60), label = "Shorts")
        for (row in 0..1) for (col in 0..1) {
            val y = top + 80 + row * 710
            add(list, Box(30 + col * 520, y, 530 + col * 520, y + 700), label = "Kočka $row$col, 2 mil. zhlédnutí $suffix")
        }
    }

    // --- player

    @Test fun `full-screen player is found by any of its ids`() {
        for (id in listOf("reel_recycler", "reel_player_page_container", "reel_watch_fragment_root", "reel_watch_player")) {
            assertTrue(id, read { add(root(), Box(0, 0, 1080, 2200), id = id) }.playerVisible)
        }
    }

    @Test fun `invisible, small or unrelated reel views are not the player`() {
        assertFalse(read { add(root(), window, id = "reel_recycler", visible = false) }.playerVisible)
        assertFalse(read { add(root(), Box(0, 300, 1080, 1000), id = "reel_recycler") }.playerVisible)
        assertFalse(read { add(root(), window, id = "reel_time_bar") }.playerVisible)
        assertFalse(read { add(root(), Box(0, 0, 1080, 700), id = "watch_player") }.playerVisible)
    }

    // --- bottom tab

    @Test fun `the whole Shorts tab is found, not just its label`() {
        assertEquals(Box(216, 2200, 432, 2340), read { bottomBar(root()) }.tab)
    }

    @Test fun `tab is found when the bar has lost its id`() {
        assertEquals(Box(216, 2200, 432, 2340), read { add(root(), Box(216, 2200, 432, 2340), label = "Shorts") }.tab)
    }

    @Test fun `shelf header scrolled to the bottom is not the tab`() {
        assertNull(read { val r = root(); val l = list(r); add(l, Box(40, 2130, 300, 2190), label = "Shorts") }.tab)
    }

    // --- shelves

    @Test fun `shelf is covered as one full-width tile with its header`() {
        val screen = read { val r = root(); val l = list(r); shelf(l, 500); bottomBar(r) }
        assertEquals(listOf(Box(0, 500, 1080, 1990)), screen.shelves)
        assertFalse(screen.playerVisible)
    }

    @Test fun `shelf cards are recognised in several languages`() {
        for (suffix in listOf("- play Short", "– reproduzir Short", "– přehrát Short", "- přehrát video Shorts", "– Short abspielen")) {
            assertEquals(suffix, 1, read { val l = list(root()); shelf(l, 500, suffix) }.shelves.size)
        }
    }

    @Test fun `horizontal shelf nested in its own scroller is covered`() {
        val shelves = read {
            val l = list(root())
            add(l, Box(40, 600, 300, 660), label = "Shorts")
            val row = add(l, Box(0, 680, 1080, 1300), scrollable = true)
            for (i in 0..2) add(row, Box(30 + i * 420, 680, 430 + i * 420, 1300), label = "Pes $i - play Short")
        }.shelves
        assertEquals(listOf(Box(0, 600, 1080, 1300)), shelves)
    }

    @Test fun `two shelves with a video between them stay two tiles`() {
        val shelves = read {
            val l = list(root())
            add(l, Box(30, 310, 530, 800), label = "A - play Short")
            add(l, Box(550, 310, 1050, 800), label = "B - play Short")
            add(l, Box(0, 820, 1080, 1500), label = "Dlouhé video - 12 minut - Kanál - přehrát video")
            add(l, Box(30, 1520, 530, 2200), label = "C - play Short")
            add(l, Box(550, 1520, 1050, 2200), label = "D - play Short")
        }.shelves
        assertEquals(listOf(Box(0, 310, 1080, 800), Box(0, 1520, 1080, 2200)), shelves)
    }

    @Test fun `regular videos that only talk about Shorts are left alone`() {
        val screen = read {
            val r = root(); val l = list(r)
            add(l, Box(0, 300, 1080, 1000), label = "Jak natočit Shorts - 8 minut - Kanál - 1 tis. zhlédnutí - přehrát video")
            add(l, Box(0, 1000, 1080, 1700), label = "#shorts trik - 1 minuta - Kanál - play video")
            add(l, Box(40, 1720, 1000, 1880), label = "Tipy pro tvůrce – YouTube Shorts")
            add(l, Box(40, 1900, 1000, 2000), label = "Shorts")
        }
        assertEquals(emptyList<Box>(), screen.shelves)
    }

    @Test fun `Shorts filter chip above the feed stays usable`() {
        val shelves = read {
            val r = root()
            val chips = add(r, Box(0, 300, 1080, 420), scrollable = true)
            add(chips, Box(200, 320, 380, 400), label = "Shorts")
            val l = add(r, Box(0, 420, 1080, 2200), scrollable = true)
            add(l, Box(30, 440, 530, 1140), label = "A - play Short")
            add(l, Box(550, 440, 1050, 1140), label = "B - play Short")
        }.shelves
        assertEquals(listOf(Box(0, 440, 1080, 1140)), shelves)
    }

    @Test fun `cover never reaches outside its list or over the bottom bar`() {
        val shelves = read { val r = root(); val l = add(r, Box(0, 300, 1080, 2400), scrollable = true); shelf(l, 1500); bottomBar(r) }.shelves
        assertEquals(listOf(Box(0, 1500, 1080, 2200)), shelves)
    }

    @Test fun `invisible cards are ignored`() {
        assertEquals(emptyList<Box>(), read { val l = list(root()); add(l, Box(30, 500, 530, 1200), label = "A - play Short", visible = false) }.shelves)
    }

    // --- things on top of the feed

    @Test fun `mini player is not covered`() {
        val shelves = read {
            val r = root(); val l = list(r); shelf(l, 600)
            add(r, Box(0, 2000, 1080, 2200), id = "watch_player")
            add(r, Box(0, 1900, 1080, 2100), id = "watch_player", visible = false)
        }.shelves
        assertEquals(listOf(Box(0, 600, 1080, 2000)), shelves)
    }

    @Test fun `expanded video hides the feed underneath but not the shelf below the video`() {
        fun Tree.watch(): Int {
            val r = root(); val l = list(r); shelf(l, 500)
            add(r, Box(0, 80, 1080, 690), id = "watch_player")
            return r
        }
        assertEquals(emptyList<Box>(), read { watch() }.shelves)
        val below = read {
            val w = add(watch(), Box(0, 690, 1080, 2400), id = "watch_list", scrollable = true)
            add(w, Box(30, 900, 530, 1600), label = "A - play Short")
            add(w, Box(550, 900, 1050, 1600), label = "B - play Short")
        }.shelves
        assertEquals(listOf(Box(0, 900, 1080, 1600)), below)
    }

    @Test fun `comments panel is not covered`() {
        val shelves = read {
            val r = root()
            add(r, Box(0, 80, 1080, 690), id = "watch_player")
            val w = add(r, Box(0, 690, 1080, 2400), id = "watch_list", scrollable = true)
            add(w, Box(30, 900, 530, 1600), label = "A - play Short")
            add(r, Box(0, 690, 1080, 2400), id = "engagement_panel_content")
        }.shelves
        assertEquals(emptyList<Box>(), shelves)
    }

    @Test fun `a window over the feed hides only the covers it touches`() {
        val screen = read(obstacles = listOf(Box(0, 1500, 1080, 2400))) { val r = root(); val l = list(r); shelf(l, 500); bottomBar(r) }
        assertEquals(emptyList<Box>(), screen.shelves)
        assertNull(screen.tab)
        val statusBar = read(obstacles = listOf(Box(0, 0, 1080, 80))) { val r = root(); val l = list(r); shelf(l, 500); bottomBar(r) }
        assertEquals(1, statusBar.shelves.size)
        assertNotNull(statusBar.tab)
    }

    @Test fun `tiny floating windows do not switch the covers off`() {
        val edgeHandle = Box(1040, 700, 1080, 1100)
        assertEquals(1, read(obstacles = listOf(edgeHandle)) { val r = root(); val l = list(r); shelf(l, 500) }.shelves.size)
    }

    @Test fun `feed is the area covers may move in`() {
        assertEquals(Box(0, 300, 1080, 2200), read { val r = root(); val l = list(r); shelf(l, 500); bottomBar(r) }.feed)
    }

    @Test fun `nothing is covered while the Shorts player fills the screen`() {
        val screen = read { val r = root(); val l = list(r); shelf(l, 500); add(r, Box(0, 0, 1080, 2200), id = "reel_recycler") }
        assertTrue(screen.playerVisible)
        assertEquals(emptyList<Box>(), screen.shelves)
    }

    @Test fun `empty or broken trees are harmless`() {
        assertEquals(emptyList<Box>(), ScreenReader.read(emptyList(), window).shelves)
        val cycle = listOf(UiNode(null, "A - play Short", Box(0, 300, 500, 1000), parent = 1), UiNode(null, null, window, parent = 0))
        ScreenReader.read(cycle, window)
        assertEquals(emptyList<Box>(), ScreenReader.read(listOf(UiNode("reel_recycler", null, Box(0, 0, 0, 0))), Box(0, 0, 0, 0)).shelves)
    }
}
