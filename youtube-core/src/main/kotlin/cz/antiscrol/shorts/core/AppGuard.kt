package cz.antiscrol.shorts.core

/** The guarded app's window. Elements are asked for by name; their texts are never read. */
interface Ui {
    val window: Box

    /** Visible elements with the resource name [id] (without the package). */
    fun find(id: String): List<Element>

    fun has(id: String) = find(id).isNotEmpty()
    fun fullScreen(id: String) = find(id).any { it.box.fills(window) }
}

data class Element(val box: Box, val selected: Boolean = false, val focused: Boolean = false)

/**
 * A list or a pager has moved. [id] and [parentId] are resource names of the view and of its parent.
 * [dx] and [dy] are null when the system does not tell, the item indexes are then -1 or known.
 */
data class Scroll(
    val id: String?,
    val parentId: String?,
    val box: Box,
    val dx: Int?,
    val dy: Int?,
    val from: Int,
    val to: Int,
) {
    fun isOf(ids: List<String>) = id in ids || parentId in ids
}

/** What to press: a button of the app named [tab], or Back when null. */
data class Move(
    val tab: String? = null,
    /** Press it and be done. Otherwise it is repeated until [AppGuard.stillThere] says no. */
    val once: Boolean = false,
) {
    companion object {
        val BACK = Move()
    }
}

/** Decides what may stay on screen in one app. Times are milliseconds of any monotonic clock. */
interface AppGuard {
    fun onForeground(app: App, now: Long)

    /** The user tapped something in the app. */
    fun onTouch()

    fun look(ui: Ui, now: Long): Move?

    fun onScroll(scroll: Scroll, ui: Ui, now: Long): Move?

    /** Is the thing [look] or [onScroll] wanted to leave still on screen? */
    fun stillThere(ui: Ui): Boolean

    /** One line about what the guard sees, for the troubleshooting log. No content of the screen. */
    fun describe(): String
}
