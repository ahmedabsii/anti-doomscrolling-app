package app.sip.sessions.focus

import android.os.Handler
import android.os.Looper
import app.sip.sessions.SipApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A stopwatch that's running: which kind, and when it started on the stable clock and on the phone's clock. */
data class FocusRun(val kind: FocusKind, val startedAt: Long, val startedWall: Long)

/**
 * The two Focus stopwatches. Only one runs at a time, so an hour is never counted twice. A running stopwatch
 * survives Sip being closed, since its start is saved, and shows as a notification with a live clock.
 */
class FocusTimer(private val app: SipApp) {

    private val handler = Handler(Looper.getMainLooper())
    private val goalCheck = Runnable { checkGoalReached() }
    private val settings get() = app.settings

    private val _running = MutableStateFlow(saved())
    val running: StateFlow<FocusRun?> = _running

    private val _revision = MutableStateFlow(0L)

    /** Moves on when the goal, its name or a suggestion changes, so the Focus screen reads again. */
    val revision: StateFlow<Long> = _revision

    /** Picks up after Sip was closed: the notification and the goal check come back for a running stopwatch. */
    fun resume() {
        val run = _running.value ?: return
        FocusNotifications.running(app, run, todayMs(run.kind), settings.goalName)
        scheduleGoalCheck()
    }

    fun toggle(kind: FocusKind) = if (_running.value?.kind == kind) stop() else start(kind)

    fun start(kind: FocusKind) {
        val current = _running.value
        if (current?.kind == kind) return
        if (current != null) stop()
        val run = FocusRun(kind, app.stableNow(), System.currentTimeMillis())
        settings.focusRunning = kind
        settings.focusStartedAt = run.startedAt
        settings.focusStartedWall = run.startedWall
        _running.value = run
        FocusNotifications.running(app, run, todayMs(kind), settings.goalName)
        scheduleGoalCheck()
    }

    fun stop() {
        val run = _running.value ?: return
        val ms = runMs(run)
        settings.focusRunning = null
        _running.value = null
        handler.removeCallbacks(goalCheck)
        FocusNotifications.clearRunning(app)
        // Under a second is a slip of the finger, not time spent.
        if (ms >= 1_000) app.store.addFocus(run.kind, System.currentTimeMillis() - ms, ms, app.zoneOffsetMs())
        if (run.kind == FocusKind.GOAL) checkGoalReached()
    }

    /** Today's time of one kind, counting the running stopwatch's share of today. */
    fun todayMs(kind: FocusKind, today: Long = app.today()): Long {
        val stored = app.store.focusByDay(today, today, kind).single()
        val run = _running.value?.takeIf { it.kind == kind } ?: return stored
        val ms = runMs(run)
        return stored + FocusRules.shareOn(today, System.currentTimeMillis() - ms, ms, app.zoneOffsetMs())
    }

    fun setGoal(ms: Long) {
        settings.dailyGoalMs = ms.coerceIn(GoalCoach.MIN_GOAL_MS, GoalCoach.MAX_GOAL_MS)
        settings.goalSetDay = app.today()
        // A goal chosen by hand answers any open suggestion.
        settings.coachSuggestion = null
        FocusNotifications.clearSuggestion(app)
        changed()
        scheduleGoalCheck()
    }

    fun setGoalName(name: String) {
        settings.goalName = name.trim()
        changed()
        _running.value?.let { FocusNotifications.running(app, it, todayMs(it.kind), settings.goalName) }
    }

    /** Takes or turns down the coach's suggestion, from the Focus screen or the notification's buttons. */
    fun answer(accept: Boolean) {
        val suggestion = settings.coachSuggestion ?: return
        settings.coachSuggestion = null
        FocusNotifications.clearSuggestion(app)
        if (accept) setGoal(suggestion.toMs) else changed()
    }

    /**
     * Once a day, looks at how the goal has gone and may suggest moving it. Only days since the goal was set and
     * since Focus was first used count, so someone who never uses Focus is never told to ease off.
     */
    fun review(today: Long) {
        if (settings.coachSuggestion != null) return
        val firstUse = app.store.firstFocusDay() ?: return
        val from = maxOf(settings.goalSetDay, firstUse, today - 14)
        val days = app.store.focusByDay(from, today - 1, FocusKind.GOAL)
        val askedDay = settings.coachAskedDay
        val daysSinceAsked = if (askedDay == Long.MIN_VALUE) null else today - askedDay
        val suggestion = GoalCoach.suggest(settings.dailyGoalMs, days, daysSinceAsked) ?: return
        settings.coachSuggestion = suggestion
        settings.coachAskedDay = today
        FocusNotifications.suggest(app, GoalCoach.words(suggestion, settings.goalName))
        changed()
    }

    private fun runMs(run: FocusRun) = (app.stableNow() - run.startedAt).coerceIn(0, FocusRules.MAX_RUN_MS)

    /** Wakes at the moment today's big-goal time will reach the goal, while that stopwatch runs. */
    private fun scheduleGoalCheck() {
        handler.removeCallbacks(goalCheck)
        if (_running.value?.kind != FocusKind.GOAL || settings.goalReachedDay == app.today()) return
        val left = settings.dailyGoalMs - todayMs(FocusKind.GOAL)
        if (left <= 0) checkGoalReached() else handler.postDelayed(goalCheck, left + 500)
    }

    private fun checkGoalReached() {
        val today = app.today()
        if (settings.goalReachedDay == today) return
        val goal = settings.dailyGoalMs
        if (todayMs(FocusKind.GOAL, today) < goal) {
            // Not yet, such as after midnight split the time. Look again if it's still running.
            scheduleGoalCheck()
            return
        }
        settings.goalReachedDay = today
        val from = maxOf(today - 30, app.store.firstFocusDay() ?: today)
        val days = app.store.focusByDay(from, today - 1, FocusKind.GOAL) + todayMs(FocusKind.GOAL, today)
        val (title, text) = GoalCoach.reached(goal, settings.goalName, GoalCoach.streak(days, goal))
        FocusNotifications.reached(app, title, text)
    }

    private fun saved(): FocusRun? {
        val kind = app.settings.focusRunning ?: return null
        return FocusRun(kind, app.settings.focusStartedAt, app.settings.focusStartedWall)
    }

    private fun changed() {
        _revision.value += 1
    }
}
