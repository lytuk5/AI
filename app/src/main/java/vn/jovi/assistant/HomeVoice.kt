package vn.jovi.assistant

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Never retain a level trace between turns, or collect levels from the background wake service. */
internal object HomeMic {
    private val target = AtomicReference<MicEnvelope?>()

    fun meter(level: Float) {
        target.get()?.offer(level, SystemClock.elapsedRealtime())
    }

    @Composable
    fun trace(): MicTrace {
        val trace = remember { MicTrace() }
        DisposableEffect(trace) {
            target.set(trace.meter)
            onDispose { target.compareAndSet(trace.meter, null) }
        }
        LaunchedEffect(trace) {
            while (isActive) {
                trace.tick.longValue = SystemClock.elapsedRealtime()
                delay(MicEnvelope.BIN_MS)
            }
        }
        return trace
    }
}

internal class MicTrace {
    val meter = MicEnvelope()
    val tick = mutableLongStateOf(0L)
    private val bins = FloatArray(MicEnvelope.COUNT)

    // Read tick during draw, so a new level never recomposes the screen or measures text.
    fun frame(): FloatArray = bins.also { meter.read(tick.longValue, it) }
}

@Composable
internal fun voiceMotionAllowed(reduced: Boolean): Boolean {
    if (reduced) return false
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        val power = context.getSystemService(PowerManager::class.java)
        fun refresh() { enabled = ValueAnimator.areAnimatorsEnabled() && power?.isPowerSaveMode != true }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refresh()
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        refresh()
        onPauseOrDispose {
            context.unregisterReceiver(receiver)
            enabled = false
        }
    }
    return enabled
}

/** Bars move outwards from the button. Silence leaves only the quiet baseline. */
private fun DrawScope.drawLevels(tint: Color, frame: FloatArray, gap: Float) {
    val room = center.x - gap - 3.dp.toPx()
    if (room < 4.dp.toPx()) return
    val count = (room / 6.dp.toPx()).toInt().coerceIn(1, frame.size)
    val pitch = room / count
    val stroke = min(3.dp.toPx(), pitch * .54f)
    val span = min(30.dp.toPx(), center.y - stroke)
    for (i in 0 until count) {
        val alpha = 1f - i.toFloat() / count
        val ink = tint.copy(alpha = .25f + .65f * alpha)
        val offset = gap + pitch * (i + .5f)
        val h = max(0f, span) * frame[i] * (.48f + .52f * alpha)
        for (side in -1..1 step 2) {
            val x = center.x + side * offset
            drawLine(ink, Offset(x, center.y - h), Offset(x, center.y + h), stroke, StrokeCap.Round)
        }
    }
}

@Composable
internal fun ChatMicTrace() {
    val trace = HomeMic.trace()
    val tint = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(26.dp)) {
        drawLevels(tint, trace.frame(), 0f)
    }
}

// A playback indicator, never a sample of speaker output. Only the listening
// state subscribes to HomeMic. The shape uses the same baseline on both screens.
private fun DrawScope.drawPlayback(tint: Color, phase: Float, gap: Float) {
    val room = center.x - gap - 4.dp.toPx()
    if (room < 4.dp.toPx()) return
    val count = (room / 6.dp.toPx()).toInt().coerceIn(1, 24)
    val pitch = room / count
    val stroke = min(3.dp.toPx(), pitch * .56f)
    val span = min(23.dp.toPx(), center.y - stroke).coerceAtLeast(0f)
    for (i in 0 until count) {
        val weight = 1f - i.toFloat() / count
        val offset = gap + pitch * (i + .5f)
        val ripple = .5f + .5f * sin(phase * 2f - i * .7f)
        val height = span * (.14f + (.46f + .4f * cos(phase - i * .4f)) * ripple) * weight
        val color = tint.copy(alpha = .25f + .7f * weight)
        for (side in -1..1 step 2) {
            val x = center.x + side * offset
            drawLine(color, Offset(x, center.y - height), Offset(x, center.y + height), stroke, StrokeCap.Round)
        }
    }
}

