package app.sip.sessions.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.sip.sessions.firstrun.FirstRunRules
import app.sip.sessions.firstrun.Need
import app.sip.sessions.isWatcherEnabled
import app.sip.sessions.sip
import kotlinx.coroutines.delay

private const val PAGE_FADE_MS = 500
private const val TICK_MS = 1_500L
// Some phones take a moment to say that something was turned on.
private const val CHECK_EVERY_MS = 500L
// Android's page takes a moment to appear, and a second tap before then would open another on top.
private const val OPENING_MS = 1_000L

// Android 13 is the first to ask about notifications in a question of its own.
private val ASKS_ABOUT_NOTIFICATIONS = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

internal fun Need.isOn(context: Context): Boolean = when (this) {
    Need.BLOCKING -> context.isWatcherEnabled()
    Need.NOTIFICATIONS -> NotificationManagerCompat.from(context).areNotificationsEnabled()
    Need.BACKGROUND -> context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    Need.OVERLAY -> Settings.canDrawOverlays(context)
}

internal fun firstMissing(context: Context): Need? = FirstRunRules.firstMissing { it.isOn(context) }

/** Opens the Android page where this is turned on. */
internal fun Need.openSettings(context: Context) {
    val intent = when (this) {
        Need.BLOCKING -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        Need.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        Need.BACKGROUND -> Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        Need.OVERLAY -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri())
    }
    // A phone without that page still has App info.
    runCatching { context.startActivity(intent) }.onFailure { openAppInfo(context) }
}

internal fun openAppInfo(context: Context) =
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))

/** One thing to press. The words between stars are the ones to look for on the phone. */
internal class Press(val what: String, val note: String? = null)

/** What Sip says about one permission, in setup, on Home and in Settings. */
internal class Asking(
    val name: String,
    val title: String,
    val why: String,
    val button: String,
    val presses: List<Press>,
    /** Help for when the presses don't match the phone. */
    val lost: String,
    /** What was just turned on. */
    val nowOn: String,
    /** Finishes the sentence that starts "Sip needs" and its name, for someone who said "Not now". */
    val reason: String,
    /** What it does, under its name in Settings. */
    val purpose: String,
    /** Home's card when it's off, and what goes wrong until it's on. */
    val nowOff: String,
    val without: String,
)

internal val Need.asking: Asking
    get() = when (this) {
        Need.BLOCKING -> Asking(
            name = "Accessibility",
            title = "Turn on Sip, step by step",
            why = "Here’s exactly what to press.",
            button = "Open Accessibility settings",
            presses = listOf(
                Press("Tap *Open Accessibility settings* below."),
                Press("Tap *Downloaded apps*.", "On some phones it’s “Installed apps”, or Sip is already in the list."),
                Press("Tap *Sip*."),
                Press("Turn on the switch at the top.", "It may say “Use Sip”."),
                Press("Tap *Allow*, then go back to Sip.", "Android asks this for every app that uses Accessibility."),
            ),
            lost = "Can’t find Sip? Scroll to the bottom of the Accessibility page.",
            nowOn = "Sip is on",
            reason = "to know which app is open. It can’t time your sessions without it.",
            purpose = "Lets Sip know which app is open, and block it when time is up.",
            nowOff = "Accessibility is off",
            without = "Sip can’t time your sessions or block your apps.",
        )
        Need.NOTIFICATIONS -> Asking(
            name = "Notifications",
            title = "Let Sip speak up, softly",
            why = "Without this, your session ends with no warning, and you won’t know when your rest is over.",
            button = if (ASKS_ABOUT_NOTIFICATIONS) "Allow notifications" else "Open notification settings",
            presses = if (ASKS_ABOUT_NOTIFICATIONS) {
                listOf(Press("Tap *Allow notifications* below."), Press("Android asks if Sip can send notifications. Tap *Allow*."))
            } else {
                listOf(Press("Tap *Open notification settings* below."), Press("Turn on the first switch."), Press("Go back to Sip."))
            },
            lost = if (ASKS_ABOUT_NOTIFICATIONS) {
                "No question? Sip’s notification settings open instead. Turn on the first switch, then go back to Sip."
            } else {
                "The switch may be called “Allow notifications” or “Show notifications”."
            },
            nowOn = "Notifications are on",
            reason = "to tell you when your rest is over, and to warn you before longer sessions end.",
            purpose = "For “2 minutes left”, and when a cooldown is over.",
            nowOff = "Notifications are off",
            without = "Your session ends with no warning, and you won’t know when your rest is over.",
        )
        Need.BACKGROUND -> Asking(
            name = "Run in the background",
            title = "Keep Sip awake",
            why = "Phones close apps to save battery. Without this, Sip can fall asleep in the middle of your session.",
            button = "Open battery settings",
            presses = listOf(
                Press("Tap *Open battery settings* below."),
                Press("Scroll to *Sip* and tap it.", "Not in the list? Tap *Not optimized* at the top, then *All apps*."),
                Press(
                    "If you find *Allow background usage*, tap those words, then *Unrestricted*.",
                    "On some phones, *Unrestricted* is there straight away.",
                ),
                Press("If you’re given a choice instead, tap *Don’t optimize*, then *Done*."),
                Press("Go back to Sip."),
            ),
            lost = "Long list? It’s in alphabetical order, so look under S. If the words are different, pick the choice " +
                "that doesn’t limit Sip’s battery use.",
            nowOn = "Sip can run in the background",
            reason = "so your phone doesn’t close it in the middle of a session.",
            purpose = "Stops your phone closing Sip to save battery.",
            nowOff = "Run in the background is off",
            without = "Sip can fall asleep in the middle of your session.",
        )
        Need.OVERLAY -> Asking(
            name = "Show over other apps",
            title = "Let Sip show your rest screen",
            why = "So a calm screen can appear over an app the moment your session ends.",
            button = "Open the settings",
            presses = listOf(
                Press("Tap *Open the settings* below."),
                Press("Scroll to *Sip* and tap it.", "Some phones open Sip’s own page straight away."),
                Press("Turn on the switch."),
                Press("Go back to Sip."),
            ),
            lost = "Long list? It’s in alphabetical order, so look under S. Your phone may call this “Display over " +
                "other apps” or “Appear on top”.",
            nowOn = "Sip can show your rest screen",
            reason = "to show your rest screen the moment a session ends.",
            purpose = "Lets your rest screen appear the moment a session ends.",
            nowOff = "Show over other apps is off",
            without = "Your rest screen may not appear when your session ends.",
        )
    }

