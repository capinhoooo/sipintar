package com.example.sipintar.ui.quiz

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.sipintar.data.model.Explanation
import com.example.sipintar.ui.components.LedgeButton
import com.example.sipintar.ui.components.Load
import com.example.sipintar.ui.components.OutlineButton
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.rememberLoop
import com.example.sipintar.ui.components.rememberReducedMotion
import com.example.sipintar.ui.components.rememberWave
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import kotlinx.coroutines.delay

private val Ochre = Color(0xFF6B4B00)

/** Renders `**bold**` spans the model may use; everything else stays plain text. */
internal fun boldSpans(text: String): AnnotatedString = buildAnnotatedString {
    text.split("**").forEachIndexed { i, part ->
        if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
    }
}

/** Expanded "Kenapa jawabanku salah?" sheet (Explain canvas). Palette is fixed light like the canvas sheet. */
@Composable
internal fun ExplainPanel(
    state: Load<Explanation>,
    chosen: String,
    seeding: Boolean,
    seedError: String?,
    lastQuestion: Boolean,
    onRetry: () -> Unit,
    onAskTutor: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    // 1 thinking, 2..4 the three parts, 5 actions; parts land one by one 650ms apart.
    var step by remember { mutableIntStateOf(1) }
    LaunchedEffect(state is Load.Ready) {
        if (state !is Load.Ready) { step = 1; return@LaunchedEffect }
        if (reduced) { step = 5; return@LaunchedEffect }
        step = 2
        while (step < 5) { delay(650); step++ }
    }
    val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    Column(
        modifier
            .fillMaxWidth()
            .fillMaxHeight(0.68f)
            .shadow(24.dp, shape, ambientColor = Palette.Ink.copy(alpha = 0.2f), spotColor = Palette.Ink.copy(alpha = 0.2f))
            .background(Palette.Cream, shape)
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 5.dp).background(Palette.Line, RoundedCornerShape(3.dp)))
        Header(chosen)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when (state) {
                Load.Loading -> Thinking()
                is Load.Failed -> {
                    Text(state.message, fontFamily = BeVietnamPro, fontSize = 15.sp, lineHeight = 22.sp, color = Palette.DangerDeep)
                    OutlineButton("Coba lagi", onRetry, icon = SiIcons.Retry)
                }
                is Load.Ready -> {
                    val e = state.data
                    if (step >= 2) Part("1", Palette.DangerTint, Palette.DangerDeep, e.whyWrong)
                    if (step >= 3) Part("2", Palette.GreenTint, Palette.GreenDeep, e.whyRight)
                    if (step >= 4) Tip(e.tip)
                }
            }
        }
        if (step >= 5 || state is Load.Failed) {
            Column(Modifier.riseIn(durationMs = 450, distance = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state is Load.Ready) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(SiIcons.Check, null, tint = Palette.Green, modifier = Modifier.size(16.dp))
                        Text("Soal ini otomatis masuk ke Ulang berkala.", fontFamily = BeVietnamPro, fontSize = 13.sp, color = Palette.Ink300)
                    }
                }
                seedError?.let { Text(it, fontFamily = BeVietnamPro, fontSize = 13.sp, color = Palette.DangerDeep) }
                OutlineButton("Masih bingung? Tanya Si Pintar", onAskTutor, border = Palette.Line, loading = seeding)
                LedgeButton(
                    if (lastQuestion) "Paham, lihat hasil" else "Paham, lanjut",
                    onContinue,
                    background = Palette.Ink,
                    content = Palette.Cream,
                    ledge = Color(0xFF170A20),
                    enabled = !seeding,
                )
            }
        }
    }
}

@Composable
private fun Header(chosen: String) {
    val tw by rememberWave(2000)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(40.dp).background(Palette.Ink, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
            Icon(
                SiIcons.Star,
                null,
                tint = Palette.Yellow,
                modifier = Modifier.size(22.dp).graphicsLayer {
                    val s = 1f - 0.2f * tw
                    scaleX = s
                    scaleY = s
                    rotationZ = 25f * tw
                },
            )
        }
        Column(Modifier.weight(1f)) {
            Text("Kenapa jawabanmu salah", fontFamily = BeVietnamPro, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.02).em, color = Palette.Ink)
            Text("Dijelaskan khusus untuk jawabanmu", fontFamily = BeVietnamPro, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink300)
        }
        Text(
            "Kamu: $chosen",
            fontFamily = BeVietnamPro,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Palette.DangerDeep,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 140.dp).background(Palette.DangerTint, CircleShape).padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun Thinking() {
    val spin by rememberLoop(800)
    val shimmer by rememberLoop(1200)
    Column(
        Modifier.padding(top = 4.dp).semantics {
            contentDescription = "Si Pintar sedang menganalisis jawabanmu"
            liveRegion = LiveRegionMode.Polite
        },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.size(16.dp).graphicsLayer { rotationZ = 360f * spin }.drawBehind {
                    val w = 2.5.dp.toPx()
                    val inset = w / 2
                    val arcSize = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
                    drawArc(Palette.PurpleTint, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(w))
                    drawArc(Palette.Ink, -90f, 90f, false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Butt))
                },
            )
            Text("Menganalisis jawabanmu...", fontFamily = BeVietnamPro, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink300)
        }
        listOf(0.92f, 0.78f, 0.85f).forEach { f ->
            Box(
                Modifier.fillMaxWidth(f).height(14.dp).drawBehind {
                    // Canvas: 400px-wide gradient sliding 400px per 1.2s loop.
                    val band = 400.dp.toPx()
                    val x = -200.dp.toPx() + band * shimmer
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(Palette.Track, Palette.Warm, Palette.Track), startX = x, endX = x + band, tileMode = androidx.compose.ui.graphics.TileMode.Mirror),
                        cornerRadius = CornerRadius(7.dp.toPx()),
                    )
                },
            )
        }
    }
}

@Composable
private fun Part(n: String, tint: Color, fg: Color, text: String) {
    Row(Modifier.riseIn(durationMs = 450, distance = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(26.dp).background(tint, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            Text(n, fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = fg)
        }
        Text(boldSpans(text), fontFamily = BeVietnamPro, fontSize = 15.sp, lineHeight = 22.sp, color = Palette.Ink, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Tip(text: String) {
    Row(
        Modifier.riseIn(durationMs = 450, distance = 12.dp).fillMaxWidth().background(Palette.YellowTint, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(SiIcons.Bulb, null, tint = Ochre, modifier = Modifier.padding(top = 2.dp).size(18.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Cara mengingat: ") }
                append(boldSpans(text))
            },
            fontFamily = BeVietnamPro,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = Palette.InkSoft,
            modifier = Modifier.weight(1f),
        )
    }
}
