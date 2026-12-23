package cz.antiscrol.shorts.guard

import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.os.Build
import cz.antiscrol.shorts.core.Box
import cz.antiscrol.shorts.core.Element
import cz.antiscrol.shorts.core.Scroll
import cz.antiscrol.shorts.core.Ui

const val YOUTUBE = "com.google.android.youtube"
const val INSTAGRAM = "com.instagram.android"

/** One look at the window of a guarded app. Every name is asked for at most once. */
class LiveUi private constructor(
    private val app: String,
    private val root: AccessibilityNodeInfo,
    override val window: Box,
) : Ui {
    private val nodes = HashMap<String, List<AccessibilityNodeInfo>>()

    private fun nodes(id: String) = nodes.getOrPut(id) {
        root.findAccessibilityNodeInfosByViewId("$app:id/$id").orEmpty()
            .filter { it.isVisibleToUser && it.box().isCentredIn(window) }
    }

    override fun find(id: String): List<Element> =
        nodes(id).map { Element(it.box(), selected = it.isSelectedInside(), focused = it.isFocused) }

    /** Some tabs mark themselves as selected, others only the icon in them. */
    private fun AccessibilityNodeInfo.isSelectedInside() =
        isSelected || (0 until minOf(childCount, 3)).any { getChild(it)?.isSelected == true }

    /** Taps the element, or the closest thing around it that can be tapped. */
    fun press(id: String): Boolean {
        val node = nodes(id).firstOrNull() ?: return false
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
        /** The app's main window, or null when the system does not list it. */
        fun of(app: String, windows: List<AccessibilityWindowInfo>): LiveUi? {
            val own = windows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }
                .mapNotNull { window ->
                    window.root?.takeIf { it.packageName?.toString() == app }?.let { Triple(window.layer, window.box(), it) }
                }
            // Dialogs are smaller windows on top. Of two screens changing places the upper one is the new one.
            val largest = own.maxOfOrNull { it.second.area } ?: return null
            val (_, box, root) = own.filter { it.second.area >= largest * 0.9 }.maxBy { it.first }
            return LiveUi(app, root, box)
        }

        fun scroll(event: AccessibilityEvent): Scroll? {
            val source = event.source ?: return null
            val told = Build.VERSION.SDK_INT >= 28 && !(event.scrollDeltaX == -1 && event.scrollDeltaY == -1)
            return Scroll(
                id = source.name(),
                parentId = source.parent?.name(),
                box = source.box(),
                dx = if (told) event.scrollDeltaX else null,
                dy = if (told) event.scrollDeltaY else null,
                from = event.fromIndex,
                to = event.toIndex,
            )
        }

        private fun AccessibilityNodeInfo.name() = viewIdResourceName?.substringAfter(":id/")
        private fun AccessibilityNodeInfo.box() = Rect().also(::getBoundsInScreen).toBox()
        private fun AccessibilityWindowInfo.box() = Rect().also(::getBoundsInScreen).toBox()
        private fun Rect.toBox() = Box(left, top, right, bottom)
        private val Box.area get() = width.toLong() * height
    }
}
