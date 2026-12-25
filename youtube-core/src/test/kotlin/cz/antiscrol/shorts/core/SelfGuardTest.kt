package cz.antiscrol.shorts.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfGuardTest {
    private val guard = SelfGuard("AntiScrol")
    private fun page(about: String?) = object : Ui by FakeUi() {
        override fun isAbout(name: String) = name == about
    }

    @Test
    fun `only pages about the app are left`() {
        assertNull(guard.look(page(null), 0))
        assertNull(guard.look(page("Instagram"), 100))
        assertEquals(Move.BACK, guard.look(page("AntiScrol"), 200))
        assertTrue(guard.stillThere(page("AntiScrol")))
        assertFalse(guard.stillThere(page(null)))
    }
}
