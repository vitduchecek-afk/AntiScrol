package cz.antiscrol.shorts.core

val WINDOW = Box(0, 0, 1080, 2400)
val FULL = Box(0, 0, 1080, 2274)

/** A screen given by the ids that are visible on it. */
class FakeUi(private val elements: List<Pair<String, Element>>, override val window: Box = WINDOW) : Ui {
    override fun find(id: String): List<Element> = elements.filter { it.first == id }.map { it.second }

    operator fun plus(more: Pair<String, Element>) = FakeUi(elements + more, window)
}

fun ui(vararg elements: Pair<String, Element>) = FakeUi(elements.toList())
fun full() = Element(FULL)
fun small() = Element(Box(0, 60, 200, 160))
