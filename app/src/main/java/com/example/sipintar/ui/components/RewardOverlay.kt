package com.example.sipintar.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.sipintar.data.model.Reward
import com.example.sipintar.ui.theme.Palette
import kotlin.random.Random

/** Full-screen celebration after a quiz, Duolingo's lesson-complete moment in Atlas colors. */
@Composable
fun RewardOverlay(reward: Reward, headline: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        GrainyGradient(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(0.dp),
            base = Palette.Ink,
            blobs = listOf(Palette.Purple, Palette.Orange, Palette.Yellow),
        ) {
            Confetti(Modifier.fillMaxSize())
            Column(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Spacer(Modifier.height(32.dp))
                    PopIn(0) { Sticker(if (reward.leveledUp) "🚀" else "🎉", size = 96.dp, rotation = -6f) }
                    Spacer(Modifier.height(24.dp))
                    PopIn(1) {
                        Text(headline, style = MaterialTheme.typography.displayMedium, color = Palette.Cream, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(28.dp))
                    PopIn(2) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            RewardTile("⚡", "+${reward.xpAwarded}", "XP", Palette.Yellow)
                            RewardTile("🔥", "${reward.streakCurrent}", "hari streak", Palette.Orange)
                            RewardTile("⭐", "${reward.level}", if (reward.leveledUp) "level baru" else "level", Palette.Purple)
                        }
                    }
                    if (reward.streakExtended) {
                        Spacer(Modifier.height(16.dp))
                        PopIn(3) { Pill("Streak kamu bertambah hari ini", background = Palette.Cream.copy(alpha = 0.16f), color = Palette.Cream) }
                    }
                    reward.questsCompleted.forEachIndexed { i, q ->
                        Spacer(Modifier.height(12.dp))
                        PopIn(4 + i) { CelebrationRow("✅", "Misi selesai", q.title) }
                    }
                    reward.rankUp?.let { up ->
                        Spacer(Modifier.height(12.dp))
                        PopIn(4) { CelebrationRow("🏅", "Pangkat baru", "${up.tier} di ${up.topicName}") }
                    }
                    if (reward.raceFreezeAwarded) {
                        Spacer(Modifier.height(12.dp))
                        PopIn(4) { CelebrationRow("❄️", "Kalahkan minggu lalu", "Hadiah 1 streak freeze") }
                    }
                    reward.newBadges.forEachIndexed { i, b ->
                        Spacer(Modifier.height(12.dp))
                        PopIn(5 + reward.questsCompleted.size + i) { CelebrationRow(b.emoji, "Lencana baru", b.title) }
                    }
                    Spacer(Modifier.height(32.dp))
                }
                PillButton("Lanjut", onDismiss, Modifier.fillMaxWidth(), style = PillStyle.Accent)
            }
        }
    }
}

@Composable
private fun RewardTile(emoji: String, value: String, label: String, color: Color) {
    Column(
        Modifier
            .width(100.dp)
            .background(Palette.Cream, RoundedCornerShape(24.dp))
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        EmojiTile(emoji, color.copy(alpha = 0.25f), size = 40.dp)
        Spacer(Modifier.height(8.dp))
        Text(value, style = MaterialTheme.typography.headlineMedium, color = Palette.Ink)
        Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.Ink300)
    }
}

@Composable
private fun CelebrationRow(emoji: String, label: String, title: String) {
    Row(
        Modifier.fillMaxWidth().background(Palette.Cream, RoundedCornerShape(20.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EmojiTile(emoji, Palette.PurpleTint, size = 44.dp)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = Palette.Ink300)
            Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.Ink)
        }
    }
}

/** Staggered spring entrance. */
@Composable
fun PopIn(index: Int, content: @Composable () -> Unit) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(90L * index)
        p.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    Box(
        Modifier.graphicsLayer {
            alpha = p.value.coerceIn(0f, 1f)
            scaleX = 0.8f + 0.2f * p.value
            scaleY = 0.8f + 0.2f * p.value
            translationY = (1f - p.value) * 40f
        },
    ) { content() }
}

private data class Piece(val x: Float, val delay: Float, val speed: Float, val spin: Float, val color: Color, val w: Float)

@Composable
private fun Confetti(modifier: Modifier) {
    val colors = listOf(Palette.Yellow, Palette.Purple, Palette.Orange, Palette.Cream, Palette.Pink, Palette.Mint)
    val pieces = remember {
        val r = Random(42)
        List(70) { Piece(r.nextFloat(), r.nextFloat() * 0.5f, 0.6f + r.nextFloat() * 0.8f, r.nextFloat() * 720f, colors[it % colors.size], 8f + r.nextFloat() * 10f) }
    }
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(2600, easing = LinearEasing)) }
    Canvas(modifier) {
        pieces.forEach { p ->
            val local = ((t.value - p.delay) / (1f - p.delay)).coerceIn(0f, 1f)
            if (local <= 0f || local >= 1f) return@forEach
            val y = -40f + local * p.speed * size.height * 1.2f
            val x = p.x * size.width + kotlin.math.sin(local * 10f + p.x * 6f) * 30f
            rotate(p.spin * local, Offset(x, y)) {
                drawRect(p.color.copy(alpha = 1f - local * 0.6f), Offset(x - p.w / 2, y - p.w / 4), Size(p.w, p.w / 2))
            }
        }
    }
}
