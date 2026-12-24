package cz.antiscrol.shorts.core

val WINDOW = Box(0, 0, 1080, 2400)
val FULL = Box(0, 0, 1080, 2274)

/** A screen given by the ids that are visible on it, or by its tabs, labels or address. */
class FakeUi(
    private val elements: List<Pair<String, Element>> = emptyList(),
    override val window: Box = WINDOW,
    override val tabs: List<Element> = emptyList(),
    override val hasBackArrow: Boolean = false,
    override val address: String? = null,
    private val labels: List<Element> = emptyList(),
) : Ui {
    override fun find(id: String): List<Element> = elements.filter { it.first == id }.map { it.second }
    override fun labelled(label: String) = labels.filter { it.label == label }

    operator fun plus(more: Pair<String, Element>) = FakeUi(elements + more, window, tabs, hasBackArrow, address, labels)
}

fun tabs(selected: Int, vararg labels: String = arrayOf("Home", "Search", "Alerts", "Me")) = labels.mapIndexed { i, label ->
    Element(Box(i * 200, 2150, i * 200 + 200, 2274), selected = i == selected, label = label)
}

fun ui(vararg elements: Pair<String, Element>) = FakeUi(elements.toList())
fun full() = Element(FULL)
fun small() = Element(Box(0, 60, 200, 160))
