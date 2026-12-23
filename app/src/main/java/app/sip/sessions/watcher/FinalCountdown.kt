package app.sip.sessions.watcher

/** How long the screen counts down over the app before the cover arrives. */
const val FINAL_COUNTDOWN_MS = 5_000L

sealed interface CountdownStep {
    /** Count down now, reaching zero in [endsInMs]. */
    data class Show(val endsInMs: Long) : CountdownStep

    /** Nothing to show yet. Look again in [delayMs], when the last seconds begin. */
    data class LookAgain(val delayMs: Long) : CountdownStep

    data object Hide : CountdownStep
}

/**
 * The last seconds of a session, shown over the app so the cover never arrives without warning.
 * The countdown is part of the session, not extra time: it ends when the session does.
 */
object FinalCountdown {

    /** How dark the veil gets at zero: a light dim, so the app stays plainly visible behind the number. */
    const val MAX_VEIL = 0.3f

    /** [remainingMs] is the running group's time left, or null when no group is running. */
    fun plan(remainingMs: Long?, inCall: Boolean): CountdownStep = when {
        // A call holds the cover back until it ends, so a countdown would point at nothing.
        remainingMs == null || remainingMs <= 0 || inCall -> CountdownStep.Hide
        remainingMs <= FINAL_COUNTDOWN_MS -> CountdownStep.Show(remainingMs)
        else -> CountdownStep.LookAgain(remainingMs - FINAL_COUNTDOWN_MS)
    }

    /** The whole second shown on screen: 5 down to 1, never 0. */
    fun secondsShown(remainingMs: Long): Int = ((remainingMs + 999) / 1000).toInt().coerceIn(1, 5)

    /** How dark the veil is: clear when the countdown starts, a light dim when it ends. */
    fun veil(remainingMs: Long): Float {
        val progress = (1f - remainingMs.toFloat() / FINAL_COUNTDOWN_MS).coerceIn(0f, 1f)
        return MAX_VEIL * progress * progress * (3f - 2f * progress)
    }
}
