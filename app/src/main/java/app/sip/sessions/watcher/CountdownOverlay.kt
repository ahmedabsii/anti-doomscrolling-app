package app.sip.sessions.watcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.graphics.toArgb
import app.sip.sessions.cooldown.breathLevel
import app.sip.sessions.ui.SipColors

private const val TAG = "SipCountdown"
private const val APPEAR_MS = 400f
private const val LEAVE_MS = 260f
private const val HANDOFF_LEAVE_MS = 320f
// At zero the veil sinks to night over about as long as the cover takes to open, so the hand-over is one
// unbroken motion rather than a quick dip and a wait in the dark.
private const val DIP_MS = 450f
// The cover usually appears within a few hundred milliseconds. This only frees the screen if it never does.
private const val HANDOFF_TIMEOUT_MS = 2_500L
// Lets the cover draw its first frame under the veil before the veil lifts.
private const val COVER_SETTLE_MS = 80L
private const val DIGIT_ARRIVAL = 0.25f

/**
 * Draws the final countdown over the open app: a light veil that leaves the app plainly visible, a soft
 * circle breathing with the sea, and the seconds left. Touches pass through, so a sentence can still be finished.
 *
 * It's an accessibility overlay, which the watcher may draw without the "Show over other apps" permission.
 */
class CountdownOverlay(private val context: Context) {

    private val windows = context.getSystemService(WindowManager::class.java)
    private var view: CountdownView? = null

    /** Counts down to zero in [endsInMs]. Showing again only moves the end, so the veil never jumps. */
    fun show(endsInMs: Long) {
        val endsAt = SystemClock.elapsedRealtime() + endsInMs
        view?.let {
            if (!it.handingOff) it.comeBack(endsAt)
            return
        }
        val fresh = CountdownView(context, endsAt, ::remove)
        runCatching { windows.addView(fresh, layout()) }
            .onSuccess { view = fresh }
            .onFailure { Log.w(TAG, "couldn't show the countdown", it) }
    }

    /** Lifts the veil, unless it's handing over to the cover, which lifts it itself. */
    fun hide() {
        val current = view ?: return
        if (!current.handingOff) current.leave(LEAVE_MS)
    }

    /** The cover is on its way: dip to night and hold until it arrives, so the app never flashes in between. */
    fun handOff() {
        val current = view ?: return
        current.handOff()
        current.postDelayed({ current.leave(HANDOFF_LEAVE_MS) }, HANDOFF_TIMEOUT_MS)
    }

    /** The cover is on screen. The veil lifts from over it once it has drawn. */
    fun coverShown() {
        val current = view ?: return
        if (current.handingOff) current.postDelayed({ current.leave(HANDOFF_LEAVE_MS) }, COVER_SETTLE_MS)
    }

    fun remove() {
        val current = view ?: return
        view = null
        runCatching { windows.removeView(current) }
    }

    private fun layout() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        // Over the status bar and any camera cutout too, so the whole screen dims as one.
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
        }
        title = "Sip countdown"
    }
}

