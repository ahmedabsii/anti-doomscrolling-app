package app.sip.sessions.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.sip.sessions.firstrun.Spotlight
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val DIM = Color(0xCC040F15)
private val CARD_TEXT = Color(0xFF2C4650)
private val GlideEasing = CubicBezierEasing(0.45f, 0f, 0.2f, 1f)
private const val GLIDE_MS = 750
// The card starts to rise partway through the glide, and is there to use as the light lands.
private const val CARD_AFTER_MS = 300L
private const val CARD_TAKES_MS = 450L
private const val BREATH_MS = 2_500
private const val LEAVE_MS = 350
private const val SWELL_MS = 160
private const val SWELL_TO = 1.03f

private val BREATH_ROOM = 3.5.dp
private val SMALL_TARGET = 70.dp
private val SMALL_ROOM = 2.dp
private val LIT_ROOM = 8.dp
private val LIT_EDGE = 6.dp
private val CARD_GAP = 16.dp
private val CARD_EDGE = 10.dp
private val CARD_WIDTH = 460.dp
private const val LAST_CARD_AT = 0.4f
private const val LARGE_TEXT = 1.3f

/** The room a list leaves below itself for the tour's card, besides the card's own height. */
internal val ROOM_AROUND_CARD = LIT_ROOM + CARD_GAP + CARD_EDGE

private class Words(val title: String, val detail: String? = null, val button: String? = null, val hint: String? = null)

private val Spotlight.words: Words
    get() = when (this) {
        Spotlight.CREATE -> Words("Tap + to make your first group", "A group is a few apps that share one timer.", hint = "Tap the +")
        Spotlight.TIMES -> Words(
            "Choose your session and cooldown",
            "10 minutes in, 30 minutes of rest is a good start. You can change it later.",
            button = "Continue",
        )
        Spotlight.APPS -> Words("Pick the apps that pull you in", "One is enough to begin.", button = "Continue")
        Spotlight.SAVE -> Words("That’s it. Save your group.", hint = "Tap the tick")
        Spotlight.GROUP -> Words("Your session time shows here", "It only runs down while you’re in these apps.", hint = "Tap anywhere")
        // True for a session of any length: the shortest ones end with no warning first.
        Spotlight.READY -> Words(
            "You’re ready.",
            "Now open one of your apps. When your time is up, a calm screen tells you it’s time to rest.",
            button = "Let’s go",
        )
    }

/** Where the tour is, and what's under its light. The screens it passes over report their own places. */
internal class TourState(start: Spotlight) {
    var step by mutableStateOf(start)
        private set

    /** Whether this step's card has arrived. Until then nothing can be touched, so a double tap can't skip a step. */
    var live by mutableStateOf(false)

    /** The group being made. The tour holds it, so going back to an earlier spotlight loses nothing. */
    val draft = GroupDraft(name = "Social")

    /** Touches that landed outside the light. Each makes the card swell a little. */
    var misses by mutableIntStateOf(0)

    var cardHeight by mutableIntStateOf(0)
    var card = Rect.Zero
    val targets = mutableStateMapOf<Spotlight, Rect>()

    fun moveTo(next: Spotlight) {
        live = false
        step = next
    }

    /** Moves on from a step that ends with a button or a tap anywhere. The others end by using what's lit. */
    fun next() {
        if (!live) return
        when (step) {
            Spotlight.TIMES -> moveTo(Spotlight.APPS)
            Spotlight.APPS -> moveTo(Spotlight.SAVE)
            Spotlight.GROUP -> moveTo(Spotlight.READY)
            Spotlight.CREATE, Spotlight.SAVE, Spotlight.READY -> Unit
        }
    }

    /** The group on Home is only for looking at, so there even a tap on it moves on. */
    fun lets(at: Offset): Boolean = live && (card.contains(at) || (step != Spotlight.GROUP && targets[step]?.contains(at) == true))
}

