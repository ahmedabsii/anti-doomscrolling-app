package app.sip.sessions.focus

import app.sip.sessions.focus.GoalCoach.Direction
import app.sip.sessions.focus.GoalCoach.Suggestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MIN = 60_000L
private const val HOUR = 60 * MIN

class GoalCoachTest {

    @Test
    fun `four days in a row at the goal asks to raise it by a quarter hour`() {
        val days = listOf(10 * MIN, HOUR, 70 * MIN, HOUR, 2 * HOUR)

        assertEquals(Suggestion(Direction.RAISE, HOUR, 75 * MIN, 4), GoalCoach.suggest(HOUR, days, daysSinceAsked = null))
    }

    @Test
    fun `three days in a row isn't enough yet`() {
        assertNull(GoalCoach.suggest(HOUR, listOf(10 * MIN, HOUR, HOUR, HOUR), daysSinceAsked = null))
    }

    @Test
    fun `a week of missing the goal suggests easing it to about what the week managed`() {
        val week = listOf(40 * MIN, 35 * MIN, 50 * MIN, 30 * MIN, 45 * MIN, 20 * MIN, 30 * MIN)

        val suggestion = GoalCoach.suggest(HOUR, week, daysSinceAsked = null)

        assertEquals(Suggestion(Direction.LOWER, HOUR, 30 * MIN, 7), suggestion)
    }

    @Test
    fun `easing never goes below a quarter hour, and always lowers the goal`() {
        val emptyWeek = List(7) { 0L }

        assertEquals(15 * MIN, GoalCoach.suggest(HOUR, emptyWeek, null)!!.toMs)
        assertEquals(15 * MIN, GoalCoach.suggest(30 * MIN, List(7) { 25 * MIN }, null)!!.toMs)
        // Nearly there every day: easing still takes it down one step.
        assertEquals(45 * MIN, GoalCoach.suggest(HOUR, List(7) { 59 * MIN }, null)!!.toMs)
    }

    @Test
    fun `a quarter hour goal is never eased further`() {
        assertNull(GoalCoach.suggest(15 * MIN, List(10) { 0L }, null))
    }

    @Test
    fun `six missed days aren't a week yet`() {
        assertNull(GoalCoach.suggest(HOUR, List(6) { 0L }, null))
    }

    @Test
    fun `after a suggestion it stays quiet for a week`() {
        val days = List(5) { HOUR }

        assertNull(GoalCoach.suggest(HOUR, days, daysSinceAsked = 6))
        assertEquals(Direction.RAISE, GoalCoach.suggest(HOUR, days, daysSinceAsked = 7)?.direction)
    }

    @Test
    fun `the streak counts the days in a row that reached the goal`() {
        assertEquals(2, GoalCoach.streak(listOf(HOUR, 0, HOUR, 90 * MIN), HOUR))
        assertEquals(0, GoalCoach.streak(listOf(HOUR, 10 * MIN), HOUR))
    }

    @Test
    fun `a suggestion survives being saved and read back`() {
        val suggestion = Suggestion(Direction.LOWER, HOUR, 45 * MIN, 8)

        assertEquals(suggestion, Suggestion.decode(suggestion.encode()))
        assertNull(Suggestion.decode(null))
        assertNull(Suggestion.decode("nonsense"))
    }

    @Test
    fun `the words name the goal and both choices`() {
        val raise = GoalCoach.words(Suggestion(Direction.RAISE, HOUR, 75 * MIN, 4), "Finish my thesis")
        val lower = GoalCoach.words(Suggestion(Direction.LOWER, HOUR, 30 * MIN, 7), null)

        assertEquals("4 days in a row on Finish my thesis", raise.title)
        assertEquals("Raise to 1 h 15 min", raise.accept)
        assertEquals("Keep 1 hour", raise.keep)
        assertEquals("Take it easy on yourself", lower.title)
        assertTrue("Consistency beats intensity" in lower.text)
        assertEquals("Try 30 minutes", lower.accept)
    }

    @Test
    fun `reaching the goal is told in a way that grows with the streak`() {
        assertEquals("1 hour on Finish my thesis" to "Goal reached. A real step toward it.", GoalCoach.reached(HOUR, "Finish my thesis", 1))
        assertEquals("Goal reached, 3 days running.", GoalCoach.reached(HOUR, null, 3).second)
        assertEquals("1 hour on your big goal", GoalCoach.reached(HOUR, " ", 5).first)
        assertTrue(GoalCoach.reached(HOUR, null, 5).second.startsWith("5 days running"))
    }
}
