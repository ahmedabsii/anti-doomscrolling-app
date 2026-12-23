package app.sip.sessions.suggest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime
import kotlin.random.Random

class SuggestionRulesTest {

    @Test
    fun `the gap is 3 to 7 whole days, each about equally likely`() {
        val random = Random(1)
        val drawn = (1..5_000).groupingBy { SuggestionRules.nextDay(today = 100, random) }.eachCount()

        assertEquals(setOf(103L, 104L, 105L, 106L, 107L), drawn.keys)
        drawn.values.forEach { assertEquals(1_000.0, it.toDouble(), 150.0) }
    }

    @Test
    fun `nothing shows before the due day`() {
        assertEquals(SuggestionPlan(dueDay = 105, show = false), plan(dueDay = 105, today = 104))
    }

    @Test
    fun `on the due day it shows once and a new gap begins`() {
        val shown = plan(dueDay = 105, today = 105)

        assertTrue(shown.show)
        assertTrue(shown.dueDay in 108L..112L)
        assertFalse(plan(dueDay = shown.dueDay, today = 105).show)
    }

    @Test
    fun `it shows from ten in the morning until eight in the evening`() {
        assertFalse(plan(time = LocalTime.of(9, 59)).show)
        assertTrue(plan(time = LocalTime.of(10, 0)).show)
        assertTrue(plan(time = LocalTime.of(19, 59)).show)
        assertFalse(plan(time = LocalTime.of(20, 0)).show)
        assertFalse(plan(time = LocalTime.of(3, 0)).show)
    }

    @Test
    fun `it waits while the phone is locked, there are no groups or a group is cooling down`() {
        val waiting = SuggestionPlan(dueDay = 105, show = false)

        assertEquals(waiting, plan(inUse = false))
        assertEquals(waiting, plan(hasGroups = false))
        assertEquals(waiting, plan(coolingDown = true))
    }

    @Test
    fun `missed days bring one suggestion, not several`() {
        val late = plan(dueDay = 105, today = 130)

        assertTrue(late.show)
        assertTrue(late.dueDay in 133L..137L)
    }

    @Test
    fun `a clock that ran ahead and came back starts a new gap from today`() {
        val recovered = plan(dueDay = 108, today = 100)

        assertFalse(recovered.show)
        assertTrue(recovered.dueDay in 103L..107L)
    }

    @Test
    fun `a due day a full week ahead is kept`() {
        assertEquals(SuggestionPlan(dueDay = 107, show = false), plan(dueDay = 107, today = 100))
    }

    @Test
    fun `with no due day yet a first gap begins and nothing shows`() {
        val first = plan(dueDay = null, today = 100)

        assertFalse(first.show)
        assertTrue(first.dueDay in 103L..107L)
    }

    /** A due suggestion at noon with nothing in its way, unless a test says otherwise. */
    private fun plan(
        dueDay: Long? = 105,
        today: Long = 105,
        time: LocalTime = LocalTime.NOON,
        inUse: Boolean = true,
        hasGroups: Boolean = true,
        coolingDown: Boolean = false,
    ) = SuggestionRules.plan(dueDay, today, time, inUse, hasGroups, coolingDown, Random(1))
}
