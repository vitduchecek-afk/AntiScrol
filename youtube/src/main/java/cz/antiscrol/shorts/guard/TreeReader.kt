package cz.antiscrol.shorts.guard

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import cz.antiscrol.shorts.core.Box
import cz.antiscrol.shorts.core.ScreenReader
import cz.antiscrol.shorts.core.UiNode

const val YOUTUBE = "com.google.android.youtube"

/** YouTube's main window with the bounds of everything the system shows over it. */
class YouTubeWindow(val root: AccessibilityNodeInfo, val bounds: Box, val obstacles: List<Box>)

/** Turns live accessibility data into the plain objects youtube-core works with. */
object TreeReader {
    /** Far more than YouTube shows at once; only a guard against a runaway tree. */
    private const val MAX_NODES = 1500

    fun findYouTube(windows: List<AccessibilityWindowInfo>): YouTubeWindow? {
        val main = windows
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }
            // Dialogs of YouTube are separate windows above the main one.
            .sortedBy { it.layer }
            .firstNotNullOfOrNull { window ->
                window.root?.takeIf { it.packageName?.toString() == YOUTUBE }?.let { window to it }
            } ?: return null
        val (window, root) = main
        val obstacles = windows
            .filter { it.layer > window.layer && it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
            .map { it.box() }
        return YouTubeWindow(root, window.box(), obstacles)
    }

    /** Quick check that asks YouTube for the player only, without reading the whole screen. */
    fun isPlayerOpen(window: YouTubeWindow): Boolean = ScreenReader.PLAYER_IDS.any { id ->
        window.root.findAccessibilityNodeInfosByViewId("$YOUTUBE:id/$id").orEmpty().any {
            it.isVisibleToUser && ScreenReader.isFullScreen(it.box(), window.bounds)
        }
    }

    /** Does [node], which has just scrolled, move whole Shorts (and not, say, the comments)? */
    fun isPlayerScroller(node: AccessibilityNodeInfo?): Boolean =
        node?.viewIdResourceName?.removePrefix("$YOUTUBE:id/") in ScreenReader.PLAYER_IDS

    fun read(window: YouTubeWindow): List<UiNode> {
        val nodes = ArrayList<UiNode>(256)
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue += window.root to -1
        while (queue.isNotEmpty() && nodes.size < MAX_NODES) {
            val (node, parent) = queue.removeFirst()
            val index = nodes.size
            nodes += UiNode(
                id = node.viewIdResourceName?.substringAfter(":id/"),
                label = (node.contentDescription ?: node.text)?.toString(),
                box = node.box(),
                visible = node.isVisibleToUser,
                scrollable = node.isScrollable,
                parent = parent,
            )
            // Hidden branches (other tabs kept in memory) cannot contain anything visible.
            if (!node.isVisibleToUser && index != 0) continue
            for (i in 0 until node.childCount) {
                val child = if (Build.VERSION.SDK_INT >= 33) {
                    node.getChild(i, AccessibilityNodeInfo.FLAG_PREFETCH_DESCENDANTS_HYBRID)
                } else {
                    node.getChild(i)
                }
                if (child != null) queue += child to index
            }
        }
        return nodes
    }

    private fun AccessibilityNodeInfo.box() = Rect().also(::getBoundsInScreen).toBox()
    private fun AccessibilityWindowInfo.box() = Rect().also(::getBoundsInScreen).toBox()
    private fun Rect.toBox() = Box(left, top, right, bottom)
}
