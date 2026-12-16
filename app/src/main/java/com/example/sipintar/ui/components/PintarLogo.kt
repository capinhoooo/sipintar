package com.example.sipintar.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.sipintar.R
import com.example.sipintar.ui.theme.Palette
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tan

// Pintar marks on the 108 adaptive-icon grid; tiles show the launcher crop 18..90.
private fun path(d: String): Path = PathParser().parsePathString(d).toPath()

private val dSkull by lazy { path("M38 37H70V52Q54 57 38 52Z") }
private val dBoard by lazy { path("M54 21L87 35L54 49L21 35Z") }
private val dPendant by lazy { path("M21 54h5l1.3 8.5h-7.6z") }
private val aSkull by lazy { path("M42 33H66V44Q54 48 42 44Z") }
private val aBoard by lazy { path("M54 21L80 31L54 41L28 31Z") }
private val aPendant by lazy { path("M28.6 44.6h3.8l1 6.4h-5.8z") }
private val star by lazy { path("M12 0l2.6 9.4L24 12l-9.4 2.6L12 24l-2.6-9.4L0 12l9.4-2.6z") }

/** Eye scaleY for the canvas "blink" keyframes (shut briefly at 94% of each cycle). */
fun blinkScale(phase: Float): Float = cssKeyframe(phase, CssEaseInOut, 0f to 1f, 0.9f to 1f, 0.94f to 0.1f, 1f to 1f)

/** Maps the 108 grid so its 18..90 window fills this draw area, clipped to it. */
inline fun DrawScope.inTile(block: DrawScope.() -> Unit) {
    val k = size.width / 72f
    withTransform({ scale(k, k, Offset.Zero); translate(-18f, -18f) }) {
        clipRect(18f, 18f, 90f, 90f) { block() }
    }
}

// One smile eye: the upper half circle starting at [left], drawn clockwise for [sweep] degrees.
private fun DrawScope.smileEye(left: Float, baseY: Float, r: Float, width: Float, sweep: Float = 180f) {
    if (sweep <= 0f) return
    drawArc(Palette.Yellow, 180f, sweep, false, Offset(left, baseY - r), Size(r * 2, r * 2), style = Stroke(width, cap = StrokeCap.Round))
}

private fun DrawScope.smileEyes(left: Float, right: Float, baseY: Float, r: Float, width: Float) {
    smileEye(left, baseY, r, width)
    smileEye(right, baseY, r, width)
}

/** Mark D "Close-up" in grid units; [eyeScaleY] squashes the eyes for blinks. */
fun DrawScope.drawMarkD(eyeScaleY: Float = 1f, tassel: Boolean = true, background: Boolean = true) {
    if (background) drawRect(Palette.Yellow, Offset.Zero, Size(108f, 108f))
    drawPath(dSkull, Palette.Ink)
    drawRoundRect(Palette.Purple, Offset(20f, 50f), Size(68f, 76f), CornerRadius(26f))
    drawPath(dBoard, Palette.Ink)
    if (tassel) {
        drawLine(Palette.Orange, Offset(23.5f, 35.5f), Offset(23.5f, 50f), 2.6f, StrokeCap.Round)
        drawCircle(Palette.Orange, 2.7f, Offset(23.5f, 51.5f))
        drawPath(dPendant, Palette.Orange)
    }
    drawRoundRect(Palette.Ink, Offset(30f, 58f), Size(48f, 28f), CornerRadius(14f))
    scale(1f, eyeScaleY, Offset(54f, 73.5f)) { smileEyes(38f, 58f, 76.5f, 6f, 4.4f) }
}

/** Mark A "Kepala Bot", the full logo, in grid units. */
fun DrawScope.drawMarkA() {
    drawRect(Palette.Yellow, Offset.Zero, Size(108f, 108f))
    drawRoundRect(Palette.Ink, Offset(25f, 54f), Size(7f, 18f), CornerRadius(3.5f))
    drawRoundRect(Palette.Ink, Offset(76f, 54f), Size(7f, 18f), CornerRadius(3.5f))
    drawPath(aSkull, Palette.Ink)
    drawPath(aBoard, Palette.Ink)
    drawLine(Palette.Orange, Offset(30.5f, 31.5f), Offset(30.5f, 42f), 2f, StrokeCap.Round)
    drawCircle(Palette.Orange, 2.1f, Offset(30.5f, 43f))
    drawPath(aPendant, Palette.Orange)
    drawRoundRect(Palette.Purple, Offset(30f, 41f), Size(48f, 42f), CornerRadius(20f))
    drawRoundRect(Palette.Ink, Offset(36f, 50f), Size(36f, 22f), CornerRadius(11f))
    smileEyes(42.5f, 56.5f, 64.5f, 4.5f, 3.2f)
}

/** Four-point sparkle centered on [center], [size] wide, as in the canvas SVG stars. */
fun DrawScope.drawSparkle(color: Color, center: Offset, size: Float, scale: Float = 1f, rotation: Float = 0f, alpha: Float = 1f) {
    if (scale <= 0f || alpha <= 0f) return
    val k = size / 24f * scale
    withTransform({
        translate(center.x, center.y)
        rotate(rotation, Offset.Zero)
        scale(k, k, Offset.Zero)
        translate(-12f, -12f)
    }) { drawPath(star, color, alpha = alpha.coerceIn(0f, 1f)) }
}

