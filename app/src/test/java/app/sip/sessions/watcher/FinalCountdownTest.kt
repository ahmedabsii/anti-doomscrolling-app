package app.sip.sessions.watcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinalCountdownTest {

    @Test
    fun `nothing shows while no group is running`() {
        assertEquals(CountdownStep.Hide, FinalCountdown.plan(remainingMs = null, inCall = false))
    }

    @Test
    fun `with more than five seconds left it looks again when the last five begin`() {
        assertEquals(CountdownStep.LookAgain(55_000), FinalCountdown.plan(remainingMs = 60_000, inCall = false))
    }

    @Test
    fun `the last five seconds count down to the real end of the session`() {
        assertEquals(CountdownStep.Show(5_000), FinalCountdown.plan(remainingMs = 5_000, inCall = false))
        assertEquals(CountdownStep.Show(1_200), FinalCountdown.plan(remainingMs = 1_200, inCall = false))
    }

    @Test
    fun `a call hides the countdown because the cover waits for the call to end`() {
        assertEquals(CountdownStep.Hide, FinalCountdown.plan(remainingMs = 3_000, inCall = true))
    }

    @Test
    fun `a session with no time left shows nothing`() {
        assertEquals(CountdownStep.Hide, FinalCountdown.plan(remainingMs = 0, inCall = false))
    }

    @Test
    fun `the number counts five down to one and never shows zero`() {
        assertEquals(5, FinalCountdown.secondsShown(5_000))
        assertEquals(5, FinalCountdown.secondsShown(4_001))
        assertEquals(4, FinalCountdown.secondsShown(4_000))
        assertEquals(1, FinalCountdown.secondsShown(1))
        assertEquals(1, FinalCountdown.secondsShown(0))
    }

    @Test
    fun `the veil deepens from clear to a light dim that leaves the app visible`() {
        assertEquals(0f, FinalCountdown.veil(5_000), 0.001f)
        assertEquals(FinalCountdown.MAX_VEIL, FinalCountdown.veil(0), 0.001f)
        assertEquals(FinalCountdown.MAX_VEIL / 2, FinalCountdown.veil(2_500), 0.001f)
        assertTrue(FinalCountdown.veil(1_000) > FinalCountdown.veil(3_000))
        assertTrue(FinalCountdown.MAX_VEIL <= 0.4f)
    }
}
