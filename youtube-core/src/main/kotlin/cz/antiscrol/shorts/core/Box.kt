package cz.antiscrol.shorts.core

/** A rectangle on the screen, in pixels. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val isEmpty get() = width <= 0 || height <= 0

    /** Is the middle of this box inside [o]? A neighbouring page waiting off screen is not. */
    fun isCentredIn(o: Box): Boolean {
        val x = left + width / 2
        val y = top + height / 2
        return !isEmpty && x in o.left until o.right && y in o.top until o.bottom
    }

    /** Measured against the app's own window, so that it also holds in split screen. */
    fun fills(window: Box) = !window.isEmpty && height >= window.height * 0.7 && width >= window.width * 0.7
}