/** App icon tile (mark D). A positive [blinkPeriodMs] blinks the eyes on the canvas "blink" rhythm. */
@Composable
fun PintarMarkD(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(30),
    blinkPeriodMs: Int = 0,
    blinkDelayMs: Int = 0,
    tassel: Boolean = true,
    contentDescription: String? = null,
) {
    val phase = if (blinkPeriodMs > 0) rememberLoop(blinkPeriodMs, blinkDelayMs) else null
    Canvas(modifier.clip(shape).then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier)) {
        inTile { drawMarkD(eyeScaleY = phase?.let { blinkScale(it.value) } ?: 1f, tassel = tassel) }
    }
}

/** Full logo tile (mark A). */
@Composable
fun PintarMarkA(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(30), contentDescription: String? = null) {
    Canvas(modifier.clip(shape).then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier)) {
        inTile { drawMarkA() }
    }
}

// Idle sprite: 24 frames of 320px, repacked from the 1x24 strip into a 6x4 grid so it stays under GPU texture limits.
const val PINTAR_IDLE_FRAMES = 24
const val PINTAR_IDLE_MS = 2000
private const val FRAME_PX = 320
private const val SHEET_COLS = 6

@Composable
fun rememberPintarSheet(): ImageBitmap = ImageBitmap.imageResource(R.drawable.pintar_idle)

/** Frame of the idle loop [elapsedMs] into it, matching CSS steps(24) over 2s. */
fun pintarFrame(elapsedMs: Float): Int =
    if (elapsedMs <= 0f || elapsedMs.isInfinite()) 0 else (elapsedMs / (PINTAR_IDLE_MS / PINTAR_IDLE_FRAMES)).toInt() % PINTAR_IDLE_FRAMES

fun DrawScope.drawPintarFrame(sheet: ImageBitmap, frame: Int, alpha: Float = 1f) {
    val f = frame.mod(PINTAR_IDLE_FRAMES)
    drawImage(
        sheet,
        srcOffset = IntOffset((f % SHEET_COLS) * FRAME_PX, (f / SHEET_COLS) * FRAME_PX),
        srcSize = IntSize(FRAME_PX, FRAME_PX),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha,
    )
}

/** 3D Pintar idle loop; shows frame 0 when not [playing] or under reduced motion. */
@Composable
fun PintarSprite(modifier: Modifier = Modifier, playing: Boolean = true, contentDescription: String? = null) {
    val sheet = rememberPintarSheet()
    val loop = if (playing) rememberLoop(PINTAR_IDLE_MS) else null
    Canvas(modifier.then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier)) {
        drawPintarFrame(sheet, loop?.let { (it.value * PINTAR_IDLE_FRAMES).toInt().coerceAtMost(PINTAR_IDLE_FRAMES - 1) } ?: 0)
    }
}

private val HeadEasing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.1f)
private val VisorEasing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.2f)
private val CapEasing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.15f)
private val SparkEasing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.3f)
private val White = Color.White

/**
 * Welcome hero art (Main canvas): mark D assembling then idling, plus the card glint and two sparkles.
 * [time] is a [rememberTimeline]; the art maps viewBox "19 14 70 80" into the card like SVG "meet".
 */
@Composable
fun PintarHeroArt(time: State<Float>, modifier: Modifier = Modifier) {
    val skew = remember { Matrix().apply { values[Matrix.SkewX] = tan(Math.toRadians(-18.0)).toFloat() } }
    Canvas(modifier.semantics { contentDescription = "Logo Si Pintar: Pintar memakai topi toga" }) {
        val t = time.value
        val k = min(size.width / 70f, size.height / 80f)
        withTransform({
            translate((size.width - 70f * k) / 2f - 19f * k, (size.height - 80f * k) / 2f - 14f * k)
            scale(k, k, Offset.Zero)
        }) {
            val bob = cssKeyframe(cssLoop(t, 2400, 5000), CssEaseInOut, 0f to 0f, 0.5f to -2f, 1f to 0f)
            translate(0f, bob) {
                heroHead(t)
                heroCap(t)
            }
            heroSparkle(t, Palette.Cream, Offset(80.8f, 44.2f), 4.4f, 1900, 2400, 2400)
            heroSparkle(t, Palette.Ink, Offset(32.4f, 45f), 2.8f, 2000, 2600, 2000)
        }
        // Diagonal glint sweeping the card every 6s.
        val phase = cssLoop(t, 1950, 6000)
        if (phase > 0f && phase < 0.2f) {
            val w = size.width * 0.26f
            val x = cssKeyframe(phase, CssEaseInOut, 0f to -1.6f, 0.2f to 4.2f) * w
            withTransform({
                translate(x + w / 2f, size.height / 2f)
                transform(skew)
                translate(-w / 2f, -size.height / 2f)
            }) {
                drawRect(Brush.horizontalGradient(listOf(White.copy(alpha = 0f), White.copy(alpha = 0.4f), White.copy(alpha = 0f)), 0f, w), size = Size(w, size.height))
            }
        }
    }
}

