package app.sip.sessions.ui

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.delay

/** The intro's pages, in order: what Sip is called, why it exists, how it works, and what stays free. */
private enum class IntroPage(val sea: Sea) {
    NAME(Sea.WELCOME),
    MISSION(Sea.MORNING),
    IDEA(Sea.DAWN),
    CHATS(Sea.LOW_TIDE),
}

private const val PULL_PX = 140f
private const val SEA_FADE_MS = 500
private const val WORDS_FADE_MS = 380
private val WORDS_DRIFT = 22.dp
// A page stays at least this long, so a double tap can't slip past one unseen.
private const val PAGE_REST_MS = 550L
private const val DEMO_CYCLE_MS = 9_500
// How much of the demo's cycle the session takes, and where in it the water has run out and come back.
private const val SESSION_SHARE = 0.48f
private const val DRAINED_AT = 0.44f
private const val REFILLED_AT = 0.94f

/** Turns one page for each swipe, however long the swipe. */
private class PageSwipe(private val turnBy: (Int) -> Unit) : NestedScrollConnection {
    private var pulled = 0f
    private var turned = false
    private var scrolled = false

    fun begin() {
        pulled = 0f
        turned = false
        scrolled = false
    }

    fun pull(drag: Float) {
        pulled += drag
        if (turned || abs(pulled) < PULL_PX) return
        turned = true
        turnBy(if (pulled < 0) 1 else -1)
    }

    /** Words too tall for the screen scroll first. Only a swipe that finds no more to read turns the page. */
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (consumed.y != 0f) scrolled = true
        if (scrolled) return Offset.Zero
        pull(available.y)
        return available
    }
}

/**
 * The intro, tapped or swiped up a page at a time. Shown before setup, and again from Settings, where [replay]
 * makes the last step a plain "Done" and Back leaves from the first page. [onSessionEnd] is told once, as the
 * example session runs out.
 */
