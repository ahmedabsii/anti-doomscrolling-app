package app.sip.sessions.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.sip.sessions.focus.FocusKind
import app.sip.sessions.focus.GoalCoach
import app.sip.sessions.focus.focusTime
import app.sip.sessions.notify.NotificationLines
import app.sip.sessions.sip
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private const val GOAL_SLIDER_MAX_MIN = 240f

/**
 * Focus: two stopwatches for the time that matters, one for the big goal and one for other important work, and a
 * daily goal that the coach helps keep realistic. Only one stopwatch runs at a time.
 */
@Composable
internal fun FocusScreen(tabs: (Tab) -> Unit) {
    val app = LocalContext.current.sip
    val focus = app.focus
    val running by focus.running.collectAsState()
    val focusRevision by focus.revision.collectAsState()
    val storeRevision by app.store.revision.collectAsState()
    val today = rememberToday()
    // Ticks each second while a stopwatch runs, so the clocks move; otherwise it rests.
    val tick by produceState(0L, running) {
        while (running != null) {
            delay(1000)
            value += 1
        }
    }
    val goalMs = remember(focusRevision) { app.settings.dailyGoalMs }
    val goalName = remember(focusRevision) { app.settings.goalName }
    val suggestion = remember(focusRevision) { app.settings.coachSuggestion }
    val todayGoal = remember(tick, running, storeRevision, today) { focus.todayMs(FocusKind.GOAL, today) }
    val todayOther = remember(tick, running, storeRevision, today) { focus.todayMs(FocusKind.OTHER, today) }
    val weekGoal = remember(storeRevision, today) { app.store.focusByDay(today - 6, today, FocusKind.GOAL) }
    val weekOther = remember(storeRevision, today) { app.store.focusByDay(today - 6, today, FocusKind.OTHER) }
    // Today's bar counts the running stopwatch too.
    val shownGoal = weekGoal.dropLast(1) + todayGoal
    val shownOther = weekOther.dropLast(1) + todayOther

    TabbedScreen(Sea.LOW_TIDE, Tab.FOCUS, tabs) {
        Spacer(Modifier.height(16.dp))
        GoalName(goalName, onSave = focus::setGoalName)
        Spacer(Modifier.height(18.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { GoalRing(todayGoal, goalMs) }
        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stopwatch(FocusKind.GOAL, todayGoal, running?.kind == FocusKind.GOAL, SipColors.Sand, Modifier.weight(1f)) {
                focus.toggle(FocusKind.GOAL)
            }
            Stopwatch(FocusKind.OTHER, todayOther, running?.kind == FocusKind.OTHER, SipColors.Mist, Modifier.weight(1f)) {
                focus.toggle(FocusKind.OTHER)
            }
        }
        Text(
            if (running == null) "Tap one to start. Starting one stops the other." else "Tap again to stop.",
            color = SipColors.Muted,
            style = SipType.Caption,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )
        if (suggestion != null) {
            Spacer(Modifier.height(16.dp))
            CoachCard(GoalCoach.words(suggestion, goalName), onAnswer = focus::answer)
        }
        Spacer(Modifier.height(18.dp))
        StatStrip(
            listOf(
                "Today" to focusTime(todayGoal + todayOther),
                "Yesterday" to focusTime(weekGoal[5] + weekOther[5]),
                "This week" to focusTime(shownGoal.sum() + shownOther.sum()),
            ),
        )
        Spacer(Modifier.height(14.dp))
        PaperCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                Text("Your week", color = SipColors.Text, style = SipType.Title)
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    LegendDot(SipColors.Sand)
                    Text("Big goal", color = SipColors.Muted, style = SipType.Caption, modifier = Modifier.padding(end = 12.dp))
                    LegendDot(SipColors.Mist)
                    Text("Other important", color = SipColors.Muted, style = SipType.Caption)
                }
                Spacer(Modifier.height(12.dp))
                FocusBars(shownGoal, shownOther, goalMs, today)
            }
        }
        Spacer(Modifier.height(14.dp))
        PaperCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                Row {
                    Text("Daily goal", color = SipColors.Soft, style = SipType.Body, modifier = Modifier.weight(1f).alignByBaseline())
                    Text(NotificationLines.duration(goalMs), color = SipColors.Text, style = SipType.Value, modifier = Modifier.alignByBaseline())
                }
                SipSlider(
                    value = (goalMs / 60_000f).coerceAtMost(GOAL_SLIDER_MAX_MIN),
                    range = (GoalCoach.MIN_GOAL_MS / 60_000f)..GOAL_SLIDER_MAX_MIN,
                    step = GoalCoach.STEP_MS / 60_000f,
                    mark = GoalCoach.DEFAULT_GOAL_MS / 60_000f,
                ) { minutes -> if (minutes.toLong() * 60_000 != goalMs) focus.setGoal(minutes.toLong() * 60_000) }
                Text(
                    "Big goal time only. Sip will notice when it's too easy, or too much.",
                    color = SipColors.Muted,
                    style = SipType.Caption,
                )
            }
        }
    }
}

