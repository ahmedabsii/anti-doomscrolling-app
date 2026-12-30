package app.sip.sessions.watcher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.graphics.Rect
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.content.ContextCompat
import app.sip.sessions.LiveSession
import app.sip.sessions.cooldown.CooldownActivity
import app.sip.sessions.data.Group
import app.sip.sessions.notify.NotificationLines
import app.sip.sessions.progress.ProgressRules
import app.sip.sessions.session.SessionAction
import app.sip.sessions.session.SessionEngine
import app.sip.sessions.sip
import app.sip.sessions.suggest.SuggestionRules
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.compose.ui.unit.IntSize
import app.sip.sessions.ui.Sea
import app.sip.sessions.ui.releaseSeaArt
import app.sip.sessions.ui.warmSeaArt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.time.LocalTime
import kotlin.math.roundToInt

/** Reports which app is open to the session engine, and carries out what the engine decides. */
class AppWatcherService : AccessibilityService() {

    private val app get() = sip
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audio by lazy { getSystemService(AudioManager::class.java) }

    private var engine: SessionEngine? = null
    private var groups = emptyList<Group>()
    private var foreground: String? = null
    private var homePackage: String? = null
    private var screenInUse = true
    private var lastRealApp: String? = null
    private var floatingOwner: String? = null
    private var floatingAttempts = 0
    private val floatingCheck = Runnable {
        closeBlockedFloatingWindow()
        watchFloatingWindows()
    }
    private var chatsShown: Boolean? = null
    private var lookedAwayOnce = false
    private var arrivedInInstagram = false
    private var sentToChatsAt = 0L

    /** An attempt that was sent to Instagram's chats instead of the cover. It counts only if the chats never open. */
    private var attemptSentToChats = false
    private val instagramCheck = Runnable { checkInstagram() }
    private val countdown by lazy { CountdownOverlay(this) }
    private val countdownCheck = Runnable { watchFinalSeconds() }
    private var warmCover: Job? = null

    private val wake = Runnable { step { it.onTimerDue(now()) } }
    private val modeWatcher by lazy {
        AudioManager.OnModeChangedListener { syncCall() }
    }