@Composable private fun voicePhase() =
    rememberInfiniteTransition(label = "voice").animateFloat(0f, 2f * PI.toFloat(),
        infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "progress")

@Composable internal fun PlaybackTrace() {
    val cycle = voicePhase()
    val tint = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(26.dp)) { drawPlayback(tint, cycle.value, 0f) }
}

@Composable
internal fun Orb(s: HomeState, diameter: Dp = 180.dp, action: () -> Unit) {
    val busy = s.mode != "idle"
    val listening = s.mode == "listening"
    val speaking = s.mode == "speaking"
    val tint = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onPrimary
    val label = when {
        speaking -> l("Ngắt lời và nói", "Interrupt and speak")
        busy -> l("Dừng", "Stop")
        else -> l("Chạm để nói", "Tap to speak")
    }
    val state = if (busy) voiceState(s.mode) else null
    val motion = busy && voiceMotionAllowed(s.profile.reduceMotion)
    val trace = if (motion && listening) HomeMic.trace() else null
    val cycle = if (motion && !listening) voicePhase() else null

    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
        .clickable(role = Role.Button, onClick = action)
        .semantics {
            contentDescription = label
            if (state != null) stateDescription = state
        }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(diameter).drawWithCache {
            val r = size.minDimension / 2
            val c = Offset(size.width * .5f, size.height * .5f)
            val bright = tint.luminance() > .4f
            val face = Brush.radialGradient(
                listOf(lerp(tint, Color.White, if (bright) .24f else .12f), tint,
                    lerp(tint, Color(0xff0b2334), if (bright) .18f else .42f)),
                center = c - Offset(r * .28f, r * .48f), radius = 1.3f * r
            )
            val contour = Path().apply {
                for (sign in -1..1 step 2) {
                    moveTo(0f, c.y)
                    cubicTo(c.x * .40f, c.y - r * .53f * sign, c.x * .52f, c.y + r * .68f * sign, c.x, c.y)
                    cubicTo(c.x * 1.48f, c.y - r * .68f * sign, c.x * 1.60f, c.y + r * .53f * sign, size.width, c.y)
                }
            }
            val hairline = Stroke(1.dp.toPx())
            val stroke = Stroke(r * .035f, cap = StrokeCap.Round)
            val curveInk = tint.copy(alpha = .2f)
            onDrawBehind {
                val frame = trace?.frame()
                val phase = cycle?.value ?: 0f
                val pulse = when {
                    frame != null -> max(frame[0], max(frame[1] * .72f, frame[2] * .42f))
                    speaking && cycle != null -> .5f + .5f * sin(phase * 2f)
                    else -> 0f
                }
                when {
                    frame != null -> drawLevels(tint, frame, r)
                    speaking && cycle != null -> drawPlayback(tint, phase, r)
                    else -> drawPath(contour, curveInk, style = hairline)
                }
                drawCircle(tint.copy(alpha = .07f), r * (.93f + .06f * pulse))
                drawCircle(tint.copy(alpha = .12f), r * .82f)
                drawCircle(face, radius = r * .7f)
                drawCircle(ink.copy(alpha = .22f), r * .68f, style = hairline)
                if (busy) {
                    if (speaking || listening) {
                        drawCircle(tint.copy(alpha = .48f), r * (.79f + .15f * pulse), style = stroke)
                    } else {
                        drawArc(tint, phase * 180f / PI.toFloat(), 104f, false,
                            c - Offset(r * .82f, r * .82f), Size(1.64f * r, 1.64f * r), style = stroke)
                    }
                    if (!speaking) {
                        drawRoundRect(ink, c - Offset(.24f * r, .24f * r),
                            Size(.48f * r, .48f * r), CornerRadius(.065f * r))
                    }
                }
            }
        }, contentAlignment = Alignment.Center) {
            if (!busy || speaking) {
                Icon(painterResource(R.drawable.ic_ai_mic), contentDescription = null,
                    modifier = Modifier.size(diameter * .38f), tint = ink)
            }
        }
        Text(label, Modifier.clearAndSetSemantics {}, color = tint, fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}
