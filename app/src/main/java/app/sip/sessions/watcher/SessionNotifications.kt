package app.sip.sessions.watcher

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import androidx.annotation.RawRes
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.sip.sessions.MainActivity
import app.sip.sessions.R
import app.sip.sessions.notify.NotificationText
import app.sip.sessions.ui.SipColors

object SessionNotifications {

    // Android fixes a channel's sound when it's made, so a new sound needs a new channel.
    private const val CHANNEL_WARNING = "time_running_out"
    private const val CHANNEL_READY = "cooldown_over"
    private const val CHANNEL_WINS = "calm_days"
    private const val CHANNEL_SUGGESTIONS = "suggestions"
    // Made by earlier versions. Some held their sound by a resource number, which moves when sounds are added,
    // so they could play the wrong chime.
    private val OLD_CHANNELS = listOf(
        "sessions", "wins_quiet", "wins", "session_warning", "session_ready",
        // Focus's channels, while it's parked. See parked/focus.
        "focus_goal", "focus_running", "daily_goal",
    )
    private const val WIN_ID = 1
    // 2 to 4 belong to Focus's notifications.
    private const val SUGGESTION_ID = 5

    private const val WARNING_LIFETIME_MS = 2 * 60_000L
    private const val READY_LIFETIME_MS = 60 * 60_000L

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_WARNING, "Time running out", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "“2 minutes left”, with a single soft bowl."
                    setSound(sound(context, R.raw.chime_warning), attributes)
                },
                NotificationChannel(CHANNEL_READY, "Cooldown over", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "When a group is ready again, with two rising bowls."
                    setSound(sound(context, R.raw.chime_ready), attributes)
                },
                NotificationChannel(CHANNEL_WINS, "Wins", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(sound(context, R.raw.chime_win), attributes)
                },
                NotificationChannel(CHANNEL_SUGGESTIONS, "Suggestions", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "An invitation to rethink your limits every few days, with two rising bowls."
                    setSound(sound(context, R.raw.chime_ready), attributes)
                },
            ),
        )
        OLD_CHANNELS.forEach(manager::deleteNotificationChannel)
    }

    /** Clears itself when the time is up, since by then the cover has taken over. */
    fun twoMinutesLeft(context: Context, groupId: Long, text: NotificationText) =
        post(context, idFor(groupId), CHANNEL_WARNING, text, WARNING_LIFETIME_MS)

    /** Clears itself after an hour, or as soon as the group's next session starts. */
    fun cooldownFinished(context: Context, groupId: Long, text: NotificationText) =
        post(context, idFor(groupId), CHANNEL_READY, text, READY_LIFETIME_MS)

    /** Takes away whatever the group is showing, once it no longer fits, such as a warning when the cover arrives. */
    fun clear(context: Context, groupId: Long) = NotificationManagerCompat.from(context).cancel(idFor(groupId))

    fun win(context: Context, title: String, text: String) {
        val tap = openOnTap(context, WIN_ID) { putExtra(MainActivity.EXTRA_CELEBRATE, true) }
        post(context, WIN_ID, CHANNEL_WINS, NotificationText(title, text, text), lifetimeMs = null, tap = tap)
    }

    /** Stays until it's tapped, which opens Sip's home screen, or swiped away. A newer one takes its place and chimes again. */
    fun suggestion(context: Context, text: NotificationText) = post(
        context,
        SUGGESTION_ID,
        CHANNEL_SUGGESTIONS,
        text,
        lifetimeMs = null,
        tap = openOnTap(context, SUGGESTION_ID),
        alertOnce = false,
    )

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /**
     * A sound's address by its name, such as android.resource://app.sip.sessions/raw/chime_ready. A channel keeps the
     * address forever, and unlike a resource number, a name doesn't move when other sounds are added.
     */
    fun sound(context: Context, @RawRes raw: Int): Uri =
        Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/raw/${context.resources.getResourceEntryName(raw)}")

    private fun idFor(groupId: Long) = 1000 + groupId.toInt()

    /** Tapping clears the notification and opens Sip, on the home screen unless [extras] say otherwise. */
    private fun openOnTap(context: Context, id: Int, extras: Intent.() -> Unit = {}): PendingIntent = PendingIntent.getActivity(
        context,
        id,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .apply(extras),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Tapping only clears the notification. It never opens Sip, or anything else. */
    private fun dismissOnTap(context: Context, id: Int): PendingIntent = PendingIntent.getBroadcast(
        context,
        id,
        Intent(context, NotificationTap::class.java).putExtra(NotificationTap.EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun post(
        context: Context,
        id: Int,
        channel: String,
        text: NotificationText,
        lifetimeMs: Long?,
        tap: PendingIntent = dismissOnTap(context, id),
        alertOnce: Boolean = true,
    ) {
        val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        if (allowed != PackageManager.PERMISSION_GRANTED) return
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_sip)
            .setColor(SipColors.Sand.toArgb())
            .setContentTitle(text.title)
            .setContentText(text.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text.text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setOnlyAlertOnce(alertOnce)
            .setContentIntent(tap)
            .apply { if (lifetimeMs != null) setTimeoutAfter(lifetimeMs) }
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}

/** Clears a session notification when it's tapped. Only Sip's own notifications can reach it. */
class NotificationTap : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(EXTRA_ID, 0)
        if (id != 0) NotificationManagerCompat.from(context).cancel(id)
    }

    companion object {
        const val EXTRA_ID = "id"
    }
}