/** The big goal's name, in the person's own words. Tap to write or change it. */
@Composable
private fun GoalName(name: String, onSave: (String) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    var draft by remember(name) { mutableStateOf(name) }
    val focusManager = LocalFocusManager.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Your big goal", color = SipColors.Soft, style = SipType.Caption)
        if (editing) {
            BasicTextField(
                value = draft,
                onValueChange = { draft = it.take(60) },
                singleLine = true,
                textStyle = SipType.Headline.copy(color = SipColors.Text, textAlign = TextAlign.Center),
                cursorBrush = SolidColor(SipColors.Sand),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    onSave(draft)
                    editing = false
                    focusManager.clearFocus()
                }),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        } else {
            Text(
                name.ifBlank { "Name it" },
                color = if (name.isBlank()) SipColors.Muted else SipColors.Text,
                style = SipType.Headline,
                textAlign = TextAlign.Center,
                modifier = Modifier.clickable { editing = true }.padding(top = 4.dp),
            )
        }
    }
}

/** Today's big-goal time against the daily goal, as a ring that closes when the goal is reached. */
@Composable
private fun GoalRing(todayMs: Long, goalMs: Long) {
    val fraction by animateFloatAsState((todayMs.toFloat() / goalMs).coerceIn(0f, 1f), tween(600), label = "ring")
    Box(Modifier.size(196.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(196.dp)) {
            val stroke = 7.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(SipColors.Line, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            if (fraction > 0f) {
                drawArc(SipColors.Sand, -90f, 360f * fraction, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(focusTime(todayMs), color = SipColors.Text, style = SipType.Hero)
            Text(
                if (todayMs >= goalMs) "Goal reached" else "of ${NotificationLines.duration(goalMs)} today",
                color = if (todayMs >= goalMs) SipColors.Sand else SipColors.Soft,
                style = SipType.Caption,
            )
        }
    }
}

@Composable
private fun Stopwatch(kind: FocusKind, todayMs: Long, running: Boolean, color: Color, modifier: Modifier, onToggle: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val edge by animateColorAsState(if (running) color else SipColors.Line, tween(300), label = "edge")
    Column(
        modifier.clip(shape).background(SipColors.Deep).border(if (running) 1.5.dp else 0.5.dp, edge, shape)
            .clickable(onClick = onToggle).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(color))
            Text(kind.label, color = SipColors.Soft, style = SipType.Caption, modifier = Modifier.padding(start = 8.dp))
        }
        Text(
            stopwatchClock(todayMs),
            color = SipColors.Text,
            style = SipType.Countdown.copy(fontSize = SipType.Headline.fontSize, lineHeight = SipType.Headline.lineHeight),
            modifier = Modifier.padding(top = 10.dp),
        )
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            SipIcon(if (running) Glyph.STOP else Glyph.PLAY, if (running) color else SipColors.Text, 18.dp)
            Text(
                if (running) "Focusing" else "Start",
                color = if (running) color else SipColors.Text,
                style = SipType.Title,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

/** The coach's suggestion, kept here until it's answered, so a missed notification isn't lost. */
@Composable
private fun CoachCard(words: GoalCoach.Words, onAnswer: (Boolean) -> Unit) {
    PaperCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text(words.title, color = SipColors.Text, style = SipType.Title)
            Text(words.text, color = SipColors.Soft, style = SipType.Body, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Choice(words.accept, filled = true) { onAnswer(true) }
                Choice(words.keep, filled = false) { onAnswer(false) }
            }
        }
    }
}

@Composable
private fun Choice(label: String, filled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.clip(shape).background(if (filled) SipColors.Sea else SipColors.Fill).clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Text(label, color = SipColors.Text, style = SipType.Title)
    }
}

@Composable
private fun LegendDot(color: Color) {
    Box(Modifier.padding(end = 6.dp).size(7.dp).clip(RoundedCornerShape(50)).background(color))
}

private const val BARS_HEIGHT_DP = 120

/** Seven days of focus: big-goal time in sand at the bottom, other important time in mist above it. */
@Composable
private fun FocusBars(goal: List<Long>, other: List<Long>, goalMs: Long, today: Long) {
    val tallest = maxOf(goalMs, goal.indices.maxOf { goal[it] + other[it] }).coerceAtLeast(1)
    Box(Modifier.fillMaxWidth().height(BARS_HEIGHT_DP.dp)) {
        // A faint line where the daily goal sits.
        Canvas(Modifier.fillMaxWidth().height(BARS_HEIGHT_DP.dp)) {
            val y = size.height * (1f - goalMs.toFloat() / tallest)
            drawLine(SipColors.Sand.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        Row(Modifier.fillMaxWidth().height(BARS_HEIGHT_DP.dp), verticalAlignment = Alignment.Bottom) {
            goal.indices.forEach { index ->
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val bar = Modifier.width(18.dp)
                    if (other[index] > 0) Box(bar.height(barHeight(other[index], tallest)).clip(RoundedCornerShape(4.dp)).background(SipColors.Mist))
                    if (goal[index] > 0) Box(bar.height(barHeight(goal[index], tallest)).clip(RoundedCornerShape(4.dp)).background(SipColors.Sand))
                    if (goal[index] + other[index] == 0L) Box(bar.height(2.dp).background(SipColors.Line))
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        goal.indices.forEach { index ->
            val day = today - 6 + index
            Text(
                if (day == today) "Today" else LocalDate.ofEpochDay(day).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                color = if (day == today) SipColors.Text else SipColors.Muted,
                style = SipType.Caption,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private fun barHeight(ms: Long, tallest: Long) = ((BARS_HEIGHT_DP - 2f) * ms / tallest).coerceAtLeast(3f).dp

/** A stopwatch reading: "0:00", "12:34", "1:02:03". */
private fun stopwatchClock(ms: Long): String {
    val seconds = ms / 1000
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = (seconds % 60).toString().padStart(2, '0')
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$s" else "$m:$s"
}
