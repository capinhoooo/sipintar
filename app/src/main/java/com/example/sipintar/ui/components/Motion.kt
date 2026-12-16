package com.example.sipintar.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Canvas "rise" curve, cubic-bezier(.2,.8,.2,1). */
val RiseEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/** True when the user turned animations off (Developer options or Accessibility "Remove animations"). */
@Composable
fun rememberReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** Fades in while sliding up [distance], once, after [delayMs]. */
@Composable
fun Modifier.riseIn(delayMs: Int = 0, durationMs: Int = 500, distance: Dp = 16.dp): Modifier {
    val reduced = rememberReducedMotion()
    val p = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        delay(delayMs.toLong())
        p.animateTo(1f, tween(durationMs, easing = RiseEasing))
    }
    val px = with(LocalDensity.current) { distance.toPx() }
    return graphicsLayer {
        alpha = p.value
        translationY = (1f - p.value) * px
    }
}

/** Springy scale-in from [from] with a small overshoot, like the canvas "pop" keyframes. */
@Composable
fun Modifier.popIn(delayMs: Int = 0, from: Float = 0.6f, origin: TransformOrigin = TransformOrigin.Center): Modifier {
    val reduced = rememberReducedMotion()
    val p = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        delay(delayMs.toLong())
        p.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow))
    }
    return graphicsLayer {
        alpha = p.value.coerceIn(0f, 1f)
        val s = from + (1f - from) * p.value
        scaleX = s
        scaleY = s
        transformOrigin = origin
    }
}

/** Endless 0..1..0 wave for idle motion (float, flicker, sway); stays at 0 under reduced motion. */
@Composable
fun rememberWave(periodMs: Int, delayMs: Int = 0): State<Float> {
    if (rememberReducedMotion()) return remember { mutableFloatStateOf(0f) }
    val t = rememberInfiniteTransition(label = "wave")
    return t.animateFloat(
        0f, 1f,
        infiniteRepeatable(
            tween(periodMs / 2, easing = FastOutSlowInEasing),
            RepeatMode.Reverse,
            initialStartOffset = StartOffset(delayMs),
        ),
        label = "wave",
    )
}

/** Endless 0..1 loop restarting each cycle (ripples, halos, spinners). */
@Composable
fun rememberLoop(periodMs: Int, delayMs: Int = 0): State<Float> {
    if (rememberReducedMotion()) return remember { mutableFloatStateOf(0f) }
    val t = rememberInfiniteTransition(label = "loop")
    return t.animateFloat(
        0f, 1f,
        infiniteRepeatable(
            tween(periodMs, easing = LinearEasing),
            RepeatMode.Restart,
            initialStartOffset = StartOffset(delayMs),
        ),
        label = "loop",
    )
}

/** CSS named easings, for porting canvas keyframes verbatim. */
val CssEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
val CssEaseOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)
val CssEaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/** Progress 0..1 of a one-shot animation starting at [startMs] lasting [durMs] on a shared timeline. */
fun cssSeg(t: Float, startMs: Int, durMs: Int): Float = ((t - startMs) / durMs).coerceIn(0f, 1f)

/** Phase 0..1 of an infinite animation; 0 (its rest pose) before [startMs] and on an infinite timeline. */
fun cssLoop(t: Float, startMs: Int, periodMs: Int): Float =
    if (t < startMs || t.isInfinite()) 0f else ((t - startMs) % periodMs) / periodMs

/** Interpolates (offset, value) stops like CSS @keyframes, applying [easing] within each segment. */
fun cssKeyframe(x: Float, easing: Easing, vararg stops: Pair<Float, Float>): Float {
    if (x <= stops.first().first) return stops.first().second
    for (i in 1 until stops.size) {
        val (x0, v0) = stops[i - 1]
        val (x1, v1) = stops[i]
        if (x <= x1) return v0 + (v1 - v0) * easing.transform(((x - x0) / (x1 - x0)).coerceIn(0f, 1f))
    }
    return stops.last().second
}

/**
 * Milliseconds since first composition, ticking every frame; read it only in draw or layer lambdas.
 * Under reduced motion it is infinite, so timelines built on [cssSeg] and [cssLoop] show their final pose.
 */
@Composable
fun rememberTimeline(): State<Float> {
    val reduced = rememberReducedMotion()
    val t = remember { mutableFloatStateOf(if (reduced) Float.POSITIVE_INFINITY else 0f) }
    if (!reduced) {
        LaunchedEffect(Unit) {
            val start = withFrameMillis { it }
            while (true) withFrameMillis { t.floatValue = (it - start).toFloat() }
        }
    }
    return t
}
