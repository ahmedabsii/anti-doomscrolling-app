package app.sip.sessions.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

private const val MIN = 60_000L
private const val HOUR = 60 * MIN
private const val DAY = 24 * HOUR

class FocusRulesTest {

    // 10 November 2026 at local midnight, for a phone three hours ahead of UTC.
    private val zone = 3 * HOUR
    private val day = LocalDate.of(2026, 11, 10).toEpochDay()
    private val midnight = day * DAY - zone

    @Test
    fun `time inside one day stays on that day`() {
        assertEquals(listOf(day to 45 * MIN), FocusRules.splitByDay(midnight + 9 * HOUR, 45 * MIN, zone))
    }

    @Test
    fun `time across midnight is split between the two days`() {
        val parts = FocusRules.splitByDay(midnight - 30 * MIN, 50 * MIN, zone)

        assertEquals(listOf(day - 1 to 30 * MIN, day to 20 * MIN), parts)
    }

    @Test
    fun `only today's share counts toward today`() {
        assertEquals(20 * MIN, FocusRules.shareOn(day, midnight - 30 * MIN, 50 * MIN, zone))
        assertEquals(0L, FocusRules.shareOn(day + 1, midnight - 30 * MIN, 50 * MIN, zone))
    }

    @Test
    fun `no time touches no day`() {
        assertEquals(emptyList<Pair<Long, Long>>(), FocusRules.splitByDay(midnight, 0, zone))
    }

    @Test
    fun `kinds are read back by name, and unknown ones are none`() {
        assertEquals(FocusKind.GOAL, FocusKind.stored("GOAL"))
        assertNull(FocusKind.stored("SLEEP"))
        assertNull(FocusKind.stored(null))
    }
}
