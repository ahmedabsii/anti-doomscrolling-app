package app.sip.sessions.focus

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.sip.sessions.MainActivity
import app.sip.sessions.R
import app.sip.sessions.sip
import app.sip.sessions.ui.SipColors
import app.sip.sessions.watcher.SessionNotifications

/** Focus's notifications: the running stopwatch, the goal reached, and the coach's suggestions. */
object FocusNotifications {

    private const val CHANNEL_RUNNING = "focus_running"
    private const val CHANNEL_GOAL = "daily_goal"
    // An earlier build's goal channel, which held its sound by a resource number that can move.
    private const val OLD_CHANNEL_GOAL = "focus_goal"

    private const val RUNNING_ID = 2
    private const val REACHED_ID = 3
    private const val SUGGESTION_ID = 4

    fun createChannels(context: Context) {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val chime = SessionNotifications.sound(context, R.raw.chime_ready)
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.deleteNotificationChannel(OLD_CHANNEL_GOAL)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_RUNNING, "Focus stopwatch", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows while a stopwatch runs, so it's easy to stop."
                    setShowBadge(false)
                    setSound(null, null)
                },
                NotificationChannel(CHANNEL_GOAL, "Daily goal", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "When you reach your daily goal, and now and then a thought about moving it."
                    setSound(chime, attributes)
                },
            ),
        )
    }

    fun running(context: Context, run: FocusRun, todayMs: Long, goalName: String) {
        val title = when (run.kind) {
            FocusKind.GOAL -> goalName.ifBlank { "Your big goal" }
            FocusKind.OTHER -> "Other important"
        }
        val notification = builder(context, CHANNEL_RUNNING)
            .setContentTitle(title)
            // The clock moves on its own, so the words describe it rather than repeat a number that would go stale.
            .setContentText("Focusing. The clock shows today's total.")
            .setUsesChronometer(true)
            // The clock shows the day's total, counting on from what came before this run.
            .setWhen(System.currentTimeMillis() - todayMs)
            .setShowWhen(true)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(openSip(context, RUNNING_ID))
            .addAction(0, "Stop", action(context, FocusActions.STOP))
            .build()
        notify(context, RUNNING_ID, notification)
    }

    fun clearRunning(context: Context) = NotificationManagerCompat.from(context).cancel(RUNNING_ID)

    fun reached(context: Context, title: String, text: String) {
        val notification = builder(context, CHANNEL_GOAL)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openSip(context, REACHED_ID))
            .build()
        notify(context, REACHED_ID, notification)
    }

    fun suggest(context: Context, words: GoalCoach.Words) {
        val notification = builder(context, CHANNEL_GOAL)
            .setContentTitle(words.title)
            .setContentText(words.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(words.text))
            .setAutoCancel(true)
            .setContentIntent(openSip(context, SUGGESTION_ID))
            .addAction(0, words.accept, action(context, FocusActions.ACCEPT))
            .addAction(0, words.keep, action(context, FocusActions.KEEP))
            .build()
        notify(context, SUGGESTION_ID, notification)
    }

    fun clearSuggestion(context: Context) = NotificationManagerCompat.from(context).cancel(SUGGESTION_ID)

    /** Opens Sip on the Focus tab. */
    private fun openSip(context: Context, id: Int): PendingIntent = PendingIntent.getActivity(
        context,
        id,
        Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_FOCUS, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(context: Context, what: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        what.hashCode(),
        Intent(context, FocusActions::class.java).setAction(what),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun builder(context: Context, channel: String) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_sip)
        .setColor(SipColors.Sand.toArgb())

    private fun notify(context: Context, id: Int, notification: android.app.Notification) {
        val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        if (allowed == PackageManager.PERMISSION_GRANTED) NotificationManagerCompat.from(context).notify(id, notification)
    }
}

/** A length of focus time: "25 min", "1 h 05". */
fun focusTime(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${(minutes % 60).toString().padStart(2, '0')}"
}

/** The buttons on Focus notifications. Not exported, so only Sip's own notifications reach it. */
class FocusActions : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val focus = context.sip.focus
        when (intent.action) {
            STOP -> focus.stop()
            ACCEPT -> focus.answer(accept = true)
            KEEP -> focus.answer(accept = false)
        }
    }

    companion object {
        const val STOP = "app.sip.sessions.focus.STOP"
        const val ACCEPT = "app.sip.sessions.focus.ACCEPT"
        const val KEEP = "app.sip.sessions.focus.KEEP"
    }
}