private fun DrawScope.heroHead(t: Float) {
    val y = cssKeyframe(cssSeg(t, 350, 750), HeadEasing, 0f to 72f, 0.62f to -3.5f, 0.82f to 1.2f, 1f to 0f)
    translate(0f, y) {
        drawPath(dSkull, Palette.Ink)
        drawRoundRect(Palette.Purple, Offset(20f, 50f), Size(68f, 76f), CornerRadius(26f))
        rotate(-28f, Offset(31f, 58f)) { drawOval(White, Offset(24f, 55.4f), Size(14f, 5.2f), alpha = 0.3f) }
        val v = cssSeg(t, 850, 450)
        val alpha = cssKeyframe(v, VisorEasing, 0f to 0f, 0.7f to 1f, 1f to 1f).coerceIn(0f, 1f)
        scale(cssKeyframe(v, VisorEasing, 0f to 0.1f, 0.7f to 1.05f, 1f to 1f), 1f, Offset(54f, 72f)) {
            drawRoundRect(Palette.Ink, Offset(30f, 58f), Size(48f, 28f), CornerRadius(14f), alpha = alpha)
            drawLine(White, Offset(38f, 61.6f), Offset(52f, 61.6f), 1.2f, StrokeCap.Round, alpha = 0.22f * alpha)
        }
        // Eyes draw on like stroke-dashoffset, then blink every 4.5s.
        scale(1f, blinkScale(cssLoop(t, 2600, 4500)), Offset(54f, 73.5f)) {
            smileEye(38f, 76.5f, 6f, 4.4f, 180f * FastOutSlowInEasing.transform(cssSeg(t, 1100, 400)))
            smileEye(58f, 76.5f, 6f, 4.4f, 180f * FastOutSlowInEasing.transform(cssSeg(t, 1200, 400)))
        }
    }
}

private fun DrawScope.heroCap(t: Float) {
    val p = cssSeg(t, 1300, 650)
    val alpha = cssKeyframe(p, CapEasing, 0f to 0f, 0.55f to 1f, 1f to 1f).coerceIn(0f, 1f)
    if (alpha <= 0f) return
    val y = cssKeyframe(p, CapEasing, 0f to -40f, 0.55f to 2f, 0.78f to -1.4f, 1f to 0f)
    val rot = cssKeyframe(p, CapEasing, 0f to -16f, 0.55f to 3f, 0.78f to -1.5f, 1f to 0f)
    // Origin is the bottom center of the cap group's box, as with transform-origin 50% 100%.
    translate(0f, y) {
        rotate(rot, Offset(53.35f, 62.5f)) {
            drawPath(dBoard, Palette.Ink, alpha = alpha)
            drawLine(White, Offset(55f, 22.6f), Offset(82f, 34f), 0.8f, StrokeCap.Round, alpha = 0.18f * alpha)
            drawCircle(Palette.Orange, 1.8f, Offset(54f, 35f), alpha = alpha)
            drawLine(Palette.Orange, Offset(54f, 35f), Offset(23.5f, 35.5f), 1.2f, StrokeCap.Round, alpha = alpha)
            val swing = cssKeyframe(
                cssSeg(t, 1750, 1600), CssEaseOut,
                0f to 0f, 0.12f to 24f, 0.3f to -15f, 0.48f to 8f, 0.66f to -4f, 0.82f to 2f, 1f to 0f,
            )
            val sway = cssKeyframe(cssLoop(t, 3400, 3000), CssEaseInOut, 0f to 0f, 0.5f to 6f, 1f to 0f)
            rotate(swing + sway, Offset(23.5f, 35.5f)) {
                drawLine(Palette.Orange, Offset(23.5f, 35.5f), Offset(23.5f, 50f), 2.6f, StrokeCap.Round, alpha = alpha)
                drawCircle(Palette.Orange, 2.7f, Offset(23.5f, 51.5f), alpha = alpha)
                drawPath(dPendant, Palette.Orange, alpha = alpha)
            }
        }
    }
}

private fun DrawScope.heroSparkle(t: Float, color: Color, center: Offset, size: Float, popMs: Int, twinkleMs: Int, twinklePeriod: Int) {
    val p = cssSeg(t, popMs, 500)
    val tw = cssLoop(t, twinkleMs, twinklePeriod)
    val twScale = cssKeyframe(tw, CssEaseInOut, 0f to 1f, 0.5f to 0.7f, 1f to 1f)
    val twRot = cssKeyframe(tw, CssEaseInOut, 0f to 0f, 0.5f to 25f, 1f to 0f)
    drawSparkle(
        color, center, size,
        scale = cssKeyframe(p, SparkEasing, 0f to 0f, 0.6f to 1.25f, 1f to 1f) * twScale,
        rotation = cssKeyframe(p, SparkEasing, 0f to -90f, 0.6f to 10f, 1f to 0f) + twRot,
        alpha = cssKeyframe(p, SparkEasing, 0f to 0f, 0.6f to 1f, 1f to 1f),
    )
}
