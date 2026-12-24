package app.sip.sessions.firstrun

/** Where someone is between opening Sip for the first time and using it normally. */
enum class FirstRunStep { INTRO, SETUP, OVER }

/** Where someone picks up when Sip opens, with no Android code. */
object FirstRunRules {

    /**
     * The intro starts from its first page until it's finished, since it's short. Once the first run is over, nothing
     * brings it back.
     */
    fun step(over: Boolean, introFinished: Boolean): FirstRunStep = when {
        over -> FirstRunStep.OVER
        !introFinished -> FirstRunStep.INTRO
        else -> FirstRunStep.SETUP
    }
}
