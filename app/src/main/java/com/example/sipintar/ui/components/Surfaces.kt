package com.example.sipintar.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import kotlin.random.Random

val CardShape = RoundedCornerShape(24.dp)

@Composable
fun SiCard(
    modifier: Modifier = Modifier,
    color: Color = SiTheme.colors.surface,
    shape: Shape = CardShape,
    bordered: Boolean = true,
    onClick: (() -> Unit)? = null,
    padding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .then(if (onClick != null) Modifier.pressable(onClick) else Modifier)
            .clip(shape)
            .background(color)
            .then(if (bordered) Modifier.border(1.dp, SiTheme.colors.line, shape) else Modifier)
            .padding(padding),
        content = content,
    )
}

// Film-grain tile, generated once; mimics the noisy gradients on atlascapture.io.
private val grainTile: ImageBitmap by lazy {
    val size = 160
    val rnd = Random(7)
    val pixels = IntArray(size * size) {
        val v = rnd.nextInt(256)
        val a = rnd.nextInt(28)
        (a shl 24) or (v shl 16) or (v shl 8) or v
    }
    createBitmap(size, size).apply { setPixels(pixels, 0, size, 0, 0, size, size) }.asImageBitmap()
}

/** Soft blob gradient with grain, the hero treatment borrowed from Atlas Capture. */
@Composable
fun GrainyGradient(
    modifier: Modifier = Modifier,
    base: Color = Palette.Purple,
    blobs: List<Color> = listOf(Palette.Orange, Palette.Yellow, Palette.Pink),
    shape: Shape = RoundedCornerShape(32.dp),
    animate: Boolean = true,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val drift = if (animate) {
        val t = rememberInfiniteTransition(label = "drift")
        t.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "d").value
    } else 0f
    val grain = remember { ShaderBrush(ImageShader(grainTile, TileMode.Repeated, TileMode.Repeated)) }
    Box(
        modifier = modifier
            .clip(shape)
            .background(base)
            .drawBehind {
                val w = size.width
                val h = size.height
                val anchors = listOf(
                    Offset(w * (0.05f + 0.1f * drift), h * 0.1f),
                    Offset(w * (0.95f - 0.15f * drift), h * (0.3f + 0.2f * drift)),
                    Offset(w * 0.4f, h * (1.0f - 0.1f * drift)),
                )
                blobs.forEachIndexed { i, color ->
                    val center = anchors[i % anchors.size]
                    val radius = maxOf(w, h) * 0.62f
                    drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius), radius, center)
                }
                drawRect(grain)
            },
        content = content,
    )
}

/** Small tilted "sticker" tile, like the playful badges floating on Atlas Capture's hero. */
@Composable
fun Sticker(emoji: String, modifier: Modifier = Modifier, size: Dp = 52.dp, rotation: Float = -8f, background: Color = Palette.White) {
    Box(
        modifier = modifier
            .rotate(rotation)
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(background)
            .border(2.dp, Palette.White, RoundedCornerShape(size * 0.3f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji, fontSize = (size.value * 0.5f).sp)
    }
}

@Composable
fun EmojiTile(emoji: String, tint: Color, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    Box(
        modifier = modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(tint),
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji, fontSize = (size.value * 0.46f).sp)
    }
}

@Composable
fun LinearMeter(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = SiTheme.colors.xp,
    track: Color = SiTheme.colors.surfaceMuted,
    height: Dp = 12.dp,
) {
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), tween(700, easing = FastOutSlowInEasing), label = "meter")
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(track)) {
        Box(
            Modifier
                .fillMaxWidth(animated)
                .height(height)
                .clip(CircleShape)
                .background(color),
        ) {
            // Duolingo-style gloss strip along the top of the fill.
            Box(
                Modifier
                    .padding(start = height / 2, end = height / 2, top = height * 0.22f)
                    .fillMaxWidth()
                    .height(height * 0.22f)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.35f)),
            )
        }
    }
}

