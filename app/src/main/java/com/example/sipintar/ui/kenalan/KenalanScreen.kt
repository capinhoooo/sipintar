package com.example.sipintar.ui.kenalan

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.sipintar.R
import com.example.sipintar.ui.components.Blob
import com.example.sipintar.ui.components.BlobCard
import com.example.sipintar.ui.components.CircleIconButton
import com.example.sipintar.ui.components.PintarMarkA
import com.example.sipintar.ui.components.PintarMarkD
import com.example.sipintar.ui.components.PintarSprite
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.drawSparkle
import com.example.sipintar.ui.components.popIn
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.components.rememberWave
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme

private data class Mood(val label: String, @DrawableRes val thumb: Int, val stage: Color, val line: String, val description: String)

private val moods = listOf(
    Mood("Halo", R.drawable.pintar_hero, Palette.YellowTint, "Halo, aku Pintar! Ketuk aku untuk lihat ekspresiku.", "Pintar menyapa"),
    Mood("Benar", R.drawable.pintar_happy, Palette.GreenTint, "Benar! +15 XP buat kamu.", "Pintar senang"),
    Mood("Mikir", R.drawable.pintar_think, Palette.PurpleTint, "Hmm, coba pecah soalnya jadi langkah kecil.", "Pintar berpikir"),
    Mood("Libur", R.drawable.pintar_sleep, Palette.FreezeTint, "Zzz... Mode Libur aktif. Streak-mu aman.", "Pintar tidur"),
)

private val LayerSpring = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.35f)

/** "Kenalan dengan Pintar" (Kenalan canvas): meet the mascot, cycle its moods, and see the logo set. */
@Composable
fun KenalanScreen(onBack: () -> Unit) {
    val c = SiTheme.colors
    var mood by rememberSaveable { mutableIntStateOf(0) }
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.riseIn(durationMs = 450), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircleIconButton(SiIcons.Back, "Kembali", onBack)
            Text("Kenalan dengan Pintar", fontFamily = BeVietnamPro, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.03).em, color = c.text)
        }
        Stage(mood) { mood = (mood + 1) % moods.size }
        Row(Modifier.riseIn(200), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            moods.forEachIndexed { i, m -> MoodChip(m, i == mood, Modifier.weight(1f)) { mood = i } }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 6.dp).riseIn(280),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text("Logo kita", fontFamily = BeVietnamPro, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.03).em, color = c.text)
            Text("Si Pintar v1.0", fontFamily = BeVietnamPro, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.textMuted)
        }
        LogoCards()
        Meaning()
    }
}

@Composable
private fun Stage(mood: Int, onNext: () -> Unit) {
    val m = moods[mood]
    val bg by animateColorAsState(m.stage, tween(450), label = "stage")
    val float by rememberWave(5000)
    val hint by rememberWave(1800)
    BlobCard(
        listOf(
            Blob(Palette.Purple, Offset(0.14f, 0.2f), 150.dp, alpha = 0.55f),
            Blob(Palette.Yellow, Offset(0.92f, 0.87f), 140.dp, alpha = 0.6f),
        ),
        Modifier
            .fillMaxWidth()
            .height(300.dp)
            .popIn(80)
            .pressable(onNext, haptic = true)
            .semantics { contentDescription = "Ketuk Pintar untuk ganti ekspresi" },
        shape = RoundedCornerShape(34.dp),
        base = bg,
    ) {
        Twinkles()
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 34.dp)
                .size(250.dp)
                .graphicsLayer { translationY = -7.dp.toPx() * float },
        ) {
            moods.forEachIndexed { i, mm -> MoodLayer(i == mood) { MoodArt(i, mm, i == mood) } }
        }
        Text(
            m.line,
            fontFamily = BeVietnamPro,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Bold,
            color = Palette.Ink,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 16.dp, top = 18.dp)
                .widthIn(max = 190.dp)
                .rotate(-2f)
                .shadow(16.dp, RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp), ambientColor = Palette.Ink.copy(alpha = 0.14f), spotColor = Palette.Ink.copy(alpha = 0.14f))
                .background(Palette.White, RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp))
                .padding(horizontal = 13.dp, vertical = 10.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        Text(
            "Ketuk Pintar · ${mood + 1}/${moods.size}",
            fontFamily = BeVietnamPro,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = Palette.Cream,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
                .graphicsLayer { translationY = -3.dp.toPx() * hint }
                .background(Palette.Ink.copy(alpha = 0.88f), CircleShape)
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .clearAndSetSemantics { },
        )
    }
}

@Composable
private fun MoodArt(index: Int, m: Mood, on: Boolean) {
    // Halo uses the live idle loop; the other moods are stills.
    if (index == 0) PintarSprite(Modifier.fillMaxSize(), playing = on, contentDescription = m.description.takeIf { on })
    else Image(painterResource(m.thumb), m.description.takeIf { on }, Modifier.fillMaxSize())
}

/** Crossfades a mood in with a springy settle; hidden layers sit shrunk, low and tilted. */
@Composable
private fun BoxScope.MoodLayer(on: Boolean, content: @Composable () -> Unit) {
    val alpha by animateFloatAsState(if (on) 1f else 0f, tween(300, easing = FastOutSlowInEasing), label = "moodAlpha")
    val pose by animateFloatAsState(if (on) 1f else 0f, tween(500, easing = LayerSpring), label = "moodPose")
    if (alpha == 0f && !on) return
    Box(
        Modifier.matchParentSize().graphicsLayer {
            this.alpha = alpha
            val s = 0.75f + 0.25f * pose
            scaleX = s
            scaleY = s
            translationY = 24.dp.toPx() * (1f - pose)
            rotationZ = -6f * (1f - pose)
        },
    ) { content() }
}

