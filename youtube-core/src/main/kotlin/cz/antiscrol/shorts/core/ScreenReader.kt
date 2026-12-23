package cz.antiscrol.shorts.core

/** What the guard needs to know about the YouTube window. */
data class Screen(
    /** The Shorts player fills the window. */
    val playerVisible: Boolean,
    /** The Shorts button in the bottom bar, when it should be covered. */
    val tab: Box?,
    /** Areas with previews of Shorts, one per shelf. */
    val shelves: List<Box>,
    /** The part of the window the shelves scroll in. */
    val feed: Box,
)

/**
 * Finds Shorts in a snapshot of YouTube's window.
 *
 * The player has stable resource names. Shelves and the bottom button have none, only the
 * descriptions made for screen readers ("<title> - play Short"). The word "Short" stays the
 * same in translations, so the match does not depend on the language.
 */
object ScreenReader {
    /** Exist only in the Shorts player. ("reel_time_bar" does not: regular videos have it too.) */
    val PLAYER_IDS = listOf("reel_recycler", "reel_player_page_container", "reel_watch_fragment_root", "reel_watch_player")

    private const val BOTTOM_BAR = "pivot_bar"
    private const val VIDEO_PLAYER = "watch_player"
    private const val BELOW_VIDEO = "watch_list"
    private const val PANEL = "engagement_panel"

    /** "Title – play Short": the last part names the action. */
    private val CARD = Regex("""[-–—]\s*[^-–—]{0,40}\bshorts?\b[^-–—]{0,20}$""", RegexOption.IGNORE_CASE)

    /** The same with a word for playing in it; trusted even for a sliver of a card. */
    private val PLAY_CARD = Regex(
        """[-–—]\s*[^-–—]*(play|přehr|prehr|spust|pust|reprod|abspielen|lire|odtw)[^-–—]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val TAB = Regex("""^shorts\b.{0,30}$""", RegexOption.IGNORE_CASE)

    fun read(nodes: List<UiNode>, window: Box, obstacles: List<Box> = emptyList()): Screen {
        if (window.isEmpty) return Screen(false, null, emptyList(), window)
        val tree = Tree(nodes, window)
        val covering = obstacles.filter { it.area >= window.area * MIN_OBSTACLE }
        fun isFree(box: Box) = covering.none { it.intersects(box) }
        val bottomBar = tree.largest { it.id == BOTTOM_BAR }
        val tab = tree.tab(bottomBar)?.takeIf(::isFree)
        val player = nodes.any { it.visible && it.id in PLAYER_IDS && isFullScreen(it.box, window) }
        if (player) return Screen(true, tab, emptyList(), window)
        val (shelves, feed) = tree.shelves(bottomBar)
        return Screen(false, tab, shelves.filter(::isFree), feed)
    }

    /** Measured against YouTube's own window, so that it also holds in split screen. */
    fun isFullScreen(box: Box, window: Box): Boolean =
        !window.isEmpty && box.height >= window.height * 0.7 && box.width >= window.width * 0.7

    private class Tree(private val nodes: List<UiNode>, private val window: Box) {

        fun largest(match: (UiNode) -> Boolean): Box? =
            nodes.filter { it.visible && !it.box.isEmpty && match(it) }.maxByOrNull { it.box.area }?.box

        /** Parents of [node], nearest first. Bounded, so that a broken tree cannot loop. */
        private fun ancestors(node: UiNode): Sequence<UiNode> =
            generateSequence(nodes.getOrNull(node.parent)) { nodes.getOrNull(it.parent) }.take(MAX_DEPTH)

        fun tab(bottomBar: Box?): Box? {
            val inBar = largest { n -> isTabLabel(n) && ancestors(n).any { it.id == BOTTOM_BAR } }
            if (inBar != null || bottomBar != null) return inBar
            // The bar without its name: a small "Shorts" at the very bottom, outside any list.
            return largest { n ->
                isTabLabel(n) && n.box.top >= window.bottom - window.height * 0.15 &&
                    n.box.width < window.width * 0.4 && ancestors(n).none { it.scrollable }
            }
        }

        private fun isTabLabel(node: UiNode) = node.label?.let { TAB.matches(it.trim()) } == true

        /** The shelves and the area they scroll in. */
        fun shelves(bottomBar: Box?): Pair<List<Box>, Box> {
            val video = largest { it.id == VIDEO_PLAYER }
            val expanded = video != null && video.width >= window.width * 0.9 &&
                video.top < window.top + window.height * 0.3
            val panels = nodes.filter { it.visible && !it.box.isEmpty && it.id?.contains(PANEL) == true }.map { it.box }

            // Visible region for covers: above the bottom bar, below an expanded video, above a mini player.
            var area = window
            if (bottomBar != null) area = area.copy(bottom = minOf(area.bottom, bottomBar.top))
            if (video != null) {
                area = if (expanded) area.copy(top = maxOf(area.top, video.bottom)) else area.copy(bottom = minOf(area.bottom, video.top))
            }

            val cards = nodes.filter { n ->
                n.visible && isCard(n) && (!expanded || ancestors(n).any { it.id == BELOW_VIDEO })
            }
            // The outermost list: a shelf that scrolls sideways is itself only an item of it.
            cards.firstOrNull()?.let { card -> ancestors(card).lastOrNull { it.scrollable } }?.let { area = area.clip(it.box) }
            val rows = cards
                .map { card -> card to ancestors(card).filter { it.scrollable }.fold(card.box) { box, list -> box.clip(list.box) } }
                .filter { !it.second.isEmpty }
                .sortedBy { it.second.top }

            val groups = mutableListOf<Group>()
            for ((card, box) in rows) {
                val last = groups.lastOrNull()
                if (last != null && box.top - last.box.bottom <= window.height * ROW_GAP) {
                    last.box = last.box.union(box)
                } else {
                    groups += Group(card, box)
                }
            }
            val shelves = groups.map { group ->
                val withHeader = header(group)?.union(group.box) ?: group.box
                val wide = withHeader.width >= window.width * 0.6
                (if (wide) withHeader.copy(left = window.left, right = window.right) else withHeader).clip(area)
            }.filter { box ->
                !box.isEmpty && box.height >= window.height * MIN_HEIGHT && panels.none { it.intersects(box) }
            }
            return shelves to area
        }

        private fun isCard(node: UiNode): Boolean {
            val label = node.label?.trim() ?: return false
            if (!CARD.containsMatchIn(label)) return false
            // Without a word for playing it may be just the title of a regular video, a few lines tall.
            return PLAY_CARD.containsMatchIn(label) || node.box.height >= window.height * 0.12
        }

        /** The word "Shorts" right above the shelf, in the same list (a filter chip is in another one). */
        private fun header(group: Group): Box? {
            val lists = ancestors(group.first).filter { it.scrollable }.toList()
            return nodes.filter { n ->
                n.visible && !n.box.isEmpty && isTabLabel(n) &&
                    n.box.top < group.box.top &&
                    group.box.top - n.box.bottom <= window.height * HEADER_GAP &&
                    ancestors(n).firstOrNull { it.scrollable }.let { list -> list != null && lists.any { it === list } }
            }.maxByOrNull { it.box.top }?.box
        }

        private class Group(val first: UiNode, var box: Box)
    }

    private const val MAX_DEPTH = 60
    private const val ROW_GAP = 0.04
    private const val HEADER_GAP = 0.05
    private const val MIN_HEIGHT = 0.02

    /** Smaller windows (edge handles, chat bubbles) do not count as covering YouTube. */
    private const val MIN_OBSTACLE = 0.03
}
