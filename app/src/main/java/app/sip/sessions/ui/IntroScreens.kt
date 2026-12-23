package app.sip.sessions.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** The intro's pages, top to bottom: why Sip exists, how it works, and what happens when time is up. */
private enum class IntroPage(val sea: Sea) {
    MISSION(Sea.WELCOME),
    WHY(Sea.MORNING),
    // The words sit high on this page, so the sun can rise below them.
    HOW(Sea.DAWN),
    STORY(Sea.LOW_TIDE),
    COVER(Sea.NIGHT),
}

private const val PULL_PX = 140f
private const val DEMO_CYCLE_MS = 9_000

/**
 * The intro, swiped up a page at a time like the rest of Sip. Shown before first-time setup, and again from
 * Settings, where [replay] makes the last step a plain "Done".
 */
@Composable
internal fun IntroScreen(replay: Boolean, onDone: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    val pages = IntroPage.entries
    val last = pages.lastIndex
    fun next() {
        if (index < last) index++
    }
    fun back() {
        if (index > 0) index--
    }
    BackHandler(enabled = index > 0) { back() }
    AnimatedContent(
        targetState = index,
        transitionSpec = {
            val up = targetState > initialState
            (slideInVertically(tween(520)) { if (up) it / 5 else -it / 5 } + fadeIn(tween(520))) togetherWith
                (slideOutVertically(tween(420)) { if (up) -it / 5 else it / 5 } + fadeOut(tween(420)))
        },
        label = "intro",
    ) { shown ->
        val page = pages[shown]
        PaperSea(
            page.sea,
            Modifier.pointerInput(shown) {
                // One page per swipe, however long the swipe, so no page slips past unseen.
                var pulled = 0f
                var turned = false
                detectVerticalDragGestures(
                    onDragStart = {
                        pulled = 0f
                        turned = false
                    },
                    onVerticalDrag = { _, drag ->
                        pulled += drag
                        if (turned) return@detectVerticalDragGestures
                        if (pulled < -PULL_PX) {
                            turned = true
                            if (shown == index) next()
                        } else if (pulled > PULL_PX) {
                            turned = true
                            if (shown == index) back()
                        }
                    },
                )
            }.then(
                // The last page ends with a button, so a stray tap there mustn't move on.
                if (shown == last) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, null) { if (shown == index) next() },
            ),
        ) {
            Column(
                Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (page) {
                    IntroPage.MISSION -> MissionPage()
                    IntroPage.WHY -> WhyPage()
                    IntroPage.HOW -> HowPage()
                    IntroPage.STORY -> StoryPage()
                    IntroPage.COVER -> CoverPage(replay, onDone)
                }
                PageDots(shown, pages.size)
                if (shown < last) SwipeUpHint(if (shown == 0) "Swipe up to begin" else "Swipe up") else Spacer(Modifier.height(18.dp))
            }
        }
    }
}