@Composable
private fun BoxScope.Twinkles() {
    val a by rememberWave(2600)
    val b by rememberWave(2200, delayMs = 600)
    Canvas(Modifier.matchParentSize()) {
        drawSparkle(Palette.Ink, Offset(size.width - 62.dp.toPx(), 44.dp.toPx()), 16.dp.toPx(), scale = 1f - 0.4f * a, rotation = 30f * a)
        drawSparkle(Palette.Orange, Offset(39.5.dp.toPx(), size.height - 79.5.dp.toPx()), 11.dp.toPx(), scale = 1f - 0.4f * b, rotation = 30f * b)
    }
}

@Composable
private fun MoodChip(m: Mood, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = SiTheme.colors
    val bg by animateColorAsState(if (on) m.stage else c.surface, tween(250), label = "chipBg")
    val border by animateColorAsState(if (on) c.text else c.line, tween(250), label = "chipBorder")
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .height(76.dp)
            .pressable(onClick, role = Role.Tab)
            .semantics { selected = on }
            .background(bg, shape)
            .border(2.dp, border, shape),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Image(painterResource(m.thumb), null, Modifier.size(44.dp))
        Text(m.label, fontFamily = BeVietnamPro, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = if (on) Palette.Ink else c.text)
    }
}

@Composable
private fun LogoCards() {
    val c = SiTheme.colors
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).riseIn(340), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(
            Modifier.weight(1.35f).fillMaxHeight().background(Palette.Ink, RoundedCornerShape(26.dp)).padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PintarMarkA(Modifier.size(56.dp), RoundedCornerShape(17.dp), contentDescription = "Logo lengkap Si Pintar")
                Text("Si Pintar", fontFamily = BeVietnamPro, fontSize = 21.sp, lineHeight = 23.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.04).em, color = Palette.Cream, maxLines = 1, softWrap = false)
            }
            Text(
                "Logo lengkap · splash, email, kartu nama",
                fontFamily = BeVietnamPro,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Palette.Cream.copy(alpha = 0.72f),
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        Column(
            Modifier.weight(1f).fillMaxHeight()
                .background(c.surface, RoundedCornerShape(26.dp))
                .border(1.dp, c.line, RoundedCornerShape(26.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val glow = Palette.Yellow.copy(alpha = 0.4f)
                PintarMarkD(
                    Modifier.size(56.dp).shadow(12.dp, RoundedCornerShape(17.dp), ambientColor = glow, spotColor = glow),
                    RoundedCornerShape(17.dp),
                    contentDescription = "Ikon aplikasi Si Pintar",
                )
                PintarMarkD(Modifier.size(30.dp), CircleShape, tassel = false)
            }
            Text(
                "Ikon aplikasi · layar utama HP",
                fontFamily = BeVietnamPro,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.textMuted,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@Composable
private fun Meaning() {
    val c = SiTheme.colors
    Row(
        Modifier.fillMaxWidth().riseIn(400)
            .background(c.surfaceMuted, RoundedCornerShape(24.dp))
            .border(1.dp, c.line, RoundedCornerShape(24.dp))
            .padding(horizontal = 12.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MeaningItem("Topi toga: semangat sampai wisuda", Modifier.weight(1f)) { capGlyph(c.text) }
        MeaningItem("Mata senyum: belajar tanpa takut salah", Modifier.weight(1f)) { visorGlyph() }
        MeaningItem("Robot AI: siap jelaskan kapan saja", Modifier.weight(1f)) { robotGlyph() }
    }
}

@Composable
private fun MeaningItem(text: String, modifier: Modifier, glyph: DrawScope.() -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(28.dp)) {
            val k = size.width / 24f
            scale(k, k, Offset.Zero) { glyph() }
        }
        Text(text, fontFamily = BeVietnamPro, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, color = SiTheme.colors.text, textAlign = TextAlign.Center)
    }
}

// Glyphs from the Kenalan canvas meaning row, on a 24 grid.
private val capTop by lazy { PathParser().parsePathString("M12 4L1.5 9 12 14l10.5-5z").toPath() }
private val capBase by lazy { PathParser().parsePathString("M6 11.5V16c3 2.2 9 2.2 12 0v-4.5L12 14.5z").toPath() }

private fun DrawScope.capGlyph(ink: Color) {
    drawPath(capTop, ink)
    drawPath(capBase, ink)
    drawLine(Palette.Orange, Offset(3.5f, 9.6f), Offset(3.5f, 15f), 1.6f, StrokeCap.Round)
}

private fun DrawScope.visorGlyph() {
    drawRoundRect(Palette.Ink, Offset(1f, 5f), Size(22f, 14f), CornerRadius(7f))
    val eye = Stroke(2f, cap = StrokeCap.Round)
    drawArc(Palette.Yellow, 180f, 180f, false, Offset(6f, 11f), Size(5f, 5f), style = eye)
    drawArc(Palette.Yellow, 180f, 180f, false, Offset(13f, 11f), Size(5f, 5f), style = eye)
}

private fun DrawScope.robotGlyph() {
    drawRoundRect(Palette.Purple, Offset(2f, 4f), Size(20f, 17f), CornerRadius(8f))
    drawRoundRect(Palette.Ink, Offset(5f, 8f), Size(14f, 9f), CornerRadius(4.5f))
    drawCircle(Palette.Yellow, 1.3f, Offset(9.5f, 12.5f))
    drawCircle(Palette.Yellow, 1.3f, Offset(14.5f, 12.5f))
}
