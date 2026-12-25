package cz.antiscrol.shorts.core

import org.junit.Assert.assertEquals
import org.junit.Test

class LockTest {
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val start = Moment(wall = 1_000 * day, sinceBoot = 5 * hour, boot = 7)
    private val lock = Lock(7 * day, start)

    private fun later(ms: Long, clockMoved: Long = 0) = Moment(start.wall + ms + clockMoved, start.sinceBoot + ms, start.boot)

    @Test
    fun `it runs out in time`() {
        assertEquals(7 * day, lock.left(start))
        assertEquals(6 * day, lock.left(later(day)))
        assertEquals(1, lock.left(later(7 * day - 1)))
        assertEquals(0, lock.left(later(7 * day)))
        assertEquals(0, lock.left(later(70 * day)))
    }

    @Test
    fun `moving the clock changes nothing`() {
        assertEquals(6 * day, lock.left(later(day, clockMoved = 30 * day)))
        assertEquals(6 * day, lock.left(later(day, clockMoved = -30 * day)))
    }

    @Test
    fun `not even with a restart after it`() {
        // Kept when the clock was moved a month forward, then two minutes of a restart.
        val moved = lock.at(later(day, clockMoved = 30 * day))
        val restarted = Moment(moved.from.wall + 120_000, 60_000, boot = 8)
        assertEquals(6 * day - 120_000, moved.left(restarted))
        assertEquals(6 * day - 120_000 - hour, moved.at(restarted).left(restarted.copy(wall = 0, sinceBoot = 60_000 + hour)))
    }

    @Test
    fun `time with the phone off counts`() {
        val restarted = Moment(start.wall + 2 * day, 60_000, boot = 8)
        assertEquals(5 * day, lock.left(restarted))
        assertEquals("a clock behind makes it no longer than the phone has been on", 7 * day - 60_000, lock.left(restarted.copy(wall = 0)))
    }

    @Test
    fun `counting from a later moment is the same lock`() {
        assertEquals(4 * day, lock.at(later(day)).at(later(2 * day)).left(later(3 * day)))
    }

    @Test
    fun `the rest in words`() {
        assertEquals("1 minutu", inWords(1))
        assertEquals("5 minut", inWords(5 * 60_000))
        assertEquals("1 hodinu", inWords(hour))
        assertEquals("1 hodinu", inWords(hour - 1))
        assertEquals("2 hodiny a 3 minuty", inWords(2 * hour + 3 * 60_000))
        assertEquals("1 den", inWords(day - 1))
        assertEquals("1 den a 1 hodinu", inWords(day + 1))
        assertEquals("3 dny a 4 hodiny", inWords(3 * day + 4 * hour))
        assertEquals("30 dní", inWords(30 * day))
        assertEquals("7 dní", inWords(7 * day - 1))
    }
}
