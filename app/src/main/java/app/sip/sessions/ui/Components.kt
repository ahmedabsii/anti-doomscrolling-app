package app.sip.sessions.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.sip.sessions.sip
import kotlin.math.round
import kotlin.math.roundToInt

/** The only colours in the app: one sea family and one warm accent, used sparingly. */
object SipColors {
    val Foam = Color(0xFFF2F3EE)
    val Mist = Color(0xFFAFCAD0)
    val Sea = Color(0xFF366576)
    val Deep = Color(0xFF17333F)
    val Night = Color(0xFF0A202A)
    val Sand = Color(0xFFF1DDB8)

    val Text = Foam
    val Soft = Foam.copy(alpha = 0.8f)
    val Muted = Mist
    val Line = Foam.copy(alpha = 0.12f)
    val Fill = Foam.copy(alpha = 0.1f)
}

/** The only text sizes in the app. */
object SipType {
    /** The saying on the cover screens: a book-like serif against the app's sans, at one of two fixed sizes. */
    val Quote = TextStyle(fontFamily = FontFamily.Serif, fontSize = 28.sp, lineHeight = 1.3.em, fontWeight = FontWeight.Normal)
    val QuoteLong = Quote.copy(fontSize = 23.sp)

    /** The time left in a cooldown, with even-width digits so it doesn't jitter as it counts. */
    val Countdown = TextStyle(fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum")
    val Hero = TextStyle(fontSize = 46.sp, lineHeight = 52.sp, fontWeight = FontWeight.Light)
    val Number = TextStyle(fontSize = 52.sp, lineHeight = 60.sp, fontWeight = FontWeight.Light)
    val Headline = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Light)
    val Value = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Normal)
    val Title = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
    val Body = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal)
    val Caption = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal)
}

@Composable
fun SipTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = SipColors.Sea,
            background = SipColors.Night,
            surface = SipColors.Night,
            onSurface = SipColors.Text,
        ),
        content = content,
    )
}

fun clock(ms: Long): String {
    val seconds = (ms + 999) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

fun minutesText(ms: Long): String = "${(ms + 30_000) / 60_000} min"

fun hoursMinutes(ms: Long): String {
    val minutes = (ms + 30_000) / 60_000
    return if (minutes < 60) "$minutes min" else "${minutes / 60}h ${minutes % 60}m"
}

/** The one card in the app: a sheet of dark paper with a soft shadow. */
@Composable
fun PaperCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.shadow(5.dp, shape).background(SipColors.Deep, shape).border(0.5.dp, SipColors.Line, shape),
        content = content,
    )
}

@Composable
fun Divider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(0.5.dp).background(SipColors.Line))
}

@Composable
fun StatStrip(stats: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    PaperCard(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            stats.forEachIndexed { index, (label, value) ->
                if (index > 0) Box(Modifier.size(0.5.dp, 32.dp).background(SipColors.Line))
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(label, color = SipColors.Muted, style = SipType.Caption)
                    Text(value, color = SipColors.Text, style = SipType.Value)
                }
            }
        }
    }
}

@Composable
fun AppIcon(packageName: String, modifier: Modifier = Modifier) {
    val apps = LocalContext.current.sip.apps
    val icon by produceState(apps.cachedIcon(packageName), packageName) { value = apps.icon(packageName) }
    icon?.let { Image(it, contentDescription = null, modifier = modifier) }
        ?: Box(modifier.background(SipColors.Fill))
}

@Composable
fun IconStack(packages: List<String>, size: Dp = 36.dp) {
    Row {
        packages.take(3).forEachIndexed { index, name ->
            AppIcon(
                name,
                Modifier.offset(x = (-13).dp * index).size(size).clip(RoundedCornerShape(12.dp)),
            )
        }
    }
}

/** A line that falls as a session's time runs out, and refills as a cooldown passes. */
@Composable
fun Waterline(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(1.dp)
    Box(modifier.fillMaxWidth().height(2.dp).clip(shape).background(SipColors.Line)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(color, shape))
    }
}

private const val BOATS_ON_SHORE = 7

/** Your shore: one paper boat for every calmer day in the current run of seven. */
@Composable
fun Shore(streakDays: Int, modifier: Modifier = Modifier) {
    val lit = if (streakDays == 0) 0 else (streakDays - 1) % BOATS_ON_SHORE + 1
    val boat = remember {
        Path().apply {
            moveTo(12f, 1f)
            lineTo(19f, 12f)
            lineTo(5f, 12f)
            close()
            moveTo(0f, 13.5f)
            lineTo(24f, 13.5f)
            lineTo(19f, 21f)
            lineTo(5f, 21f)
            close()
        }
    }
    Canvas(modifier.fillMaxWidth().height(42.dp)) {
        val unit = 20.dp.toPx() / 24f
        val gap = size.width / BOATS_ON_SHORE
        repeat(BOATS_ON_SHORE) { index ->
            val color = when {
                index >= lit -> SipColors.Line
                index == lit - 1 -> SipColors.Sand
                else -> SipColors.Mist
            }
            translate(gap * index + (gap - 20.dp.toPx()) / 2, 8.dp.toPx()) {
                scale(unit, pivot = Offset.Zero) { drawPath(boat, color) }
            }
        }
    }
}