    private val screenEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> setScreen(false)
                Intent.ACTION_SCREEN_ON -> if (!isLocked()) phoneInUse()
                Intent.ACTION_USER_PRESENT -> phoneInUse()
                // A day that ends while the phone is in use is looked back on at midnight. When it's locked, the
                // next unlock does it, so a win never chimes in the night.
                Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED ->
                    if (screenInUse && !isLocked()) checkTheDay()
            }
        }
    }

    override fun onServiceConnected() {
        Log.i(TAG, "connected")
        homePackage = app.apps.homePackage()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        // USER_PRESENT comes from System UI rather than the system itself, so a non-exported
        // receiver never gets it. These broadcasts are protected, so other apps can't fake them.
        ContextCompat.registerReceiver(this, screenEvents, filter, ContextCompat.RECEIVER_EXPORTED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audio.addOnModeChangedListener(mainExecutor, modeWatcher)
        }
        // No event announces an app that was already open when the watcher started, such as after an update.
        rootInActiveWindow?.packageName?.toString()?.takeIf(::isFullApp)?.let {
            foreground = it
            lastRealApp = it.takeIf { open -> open != packageName && open != homePackage }
            Log.i(TAG, "already open=$it")
        }
        loadEngine()
        scope.launch { app.store.groupRevision.drop(1).collect { reloadGroups() } }
        scope.launch { LiveSession.emergencyRequests.collect(::openForEmergency) }
        // The system can restart the watcher at night, so the look back waits until the phone is in use.
        if (screenInUse) checkTheDay()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            closeBlockedFloatingWindow()
            return
        }
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = event.packageName?.toString() ?: return
        // A window change while the phone is unlocked proves it's in use, even if a broadcast was missed.
        if (!screenInUse && !isLocked() && isPowered()) phoneInUse()
        if (packageName == foreground || !isFullApp(packageName)) return
        // Apps behind the screen send this too, such as the launcher refreshing while another app is open.
        // Only the window in front counts, or the open app would look closed and run untimed.
        val front = rootInActiveWindow?.packageName?.toString()
        if (front != null && front != packageName) {
            Log.i(TAG, "ignored $packageName behind $front")
            return
        }
        foreground = packageName
        // The cover has arrived under the countdown's veil, which can now lift.
        if (packageName == this.packageName) countdown.coverShown()
        if (packageName != this.packageName && packageName != homePackage) lastRealApp = packageName
        Log.i(TAG, "foreground=$packageName")
        handler.removeCallbacks(instagramCheck)
        chatsShown = null
        attemptSentToChats = false
        if (keepsChatsFree(packageName)) {
            // Decided once Instagram has drawn its screen, so a chat opened from a notification stays free.
            arrivedInInstagram = true
            handler.postDelayed(instagramCheck, ARRIVAL_SETTLE_MS)
            return
        }
        step { it.onForeground(packageName, now = now()) }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacks(wake)
        handler.removeCallbacks(floatingCheck)
        handler.removeCallbacks(instagramCheck)
        handler.removeCallbacks(countdownCheck)
        countdown.remove()
        scope.cancel()
        runCatching { unregisterReceiver(screenEvents) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) audio.removeOnModeChangedListener(modeWatcher)
        engine?.let { app.store.saveStates(it.states()) }
        super.onDestroy()
    }

    private fun now() = app.stableNow()

    private fun loadEngine() {
        groups = app.store.groups()
        val fresh = SessionEngine(groups.map(Group::rules), app.store.states())
        engine = fresh
        screenInUse = isPowered() && !isLocked()
        val time = now()
        val actions = buildList {
            if (!screenInUse) addAll(fresh.onScreen(false, time))
            if (isInCall()) addAll(fresh.onCall(true, time))
            // Instagram waits for the first look at its screen, so a chat open when the watcher starts stays free.
            addAll(fresh.onForeground(foreground?.takeUnless(::keepsChatsFree), now = time))
        }
        handle(actions)
        afterStep()
        chatsShown = null
        handler.removeCallbacks(instagramCheck)
        if (keepsChatsFree(foreground)) handler.post(instagramCheck)
    }

    private fun reloadGroups() {
        val before = groups.map(Group::id).toSet()
        engine?.let { handle(it.onTimerDue(now())) }
        engine?.let { app.store.saveStates(it.states()) }
        loadEngine()
        // A deleted group's "2 minutes left" or "ready" no longer means anything.
        (before - groups.map(Group::id).toSet()).forEach { SessionNotifications.clear(this, it) }
    }

    private fun step(event: (SessionEngine) -> List<SessionAction>) {
        val current = engine ?: return
        val actions = event(current)
        handle(actions)
        afterStep()
        // A suggestion held back by this cooldown can come now.
        if (actions.any { it is SessionAction.CooldownEnded }) suggestIfDue()
    }

    private fun handle(actions: List<SessionAction>) {
        val store = app.store
        val day = app.today()
        actions.forEach { action ->
            Log.i(TAG, action.toString())
            when (action) {
                is SessionAction.SessionStarted -> {
                    store.addSession(day, action.groupId)
                    // A new session means the "ready" news has been acted on.
                    SessionNotifications.clear(this, action.groupId)
                }
                is SessionAction.RecordUsage -> store.addUsage(day, action.groupId, action.packageName, action.ms)
                is SessionAction.WarnTwoMinutes -> warnTwoMinutes(action.groupId)
                is SessionAction.CooldownEnded -> announceReady(action.groupId)
                is SessionAction.StartCooldown -> {
                    // The cover has taken over from the warning.
                    SessionNotifications.clear(this, action.groupId)
                    store.addCooldown(day, action.groupId)
                    if (action.showSoothing) {
                        // The countdown dips to night and the cover opens unseen beneath it, its sea already cut during
                        // the countdown. A window animation would only add a slow fade on top, so there is none.
                        countdown.handOff()
                        warmCover = null
                        startActivity(CooldownActivity.soothing(this, action.groupId, action.endsAt), noAnimation())
                    }
                }
                is SessionAction.ShowBlocked -> showBlocked(action)
            }
        }
    }

    private fun afterStep() {
        val current = engine ?: return
        app.store.saveStates(current.states())
        LiveSession.states.value = current.states()
        watchFloatingWindows()
        watchFinalSeconds()
        handler.removeCallbacks(wake)
        val time = now()
        val next = listOfNotNull(
            current.nextDeadline(),
            (time + SAVE_INTERVAL_MS).takeIf { current.isRunning },
        ).minOrNull() ?: return
        handler.postDelayed(wake, (next - time).coerceAtLeast(MIN_WAKE_MS))
    }

    /**
     * Counts the last seconds of a running session down over the app, so the cover arrives gently. Leaving the
     * group, a chat, a locked screen or a call stops the session running, and the countdown lifts with it.
     */
    private fun watchFinalSeconds() {
        handler.removeCallbacks(countdownCheck)
        val current = engine
        val group = current?.runningGroupId
        val remaining = if (current != null && group != null) current.remainingMs(group, now()) else null
        when (val step = FinalCountdown.plan(remaining, isInCall())) {
            is CountdownStep.Show -> {
                countdown.show(step.endsInMs)
                warmCover()
            }
            is CountdownStep.LookAgain -> {
                countdown.hide()
                dropWarmCover()
                handler.postDelayed(countdownCheck, step.delayMs)
            }
            CountdownStep.Hide -> {
                countdown.hide()
                dropWarmCover()
            }
        }
    }

    /** Cuts the calm cover's sea during the countdown, so the cover opens already drawn on a slow phone. */
    private fun warmCover() {
        if (warmCover != null) return
        warmCover = scope.launch { runCatching { warmSeaArt(Sea.DAWN, screenSize()) } }
    }

    /** No cover is coming after all, so the art goes again and the watcher stays lean in the background. */
    private fun dropWarmCover() {
        val job = warmCover ?: return
        warmCover = null
        job.cancel()
        releaseSeaArt()
    }

    private fun screenSize(): IntSize {
        val windows = getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windows.maximumWindowMetrics.bounds
            return IntSize(bounds.width(), bounds.height())
        }
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windows.defaultDisplay.getRealMetrics(metrics)
        return IntSize(metrics.widthPixels, metrics.heightPixels)
    }

    private fun noAnimation(): Bundle = ActivityOptions.makeCustomAnimation(this, 0, 0).toBundle()

    private fun showBlocked(action: SessionAction.ShowBlocked) {
        val chatsOpen = keepsChatsFree(action.packageName)
        // An app that redraws behind its cover brings no new cover, so it adds no attempt.
        val attempt = (action.attempt && !LiveSession.coverInFront) || attemptSentToChats
        attemptSentToChats = false
        // Opening Instagram during a cooldown goes straight to the chats. Leaving them later shows the cover.
        val justSent = SystemClock.elapsedRealtime() - sentToChatsAt < SEND_TO_CHATS_GRACE_MS
        if (chatsOpen && arrivedInInstagram && !justSent && openInstagramChats()) {
            sentToChatsAt = SystemClock.elapsedRealtime()
            attemptSentToChats = attempt
            // Checked again on the next look, so a link Instagram ignores still ends at the cover.
            chatsShown = null
            return
        }
        startActivity(
            CooldownActivity.blocked(this, action.groupId, action.packageName, action.endsAt, chatsOpen, attempt),
        )
    }

    private fun openInstagramChats(): Boolean = runCatching {
        startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(InstagramScreens.CHATS_LINK))
                .setPackage(InstagramScreens.PACKAGE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        Log.i(TAG, "sent to instagram chats")
    }.isSuccess

    private fun keepsChatsFree(packageName: String?): Boolean =
        packageName == InstagramScreens.PACKAGE && groups.any { it.keepChatsFree && packageName in it.packages }

    /** Looks at Instagram's screen while it's open, and tells the engine when chats start or stop. */
    private fun checkInstagram() {
        if (foreground != InstagramScreens.PACKAGE || !screenInUse) return
        val root = rootInActiveWindow
        // A system dialog or the notification shade can be on top. Nothing changes until Instagram is back.
        if (root?.packageName == InstagramScreens.PACKAGE) {
            // Instagram keeps its other tabs loaded beside the one showing, so only views on screen count.
            val inChats = InstagramScreens.isChats { id ->
                root.findAccessibilityNodeInfosByViewId(InstagramScreens.viewId(id)).any(AccessibilityNodeInfo::isVisibleToUser)
            }
            // Just sent to the chats: the feed can still be showing while the inbox loads, so wait for it.
            val waitingForChats = !inChats && SystemClock.elapsedRealtime() - sentToChatsAt < SEND_TO_CHATS_GRACE_MS
            // Moving between a chat and its camera passes a moment that shows neither. Leaving the chats only
            // counts when the next look agrees, so that moment never brings the cover.
            val firstLookAway = !inChats && chatsShown == true && !lookedAwayOnce
            lookedAwayOnce = firstLookAway
            if (inChats != chatsShown && !waitingForChats && !firstLookAway) {
                chatsShown = inChats
                if (inChats) attemptSentToChats = false
                Log.i(TAG, "instagram chats=$inChats")
                step { it.onForeground(InstagramScreens.PACKAGE, exempt = inChats, now = now()) }
            }
            arrivedInInstagram = false
        }
        handler.postDelayed(instagramCheck, INSTAGRAM_CHECK_MS)
    }

    /** Spends one of today's tokens, if any are left, to open a cooling group for a short while. */
    private fun openForEmergency(groupId: Long) {
        val current = engine ?: return
        if (!current.canOpenForEmergency(groupId, now()) || !app.useEmergencyToken()) return
        Log.i(TAG, "emergency group=$groupId")
        step { it.onEmergency(groupId, now()) }
    }

    private fun blockedPackages(): Set<String> {
        val current = engine ?: return emptySet()
        val time = now()
        return groups
            .filter { (current.state(it.id).cooldownEndsAt ?: 0) > time && !current.isOpenForEmergency(it.id, time) }
            .flatMapTo(mutableSetOf()) { it.packages }
    }

    /** Keeps looking during a cooldown, so a window reopened later is caught too. */
    private fun watchFloatingWindows() {
        handler.removeCallbacks(floatingCheck)
        if (screenInUse && blockedPackages().isNotEmpty()) handler.postDelayed(floatingCheck, FLOATING_CHECK_MS)
    }

    private fun closeBlockedFloatingWindow() {
        val floating = windows.firstOrNull { it.isInPictureInPictureMode }
        if (floating == null) {
            floatingOwner = null
            floatingAttempts = 0
            return
        }
        val root = floating.root
        // Android often hides the real app behind a System UI stand-in, so remember where it came from.
        val named = root?.packageName?.toString()?.takeIf { it != SYSTEM_UI && isFullApp(it) && it != homePackage }
        val owner = floatingOwner ?: (named ?: lastRealApp).also { floatingOwner = it } ?: return
        val blocked = blockedPackages()
        if (owner !in blocked) return
        floatingAttempts++
        val dismissed = root?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS.id) == true
        Log.i(TAG, "floating owner=$owner rootPackage=${root?.packageName} attempt=$floatingAttempts dismissed=$dismissed")
        if (!dismissed || floatingAttempts > 1) swipeAway(floating)
        if (floatingAttempts == 1) showBlockFor(owner)
    }

    /** Backup for phones that ignore the dismiss action: drags the window to the bottom edge. */
    private fun swipeAway(window: AccessibilityWindowInfo) {
        val bounds = Rect().also(window::getBoundsInScreen)
        val metrics = resources.displayMetrics
        val path = Path().apply {
            moveTo(bounds.exactCenterX(), bounds.exactCenterY())
            lineTo(metrics.widthPixels / 2f, metrics.heightPixels - 8f)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, SWIPE_AWAY_MS)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private fun showBlockFor(packageName: String) {
        val current = engine ?: return
        val group = groups.firstOrNull { packageName in it.packages } ?: return
        val endsAt = current.state(group.id).cooldownEndsAt ?: return
        startActivity(CooldownActivity.blocked(this, group.id, packageName, endsAt))
    }

    private fun setScreen(inUse: Boolean) {
        screenInUse = inUse
        if (!inUse) attemptSentToChats = false
        step { it.onScreen(inUse, now()) }
        handler.removeCallbacks(instagramCheck)
        if (inUse && keepsChatsFree(foreground)) handler.post(instagramCheck)
    }

    private fun phoneInUse() {
        setScreen(true)
        checkTheDay()
    }

    /** What the watcher looks at when the phone comes into use, and each minute while it stays in use. */
    private fun checkTheDay() {
        reviewLastDay()
        suggestIfDue()
    }

    private fun isPowered() = getSystemService(PowerManager::class.java).isInteractive

    private fun syncCall() = step { it.onCall(isInCall(), now()) }

    private fun isInCall(): Boolean = audio.mode == AudioManager.MODE_IN_CALL ||
        audio.mode == AudioManager.MODE_IN_COMMUNICATION

    private fun isLocked() = getSystemService(KeyguardManager::class.java).isKeyguardLocked

    /** Keyboards, the notification shade and system pop-ups don't count as leaving an app. */
    private fun isFullApp(packageName: String): Boolean {
        if (packageName == this.packageName || packageName == homePackage) return true
        if (packageName == SYSTEM_UI || packageName == keyboardPackage()) return false
        return packageManager.getLaunchIntentForPackage(packageName) != null
    }

    private fun keyboardPackage(): String? =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')

    /** What the notifications call a group: the app itself when the group holds just one. */
    private fun notificationName(group: Group): String =
        NotificationLines.nameFor(group.name, group.packages.map(app.apps::label))

    private fun warnTwoMinutes(groupId: Long) {
        val group = groups.firstOrNull { it.id == groupId } ?: return
        val text = NotificationLines.warning(notificationName(group), app.settings.lastWarningLine)
        app.settings.lastWarningLine = text.line
        SessionNotifications.twoMinutesLeft(this, groupId, text)
    }

    private fun announceReady(groupId: Long) {
        val group = groups.firstOrNull { it.id == groupId } ?: return
        val text = NotificationLines.ready(notificationName(group), group.cooldownMs, group.sessionMs, app.settings.lastReadyLine)
        app.settings.lastReadyLine = text.line
        SessionNotifications.cooldownFinished(this, groupId, text)
    }

    /** Shows a suggestion to rethink a combination once one is due and the moment is right. */
    private fun suggestIfDue() {
        val current = engine ?: return
        val settings = app.settings
        if (!settings.onboarded) return
        val stableNow = now()
        val plan = SuggestionRules.plan(
            dueDay = settings.nextSuggestionDay,
            today = app.today(),
            time = LocalTime.now(),
            inUse = screenInUse && !isLocked(),
            hasGroups = groups.isNotEmpty(),
            coolingDown = groups.any { !current.canEdit(it.id, stableNow) },
        )
        if (plan.dueDay != settings.nextSuggestionDay) settings.nextSuggestionDay = plan.dueDay
        if (!plan.show) return
        Log.i(TAG, "suggestion, next due=${plan.dueDay}")
        app.showSuggestion()
    }

    /**
     * Once a new day begins, looks back on the last day the watcher saw and records it if it was calm. Days it
     * never saw, with the phone off or Sip switched off all day, earn no win. Only yesterday's win is announced.
     */
    private fun reviewLastDay() {
        val settings = app.settings
        val today = app.today()
        val lastReview = settings.lastReviewDay
        if (lastReview == today) return
        // After a small step back in the clock or time zone, wait for the day to come round, so no day is looked at twice.
        if (lastReview > today && lastReview - today <= 2) return
        settings.lastReviewDay = today
        // A clock that ran far ahead and came back leaves nothing to look back on.
        if (lastReview > today) return
        val first = app.store.firstDay() ?: return
        // Each look happens on a day the watcher saw, so the day of the last look is the one not looked back on yet.
        val day = if (lastReview == Long.MIN_VALUE) today - 1 else lastReview
        val won = recordWins(day, first)
        if (won.isEmpty() || day != today - 1) return
        val used = won.sumOf { it.second }
        val usual = won.sumOf { it.third }
        val percent = ProgressRules.percentLess(used, usual)
        val minutes = (used / 60_000.0).roundToInt()
        val where = won.singleOrNull()?.first ?: "your groups"
        SessionNotifications.win(
            this,
            "Calm waters, $percent% less",
            "Yesterday: $minutes min on $where, $percent% less than usual.",
        )
    }

    /** Records each group's win on [day], and returns each winner's name, time used and usual time. */
    private fun recordWins(day: Long, firstDay: Long): List<Triple<String, Long, Long>> = groups.mapNotNull { group ->
        val store = app.store
        val earlier = if (firstDay >= day) emptyList() else store.usageByDay(maxOf(firstDay, day - 7), day - 1, group.id)
        val used = store.usageByDay(day, day, group.id).single()
        if (!ProgressRules.isDailyWin(used, earlier)) return@mapNotNull null
        store.addWin(day, group.id)
        Triple(group.name, used, ProgressRules.usualMs(earlier))
    }

    private companion object {
        const val TAG = "SipWatcher"
        const val SYSTEM_UI = "com.android.systemui"
        const val SAVE_INTERVAL_MS = 15_000L
        const val MIN_WAKE_MS = 50L
        const val FLOATING_CHECK_MS = 1_000L
        const val SWIPE_AWAY_MS = 350L
        const val ARRIVAL_SETTLE_MS = 350L
        const val INSTAGRAM_CHECK_MS = 700L
        const val SEND_TO_CHATS_GRACE_MS = 3_000L
    }
}
