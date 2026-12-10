package com.absi.ebb

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.absi.ebb.data.Group

/** Debug builds only: lets end-to-end tests set up short sessions and past usage over adb. */
class DebugSeedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.ebb
        val today = app.today()
        when (intent.getStringExtra("command")) {
            "group" -> {
                app.settings.onboarded = true
                val id = app.store.saveGroup(
                    Group(
                        name = intent.getStringExtra("name") ?: "Social",
                        sessionMs = intent.getLongExtra("session", 10_000),
                        cooldownMs = intent.getLongExtra("cooldown", 20_000),
                        packages = intent.getStringExtra("apps").orEmpty().split(',').toSet(),
                    ),
                )
                Log.i(TAG, "group=$id")
            }
            // Deletes the groups with this name, such as one made for a test, and leaves every other group alone.
            "remove" -> {
                val name = intent.getStringExtra("name") ?: return
                app.store.groups().filter { it.name == name }.forEach { app.store.deleteGroup(it.id) }
                Log.i(TAG, "removed=$name")
            }
            // Seeds big-goal time on each of the last few days, such as --ei days 4 --el ms 3600000, to try the coach.
            "focus" -> {
                val days = intent.getIntExtra("days", 4)
                val ms = intent.getLongExtra("ms", 60 * 60_000L)
                val zone = app.zoneOffsetMs()
                (1..days).forEach { back ->
                    val noon = (today - back) * 86_400_000L - zone + 12 * 3_600_000L
                    app.store.addFocus(com.absi.ebb.focus.FocusKind.GOAL, noon, ms, zone)
                }
                app.settings.goalSetDay = today - days
                Log.i(TAG, "focus days=$days ms=$ms")
            }
            // Runs today's goal check now, as if it were the first unlock of the day.
            "coach" -> {
                app.settings.coachAskedDay = Long.MIN_VALUE
                app.settings.coachSuggestion = null
                app.focus.review(today)
                Log.i(TAG, "coach=${app.settings.coachSuggestion?.encode()}")
            }
            // Forgets all Focus time and goal settings, such as after a test.
            "focus-clear" -> {
                app.focus.stop()
                app.store.writableDatabase.delete("focus_sessions", null, null)
                listOf("goal_set_day", "goal_reached_day", "coach_asked_day", "coach_suggestion", "daily_goal_ms").forEach {
                    context.getSharedPreferences("ebb", Context.MODE_PRIVATE).edit().remove(it).apply()
                }
                Log.i(TAG, "focus-clear")
            }
            // Forgets usage and counts left by groups that no longer exist, such as test groups, so they don't
            // show in today's totals. Groups that still exist keep all their history.
            "forget-removed" -> {
                val kept = app.store.groups().joinToString(",") { it.id.toString() }.ifEmpty { "-1" }
                val db = app.store.writableDatabase
                val usage = db.delete("daily_usage", "group_id NOT IN ($kept)", null)
                val counts = db.delete("daily_counts", "group_id NOT IN ($kept)", null)
                Log.i(TAG, "forgot usage=$usage counts=$counts")
            }
            // Shows each cover screen's one-time hint again.
            "hints" -> {
                app.settings.seenCalmHint = false
                app.settings.seenBlockedHint = false
                Log.i(TAG, "hints")
            }
            // Shows first-time setup again on the next open, keeping groups and history.
            "setup" -> {
                app.settings.onboarded = false
                Log.i(TAG, "setup")
            }
            "history" -> {
                val group = app.store.groups().first()
                val app0 = group.packages.first()
                // Minutes for each past day, oldest first, ending yesterday.
                val minutes = intent.getStringExtra("minutes").orEmpty().split(',').map(String::toLong)
                minutes.forEachIndexed { index, value ->
                    app.store.addUsage(today - minutes.size + index, group.id, app0, value * 60_000)
                }
                app.settings.lastReviewDay = Long.MIN_VALUE
                Log.i(TAG, "history=${minutes.size}")
            }
        }
    }

    private companion object {
        const val TAG = "EbbSeed"
    }
}