/** Marks what a step of the tour lights up. */
internal fun Modifier.tourTarget(tour: TourState?, step: Spotlight): Modifier =
    if (tour == null) this else onGloballyPositioned { tour.targets[step] = it.boundsInRoot() }

/** During the tour, a screen reader finds this only at the given [steps]. Touches are held back by [onlyInTheLight]. */
internal fun Modifier.onlyLitAt(tour: TourState?, vararg steps: Spotlight): Modifier =
    if (tour == null || tour.step in steps) this else clearAndSetSemantics {}

/** Lets touches through only where the tour's light is, and on its card. */
internal fun Modifier.onlyInTheLight(tour: TourState): Modifier = pointerInput(tour) {
    awaitEachGesture {
        val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val live = tour.live
        val allowed = tour.lets(first.position)
        if (!allowed) first.consume()
        var cancelled = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            // Android took the touch over, such as for its Back swipe.
            cancelled = event.changes.any { it.isConsumed }
            // A second finger outside the light is held back too.
            event.changes.forEach { if (!allowed || (it.changedToDown() && !tour.lets(it.position))) it.consume() }
        } while (event.changes.any { it.pressed })
        if (allowed || !live || cancelled) return@awaitEachGesture
        if (tour.step == Spotlight.GROUP) tour.next() else tour.misses++
    }
}

/**
 * Dims the screen below it but for one thing at a time, with a card beside it saying what to do. [onReady] is told
 * when the closing card appears, and [onFinish] when its button is pressed.
 */
@Composable
internal fun TourOverlay(tour: TourState, onReady: () -> Unit, onFinish: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val page = LocalWindowInfo.current.containerSize.let { Size(it.width.toFloat(), it.height.toFloat()) }
    val still = remember { animationsOff() }
    val dim = remember { Animatable(0f) }
    LaunchedEffect(Unit) { dim.animateTo(1f, tween(GLIDE_MS)) }

    // The closing card has nothing to light. Between two screens the light stays where it was until the next place is known.
    val place = if (tour.step == Spotlight.READY) Rect(Offset(page.width / 2, page.height * LAST_CARD_AT), 0f) else tour.targets[tour.step]
    val last = remember { mutableStateOf<Rect?>(null) }
    LaunchedEffect(place) { if (place != null) last.value = place }
    val lit = place ?: last.value ?: return

    var cardUp by remember(tour.step) { mutableStateOf(false) }
    LaunchedEffect(tour.step, place != null) {
        if (place == null) return@LaunchedEffect
        tour.live = false
        if (!still) delay(CARD_AFTER_MS)
        cardUp = true
        if (tour.step == Spotlight.READY) onReady()
        delay(CARD_TAKES_MS)
        tour.live = true
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
    }
    fun finish() {
        if (!tour.live) return
        tour.live = false
        scope.launch {
            dim.animateTo(0f, tween(LEAVE_MS))
            onFinish()
        }
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = dim.value }) {
        val around = aroundTarget(lit, page)
        Light(tour.step, arrived = place != null, around, still)
        // Each step has its own card, which rises as the light arrives.
        key(tour.step) { TourCard(tour, around, cardUp, still) { if (tour.step == Spotlight.READY) finish() else tour.next() } }
    }
}

/** The lit place with a little room around it, kept on the page. */
@Composable
private fun aroundTarget(lit: Rect, page: Size): Rect = with(LocalDensity.current) {
    if (lit.isEmpty) return lit
    val room = (if (lit.width < SMALL_TARGET.toPx()) SMALL_ROOM else LIT_ROOM).toPx()
    val edge = LIT_EDGE.toPx()
    Rect(
        (lit.left - room).coerceAtLeast(edge),
        (lit.top - room).coerceAtLeast(edge),
        (lit.right + room).coerceAtMost(page.width - edge),
        (lit.bottom + room).coerceAtMost(page.height - edge),
    )
}

/** What the light last drew, so its next glide starts from exactly there. */
private class Drawn(var step: Spotlight, var hole: Rect, var corner: Float)

