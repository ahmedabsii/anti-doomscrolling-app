package app.sip.sessions.focus

import app.sip.sessions.notify.NotificationLines

/**
 * Watches how the daily goal goes and, now and then, suggests moving it: up after a run of days that reached it,
 * down after a week that didn't. It's built to keep someone consistent, never to push or to shame.
 */
object GoalCoach {

    const val STEP_MS = 15 * 60_000L
    const val MIN_GOAL_MS = STEP_MS
    const val MAX_GOAL_MS = 8 * 60 * 60_000L
    const val DEFAULT_GOAL_MS = 60 * 60_000L

    /** Days in a row of reaching the goal before Sip asks whether to raise it. */
    const val RAISE_AFTER_DAYS = 4

    /** Days in a row of missing the goal before Sip suggests easing it. */
    const val LOWER_AFTER_DAYS = 7

    /** After a suggestion, Sip waits this long before making another. */
    const val QUIET_DAYS = 7

    enum class Direction { RAISE, LOWER }

    data class Suggestion(val direction: Direction, val fromMs: Long, val toMs: Long, val days: Int) {
        fun encode() = "${direction.name},$fromMs,$toMs,$days"

        companion object {
            fun decode(text: String?): Suggestion? = runCatching {
                val (direction, from, to, days) = text!!.split(',')
                Suggestion(Direction.valueOf(direction), from.toLong(), to.toLong(), days.toInt())
            }.getOrNull()
        }
    }

    /**
     * [days] holds the goal time of each full day since the goal was set (and since Focus was first used), oldest
     * first, ending yesterday. [daysSinceAsked] is how long ago the last suggestion was made, or null if never.
     */
    fun suggest(goalMs: Long, days: List<Long>, daysSinceAsked: Long?): Suggestion? {
        if (daysSinceAsked != null && daysSinceAsked < QUIET_DAYS) return null
        val reached = streak(days, goalMs)
        if (reached >= RAISE_AFTER_DAYS && goalMs < MAX_GOAL_MS) {
            return Suggestion(Direction.RAISE, goalMs, (goalMs + STEP_MS).coerceAtMost(MAX_GOAL_MS), reached)
        }
        val missed = days.takeLastWhile { it < goalMs }
        if (missed.size >= LOWER_AFTER_DAYS && goalMs > MIN_GOAL_MS) {
            val week = missed.takeLast(LOWER_AFTER_DAYS)
            // Close to what the week actually managed, so the new goal is one that can be met.
            val managed = week.sum() / week.size / STEP_MS * STEP_MS
            val eased = managed.coerceIn(MIN_GOAL_MS, maxOf(MIN_GOAL_MS, goalMs - STEP_MS))
            return Suggestion(Direction.LOWER, goalMs, eased, missed.size)
        }
        return null
    }

    /** Days in a row, ending with the last of [days], that reached the goal. */
    fun streak(days: List<Long>, goalMs: Long): Int = days.takeLastWhile { it >= goalMs }.size

    data class Words(val title: String, val text: String, val accept: String, val keep: String)

    fun words(suggestion: Suggestion, goalName: String?): Words {
        val from = NotificationLines.duration(suggestion.fromMs)
        val to = NotificationLines.duration(suggestion.toMs)
        val goal = goalName?.takeIf(String::isNotBlank) ?: "your big goal"
        return when (suggestion.direction) {
            Direction.RAISE -> Words(
                "${suggestion.days} days in a row on $goal",
                "You've reached $from every day. Ready for $to?",
                "Raise to $to",
                "Keep $from",
            )
            Direction.LOWER -> Words(
                "Take it easy on yourself",
                "$from a day has been a stretch lately. Consistency beats intensity. Try $to for a while?",
                "Try $to",
                "Keep $from",
            )
        }
    }

    /** The moment today's goal time reaches the goal. [streakDays] counts today. */
    fun reached(goalMs: Long, goalName: String?, streakDays: Int): Pair<String, String> {
        val goal = goalName?.takeIf(String::isNotBlank) ?: "your big goal"
        val title = "${NotificationLines.duration(goalMs)} on $goal"
        val text = when {
            streakDays <= 1 -> "Goal reached. A real step toward it."
            streakDays < RAISE_AFTER_DAYS -> "Goal reached, $streakDays days running."
            else -> "$streakDays days running. This is how big things get built."
        }
        return title to text
    }
}
