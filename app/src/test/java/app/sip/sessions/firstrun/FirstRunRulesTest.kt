package app.sip.sessions.firstrun

import org.junit.Assert.assertEquals
import org.junit.Test

class FirstRunRulesTest {

    @Test
    fun `someone new starts at the intro`() {
        assertEquals(FirstRunStep.INTRO, FirstRunRules.step(over = false, introFinished = false))
    }

    @Test
    fun `finishing the intro leads to setup, and the intro isn't shown again`() {
        assertEquals(FirstRunStep.SETUP, FirstRunRules.step(over = false, introFinished = true))
    }

    @Test
    fun `once the first run is over it never comes back`() {
        assertEquals(FirstRunStep.OVER, FirstRunRules.step(over = true, introFinished = true))
        assertEquals(FirstRunStep.OVER, FirstRunRules.step(over = true, introFinished = false))
    }
}