private val AUTO_LAUNCH = listOf(
    Press("Tap *Open App info* below."),
    Press("Tap *Battery usage*."),
    Press("Turn on *Allow background activity* and *Allow auto launch*."),
    Press("Go back to Sip."),
)

private sealed interface SetupPage {
    /** What Sip does with Accessibility, and the choice to agree. */
    data object Agree : SetupPage
    data class Ask(val need: Need) : SetupPage
    data class NowOn(val need: Need) : SetupPage
    data class Sorry(val need: Need) : SetupPage
    data object AutoLaunch : SetupPage
}

/** The permission a page waits for, or null if it waits for none. */
private val SetupPage.waitsFor: Need?
    get() = when (this) {
        SetupPage.Agree -> Need.BLOCKING
        is SetupPage.Ask -> need
        is SetupPage.Sorry -> need
        is SetupPage.NowOn, SetupPage.AutoLaunch -> null
    }

/**
 * Asks for what Sip needs, one page at a time, and moves on by itself as each is turned on. "Not now" leads to a page
 * that says kindly why Sip can't go on.
 *
 * With [only], it asks for just that one. Someone who already uses Sip is never held up, so "Not now" and Back then
 * leave through [onDone] too.
 */
@Composable
internal fun SetupScreen(only: Need? = null, onDone: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val settings = context.sip.settings
    val haptics = LocalHapticFeedback.current
    // These are kept if Android closes Sip while its settings are open, so the same steps are there on return.
    var agreed by rememberSaveable { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf<Need?>(null) }
    var missed by rememberSaveable { mutableStateOf<Need?>(null) }
    var couldAsk by rememberSaveable { mutableStateOf(false) }

    // Accessibility's settings never open before its first page is agreed to.
    fun pageFor(need: Need) = if (need == Need.BLOCKING && !agreed) SetupPage.Agree else SetupPage.Ask(need)
    fun next(): SetupPage? = when {
        only != null -> if (only.isOn(context)) null else pageFor(only)
        else -> firstMissing(context)?.let(::pageFor) ?: SetupPage.AutoLaunch.takeUnless { settings.autoLaunchPassed }
    }
    var page by remember { mutableStateOf(next() ?: only?.let(SetupPage::NowOn) ?: SetupPage.AutoLaunch) }
    fun moveOn() {
        missed = null
        next()?.let { page = it } ?: onDone()
    }
    fun refuse(need: Need) {
        if (only != null) onDone() else page = SetupPage.Sorry(need)
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        fun check() {
            val need = page.waitsFor ?: return
            if (!need.isOn(context)) return
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            page = SetupPage.NowOn(need)
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            check()
            delay(CHECK_EVERY_MS)
            check()
            // Back from settings, and it's still off.
            opened?.let { if (page == SetupPage.Ask(it)) missed = it }
            opened = null
            while (true) {
                delay(CHECK_EVERY_MS)
                check()
            }
        }
    }

    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Android stops asking once someone has said no twice, and then only its settings can turn them on.
        val answered = granted || couldAsk || canAskAgain(activity)
        if (!Need.NOTIFICATIONS.isOn(context) && (granted || !answered)) Need.NOTIFICATIONS.openSettings(context)
    }
    var openedAt by remember { mutableLongStateOf(-OPENING_MS) }
    fun once(open: () -> Unit) {
        val now = SystemClock.elapsedRealtime()
        if (now - openedAt < OPENING_MS) return
        openedAt = now
        open()
    }
    fun open(need: Need) = once {
        opened = need
        // Said afresh on return, so it's noticed the second time too.
        missed = null
        if (need == Need.NOTIFICATIONS && ASKS_ABOUT_NOTIFICATIONS) {
            couldAsk = canAskAgain(activity)
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            need.openSettings(context)
        }
    }

    val readingSteps = page == SetupPage.Ask(Need.BLOCKING)
    BackHandler(enabled = only != null || readingSteps || page is SetupPage.Sorry) {
        val current = page
        when {
            readingSteps -> {
                agreed = false
                page = SetupPage.Agree
            }
            current is SetupPage.Sorry -> page = pageFor(current.need)
            else -> onDone()
        }
    }

    AnimatedContent(
        targetState = if (page is SetupPage.Sorry) Sea.LOW_TIDE else Sea.DUSK,
        transitionSpec = { fadeIn(tween(PAGE_FADE_MS)) togetherWith ExitTransition.KeepUntilTransitionsFinished },
        label = "sea",
    ) { PaperSea(it) {} }
    AnimatedContent(
        targetState = page,
        transitionSpec = { fadeIn(tween(PAGE_FADE_MS)) togetherWith fadeOut(tween(PAGE_FADE_MS)) },
        label = "setup",
    ) { shown ->
        when (shown) {
            SetupPage.Agree -> AgreePage(
                counted = only == null,
                onAgree = {
                    agreed = true
                    page = SetupPage.Ask(Need.BLOCKING)
                },
                onNotNow = { refuse(Need.BLOCKING) },
            )
            is SetupPage.Ask -> AskPage(
                shown.need,
                counted = only == null,
                missed = missed == shown.need,
                onOpen = { open(shown.need) },
                onNotNow = { refuse(shown.need) },
            )
            is SetupPage.NowOn -> NowOnPage(shown.need, ::moveOn)
            is SetupPage.Sorry -> SorryPage(shown.need) { page = pageFor(shown.need) }
            SetupPage.AutoLaunch -> AutoLaunchPage(
                onOpen = { once { openAppInfo(context) } },
                onContinue = {
                    settings.autoLaunchPassed = true
                    // Something may have been turned off again while this page was open.
                    moveOn()
                },
            )
        }
    }
}

