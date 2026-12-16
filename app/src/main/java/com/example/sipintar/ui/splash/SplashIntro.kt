package com.example.sipintar.ui.splash

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.sipintar.ui.components.Blob
import com.example.sipintar.ui.components.BlobCard
import com.example.sipintar.ui.components.CssEase
import com.example.sipintar.ui.components.CssEaseInOut
import com.example.sipintar.ui.components.RiseEasing
import com.example.sipintar.ui.components.cssKeyframe
import com.example.sipintar.ui.components.cssLoop
import com.example.sipintar.ui.components.cssSeg
import com.example.sipintar.ui.components.drawMarkD
import com.example.sipintar.ui.components.drawPintarFrame
import com.example.sipintar.ui.components.drawSparkle
import com.example.sipintar.ui.components.inTile
import com.example.sipintar.ui.components.pintarFrame
import com.example.sipintar.ui.components.rememberPintarSheet
import com.example.sipintar.ui.components.rememberReducedMotion
import com.example.sipintar.ui.components.rememberTimeline
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import kotlinx.coroutines.delay

// Long enough to land Pintar, the wordmark and the bubble (Splash canvas finishes at ~2.4s).
private const val INTRO_MS = 2800L

private val TileIn = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.2f)
private val TileOut = CubicBezierEasing(0.5f, 0f, 0.75f, 0f)
private val Drop = CubicBezierEasing(0.3f, 0.7f, 0.3f, 1f)
private val Overshoot = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.25f)
private val BubbleIn = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.3f)

// Burst stars: delay ms, travel (dp), size (dp), color, all from the Splash canvas.
private data class Burst(val delayMs: Int, val x: Float, val y: Float, val size: Float, val color: Color)

private val bursts = listOf(
    Burst(1400, -96f, -70f, 18f, Palette.Yellow),
    Burst(1460, 104f, -86f, 18f, Palette.Purple),
    Burst(1500, -130f, 10f, 12f, Palette.Orange),
    Burst(1420, 128f, 4f, 14f, Palette.Yellow),
    Burst(1520, -40f, -150f, 12f, Palette.Cream),
    Burst(1480, 50f, -160f, 16f, Palette.Yellow),
)

/**
 * Animated brand intro played once after the system splash (Splash canvas, dark variant).
 * Layout uses the canvas's 390x844 coordinates, centered on screen. Tapping anywhere skips ahead.
 */
@Composable
fun SplashIntro(onFinished: () -> Unit) {
    val reduced = rememberReducedMotion()
    val finish by rememberUpdatedState(onFinished)
    LaunchedEffect(Unit) {
        if (!reduced) delay(INTRO_MS)
        finish()
    }
    if (reduced) return
    val time = rememberTimeline()
    BlobCard(
        listOf(
            Blob(Palette.Purple, Offset(0.13f, 0.3f), 230.dp, alpha = 0.5f),
            Blob(Palette.Orange, Offset(0.95f, 0.63f), 210.dp, alpha = 0.5f),
            Blob(Palette.Yellow, Offset(0.43f, 1.02f), 190.dp, alpha = 0.5f),
        ),
        Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = "Buka Si Pintar", onClick = onFinished),
        shape = RoundedCornerShape(0.dp),
    ) {
        Box(Modifier.align(Alignment.Center).requiredSize(390.dp, 844.dp)) {
            Tile(time, Modifier.offset(131.dp, 286.dp).size(128.dp))
            GroundShadow(time, Modifier.offset(125.dp, 418.dp).size(140.dp, 26.dp))
            Sprite(time, Modifier.offset(75.dp, 196.dp).size(240.dp))
            Stars(time, Modifier.fillMaxSize())
            Bubble(time, Modifier.align(Alignment.TopEnd).offset((-26).dp, 178.dp))
            Column(
                Modifier.fillMaxWidth().offset(y = 470.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Wordmark(time)
                Text(
                    "Teman belajar mahasiswa Indonesia",
                    fontFamily = BeVietnamPro,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Palette.Cream,
                    modifier = Modifier.graphicsLayer {
                        val p = RiseEasing.transform(cssSeg(time.value, 2000, 600))
                        alpha = 0.72f * p
                        translationY = (1f - p) * 14.dp.toPx()
                    },
                )
            }
        }
        LoadingDots(
            time,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 84.dp)
                .graphicsLayer { alpha = CssEase.transform(cssSeg(time.value, 2300, 500)) },
        )
    }
}

