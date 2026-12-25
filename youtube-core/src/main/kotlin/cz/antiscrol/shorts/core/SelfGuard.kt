package cz.antiscrol.shorts.core

/**
 * For the phone's settings while the lock holds: leaves every page about the app called [name],
 * which is where it could be switched off. Lists that only mention it stay open, and so does the rest.
 */
class SelfGuard(private val name: String) : AppGuard {
    private var seen = false

    override fun onForeground(app: App, now: Long) = Unit
    override fun onTouch() = Unit

    override fun look(ui: Ui, now: Long): Move? {
        seen = stillThere(ui)
        return if (seen) Move.BACK else null
    }

    override fun onScroll(scroll: Scroll, ui: Ui, now: Long): Move? = null
    override fun stillThere(ui: Ui) = ui.isAbout(name)
    override fun describe() = "locked, about us=$seen"
}
