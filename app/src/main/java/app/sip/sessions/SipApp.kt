package app.sip.sessions

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import app.sip.sessions.data.InstalledApps
import app.sip.sessions.data.SipSettings
import app.sip.sessions.data.SipStore
import app.sip.sessions.notify.NotificationLines
import app.sip.sessions.progress.ProgressRules
import app.sip.sessions.session.GroupState
import app.sip.sessions.session.StableClock
import app.sip.sessions.suggest.SuggestionRules
import app.sip.sessions.ui.releaseSeaArt
import app.sip.sessions.watcher.AppWatcherService
import app.sip.sessions.watcher.SessionNotifications
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.TimeZone

class SipApp : Application() {
    lateinit var store: SipStore
        private set
    lateinit var settings: SipSettings
        private set
    lateinit var apps: InstalledApps
        private set

    override fun onCreate() {
        super.onCreate()
        store = SipStore(this)
        settings = SipSettings(this)
        apps = InstalledApps(this)
        SessionNotifications.createChannels(this)
        // Someone already set up when suggestions arrived starts their first gap now.
        if (settings.onboarded) startSuggestions()
    }

    /** Setup is over, or was skipped. The first suggestion comes a few days from now. */
    fun finishSetup() {
        settings.onboarded = true
        startSuggestions()
    }

    private fun startSuggestions() {
        if (settings.nextSuggestionDay == null) settings.nextSuggestionDay = SuggestionRules.nextDay(today())
    }

    /** Invites the person to rethink a combination, in different words from last time. */
    fun showSuggestion() {
        val text = NotificationLines.suggestion(settings.lastSuggestionLine)
        settings.lastSuggestionLine = text.line
        SessionNotifications.suggestion(this, text)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Out of sight, Sip keeps only its small watcher. A lean background app is less likely to be killed.
        if (level >= TRIM_MEMORY_UI_HIDDEN) releaseSeaArt()
    }

    /** The timeline session rules run on, which phone clock changes can't move. */
    fun stableNow(): Long {
        val boots = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, 0)
        val elapsed = SystemClock.elapsedRealtime()
        val anchor = StableClock.anchor(settings.bootAnchor, boots, System.currentTimeMillis(), elapsed)
        if (anchor != settings.bootAnchor) settings.bootAnchor = anchor
        return StableClock.now(anchor, elapsed)
    }

    /** Emergency tokens left today. They come back at local midnight, and the stable clock keeps clock changes from bringing them back early. */
    fun emergencyTokensLeft(): Int =
        if (settings.emergencyTokenDay == tokenDay()) (EMERGENCY_TOKENS_A_DAY - settings.emergencyTokensUsed).coerceAtLeast(0) else EMERGENCY_TOKENS_A_DAY

    fun useEmergencyToken(): Boolean {
        if (emergencyTokensLeft() == 0) return false
        val day = tokenDay()
        settings.emergencyTokensUsed = if (settings.emergencyTokenDay == day) settings.emergencyTokensUsed + 1 else 1
        settings.emergencyTokenDay = day
        return true
    }

    private fun tokenDay(): Long = ProgressRules.dayOf(stableNow(), zoneOffsetMs())

    /** Today by the phone's clock, the day that usage and progress are filed under. */
    fun today(): Long = ProgressRules.dayOf(System.currentTimeMillis(), zoneOffsetMs())

    fun zoneOffsetMs(): Long = TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong()
}

/** How many emergency tokens each day brings. */
const val EMERGENCY_TOKENS_A_DAY = 2

/** The latest session state, shared from the watcher to any open screen. */
object LiveSession {
    val states = MutableStateFlow<Map<Long, GroupState>>(emptyMap())

    /** Groups a cover screen asks the watcher to open with one of today's emergency tokens. */
    val emergencyRequests = MutableSharedFlow<Long>(extraBufferCapacity = 1)

    /** Whether a cover screen is in front now. An app heard from behind it was redrawn, not opened. */
    var coverInFront = false
}

val Context.sip: SipApp get() = applicationContext as SipApp

fun Context.isWatcherEnabled(): Boolean {
    val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    if (TextUtils.isEmpty(enabled)) return false
    val watcher = ComponentName(this, AppWatcherService::class.java)
    return enabled.split(':').any { ComponentName.unflattenFromString(it) == watcher }
}