@Composable
fun RingProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    stroke: Dp = 8.dp,
    color: Color = SiTheme.colors.xp,
    track: Color = SiTheme.colors.surfaceMuted,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(progress) { anim.animateTo(progress.coerceIn(0f, 1f), tween(900, easing = FastOutSlowInEasing)) }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val arcSize = Size(this.size.width - s, this.size.height - s)
            val topLeft = Offset(s / 2, s / 2)
            drawArc(track, -90f, 360f, false, topLeft, arcSize, style = Stroke(s, cap = StrokeCap.Round))
            drawArc(color, -90f, 360f * anim.value, false, topLeft, arcSize, style = Stroke(s, cap = StrokeCap.Round))
        }
        content()
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = SiTheme.colors.text)
        if (action != null && onAction != null) {
            Text(
                action,
                style = MaterialTheme.typography.titleSmall,
                color = SiTheme.colors.textMuted,
                modifier = Modifier.clip(CircleShape).pressable(onAction).padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, background: Color = SiTheme.colors.surfaceMuted, color: Color = SiTheme.colors.text) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = modifier.clip(CircleShape).background(background).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
fun EmptyState(emoji: String, title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Sticker(emoji, size = 72.dp, background = SiTheme.colors.accentTint)
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, color = SiTheme.colors.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = SiTheme.colors.textMuted, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(24.dp))
            action()
        }
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    EmptyState(
        emoji = "🔌",
        title = "Ada yang tersendat",
        body = message,
        modifier = modifier,
        action = { PillButton("Coba lagi", onRetry, style = PillStyle.Secondary) },
    )
}

/** Breathing placeholder block for loading layouts. */
@Composable
fun Skeleton(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(16.dp)) {
    val t = rememberInfiniteTransition(label = "skeleton")
    val a by t.animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "a")
    Box(modifier.graphicsLayer { alpha = a }.clip(shape).background(SiTheme.colors.surfaceMuted))
}

@Composable
fun LoadingList(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Skeleton(Modifier.fillMaxWidth().height(160.dp), CardShape)
        repeat(3) { Skeleton(Modifier.fillMaxWidth().height(76.dp), CardShape) }
    }
}

@Composable
fun StatBadge(emoji: String, value: String, modifier: Modifier = Modifier, tint: Color = SiTheme.colors.surface) {
    Row(
        modifier = modifier.clip(CircleShape).background(tint).border(1.dp, SiTheme.colors.line, CircleShape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(emoji, fontSize = 16.sp)
        Spacer(Modifier.width(6.dp))
        Text(value, style = MaterialTheme.typography.titleSmall, color = SiTheme.colors.text)
    }
}

/** One soft glow inside [BlobCard]; [center] is a fraction of the card size. */
data class Blob(val color: Color, val center: Offset, val radius: Dp, val alpha: Float = 0.85f)

/** Ink hero card with drifting color glows and grain, as on the Home and quiz result canvases. */
@Composable
fun BlobCard(
    blobs: List<Blob>,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    base: Color = Palette.Ink,
    content: @Composable BoxScope.() -> Unit,
) {
    val drift by rememberWave(10000)
    val grain = remember { ShaderBrush(ImageShader(grainTile, TileMode.Repeated, TileMode.Repeated)) }
    Box(
        modifier
            .clip(shape)
            .background(base)
            .drawBehind {
                blobs.forEachIndexed { i, b ->
                    val dir = if (i % 2 == 0) -1f else 1f
                    val c = Offset(size.width * b.center.x + dir * 30.dp.toPx() * drift, size.height * b.center.y + 24.dp.toPx() * drift)
                    val r = b.radius.toPx() * (1f + 0.15f * drift)
                    drawCircle(Brush.radialGradient(listOf(b.color.copy(alpha = b.alpha), b.color.copy(alpha = 0f)), c, r), r, c)
                }
                drawRect(grain)
            },
        content = content,
    )
}

/** Plain rounded progress bar that grows from the left once, after [delayMs]. */
@Composable
fun GrowBar(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    track: Color = SiTheme.colors.track,
    height: Dp = 8.dp,
    delayMs: Int = 0,
    durationMs: Int = 900,
) {
    val reduced = rememberReducedMotion()
    val grow = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced) {
            kotlinx.coroutines.delay(delayMs.toLong())
            grow.animateTo(1f, tween(durationMs, easing = RiseEasing))
        }
    }
    val target by animateFloatAsState(progress.coerceIn(0f, 1f), tween(700, easing = FastOutSlowInEasing), label = "bar")
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(track)) {
        Box(Modifier.fillMaxWidth(target * grow.value).height(height).clip(CircleShape).background(color))
    }
}
