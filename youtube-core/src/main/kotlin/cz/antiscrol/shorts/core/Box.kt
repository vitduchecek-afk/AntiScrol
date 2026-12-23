package cz.antiscrol.shorts.core

/** A rectangle on the screen, in pixels. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val area get() = if (isEmpty) 0L else width.toLong() * height
    val isEmpty get() = width <= 0 || height <= 0

    fun intersects(o: Box) = left < o.right && o.left < right && top < o.bottom && o.top < bottom

    fun clip(o: Box) = Box(maxOf(left, o.left), maxOf(top, o.top), minOf(right, o.right), minOf(bottom, o.bottom))

    fun union(o: Box) = Box(minOf(left, o.left), minOf(top, o.top), maxOf(right, o.right), maxOf(bottom, o.bottom))
}

/**
 * One element of the YouTube window. [id] is the resource name without the package,
 * [parent] the index of the parent in the same list (-1 for the root).
 */
data class UiNode(
    val id: String?,
    val label: String?,
    val box: Box,
    val visible: Boolean = true,
    val scrollable: Boolean = false,
    val parent: Int = -1,
)