@Composable
private fun ColumnScope.MissionPage() {
    Spacer(Modifier.height(56.dp))
    Text("sip", color = SipColors.Text, style = SipType.Hero, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
    Text("The quiet between waves.", color = SipColors.Soft, style = SipType.Body)
    Spacer(Modifier.weight(1f))
    Text("Social media in sips,\nnot binges.", color = SipColors.Text, style = SipType.Headline, textAlign = TextAlign.Center)
    Spacer(Modifier.height(12.dp))
    Text(
        "Keep the apps you like. Lose the hours they take.",
        color = SipColors.Soft,
        style = SipType.Body,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun ColumnScope.WhyPage() {
    // The morning sea sits high on this page, so the words go below it.
    Spacer(Modifier.weight(1f))
    Text("Feeds are built\nto never end.", color = SipColors.Text, style = SipType.Headline, textAlign = TextAlign.Center)
    Spacer(Modifier.height(14.dp))
    Text(
        "There is always one more post, so “just a minute” turns into an hour. Willpower alone loses that " +
            "fight. Sip doesn't ask for willpower. It gives the feed an end.",
        color = SipColors.Soft,
        style = SipType.Body,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.weight(0.6f))
}

@Composable
private fun ColumnScope.HowPage() {
    Spacer(Modifier.height(48.dp))
    Text("Sessions, then a rest", color = SipColors.Text, style = SipType.Headline, textAlign = TextAlign.Center)
    Spacer(Modifier.height(14.dp))
    Text(
        "Put the apps that pull you in into a group. They share one timer. When it runs out, they rest for a " +
            "cooldown, then the tide comes back in.",
        color = SipColors.Soft,
        style = SipType.Body,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(28.dp))
    TideDemo()
    Spacer(Modifier.height(22.dp))
    Hint("A soft bowl sounds 2 minutes before the end.")
    Hint("Leave early and the rest of your session waits for you.")
    Spacer(Modifier.weight(1f))
}

/** A session that drains, a short countdown, then a cooldown that fills back up, on a loop. */
@Composable
private fun TideDemo() {
    val cycle by rememberInfiniteTransition(label = "tide").animateFloat(
        0f,
        1f,
        infiniteRepeatable(tween(DEMO_CYCLE_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "cycle",
    )
    val session = 0.45f
    val countdown = 0.55f
    val (label, water, color) = when {
        cycle < session -> Triple("10-minute session", 1f - cycle / session, SipColors.Mist)
        cycle < countdown -> Triple("${5 - ((cycle - session) / (countdown - session) * 5).toInt()}", 0f, SipColors.Mist)
        else -> Triple("30-minute cooldown", (cycle - countdown) / (1f - countdown), SipColors.Sand)
    }
    PaperCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = SipColors.Text, style = SipType.Title, modifier = Modifier.weight(1f))
                Text(
                    if (cycle < session) "open" else if (cycle < countdown) "coming up for air" else "resting",
                    color = SipColors.Muted,
                    style = SipType.Caption,
                )
            }
            Spacer(Modifier.height(12.dp))
            Waterline(water, color)
        }
    }
}

@Composable
private fun ColumnScope.StoryPage() {
    Spacer(Modifier.weight(1f))
    Text("Why Sip exists", color = SipColors.Sand, style = SipType.Caption)
    Spacer(Modifier.height(14.dp))
    Text(
        "“I set 10-minute sessions and 30-minute cooldowns. My Instagram settled at about an hour a day. " +
            "For me, that was a real achievement.”",
        color = SipColors.Text,
        style = SipType.QuoteLong,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(14.dp))
    Text("— the maker of Sip", color = SipColors.Sand, style = SipType.Caption)
    Spacer(Modifier.height(20.dp))
    Text(
        "Those are the settings Sip suggests to start. You can change them any time.",
        color = SipColors.Soft,
        style = SipType.Body,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.weight(1.2f))
}

@Composable
private fun ColumnScope.CoverPage(replay: Boolean, onDone: () -> Unit) {
    Spacer(Modifier.height(48.dp))
    Text("When time is up", color = SipColors.Text, style = SipType.Headline, textAlign = TextAlign.Center)
    Spacer(Modifier.height(22.dp))
    PaperCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
            CoverStep("5, 4, 3…", "The app dims and counts down, so nothing ends mid-thought.")
            Divider()
            CoverStep("A calm sea", "Covers the app while it rests, with a saying and the time left.")
            Divider()
            CoverStep("Chats stay free", "Instagram messages still open, only the feed rests.")
            Divider()
            CoverStep("2 tokens a day", "For real needs. Each opens a resting app for 2 minutes.")
            Divider()
            CoverStep("Swipe up to leave", "Sip never traps you. It just won't let the feed keep you.")
        }
    }
    Spacer(Modifier.weight(1f))
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(SipColors.Sea).clickable(onClick = onDone)
            .padding(horizontal = 30.dp, vertical = 14.dp),
    ) {
        Text(if (replay) "Done" else "Set up Sip", color = SipColors.Text, style = SipType.Title)
    }
    Spacer(Modifier.height(20.dp))
}

@Composable
private fun CoverStep(title: String, detail: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Text(title, color = SipColors.Text, style = SipType.Title)
        Text(detail, color = SipColors.Muted, style = SipType.Caption)
    }
}

@Composable
private fun Hint(text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(5.dp).clip(RoundedCornerShape(50)).background(SipColors.Sand))
        Spacer(Modifier.width(10.dp))
        Text(text, color = SipColors.Soft, style = SipType.Caption)
    }
}

@Composable
private fun PageDots(current: Int, count: Int) {
    Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { index ->
            Box(
                Modifier.size(if (index == current) 16.dp else 6.dp, 6.dp).clip(RoundedCornerShape(50))
                    .background(if (index == current) SipColors.Sand else SipColors.Line),
            )
        }
    }
}