/** Mark D tile: pops in at 0.1s, blinks once, then shrinks away at 0.8s. */
@Composable
private fun Tile(time: State<Float>, modifier: Modifier) {
    Canvas(
        modifier
            .graphicsLayer {
                val t = time.value
                val inP = cssSeg(t, 100, 500)
                val outP = TileOut.transform(cssSeg(t, 800, 300))
                val s = cssKeyframe(inP, TileIn, 0f to 0.3f, 0.6f to 1.08f, 1f to 1f) * (1f - 0.65f * outP)
                scaleX = s
                scaleY = s
                rotationZ = cssKeyframe(inP, TileIn, 0f to -10f, 0.6f to 2f, 1f to 0f)
                translationY = 24.dp.toPx() * outP
                alpha = cssKeyframe(inP, TileIn, 0f to 0f, 0.6f to 1f, 1f to 1f).coerceIn(0f, 1f) * (1f - outP)
            }
            .clip(RoundedCornerShape(30.dp))
            .clearAndSetSemantics { },
    ) {
        val blink = cssKeyframe(cssSeg(time.value, 550, 260), CssEaseInOut, 0f to 1f, 0.5f to 0.1f, 1f to 1f)
        inTile { drawMarkD(eyeScaleY = blink) }
    }
}

/** Soft elliptical shadow that grows as Pintar lands, then breathes with the idle bob. */
@Composable
private fun GroundShadow(time: State<Float>, modifier: Modifier) {
    val shade = Color(0x8C0A0410)
    Canvas(
        modifier.graphicsLayer {
            val t = time.value
            val p = cssSeg(t, 850, 850)
            val bob = cssKeyframe(cssLoop(t, 1700, 1000), CssEaseInOut, 0f to 1f, 0.25f to 0.86f, 0.5f to 1f, 0.75f to 1.06f, 1f to 1f)
            alpha = cssKeyframe(p, RiseEasing, 0f to 0f, 0.55f to 1f, 1f to 1f)
            scaleX = cssKeyframe(p, RiseEasing, 0f to 0.2f, 0.55f to 1.15f, 1f to 1f) * bob
            scaleY = cssKeyframe(p, RiseEasing, 0f to 0.2f, 0.55f to 1f, 1f to 1f) * bob
        },
    ) {
        // radial-gradient(closest-side) on an ellipse: a circle gradient stretched vertically.
        val r = size.width / 2f
        val c = Offset(r, size.height / 2f)
        scale(1f, size.height / size.width, c) {
            drawCircle(Brush.radialGradient(listOf(shade, Color.Transparent), c, r), r, c)
        }
    }
}

/** 3D Pintar drops in with squash and stretch at 0.85s, then plays the idle loop from 1.7s. */
@Composable
private fun Sprite(time: State<Float>, modifier: Modifier) {
    val sheet = rememberPintarSheet()
    Canvas(
        modifier
            .graphicsLayer {
                val p = cssSeg(time.value, 850, 850)
                transformOrigin = TransformOrigin(0.5f, 0.9f)
                alpha = cssKeyframe(p, Drop, 0f to 0f, 0.12f to 1f, 1f to 1f)
                translationY = cssKeyframe(p, Drop, 0f to -380f, 0.55f to 0f, 0.7f to -34f, 0.84f to 0f, 1f to 0f) * density
                scaleX = cssKeyframe(p, Drop, 0f to 0.92f, 0.55f to 1.1f, 0.7f to 0.95f, 0.84f to 1.03f, 1f to 1f)
                scaleY = cssKeyframe(p, Drop, 0f to 0.92f, 0.55f to 0.86f, 0.7f to 1.06f, 0.84f to 0.97f, 1f to 1f)
            }
            .semantics { contentDescription = "Pintar, robot bertoga Si Pintar" },
    ) {
        drawPintarFrame(sheet, pintarFrame(time.value - 1700f))
    }
}

