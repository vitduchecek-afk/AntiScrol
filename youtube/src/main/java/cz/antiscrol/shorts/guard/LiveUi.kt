package cz.antiscrol.shorts.guard

import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.os.Build
import kotlin.math.abs
import cz.antiscrol.shorts.core.Box
import cz.antiscrol.shorts.core.Element
import cz.antiscrol.shorts.core.Scroll
import cz.antiscrol.shorts.core.Ui

/** One look at the window of a guarded app. Every name is asked for at most once. */
class LiveUi private constructor(
    private val app: String,
    private val root: AccessibilityNodeInfo,
    override val window: Box,
    /** All windows of the app, dialogs too: their titles and contents. */
    private val all: List<Pair<String, AccessibilityNodeInfo>>,
) : Ui {
    private val nodes = HashMap<String, List<AccessibilityNodeInfo>>()

    private fun nodes(id: String) = nodes.getOrPut(id) {
        root.findAccessibilityNodeInfosByViewId("$app:id/$id").orEmpty()
            .filter { it.isVisibleToUser && it.box().isCentredIn(window) }
    }

    override fun find(id: String): List<Element> =
        nodes(id).map { Element(it.box(), selected = it.isSelectedInside(), focused = it.isFocused) }

    override fun labelled(label: String): List<Element> =
        root.findAccessibilityNodeInfosByText(label).orEmpty()
            .filter { it.label() == label && it.isVisibleToUser && it.box().isCentredIn(window) }
            .map { Element(it.box(), label = label) }

    // Not by findAccessibilityNodeInfosByText: pages written in Compose, such as "App info", do not answer it.
    override fun isAbout(name: String): Boolean = all.any { (title, root) -> name in title || root.isAbout(name) }

    private fun AccessibilityNodeInfo.isAbout(name: String): Boolean {
        val queue = ArrayDeque(listOf(this))
        var visited = 0
        while (queue.isNotEmpty() && visited++ < MAX_PARTS) {
            val node = queue.removeFirst()
            // A row of a list can be tapped, a heading cannot.
            if (!node.isVisibleToUser || node.isClickable || node.isEditable) continue
            if (node.text?.contains(name) == true || node.contentDescription?.contains(name) == true) return true
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue += it }
        }
        return false
    }

    // ------------------------------------------------------------------ bars around the content

    private class Part(val node: AccessibilityNodeInfo, val box: Box, val parent: Part?) {
        val children = mutableListOf<Part>()
    }

    /** The screen without its lists and web pages: what is left are the bars and their buttons. */
    private val frame: List<Part> by lazy {
        val parts = mutableListOf(Part(root, window, null))
        var next = 0
        while (next < parts.size && parts.size < MAX_PARTS) {
            val part = parts[next++]
            if (part.node.className?.endsWith("WebView") == true) continue
            if (part.node.isScrollable && part.box.height > window.height / 2) continue
            for (i in 0 until part.node.childCount) {
                val node = part.node.getChild(i) ?: continue
                if (!node.isVisibleToUser) continue
                parts += Part(node, node.box(), part).also { part.children += it }
            }
        }
        parts
    }

    private val tabParts: List<Part> by lazy {
        val bars = frame.filter { it.node.isSelected }.mapNotNull(::barAround)
        bars.firstOrNull { it.first().box.top > window.top + window.height * 0.8 }
            // Tabs on top are often only sections of one page. The real ones count themselves: "tab 1 of 6".
            ?: bars.firstOrNull { bar -> bar.all { COUNTED.containsMatchIn(it.node.label()) } }
            ?: emptyList()
    }

    private fun barAround(selected: Part): List<Part>? {
        var part = selected
        repeat(4) {
            val parent = part.parent ?: return null
            val row = parent.children.filter { !it.box.isEmpty && abs(it.box.top - part.box.top) < window.height / 20 }
            if (row.size >= 3 && row.all { it.box.width < window.width / 2 }) return row.sortedBy { it.box.left }
            part = parent
        }
        return null
    }

    override val tabs: List<Element> by lazy {
        tabParts.map { Element(it.box, selected = it.node.isSelectedInside(), label = it.node.label()) }
    }

    fun pressFirstTab(): Boolean = tabParts.firstOrNull()?.node?.let(::press) == true

    override val hasBackArrow: Boolean by lazy {
        frame.any {
            it.box.bottom < window.top + window.height * 0.2 && it.box.left < window.left + window.width / 4 &&
                it.node.label() in BACK_ARROWS
        }
    }

    override val address: String? by lazy {
        val names = Guarded.BROWSERS[app].orEmpty()
        val bar = names.firstNotNullOfOrNull { nodes(it).firstOrNull() }
            ?: frame.firstOrNull { it.node.viewIdResourceName?.substringAfter(":id/") in names }?.node
        bar?.takeUnless { it.isFocused }?.let { it.text ?: it.contentDescription }?.toString()?.trim()
            ?.takeIf { '.' in it && ' ' !in it }
    }

    /** The largest list on screen, for apps that do not say which one was scrolled. */
    fun mainList(): AccessibilityNodeInfo? =
        frame.filter { it.node.isScrollable && it.box.height > window.height / 2 }.maxByOrNull { it.box.area }?.node

    /** The web page in a browser. */
    class Page(val node: AccessibilityNodeInfo) {
        /** The first thing in the document that has been scrolled away upwards. */
        fun firstAbove(): AccessibilityNodeInfo? {
            val top = node.box().top
            val queue = ArrayDeque(listOf(node))
            var visited = 0
            while (queue.isNotEmpty() && visited++ < MAX_PARTS) {
                val next = queue.removeFirst()
                if (next.childCount == 0 && !next.isVisibleToUser && next.realTop() < top) return next
                for (i in next.childCount - 1 downTo 0) next.getChild(i)?.let { queue.addFirst(it) }
            }
            return null
        }

        /** Chrome cuts the box to the screen and gives the real one separately. */
        private fun AccessibilityNodeInfo.realTop() = extras.getInt("AccessibilityNodeInfo.unclippedTop", box().top)
    }

    fun webPage(): Page? = (frame.firstOrNull { it.node.className?.endsWith("WebView") == true }?.node ?: mainList())?.let(::Page)

    private fun AccessibilityNodeInfo.label() = (contentDescription ?: text)?.toString().orEmpty()

    /** Some tabs mark themselves as selected, others only the icon in them. */
    private fun AccessibilityNodeInfo.isSelectedInside() =
        isSelected || (0 until minOf(childCount, 3)).any { getChild(it)?.isSelected == true }

    /** Taps the element, or the closest thing around it that can be tapped. */
    fun press(id: String): Boolean {
        return press(nodes(id).firstOrNull() ?: return false)
    }

    private fun press(node: AccessibilityNodeInfo): Boolean {
        return generateSequence(node) { it.parent }.take(3)
            .firstOrNull { it.isClickable }
            ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    /** Names of what is on screen, for the troubleshooting log. */
    fun names(): List<String> {
        val names = LinkedHashSet<String>()
        val queue = ArrayDeque(listOf(root))
        var visited = 0
        while (queue.isNotEmpty() && visited++ < 600 && names.size < 90) {
            val node = queue.removeFirst()
            if (!node.isVisibleToUser) continue
            node.viewIdResourceName?.let { names += it.substringAfter(":id/") + if (node.isSelected) "*" else "" }
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue += it }
        }
        return names.toList()
    }

    companion object {
        private const val MAX_PARTS = 400
        private val COUNTED = Regex("\\d+\\D+\\d+\\D*$")
        private val BACK_ARROWS = setOf("Back", "Go back", "Navigate up", "Zpět", "Přejít zpět", "Přejít nahoru", "Přejít výš")

        private class Own(val layer: Int, val box: Box, val root: AccessibilityNodeInfo, val title: String)

        /** The app's main window, or null when the system does not list it. */
        fun of(app: String, windows: List<AccessibilityWindowInfo>): LiveUi? {
            val own = windows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }
                .mapNotNull { window ->
                    window.root?.takeIf { it.packageName?.toString() == app }?.let { Own(window.layer, window.box(), it, window.title?.toString().orEmpty()) }
                }
            // Dialogs are smaller windows on top. Of two screens changing places the upper one is the new one.
            val largest = own.maxOfOrNull { it.box.area } ?: return null
            val main = own.filter { it.box.area >= largest * 0.9 }.maxBy { it.layer }
            return LiveUi(app, main.root, main.box, own.map { it.title to it.root })
        }

        private fun told(event: AccessibilityEvent) =
            Build.VERSION.SDK_INT >= 28 && !(event.scrollDeltaX == -1 && event.scrollDeltaY == -1)

        /** Browsers report twice: the page where it is, the window around it only how far it moved. */
        fun pageAt(event: AccessibilityEvent): Int? = if (!told(event) && event.scrollY >= 0) event.scrollY else null

        /** @param window used when the app does not say what has been scrolled */
        fun scroll(event: AccessibilityEvent, source: AccessibilityNodeInfo?, window: Box, inBrowser: Boolean): Scroll {
            val told = told(event)
            return Scroll(
                id = source?.name(),
                parentId = source?.parent?.name(),
                box = source?.box() ?: window,
                dx = if (told) event.scrollDeltaX else null,
                dy = if (told) event.scrollDeltaY else null,
                from = event.fromIndex,
                to = event.toIndex,
                y = if (inBrowser) pageAt(event) else null,
            )
        }

        private fun AccessibilityNodeInfo.name() = viewIdResourceName?.substringAfter(":id/")
        private fun AccessibilityNodeInfo.box() = Rect().also(::getBoundsInScreen).toBox()
        private fun AccessibilityWindowInfo.box() = Rect().also(::getBoundsInScreen).toBox()
        private fun Rect.toBox() = Box(left, top, right, bottom)
        private val Box.area get() = width.toLong() * height
    }
}
