package cz.antiscrol.shorts.core

/**
 * The endless page of an app whose names of elements are unknown. It is the first tab in every
 * app guarded here, so it is enough to see which tab is selected.
 */
class HomeFeed(mode: Feed) {
    private val leash = Leash(mode)
    private var home = false

    /** Something was tapped since the tabs were last seen; another page may be open. */
    private var touched = false
    private var list: Box? = null

    fun look(ui: Ui) {
        if (leash.isFree) return
        val tabs = ui.tabs
        if (tabs.isEmpty()) return
        home = tabs.first().selected && !ui.hasBackArrow
        touched = false
    }

    fun onTouch() {
        touched = true
    }

    fun onScroll(scroll: Scroll, ui: Ui): Move? {
        if (leash.isFree || !Leash.concerns(scroll, ui.window)) return null
        // Some apps hide the tabs while scrolling down. A like does not leave the page, a comment does.
        if (touched && scroll.box != list) look(ui)
        if (!home || (touched && scroll.box != list)) return null
        list = scroll.box
        if (!leash.scrolled(scroll, ui.window)) return null
        look(ui)
        return if (home && !ui.hasBackArrow) Move(tab = Move.FIRST_TAB, up = true) else null
    }

    fun atTop() = leash.atTop()

    override fun toString() = "home=$home"
}