enum class Glyph(val path: String) {
    GRID("M6 4h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM15 4h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2h-3a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM6 13h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2zM15 13h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2h-3a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2z"),
    BARS("M5 20v-7M12 20V5M19 20v-10"),
    GEAR("M12 9a3 3 0 1 1 0 6 3 3 0 0 1 0-6zM12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M18.4 5.6l-2.1 2.1M7.7 16.3l-2.1 2.1"),
    PLUS("M12 5v14M5 12h14"),
    BACK("M15 5l-7 7 7 7"),
    CHECK("M5 13l4 4 10-10"),
    NEXT("M9 5l7 7-7 7"),
    UP("M6 14l6-6 6 6"),
    LOCK("M7.500 11h9a2.500 2.500 0 0 1 2.500 2.500v5a2.500 2.500 0 0 1-2.500 2.500h-9a2.500 2.500 0 0 1-2.500-2.500v-5a2.500 2.500 0 0 1 2.500-2.500zM8 11V8a4 4 0 0 1 8 0v3"),
}

@Composable
fun SipIcon(glyph: Glyph, color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    val path = remember(glyph) { PathParser().parsePathString(glyph.path).toPath() }
    Canvas(modifier.size(size)) {
        val unit = this.size.minDimension / 24f
        scale(unit, pivot = Offset.Zero) {
            drawPath(path, color, style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun SipSlider(
    label: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    enabled: Boolean = true,
    mark: Float? = null,
    onChange: (Float) -> Unit,
) {
    val latest by rememberUpdatedState(onChange)
    val span = range.endInclusive - range.start
    fun pick(raw: Float) = latest((round(raw / step) * step).coerceIn(range))
    fun pick(x: Float, width: Int) = pick(range.start + (x / width).coerceIn(0f, 1f) * span)
    Canvas(
        Modifier.fillMaxWidth().height(36.dp)
            .semantics {
                contentDescription = label
                stateDescription = valueText
                // The steps between the two ends, so a screen reader moves one step at a time.
                progressBarRangeInfo = ProgressBarRangeInfo(value, range, (span / step).roundToInt() - 1)
                if (enabled) {
                    setProgress {
                        pick(it)
                        true
                    }
                } else {
                    disabled()
                }
            }
            .pointerInput(enabled) {
                if (enabled) detectTapGestures { pick(it.x, size.width) }
            }
            .pointerInput(enabled) {
                if (enabled) detectHorizontalDragGestures { change, _ -> pick(change.position.x, size.width) }
            },
    ) {
        val middle = size.height / 2
        val knob = 10.dp.toPx()
        val fraction = ((value - range.start) / span).coerceIn(0f, 1f)
        val x = knob + fraction * (size.width - knob * 2)
        val line = 4.dp.toPx()
        drawLine(SipColors.Line, Offset(knob, middle), Offset(size.width - knob, middle), line, StrokeCap.Round)
        drawLine(SipColors.Mist, Offset(knob, middle), Offset(x, middle), line, StrokeCap.Round)
        // A small dot shows where a suggested value sits, so it's easy to find again.
        if (mark != null) {
            val markX = knob + ((mark - range.start) / span).coerceIn(0f, 1f) * (size.width - knob * 2)
            drawCircle(SipColors.Sand, 3.dp.toPx(), Offset(markX, middle))
        }
        drawCircle(SipColors.Mist, knob, Offset(x, middle))
    }
}

/** The one filled button of a page or card in the first run. */
@Composable
fun Pill(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, sides: Dp = 32.dp, onClick: () -> Unit) {
    Box(
        modifier.alpha(if (enabled) 1f else 0.35f).clip(CircleShape).background(SipColors.Sea).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = sides, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = SipColors.Text, style = SipType.Title, textAlign = TextAlign.Center)
    }
}

/**
 * The words of a page with a way on below them. With large text on a small phone they scroll, so what's below is never
 * pushed out.
 */
@Composable
internal fun ColumnScope.ScrollingWords(
    arrangement: Arrangement.Vertical = Arrangement.Top,
    ends: Dp = 0.dp,
    words: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.weight(1f)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(vertical = ends),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = arrangement,
            content = words,
        )
    }
}

/** Shows how far along the intro or tour is, with the current one drawn longer. [name] is what each dot stands for. */
@Composable
internal fun PageDots(
    current: Int,
    count: Int,
    name: String,
    modifier: Modifier = Modifier,
    on: Color = SipColors.Sand,
    off: Color = SipColors.Line,
) {
    Row(
        modifier.clearAndSetSemantics { contentDescription = "$name ${current + 1} of $count" },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(count) { index ->
            Box(
                Modifier.size(if (index == current) 16.dp else 6.dp, 6.dp).clip(CircleShape)
                    .background(if (index == current) on else off),
            )
        }
    }
}

/** Evens out the lines, so a centred sentence never leaves one word alone at its end. */
internal fun TextStyle.balanced(): TextStyle = copy(lineBreak = LineBreak.Heading)

@Composable
fun SwipeUpHint(text: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SipIcon(Glyph.UP, SipColors.Soft)
        Text(text, color = SipColors.Soft, style = SipType.Caption)
    }
}

enum class Tab(val label: String, val glyph: Glyph) {
    GROUPS("Groups", Glyph.GRID),
    PROGRESS("Progress", Glyph.BARS),
    SETTINGS("Settings", Glyph.GEAR),
}

@Composable
fun SipTabBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(99.dp)
    Row(modifier.fillMaxWidth().shadow(8.dp, shape).background(SipColors.Deep, shape).border(0.5.dp, SipColors.Line, shape).padding(5.dp)) {
        Tab.entries.forEach { tab ->
            val active = tab == selected
            Column(
                Modifier.weight(1f).height(54.dp).clip(shape)
                    .background(if (active) SipColors.Fill else Color.Transparent)
                    .clickable { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val color = if (active) SipColors.Text else SipColors.Muted
                SipIcon(tab.glyph, color, 22.dp)
                Text(tab.label, color = color, style = SipType.Caption)
            }
        }
    }
}