private class CountdownView(
    context: Context,
    private var endsAt: Long,
    private val onGone: () -> Unit,
) : View(context) {

    private var handOffAt: Long? = null
    private var veilAtHandOff = 0f
    val handingOff get() = handOffAt != null
    private var shownAt = SystemClock.elapsedRealtime()
    private var leavingSince: Long? = null
    private var leaveMs = LEAVE_MS
    // How far the veil had come when it started to lift, so lifting starts from where it was.
    private var veilAtLeave = 0f

    private val night = SipColors.Night.toArgb()
    private val veilPaint = Paint()
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        color = SipColors.Mist.toArgb()
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SipColors.Night.toArgb() }
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SipColors.Night.toArgb() }
    private val pill = RectF()
    private val digitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = SipColors.Foam.toArgb()
        textAlign = Paint.Align.CENTER
        textSize = sp(64f)
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        fontFeatureSettings = "tnum"
    }
    private val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = SipColors.Mist.toArgb()
        textAlign = Paint.Align.CENTER
        textSize = sp(16f)
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun comeBack(newEndsAt: Long) {
        endsAt = newEndsAt
        if (leavingSince != null) {
            // Leaving was cut short, such as a quick look at another app in the same group. Fade back in.
            leavingSince = null
            shownAt = SystemClock.elapsedRealtime()
        }
        postInvalidateOnAnimation()
    }

    fun leave(durationMs: Float) {
        if (leavingSince != null) return
        veilAtLeave = currentVeil(SystemClock.elapsedRealtime())
        leaveMs = durationMs
        leavingSince = SystemClock.elapsedRealtime()
        postInvalidateOnAnimation()
    }

    fun handOff() {
        if (handingOff) return
        val now = SystemClock.elapsedRealtime()
        veilAtHandOff = currentVeil(now)
        handOffAt = now
        postInvalidateOnAnimation()
    }

    /** How far the dip to night has gone, from 0 to 1. */
    private fun dip(now: Long): Float {
        val at = handOffAt ?: return 0f
        val progress = ((now - at) / DIP_MS).coerceIn(0f, 1f)
        return progress * progress * (3f - 2f * progress)
    }

    private fun currentVeil(now: Long): Float {
        if (handingOff) return veilAtHandOff + (1f - veilAtHandOff) * dip(now)
        val appear = ((now - shownAt) / APPEAR_MS).coerceIn(0f, 1f)
        return FinalCountdown.veil(endsAt - now) * appear
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // A pool of night behind the number keeps it readable over a bright feed from the very first second.
        haloPaint.shader = RadialGradient(
            w / 2f,
            centreY(h),
            dp(190f),
            intArrayOf(withAlpha(night, 0.7f), withAlpha(night, 0f)),
            null,
            Shader.TileMode.CLAMP,
        )
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.elapsedRealtime()
        val since = leavingSince
        val lift = if (since == null) 1f else 1f - ((now - since) / leaveMs).coerceIn(0f, 1f)
        if (lift <= 0f) {
            post(onGone)
            return
        }
        val appear = ((now - shownAt) / APPEAR_MS).coerceIn(0f, 1f)
        val veil = if (since == null) currentVeil(now) else veilAtLeave * lift
        veilPaint.color = withAlpha(night, veil)
        canvas.drawPaint(veilPaint)

        // Once the cover is on its way, the number sinks into the night with the rest of the screen.
        val content = appear * lift * (1f - dip(now))
        if (content > 0f) drawCountdown(canvas, now, content)
        postInvalidateOnAnimation()
    }

    private fun drawCountdown(canvas: Canvas, now: Long, content: Float) {
        val left = (endsAt - now).coerceAtLeast(0)
        val cx = width / 2f
        val cy = centreY(height)
        haloPaint.alpha = (255 * content).toInt()
        canvas.drawCircle(cx, cy, dp(190f), haloPaint)

        val radius = dp(62f) + dp(8f) * breathLevel(now)
        fillPaint.alpha = (190 * content).toInt()
        canvas.drawCircle(cx, cy, radius, fillPaint)
        ringPaint.alpha = (140 * content).toInt()
        canvas.drawCircle(cx, cy, radius, ringPaint)

        // Each new second rises gently into place rather than snapping.
        val intoSecond = 1f - (left % 1000) / 1000f
        val arrival = (intoSecond / DIGIT_ARRIVAL).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
        digitPaint.alpha = (255 * content * (0.35f + 0.65f * arrival)).toInt()
        val rise = dp(6f) * (1f - arrival)
        val baseline = cy - (digitPaint.descent() + digitPaint.ascent()) / 2f + rise
        canvas.drawText(FinalCountdown.secondsShown(left).toString(), cx, baseline, digitPaint)

        // The caption sits on its own soft pill, so a bright app behind it never breaks it up.
        val caption = "Time to come up for air"
        val captionY = cy + dp(70f) + dp(40f)
        val halfWidth = captionPaint.measureText(caption) / 2f + dp(16f)
        pill.set(cx - halfWidth, captionY + captionPaint.ascent() - dp(8f), cx + halfWidth, captionY + captionPaint.descent() + dp(8f))
        pillPaint.alpha = (205 * content).toInt()
        canvas.drawRoundRect(pill, pill.height() / 2f, pill.height() / 2f, pillPaint)
        captionPaint.alpha = (230 * content).toInt()
        canvas.drawText(caption, cx, captionY, captionPaint)
    }

    private fun centreY(h: Int) = h * 0.45f

    private fun dp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    private fun sp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    private fun withAlpha(color: Int, alpha: Float) =
        Color.argb((255 * alpha.coerceIn(0f, 1f)).toInt(), Color.red(color), Color.green(color), Color.blue(color))
}