@Composable
internal fun IntroScreen(replay: Boolean, onSessionEnd: () -> Unit, onDone: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    var rested by remember { mutableIntStateOf(-1) }
    var sessionEnded by remember { mutableStateOf(false) }
    val pages = IntroPage.entries
    val last = pages.lastIndex
    val haptics = LocalHapticFeedback.current
    val screen = LocalWindowInfo.current.containerSize
    val drift = with(LocalDensity.current) { WORDS_DRIFT.roundToPx() }
    fun turnTo(next: Int) {
        if (rested != index || next !in 0..last) return
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        index = next
    }
    val swipe = remember { PageSwipe { by -> turnTo(index + by) } }
    BackHandler(enabled = index > 0 || replay) { if (index > 0) turnTo(index - 1) else onDone() }
    LaunchedEffect(index) {
        delay(PAGE_REST_MS)
        rested = index
        // The next sea is cut ahead, so it's there the moment the page turns.
        if (index < last && screen.width > 0) warmSeaArt(pages[index + 1].sea, screen)
    }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    swipe.begin()
                }
            }
            .pointerInput(Unit) { detectVerticalDragGestures { _, drag -> swipe.pull(drag) } }
            .nestedScroll(swipe)
            .then(
                // The last page ends with a button, and only that moves on.
                if (index == last) {
                    Modifier
                } else {
                    Modifier.clickable(remember { MutableInteractionSource() }, null, onClickLabel = "next page") { turnTo(index + 1) }
                },
            ),
    ) {
        AnimatedContent(
            targetState = pages[index],
            transitionSpec = { fadeIn(tween(SEA_FADE_MS)) togetherWith ExitTransition.KeepUntilTransitionsFinished },
            label = "sea",
        ) { page ->
            PaperSea(page.sea) { if (page == IntroPage.NAME) FootShade() }
        }
        AnimatedContent(
            targetState = index,
            transitionSpec = {
                val on = targetState > initialState
                // The new words rise by themselves. The old ones drift the way the page was turned.
                EnterTransition.None togetherWith
                    (fadeOut(tween(WORDS_FADE_MS)) + slideOutVertically(tween(WORDS_FADE_MS)) { if (on) -drift else drift })
            },
            label = "words",
        ) { shown ->
            Column(
                Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // With large text on a small phone the words scroll, so the way on below them is never pushed out.
                BoxWithConstraints(Modifier.weight(1f)) {
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        when (pages[shown]) {
                            IntroPage.NAME -> NamePage()
                            IntroPage.MISSION -> MissionPage()
                            IntroPage.IDEA -> IdeaPage {
                                if (!sessionEnded) onSessionEnd()
                                sessionEnded = true
                            }
                            IntroPage.CHATS -> ChatsPage()
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                PageDots(shown, pages.size)
                if (shown < last) {
                    SwipeUpHint("Tap or swipe up")
                } else {
                    DoneButton(if (replay) "Done" else "Set up Sip", Modifier.settling().rise(3), onDone)
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

/** Darkens the busy front of the welcome sea, so the words over it stay easy to read. */
@Composable
private fun FootShade() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier.fillMaxWidth().fillMaxHeight(0.48f)
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.55f to SipColors.Night.copy(alpha = 0.82f), 1f to SipColors.Night.copy(alpha = 0.82f))),
        )
    }
}

@Composable
private fun ColumnScope.NamePage() {
    Spacer(Modifier.height(44.dp))
    Text("sip", Modifier.rise(0), color = SipColors.Text, style = SipType.Hero.copy(fontSize = 62.sp, lineHeight = 68.sp), fontWeight = FontWeight.SemiBold)
    Text("A little at a time.", Modifier.rise(1), color = SipColors.Soft, style = SipType.Body)
    Spacer(Modifier.weight(1f))
    IntroHeadline("Social media in sips,", 2)
    IntroHeadline("not binges.", 3)
    Spacer(Modifier.height(22.dp))
}

@Composable
private fun ColumnScope.MissionPage() {
    // The morning sea sits high on this page, so the words go below it.
    Spacer(Modifier.weight(1.8f))
    IntroHeadline("Feeds never end.", 0)
    IntroHeadline("Your time does.", 1)
    IntroLine("We’re here to help you scroll less, and live more.", 2)
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.IdeaPage(onSessionEnd: () -> Unit) {
    Spacer(Modifier.height(44.dp))
    IntroHeadline("Sip, then rest.", 0)
    IntroLine("Short sessions, with a real rest after each one.", 1)
    Spacer(Modifier.height(28.dp))
    TideDemo(Modifier.rise(2), onSessionEnd)
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.ChatsPage() {
    Spacer(Modifier.height(36.dp))
    IntroHeadline("Your chats stay open.", 0)
    IntroLine("On Instagram, only the feed rests. Your messages never do.", 1)
    Spacer(Modifier.height(22.dp))
    ChatsDemo(Modifier.rise(2))
    Spacer(Modifier.weight(1f))
}

@Composable
private fun IntroHeadline(text: String, order: Int) =
    Text(text, Modifier.rise(order), color = SipColors.Text, style = SipType.Headline, textAlign = TextAlign.Center)

@Composable
private fun IntroLine(text: String, order: Int) = Text(
    text,
    Modifier.padding(top = 12.dp).widthIn(max = 300.dp).rise(order),
    color = SipColors.Soft,
    style = SipType.Body.balanced(),
    textAlign = TextAlign.Center,
)

/** Evens out the lines, so a centred sentence never leaves one word alone at its end. */
private fun TextStyle.balanced(): TextStyle = copy(lineBreak = LineBreak.Heading)

/** A session that drains, then a cooldown that fills back up, on a loop. [onSessionEnd] is told the first time it drains. */
@Composable
private fun TideDemo(modifier: Modifier, onSessionEnd: () -> Unit) {
    // With animations off, one still picture names both halves.
    val still = remember { !ValueAnimator.areAnimatorsEnabled() }
    val cycle = remember { Animatable(if (still) 0.2f else 0f) }
    LaunchedEffect(Unit) {
        if (still) return@LaunchedEffect
        // Waits for the card to rise into place before the water moves.
        delay(1_100)
        cycle.animateTo(SESSION_SHARE, tween((DEMO_CYCLE_MS * SESSION_SHARE).toInt(), easing = LinearEasing))
        onSessionEnd()
        cycle.animateTo(1f, tween((DEMO_CYCLE_MS * (1f - SESSION_SHARE)).toInt(), easing = LinearEasing))
        cycle.snapTo(0f)
        cycle.animateTo(1f, infiniteRepeatable(tween(DEMO_CYCLE_MS, easing = LinearEasing)))
    }
    val at = cycle.value
    val resting = at >= SESSION_SHARE
    PaperCard(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "A 10-minute session, then a 30-minute cooldown" }) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val name = when {
                    still -> "10-minute session, then a 30-minute cooldown"
                    resting -> "30-minute cooldown"
                    else -> "10-minute session"
                }
                Text(name, color = SipColors.Text, style = SipType.Title, modifier = Modifier.weight(1f))
                if (!still) Text(if (resting) "resting" else "open", color = SipColors.Muted, style = SipType.Caption)
            }
            Spacer(Modifier.height(14.dp))
            val fraction = if (resting) (at - SESSION_SHARE) / (REFILLED_AT - SESSION_SHARE) else 1f - at / DRAINED_AT
            Box(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(SipColors.Fill)) {
                Box(
                    Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight()
                        .background(if (resting) lerp(SipColors.Sand, SipColors.Deep, 0.4f) else SipColors.Sea),
                )
            }
        }
    }
}

