package app.sip.sessions.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val RISE_MS = 1150
private const val RISE_START_MS = 180L
private const val RISE_STEP_MS = 190L
private const val SWELL_AT = 0.62f
private const val SETTLE_MS = 600L
private val RISE_FROM = 30.dp
private val SWELL = 3.dp
private val RiseEasing = CubicBezierEasing(0.25f, 0.6f, 0.3f, 1f)

/**
 * Comes up from below as it clears, then lands with a small swell. Things on a page rise one after another by
 * their [order], once [ready]. A phone with animations off shows them at once.
 */
@Composable
internal fun Modifier.rise(order: Int, ready: Boolean = true): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(ready) {
        if (ready) progress.animateTo(1f, tween(RISE_MS, (RISE_START_MS + order * RISE_STEP_MS).toInt(), LinearEasing))
    }
    return graphicsLayer {
        val at = progress.value
        if (at < SWELL_AT) {
            val up = RiseEasing.transform(at / SWELL_AT)
            alpha = up
            translationY = RISE_FROM.toPx() * (1f - up) - SWELL.toPx() * up
            scaleX = 0.965f + 0.047f * up
        } else {
            val down = RiseEasing.transform((at - SWELL_AT) / (1f - SWELL_AT))
            translationY = -SWELL.toPx() * (1f - down)
            scaleX = 1.012f - 0.012f * down
        }
        scaleY = scaleX
    }
}

/** Whether the phone has animations switched off, so what they would show needs saying another way. */
internal fun animationsOff(): Boolean = !ValueAnimator.areAnimatorsEnabled()

/** Ignores touches while a page arrives, so a double tap can't answer something nobody has seen yet. */
@Composable
internal fun Modifier.settling(): Modifier {
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SETTLE_MS)
        settled = true
    }
    return if (settled) this else pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}
