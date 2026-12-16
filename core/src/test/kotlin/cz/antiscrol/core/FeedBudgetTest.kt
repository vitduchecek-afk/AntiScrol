package cz.antiscrol.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedBudgetTest {

    @Test
    fun offMeansTheFeedNeverOpens() {
        val budget = FeedBudget(limitMinutes = 0, usedSeconds = 0, day = 100)
        assertFalse(budget.enabled)
        assertFalse(budget.canOpen)
        assertEquals(0, budget.remainingSeconds)
    }

    @Test
    fun usageCountsDownAndRunsOut() {
        var budget = FeedBudget(limitMinutes = 15, usedSeconds = 0, day = 100)
        assertEquals(900, budget.remainingSeconds)
        budget = budget.consume(600)
        assertEquals(300, budget.remainingSeconds)
        assertTrue(budget.canOpen)
        budget = budget.consume(400)
        assertEquals(0, budget.remainingSeconds)
        assertFalse(budget.canOpen)
    }

    @Test
    fun aNewDayStartsFromZero() {
        val used = FeedBudget(limitMinutes = 5, usedSeconds = 300, day = 100)
        assertFalse(used.canOpen)
        assertEquals(used, used.on(100))
        val tomorrow = used.on(101)
        assertEquals(300, tomorrow.remainingSeconds)
        assertEquals(101, tomorrow.day)
    }

    @Test
    fun limitIsClampedAndKeepsTodaysUsage() {
        val budget = FeedBudget(limitMinutes = 15, usedSeconds = 120, day = 100)
        assertEquals(FeedBudget.MAX_MINUTES, budget.withLimit(10_000).limitMinutes)
        assertEquals(0, budget.withLimit(-5).limitMinutes)
        // Lowering the limit below what was already used closes the feed for today.
        assertFalse(budget.withLimit(1).canOpen)
    }

    @Test
    fun clockFormat() {
        assertEquals("15:00", FeedBudget.clock(900))
        assertEquals("0:07", FeedBudget.clock(7))
        assertEquals("0:00", FeedBudget.clock(-3))
    }
}