/** A feed that goes to rest under a calm sheet while the chat below it carries on. Sip's own drawing, not Instagram's screens. */
@Composable
private fun ChatsDemo(modifier: Modifier) {
    val sheet = remember { Animatable(1f) }
    LaunchedEffect(Unit) { sheet.animateTo(0f, tween(1_500, delayMillis = 1_700, easing = CubicBezierEasing(0.3f, 0.6f, 0.3f, 1f))) }
    PaperCard(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "The feed is resting, with a Back to chats button, while a chat with Maya carries on" }) {
        Box(Modifier.fillMaxWidth().height(138.dp).clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).clipToBounds()) {
            Column(Modifier.padding(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(2) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        repeat(3) { column -> Post(warm = (row * 3 + column) % 2 == 1, Modifier.weight(1f)) }
                    }
                }
            }
            Column(
                Modifier.fillMaxSize().graphicsLayer { translationY = size.height * sheet.value }
                    .background(Brush.verticalGradient(listOf(SipColors.Night.copy(alpha = 0.95f), SipColors.Deep))),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("The feed is resting", color = SipColors.Text, style = SipType.Body)
                Spacer(Modifier.height(10.dp))
                Box(Modifier.clip(CircleShape).background(SipColors.Sea).padding(horizontal = 20.dp, vertical = 9.dp)) {
                    Text("Back to chats", color = SipColors.Text, style = SipType.Title)
                }
            }
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(SipColors.Sand), contentAlignment = Alignment.Center) {
                    Text("M", color = SipColors.Night, style = SipType.Caption, fontWeight = FontWeight.Medium)
                }
                Text("Maya", color = SipColors.Text, style = SipType.Title)
            }
            Bubble("Dinner at 8?", mine = false)
            Bubble("Yes! See you there", mine = true)
            TypingBubble()
        }
    }
}

@Composable
private fun Post(warm: Boolean, modifier: Modifier) {
    val colors = if (warm) {
        listOf(lerp(SipColors.Sand, SipColors.Deep, 0.3f), lerp(SipColors.Sand, SipColors.Deep, 0.7f))
    } else {
        listOf(lerp(SipColors.Sea, SipColors.Mist, 0.3f), SipColors.Sea)
    }
    Box(modifier.height(65.dp).clip(RoundedCornerShape(4.dp)).background(Brush.linearGradient(colors)))
}

@Composable
private fun Bubble(text: String, mine: Boolean) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.clip(RoundedCornerShape(18.dp)).background(if (mine) SipColors.Sea else SipColors.Fill).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text(text, color = SipColors.Text, style = SipType.Body)
        }
    }
}

@Composable
private fun TypingBubble() {
    val beat by rememberInfiniteTransition(label = "typing").animateFloat(
        0f,
        3f,
        infiniteRepeatable(tween(1_500, easing = LinearEasing), RepeatMode.Restart),
        label = "beat",
    )
    Row(
        Modifier.clip(RoundedCornerShape(18.dp)).background(SipColors.Fill).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        repeat(3) { dot ->
            Box(Modifier.size(7.dp).graphicsLayer { alpha = if (beat.toInt() == dot) 1f else 0.4f }.clip(CircleShape).background(SipColors.Mist))
        }
    }
}

@Composable
private fun DoneButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.clip(CircleShape).background(SipColors.Sea).clickable(onClick = onClick).padding(horizontal = 32.dp, vertical = 14.dp)) {
        Text(label, color = SipColors.Text, style = SipType.Title)
    }
}

/** Shows how far along the intro is, with the current page drawn longer. */
@Composable
private fun PageDots(current: Int, count: Int) {
    Row(
        Modifier.padding(bottom = 14.dp).clearAndSetSemantics { contentDescription = "Page ${current + 1} of $count" },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(count) { index ->
            Box(
                Modifier.size(if (index == current) 16.dp else 6.dp, 6.dp).clip(CircleShape)
                    .background(if (index == current) SipColors.Sand else SipColors.Line),
            )
        }
    }
}