private fun canAskAgain(activity: Activity?): Boolean =
    ASKS_ABOUT_NOTIFICATIONS && activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true

/** A page of setup. Its words scroll if they must, and its two choices stay in reach below them. */
@Composable
private fun SetupPageLayout(
    over: String?,
    title: String,
    say: String,
    button: String,
    onButton: () -> Unit,
    other: String,
    onOther: () -> Unit,
    missed: Boolean = false,
    body: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    // The words that changed are at the top.
    LaunchedEffect(missed) { if (missed) scroll.animateScrollTo(0) }
    Column(Modifier.fillMaxSize().systemBarsPadding().settling().semantics { paneTitle = title }) {
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 22.dp).padding(top = 28.dp, bottom = 16.dp)) {
            if (over != null) Text(over, Modifier.rise(0).padding(bottom = 8.dp), color = SipColors.Muted, style = SipType.Caption)
            Text(title, Modifier.rise(1).semantics { heading() }, color = SipColors.Text, style = SipType.Headline)
            Text(
                say,
                Modifier.rise(2).padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = SipColors.Soft,
                style = SipType.Body,
            )
            Spacer(Modifier.height(22.dp))
            body()
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 8.dp, bottom = 10.dp).rise(4),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Pill(button, Modifier.fillMaxWidth(), onClick = onButton)
            PlainButton(other, onOther)
        }
    }
}

@Composable
private fun PlainButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = SipColors.Soft, style = SipType.Title)
    }
}

private fun countOf(need: Need) = "${need.ordinal + 1} of ${Need.entries.size}"

@Composable
private fun AgreePage(counted: Boolean, onAgree: () -> Unit, onNotNow: () -> Unit) {
    SetupPageLayout(
        over = if (counted) countOf(Need.BLOCKING) else null,
        title = "Let Sip know which app is open",
        say = "So it can time your sessions, and block the app when time is up.",
        button = "I agree, show me how",
        onButton = onAgree,
        other = "Not now",
        onOther = onNotNow,
    ) {
        PaperCard(Modifier.fillMaxWidth().rise(3)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("How it works", color = SipColors.Text, style = SipType.Title)
                Text(
                    "Sip uses Android’s Accessibility service to know which app is open and block it when your time is " +
                        "up. In Instagram, it also checks which screen is open, so your chats stay free. During a rest, " +
                        "it closes a resting app’s floating window.",
                    color = SipColors.Soft,
                    style = SipType.Body,
                )
                Text(
                    "It never reads or saves your messages. Sip keeps how long you use the apps you choose, and how often " +
                        "you try to open them during a rest. That stays on this phone, and Sip has no internet access.",
                    color = SipColors.Soft,
                    style = SipType.Body,
                )
            }
        }
    }
}