/** The dark over everything but [around], and the sand ring that breathes around it. */
@Composable
private fun Light(step: Spotlight, arrived: Boolean, around: Rect, still: Boolean) {
    val density = LocalDensity.current
    // A small target gets a circle, and a wide one soft corners.
    val corner = with(density) { (if (around.width < SMALL_TARGET.toPx()) 40.dp else 24.dp).toPx() }
    val drawn = remember { Drawn(step, around, corner) }
    // Only a new step glides. Within one, the light keeps to its target as a list scrolls or the keyboard opens.
    if (arrived) drawn.step = step
    val from = remember(drawn.step) { Drawn(drawn.step, drawn.hole, drawn.corner) }
    val glide = remember(from) { Animatable(if (from.hole == around) 1f else 0f) }
    LaunchedEffect(glide) { glide.animateTo(1f, tween(GLIDE_MS, easing = GlideEasing)) }
    val breath = if (still) null else rememberInfiniteTransition(label = "breath").animateFloat(
        0f,
        1f,
        infiniteRepeatable(tween(BREATH_MS), RepeatMode.Reverse),
        label = "breath",
    )
    val path = remember { Path() }
    Box(
        Modifier.fillMaxSize().drawBehind {
            val at = glide.value
            val hole = lerp(from.hole, around, at)
            drawn.hole = hole
            drawn.corner = lerp(from.corner, corner, at)
            val radius = minOf(drawn.corner, hole.width / 2, hole.height / 2).coerceAtLeast(0f)
            path.rewind()
            path.fillType = PathFillType.EvenOdd
            path.addRect(Rect(Offset.Zero, size))
            path.addRoundRect(RoundRect(hole, CornerRadius(radius)))
            drawPath(path, DIM)
            val out = (breath?.value ?: 0f) * BREATH_ROOM.toPx()
            val ring = hole.inflate(out)
            drawRoundRect(
                SipColors.Sand,
                ring.topLeft,
                ring.size,
                CornerRadius(radius + out),
                style = Stroke(2.dp.toPx()),
                alpha = (if (step == Spotlight.READY) 1f - at else 1f) * (0.95f - 0.35f * (breath?.value ?: 0f)),
            )
        },
    )
}

@Composable
private fun TourCard(tour: TourState, around: Rect, up: Boolean, still: Boolean, onNext: () -> Unit) {
    val step = tour.step
    val swell = remember { Animatable(1f) }
    val missedBefore = remember { tour.misses }
    LaunchedEffect(tour.misses) {
        if (tour.misses == missedBefore) return@LaunchedEffect
        swell.animateTo(SWELL_TO, tween(SWELL_MS))
        // With animations off it steps up and back instead, or the tap would seem to do nothing.
        if (still) delay(SWELL_MS.toLong())
        swell.animateTo(1f, tween(SWELL_MS * 2))
    }
    val shape = RoundedCornerShape(20.dp)
    val words = step.words
    Box(
        Modifier.besideLight(step, around)
            .onGloballyPositioned {
                tour.cardHeight = it.size.height
                tour.card = it.boundsInRoot()
            }
            .rise(0, ready = up)
            .graphicsLayer {
                scaleX = swell.value
                scaleY = swell.value
            }
            .shadow(12.dp, shape).background(SipColors.Foam, shape).clip(shape)
            // Touches on the card stop at it, and never reach the screen below.
            .pointerInput(Unit) {}
            .semantics {
                // Read out as it appears, and found before what's lit, so a long list of apps is never in the way.
                paneTitle = listOfNotNull(words.title, words.detail).joinToString(" ")
                isTraversalGroup = true
                traversalIndex = -1f
            }
            .then(if (step == Spotlight.GROUP) Modifier.clickable(onClickLabel = "continue", onClick = onNext) else Modifier),
    ) {
        if (step == Spotlight.APPS) PickingCard(tour.draft.picked.size, words, onNext) else CardWords(step, words, onNext)
    }
}

/**
 * Puts the card below what's lit, or above it when only that side has the room. So as not to cover it, a card too
 * tall for its side is held to the room there, and its words scroll.
 */
