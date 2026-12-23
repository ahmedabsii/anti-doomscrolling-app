package app.sip.sessions.suggest

import java.time.LocalTime
import kotlin.random.Random

/** Whether to [show] a suggestion now, and the day the next one is due from here on. */
data class SuggestionPlan(val dueDay: Long, val show: Boolean)

/** When Sip suggests rethinking a combination, with no Android code. */
object SuggestionRules {

    private const val MIN_GAP_DAYS = 3
    private const val MAX_GAP_DAYS = 7
    private val OPENS_AT = LocalTime.of(10, 0)
    private val CLOSES_AT = LocalTime.of(20, 0)

    /** The day the next suggestion is due, counting a fresh gap from [today]. */
    fun nextDay(today: Long, random: Random = Random.Default): Long =
        today + random.nextInt(MIN_GAP_DAYS, MAX_GAP_DAYS + 1)

    /**
     * Once due, a suggestion waits for the first daytime moment when the phone is [inUse], and there's a group to
     * change that isn't locked by a cooldown. [dueDay] is null until the first gap has been drawn.
     */
    fun plan(
        dueDay: Long?,
        today: Long,
        time: LocalTime,
        inUse: Boolean,
        hasGroups: Boolean,
        coolingDown: Boolean,
        random: Random = Random.Default,
    ): SuggestionPlan {
        // No gap is longer than a week, so a due day further off means the clock ran ahead and came back.
        if (dueDay == null || dueDay - today > MAX_GAP_DAYS) return SuggestionPlan(nextDay(today, random), show = false)
        val daytime = time >= OPENS_AT && time < CLOSES_AT
        val show = today >= dueDay && daytime && inUse && hasGroups && !coolingDown
        return SuggestionPlan(if (show) nextDay(today, random) else dueDay, show)
    }
}
