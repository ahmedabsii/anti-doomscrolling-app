package app.sip.sessions.notify

import kotlin.random.Random

data class NotificationText(val title: String, val text: String, val line: String)

/**
 * The words on Sip's notifications, with no Android code. Each kind draws from a few lines and never
 * repeats the last one, so the same notification doesn't read like a machine after a week.
 */
object NotificationLines {

    private const val MINUTE_MS = 60_000L

    private val WARNING = listOf(
        "A good moment to finish what you're doing.",
        "Find a place to stop. You'll be back.",
        "Wrap up the thought, then come up for air.",
        "Two minutes. Make them count, then let it go.",
        "Start drifting toward the shore.",
    )

    // {rested} is the cooldown just finished, {fresh} the session waiting.
    private val READY = listOf(
        "You gave it {rested}. A fresh {fresh} is waiting.",
        "{Rested} of quiet. {Fresh} is there if you need it.",
        "Back when you choose. No need to rush in.",
        "The tide is back in. Take a sip, not a gulp.",
        "Rested and ready. {Fresh} whenever you want it.",
    )

    // Each title and its words. Stricter comes first, a little looser second.
    private val SUGGESTIONS = mapOf(
        "How are your limits feeling?" to
            "Big goals this week? Try shorter sessions. Need a little rest? Add a few minutes, and keep the progress you've made.",
        "Busy days ahead?" to
            "Go strict, even 5 minutes a session. If you need to breathe, loosen it a little, but hold on to how far you've come.",
        "Are your sessions still the right size?" to
            "Ready to work harder? Make them smaller. Taking it easy? Add a few minutes, not your old habits.",
    )

    /** What the notifications call a group: the app itself when the group holds just one, otherwise the group. */
    fun nameFor(groupName: String, appLabels: List<String>): String = appLabels.singleOrNull() ?: groupName

    fun warning(name: String, previousLine: String?, random: Random = Random.Default): NotificationText {
        val line = pick(WARNING, previousLine, random)
        return NotificationText("2 minutes left on $name", line, line)
    }

    fun ready(
        name: String,
        cooldownMs: Long,
        sessionMs: Long,
        previousLine: String?,
        random: Random = Random.Default,
    ): NotificationText {
        val line = pick(READY, previousLine, random)
        val rested = duration(cooldownMs)
        val fresh = duration(sessionMs)
        val text = line
            .replace("{rested}", rested).replace("{Rested}", rested.replaceFirstChar(Char::uppercase))
            .replace("{fresh}", fresh).replace("{Fresh}", fresh.replaceFirstChar(Char::uppercase))
        return NotificationText("$name is ready when you are", text, line)
    }

    fun suggestion(previousLine: String?, random: Random = Random.Default): NotificationText {
        val title = pick(SUGGESTIONS.keys.toList(), previousLine, random)
        return NotificationText(title, SUGGESTIONS.getValue(title), title)
    }

    /** A random line that isn't the one shown last time. */
    fun pick(lines: List<String>, previous: String?, random: Random): String =
        lines.filter { it != previous }.ifEmpty { lines }.random(random)

    /** A length the way a person says it: "1 minute", "30 minutes", "1 hour", "1 h 30 min". */
    fun duration(ms: Long): String {
        val minutes = ((ms + MINUTE_MS / 2) / MINUTE_MS).coerceAtLeast(1)
        val hours = minutes / 60
        val rest = minutes % 60
        return when {
            hours == 0L -> if (minutes == 1L) "1 minute" else "$minutes minutes"
            rest == 0L -> if (hours == 1L) "1 hour" else "$hours hours"
            else -> "$hours h $rest min"
        }
    }
}