@Composable
private fun Modifier.besideLight(step: Spotlight, around: Rect): Modifier {
    val insets = WindowInsets.systemBars.union(WindowInsets.ime)
    return layout { measurable, constraints ->
        val top = insets.getTop(this) + CARD_EDGE.toPx()
        val bottom = constraints.maxHeight - insets.getBottom(this) - CARD_EDGE.toPx()
        val above = around.top - CARD_GAP.toPx() - top
        val below = bottom - around.bottom - CARD_GAP.toPx()
        val tallest = when (step) {
            // Here the list makes room for the card, whatever its height.
            Spotlight.TIMES, Spotlight.APPS -> (bottom - top) * 0.5f
            Spotlight.READY -> bottom - top
            else -> maxOf(above, below, (bottom - top) * 0.3f)
        }
        val side = (if (step == Spotlight.APPS) 14.dp else 20.dp).roundToPx()
        val width = minOf(constraints.maxWidth - side * 2, CARD_WIDTH.roundToPx())
        val card = measurable.measure(Constraints(minWidth = width, maxWidth = width, maxHeight = tallest.toInt().coerceAtLeast(0)))
        val y = when {
            step == Spotlight.READY -> maxOf(top, minOf(constraints.maxHeight * LAST_CARD_AT - card.height / 2, bottom - card.height))
            below >= card.height || below >= above -> minOf(around.bottom + CARD_GAP.toPx(), bottom - card.height)
            else -> maxOf(top, around.top - CARD_GAP.toPx() - card.height)
        }
        layout(constraints.maxWidth, constraints.maxHeight) { card.place((constraints.maxWidth - width) / 2, y.roundToInt()) }
    }
}

@Composable
private fun CardWords(step: Spotlight, words: Words, onNext: () -> Unit) {
    Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Text(words.title, color = SipColors.Night, style = SipType.Value, fontWeight = FontWeight.Medium)
            if (words.detail != null) Text(words.detail, color = CARD_TEXT, style = SipType.Body, modifier = Modifier.padding(top = 3.dp))
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            PageDots(step.ordinal, Spotlight.entries.size, "Step", on = SipColors.Sea, off = SipColors.Night.copy(alpha = 0.2f))
            Spacer(Modifier.weight(1f))
            if (words.button != null) Pill(words.button, sides = 22.dp, onClick = onNext)
            if (words.hint != null) Text(words.hint, color = CARD_TEXT, style = SipType.Caption)
        }
    }
}

/**
 * The card while picking apps: a slim bar under the list. The list needs the room more than the words do, so while
 * typing, or with large text once something is picked, only the count and the button stay.
 */
@Composable
private fun PickingCard(picked: Int, words: Words, onNext: () -> Unit) {
    val density = LocalDensity.current
    val keyboard = WindowInsets.ime
    val typing by remember(keyboard, density) { derivedStateOf { keyboard.getBottom(density) > 0 } }
    val large = density.fontScale > LARGE_TEXT
    val brief = typing || (large && picked > 0)
    val text = @Composable { modifier: Modifier ->
        Column(modifier.verticalScroll(rememberScrollState())) {
            if (!brief) Text(words.title, color = SipColors.Night, style = SipType.Title)
            Text(
                if (picked == 0) words.detail.orEmpty() else "$picked picked",
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = CARD_TEXT,
                style = SipType.Caption,
            )
        }
    }
    val button = @Composable { Pill(words.button.orEmpty(), enabled = picked > 0, sides = 22.dp, onClick = onNext) }
    val room = Modifier.padding(start = 18.dp, end = 14.dp, top = 12.dp, bottom = 12.dp)
    if (large && !brief) {
        Column(room.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            text(Modifier.weight(1f, fill = false).fillMaxWidth().padding(bottom = 10.dp))
            button()
        }
    } else {
        Row(room, verticalAlignment = Alignment.CenterVertically) {
            text(Modifier.weight(1f).padding(end = 14.dp))
            button()
        }
    }
}
