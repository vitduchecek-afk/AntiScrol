package cz.antiscrol.shorts.core

/** The guarded app's window: names and labels of its controls, never the texts of posts or messages. */
interface Ui {
    val window: Box

    /** Visible elements with the resource name [id] (without the package). */
    fun find(id: String): List<Element>

    /** Visible elements that a screen reader would call exactly [label]. */
    fun labelled(label: String): List<Element> = emptyList()

    /** The app's bar of tabs from left to right, empty when it is not on screen. */
    val tabs: List<Element> get() = emptyList()

    /** An arrow in the top bar: this is a page opened from another one. */
    val hasBackArrow: Boolean get() = false

    /** The address in a browser, null when it is hidden or being typed. */
    val address: String? get() = null

    /** Something other than a row of a list bears the name of the app [name]: this is a page or a dialog about it. */
    fun isAbout(name: String): Boolean = false

    fun has(id: String) = find(id).isNotEmpty()
    fun fullScreen(id: String) = find(id).any { it.box.fills(window) }
}

data class Element(val box: Box, val selected: Boolean = false, val focused: Boolean = false, val label: String = "")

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
    /** The distance from the top, which only web pages tell. */
    val y: Int? = null,
) {
    fun isOf(ids: List<String>) = id in ids || parentId in ids
}

/** What to do: press the button of the app named [tab], or Back when null. */
data class Move(
    val tab: String? = null,
    /** Press it and be done. Otherwise it is repeated until [AppGuard.stillThere] says no. */
    val once: Boolean = false,
    /** Return the list that was scrolled to its top; [tab] is only for a list that cannot do that. */
    val up: Boolean = false,
) {
    companion object {
        val BACK = Move()

        /** Stands for a tab without a name: the first one in the bar. */
        const val FIRST_TAB = "#first"
    }
}

/** Decides what may stay on screen in one app. Times are milliseconds of any monotonic clock. */
interface AppGuard {
    fun onForeground(app: App, now: Long)

    /** The user tapped something in the app. */
    fun onTouch()

    /** The same, when it is known what was tapped. [label] is what a screen reader would call it. */
    fun onTap(label: String, now: Long) = onTouch()

    fun look(ui: Ui, now: Long): Move?

    fun onScroll(scroll: Scroll, ui: Ui, now: Long): Move?

    /** The list has returned to its top. */
    fun atTop() = Unit

    /** Is the thing [look] or [onScroll] wanted to leave still on screen? */
    fun stillThere(ui: Ui): Boolean

    /** One line about what the guard sees, for the troubleshooting log. No content of the screen. */
    fun describe(): String
}
