package app.sip.sessions.firstrun

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirstRunRulesTest {

    private fun step(over: Boolean = false, introFinished: Boolean = true, missing: Boolean = false) =
        FirstRunRules.step(over, introFinished, missing)

    private fun missingWith(vararg on: Need) = FirstRunRules.firstMissing(emptySet()) { it in on }

    @Test
    fun `someone new starts at the intro, whatever is already on`() {
        assertEquals(FirstRunStep.INTRO, step(introFinished = false, missing = true))
        assertEquals(FirstRunStep.INTRO, step(introFinished = false))
    }

    @Test
    fun `finishing the intro leads to setup, and the intro isn't shown again`() {
        assertEquals(FirstRunStep.SETUP, step(missing = true))
    }

    @Test
    fun `with nothing left to ask for, setup leads to the tour`() {
        assertEquals(FirstRunStep.TOUR, step())
    }

    @Test
    fun `a permission turned off before the first run is over goes back to setup`() {
        assertEquals(FirstRunStep.SETUP, step(missing = true))
    }

    @Test
    fun `once the first run is over it never comes back`() {
        assertEquals(FirstRunStep.OVER, step(over = true))
        assertEquals(FirstRunStep.OVER, step(over = true, introFinished = false))
    }

    @Test
    fun `a permission turned off later never locks anyone out`() {
        assertEquals(FirstRunStep.OVER, step(over = true, missing = true))
    }

    @Test
    fun `with several permissions off, the first in setup's order is named`() {
        assertEquals(Need.BLOCKING, missingWith())
        assertEquals(Need.NOTIFICATIONS, missingWith(Need.BLOCKING))
        assertEquals(Need.BACKGROUND, missingWith(Need.OVERLAY, Need.NOTIFICATIONS, Need.BLOCKING))
        assertEquals(Need.NOTIFICATIONS, missingWith(Need.BLOCKING, Need.BACKGROUND))
    }

    @Test
    fun `the last permission is named when it's the only one off`() {
        assertEquals(Need.OVERLAY, missingWith(Need.BLOCKING, Need.NOTIFICATIONS, Need.BACKGROUND))
    }

    @Test
    fun `with every permission on, none is named`() {
        assertNull(missingWith(Need.BLOCKING, Need.NOTIFICATIONS, Need.BACKGROUND, Need.OVERLAY))
    }

    private fun missingAfterSkipping(vararg skipped: Need, on: Set<Need> = emptySet()) =
        FirstRunRules.firstMissing(skipped.toSet()) { it in on }

    @Test
    fun `skipping battery or notifications goes on to the next one`() {
        assertEquals(Need.BACKGROUND, missingAfterSkipping(Need.NOTIFICATIONS, on = setOf(Need.BLOCKING)))
        assertEquals(Need.OVERLAY, missingAfterSkipping(Need.BACKGROUND, on = setOf(Need.BLOCKING, Need.NOTIFICATIONS)))
    }

    @Test
    fun `with only the required ones on and the rest skipped, nothing holds setup up`() {
        assertNull(missingAfterSkipping(Need.NOTIFICATIONS, Need.BACKGROUND, on = setOf(Need.BLOCKING, Need.OVERLAY)))
    }

    @Test
    fun `accessibility and the rest screen can't be skipped`() {
        assertEquals(Need.BLOCKING, missingAfterSkipping(*Need.entries.toTypedArray()))
        assertEquals(Need.OVERLAY, missingAfterSkipping(*Need.entries.toTypedArray(), on = setOf(Need.BLOCKING)))
    }

    @Test
    fun `the tour starts at the plus button when there is no group yet`() {
        assertEquals(Spotlight.CREATE, FirstRunRules.tourStart(hasGroup = false))
    }

    @Test
    fun `someone who already saved a group is shown it, and doesn't make it twice`() {
        assertEquals(Spotlight.GROUP, FirstRunRules.tourStart(hasGroup = true))
    }

    @Test
    fun `the tour goes from the plus button to the closing card, one thing at a time`() {
        val order = generateSequence(Spotlight.CREATE) { it.next }.toList()
        assertEquals(
            listOf(Spotlight.CREATE, Spotlight.TIMES, Spotlight.APPS, Spotlight.SAVE, Spotlight.GROUP, Spotlight.READY),
            order,
        )
    }

    @Test
    fun `Back goes one spotlight back while making the group`() {
        assertEquals(Spotlight.APPS, Spotlight.SAVE.previous)
        assertEquals(Spotlight.TIMES, Spotlight.APPS.previous)
        assertEquals(Spotlight.CREATE, Spotlight.TIMES.previous)
    }

    @Test
    fun `Back never returns to making a group that's already saved`() {
        assertNull(Spotlight.GROUP.previous)
        assertNull(Spotlight.READY.previous)
    }

    @Test
    fun `times, apps and saving are in the editor, and the rest on Home`() {
        assertEquals(listOf(Spotlight.TIMES, Spotlight.APPS, Spotlight.SAVE), Spotlight.entries.filter { it.inEditor })
    }
}
