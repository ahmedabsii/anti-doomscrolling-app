package app.sip.sessions.focus

import app.sip.sessions.progress.ProgressRules

/** The two kinds of time Focus keeps: work toward the big goal, and important work beside it. */
enum class FocusKind(val label: String) {
    GOAL("Big goal"),
    OTHER("Other important"),
    ;

    companion object {
        fun stored(name: String?): FocusKind? = entries.firstOrNull { it.name == name }
    }
}

/** How stopwatch time is filed, with no Android code. */
object FocusRules {

    private const val DAY_MS = 24 * 60 * 60_000L

    /** A stopwatch left running longer than this was forgotten, so only this much of it counts. */
    const val MAX_RUN_MS = 12 * 60 * 60_000L

    /**
     * Splits a stretch of time at each local midnight, so every day gets only its own share.
     * Returns each day it touched, in order, with the milliseconds that fell on it.
     */
    fun splitByDay(startWallMs: Long, ms: Long, zoneOffsetMs: Long): List<Pair<Long, Long>> = buildList {
        var at = startWallMs
        var left = ms
        while (left > 0) {
            val day = ProgressRules.dayOf(at, zoneOffsetMs)
            val nextMidnight = (day + 1) * DAY_MS - zoneOffsetMs
            val share = minOf(left, nextMidnight - at)
            add(day to share)
            at += share
            left -= share
        }
    }

    /** The part of a stretch of time that fell on [day]. */
    fun shareOn(day: Long, startWallMs: Long, ms: Long, zoneOffsetMs: Long): Long =
        splitByDay(startWallMs, ms, zoneOffsetMs).filter { it.first == day }.sumOf { it.second }
}