@Composable
private fun AskPage(need: Need, counted: Boolean, missed: Boolean, onOpen: () -> Unit, onNotNow: () -> Unit) {
    val asking = need.asking
    SetupPageLayout(
        over = if (counted) countOf(need) else null,
        title = asking.title,
        say = if (missed) "It isn’t on yet. Here are the steps again." else asking.why,
        button = asking.button,
        onButton = onOpen,
        other = "Not now",
        onOther = onNotNow,
        missed = missed,
    ) {
        Presses(asking.presses, asking.lost)
    }
}

@Composable
private fun AutoLaunchPage(onOpen: () -> Unit, onContinue: () -> Unit) {
    SetupPageLayout(
        over = "One more thing for some phones",
        title = "Does your phone have “Auto launch”?",
        say = "Some phones, like realme, close apps anyway. If yours has these switches, turn both on for Sip.",
        button = "Continue",
        onButton = onContinue,
        other = "Open App info",
        onOther = onOpen,
    ) {
        Presses(AUTO_LAUNCH, "Can’t find these? Your phone may not have them. Just continue.")
    }
}

@Composable
private fun Presses(presses: List<Press>, lost: String) {
    Column(Modifier.rise(3), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        presses.forEachIndexed { index, press ->
            Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                // Grows with large text, so the number is never cut.
                Box(Modifier.sizeIn(minWidth = 28.dp, minHeight = 28.dp).clip(CircleShape).background(SipColors.Sea), contentAlignment = Alignment.Center) {
                    Text("${index + 1}", color = SipColors.Text, style = SipType.Caption, fontWeight = FontWeight.Medium)
                }
                Column(Modifier.weight(1f).padding(top = 3.dp)) {
                    Text(starred(press.what), color = SipColors.Soft, style = SipType.Body)
                    if (press.note != null) Text(starred(press.note), color = SipColors.Muted, style = SipType.Caption)
                }
            }
        }
        Text(lost, Modifier.padding(top = 4.dp), color = SipColors.Muted, style = SipType.Caption)
    }
}

/** Makes the words between stars stand out, since they're the ones to look for. */
private fun starred(text: String): AnnotatedString = buildAnnotatedString {
    text.split('*').forEachIndexed { index, part ->
        if (index % 2 == 1) withStyle(SpanStyle(color = SipColors.Text, fontWeight = FontWeight.SemiBold)) { append(part) } else append(part)
    }
}

@Composable
private fun NowOnPage(need: Need, onDone: () -> Unit) {
    val moveOn by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        delay(TICK_MS)
        moveOn()
    }
    val said = need.asking.nowOn
    Column(
        Modifier.fillMaxSize().systemBarsPadding().settling().padding(horizontal = 30.dp).semantics { paneTitle = said },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.rise(0).size(92.dp).clip(CircleShape).background(SipColors.Sea), contentAlignment = Alignment.Center) {
            SipIcon(Glyph.CHECK, SipColors.Text, 46.dp)
        }
        Spacer(Modifier.height(18.dp))
        Text(said, Modifier.rise(1), color = SipColors.Text, style = SipType.Value, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SorryPage(need: Need, onTurnOn: () -> Unit) {
    val title = "We’re sorry to stop here."
    val asking = need.asking
    Column(
        Modifier.fillMaxSize().systemBarsPadding().settling().padding(horizontal = 30.dp).semantics { paneTitle = title },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ScrollingWords(Arrangement.spacedBy(14.dp, Alignment.CenterVertically), ends = 24.dp) {
            Text(title, Modifier.rise(0).semantics { heading() }, color = SipColors.Text, style = SipType.Headline, textAlign = TextAlign.Center)
            SorryLine("Sip needs “${asking.name}” ${asking.reason}", 1)
            SorryLine("Everything Sip keeps stays on your phone.", 2)
        }
        Pill("Turn it on", Modifier.rise(3), onClick = onTurnOn)
        Text(
            "Whenever you’re ready, we’ll be here.",
            Modifier.padding(top = 14.dp, bottom = 24.dp).rise(4),
            color = SipColors.Muted,
            style = SipType.Caption,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SorryLine(text: String, order: Int) =
    Text(text, Modifier.rise(order), color = SipColors.Soft, style = SipType.Body.balanced(), textAlign = TextAlign.Center)