@Composable
private fun Stars(time: State<Float>, modifier: Modifier) {
    Canvas(modifier) {
        val t = time.value
        bursts.forEach { b ->
            val p = cssSeg(t, b.delayMs, 800)
            if (p <= 0f || p >= 1f) return@forEach
            val e = RiseEasing.transform(p)
            val half = b.size / 2f
            drawSparkle(
                b.color,
                Offset((186f + half + b.x * e).dp.toPx(), (330f + half + b.y * e).dp.toPx()),
                b.size.dp.toPx(),
                scale = 0.2f + 0.8f * e,
                rotation = 120f * e,
                alpha = cssKeyframe(p, RiseEasing, 0f to 0f, 0.3f to 1f, 1f to 0f),
            )
        }
    }
}

@Composable
private fun Bubble(time: State<Float>, modifier: Modifier) {
    val shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 6.dp)
    Text(
        "Halo, aku Pintar!",
        fontFamily = BeVietnamPro,
        fontSize = 14.sp,
        fontWeight = FontWeight.ExtraBold,
        color = Palette.Ink,
        modifier = modifier
            .graphicsLayer {
                val p = cssSeg(time.value, 2100, 500)
                val s = cssKeyframe(p, BubbleIn, 0f to 0.3f, 0.65f to 1.08f, 1f to 1f)
                alpha = cssKeyframe(p, BubbleIn, 0f to 0f, 0.65f to 1f, 1f to 1f).coerceIn(0f, 1f)
                scaleX = s
                scaleY = s
                rotationZ = cssKeyframe(p, BubbleIn, 0f to -8f, 0.65f to 2f, 1f to 0f)
            }
            .shadow(16.dp, shape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.18f))
            .background(Palette.Cream, shape)
            .padding(horizontal = 13.dp, vertical = 9.dp),
    )
}

/** "Si Pintar" with each letter rising on its own stagger, as the canvas .ch spans. */
@Composable
private fun Wordmark(time: State<Float>) {
    val delays = listOf(1500, 1550, -1, 1620, 1670, 1720, 1770, 1820, 1870)
    Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "Si Pintar" }) {
        "Si Pintar".forEachIndexed { i, ch ->
            val delay = delays[i]
            Text(
                ch.toString(),
                fontFamily = BeVietnamPro,
                fontSize = 44.sp,
                lineHeight = 48.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.045).em,
                color = Palette.Cream,
                modifier = Modifier
                    .clearAndSetSemantics { }
                    .graphicsLayer {
                        if (delay < 0) return@graphicsLayer
                        val p = cssSeg(time.value, delay, 600)
                        alpha = cssKeyframe(p, Overshoot, 0f to 0f, 0.7f to 1f, 1f to 1f).coerceIn(0f, 1f)
                        translationY = cssKeyframe(p, Overshoot, 0f to 26f, 0.7f to -3f, 1f to 0f) * density
                        rotationZ = cssKeyframe(p, Overshoot, 0f to 6f, 0.7f to 0f, 1f to 0f)
                    },
            )
        }
    }
}

@Composable
private fun LoadingDots(time: State<Float>, modifier: Modifier) {
    Row(modifier.semantics { contentDescription = "Memuat" }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(3) { i -> Dot(time, i * 150, 8.dp) }
    }
}

@Composable
private fun Dot(time: State<Float>, delayMs: Int, size: Dp) {
    Box(
        Modifier
            .size(size)
            .graphicsLayer {
                val lift = cssKeyframe(cssLoop(time.value, delayMs, 1200), CssEaseInOut, 0f to 0f, 0.4f to 1f, 0.8f to 0f, 1f to 0f)
                translationY = -6.dp.toPx() * lift
                alpha = 0.35f + 0.65f * lift
            }
            .background(Palette.Cream, CircleShape),
    )
}
