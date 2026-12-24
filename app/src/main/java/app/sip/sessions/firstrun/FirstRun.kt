package app.sip.sessions.firstrun

/** What Sip can't work reliably without, in the order setup asks for it. */
enum class Need { BLOCKING, NOTIFICATIONS, BACKGROUND, OVERLAY }

/** Where someone is between opening Sip for the first time and using it normally. */
enum class FirstRunStep { INTRO, SETUP, TOUR, OVER }

/** What the tour lights up, one after another. Those [inEditor] are where a group is made, and the rest are on Home. */
enum class Spotlight(val inEditor: Boolean) {
    CREATE(false),
    TIMES(true),
    APPS(true),
    SAVE(true),
    GROUP(false),
    READY(false);

    val next: Spotlight? get() = entries.getOrNull(ordinal + 1)

    /** Where Back leads. On Home it leaves Sip instead, and a saved group is never made again. */
    val previous: Spotlight? get() = if (inEditor) entries[ordinal - 1] else null
}

/** Where someone picks up when Sip opens, with no Android code. */
object FirstRunRules {

    /**
     * The intro starts from its first page until it's finished, since it's short. Setup lasts until nothing Sip needs
     * is [missing] and its last tip, about auto launch, is passed. Once the first run is over, nothing brings it back.
     */
    fun step(over: Boolean, introFinished: Boolean, missing: Boolean, tipPassed: Boolean): FirstRunStep = when {
        over -> FirstRunStep.OVER
        !introFinished -> FirstRunStep.INTRO
        missing || !tipPassed -> FirstRunStep.SETUP
        else -> FirstRunStep.TOUR
    }

    /** The tour begins at the + button, unless their first group is already saved. Then it carries on from there. */
    fun tourStart(hasGroup: Boolean): Spotlight = if (hasGroup) Spotlight.GROUP else Spotlight.CREATE

    /** The one to ask for next, or to name on Home when several are off. */
    fun firstMissing(isOn: (Need) -> Boolean): Need? = Need.entries.firstOrNull { !isOn(it) }
}
