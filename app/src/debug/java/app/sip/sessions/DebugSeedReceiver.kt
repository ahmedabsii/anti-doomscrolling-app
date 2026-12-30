package app.sip.sessions

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.sip.sessions.data.Group

/** Debug builds only: lets end-to-end tests set up short sessions and past usage over adb. */
class DebugSeedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.sip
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
            // Forgets usage and counts left by groups that no longer exist, such as test groups, so they don't
            // show in today's totals. Groups that still exist keep all their history.
            "forget-removed" -> {
                val kept = app.store.groups().joinToString(",") { it.id.toString() }.ifEmpty { "-1" }
                val db = app.store.writableDatabase
                val usage = db.delete("daily_usage", "group_id NOT IN ($kept)", null)
                val counts = db.delete("daily_counts", "group_id NOT IN ($kept)", null)
                val attempts = db.delete("daily_attempts", "group_id NOT IN ($kept)", null)
                Log.i(TAG, "forgot usage=$usage counts=$counts attempts=$attempts")
            }
            // Shows each cover screen's one-time hint again.
            "hints" -> {
                app.settings.seenCalmHint = false
                app.settings.seenBlockedHint = false
                Log.i(TAG, "hints")
            }
            // Starts the first run again on the next open, keeping groups and history.
            "setup" -> {
                app.settings.onboarded = false
                app.settings.introFinished = false
                app.settings.skippedNeeds = emptySet()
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
            // Shows a suggestion now, whatever the time or schedule.
            "suggest" -> {
                app.showSuggestion()
                Log.i(TAG, "suggest")
            }
            // Makes a suggestion due today, so the watcher shows it at the next moment its rules allow.
            "suggest-due" -> {
                app.settings.nextSuggestionDay = today
                Log.i(TAG, "suggest-due")
            }
        }
    }

    private companion object {
        const val TAG = "SipSeed"
    }
}
