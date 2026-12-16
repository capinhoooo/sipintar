package com.example.sipintar.ui.streak

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipintar.data.Repository
import com.example.sipintar.data.model.Progress
import com.example.sipintar.data.model.StreakRepair
import com.example.sipintar.ui.components.CircleIconButton
import com.example.sipintar.ui.components.EmptyState
import com.example.sipintar.ui.components.ErrorState
import com.example.sipintar.ui.components.FlamePaths
import com.example.sipintar.ui.components.LedgeButton
import com.example.sipintar.ui.components.Load
import com.example.sipintar.ui.components.LoadingList
import com.example.sipintar.ui.components.PillButton
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.flamePath
import com.example.sipintar.ui.components.popIn
import com.example.sipintar.ui.components.rememberLoop
import com.example.sipintar.ui.components.rememberReducedMotion
import com.example.sipintar.ui.components.rememberWave
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

data class RepairData(val offer: StreakRepair, val progress: Progress, val topicId: String?)

class StreakRepairViewModel(private val repo: Repository) : ViewModel() {
    var state by mutableStateOf<Load<RepairData>>(Load.Loading)
        private set

    fun refresh() {
        viewModelScope.launch {
            if (state !is Load.Ready) state = Load.Loading
            val offer = async { repo.streakRepair() }
            val progress = async { repo.progress() }
            val attempts = async { repo.attempts() }
            val topics = async { repo.topics() }
            state = runCatching {
                // Repair quizzes go to the topic studied most recently, else the first topic.
                val topicId = attempts.await().getOrNull()?.firstOrNull()?.topicId
                    ?: topics.await().getOrNull()?.firstOrNull()?.id
                RepairData(offer.await().getOrThrow(), progress.await().getOrThrow(), topicId)
            }.fold({ Load.Ready(it) }, { e -> if (state is Load.Ready) state else Load.Failed(e.message ?: "") })
        }
    }
}

private val dayNames = listOf("Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu")
private val initials = listOf("S", "S", "R", "K", "J", "S", "M")
private val PopEasing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.3f)

private enum class Mark { Active, Missed, Shielded, Today, Empty }
private data class Day(val date: LocalDate, val mark: Mark)

/** Last 7 days ending today; the zero XP run right before today is the break. */
private fun repairWeek(p: Progress, restored: Boolean, today: LocalDate = LocalDate.now()): List<Day> {
    val xp = p.week.mapNotNull { d -> runCatching { LocalDate.parse(d.date) to d.xp }.getOrNull() }.toMap()
    val gap = mutableSetOf<LocalDate>()
    var d = today.minusDays(1)
    while (xp.containsKey(d) && (xp[d] ?: 0) == 0) {
        gap += d
        d = d.minusDays(1)
    }
    return (6 downTo 0).map { back ->
        val date = today.minusDays(back.toLong())
        val mark = when {
            (xp[date] ?: 0) > 0 -> Mark.Active
            date == today -> Mark.Today
            date in gap -> if (restored) Mark.Shielded else Mark.Missed
            else -> Mark.Empty
        }
        Day(date, mark)
    }
}

@Composable
fun StreakRepairScreen(repo: Repository, nav: Navigator) {
    val vm = viewModel { StreakRepairViewModel(repo) }
    // Refresh on return from a quiz so finished repair quizzes count right away.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    Box(Modifier.fillMaxSize().background(SiTheme.colors.background).statusBarsPadding().navigationBarsPadding()) {
        when (val s = vm.state) {
            Load.Loading -> LoadingList()
            is Load.Failed -> ErrorState(s.message, vm::refresh, Modifier.align(Alignment.Center))
            is Load.Ready -> {
                val o = s.data.offer
                if (o.available || o.repaired) {
                    RepairContent(s.data, nav, onExpired = vm::refresh)
                } else {
                    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)) {
                        CircleIconButton(SiIcons.Cross, "Tutup", nav::home)
                        EmptyState(
                            "🔥",
                            "Tidak ada streak yang perlu dipulihkan",
                            "Kalau streak 3 hari atau lebih terputus, kamu bisa memulihkannya di sini pada hari yang sama.",
                            Modifier.weight(1f),
                            action = { PillButton("Kembali ke Beranda", nav::home) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RepairContent(data: RepairData, nav: Navigator, onExpired: () -> Unit) {
    val c = SiTheme.colors
    val o = data.offer
    val restored = o.repaired
    val week = remember(data.progress, restored) { repairWeek(data.progress, restored) }
    val missed = week.filter { it.mark == Mark.Missed || it.mark == Mark.Shielded }
    val lost = o.lostStreak ?: 0
    val days = if (restored) data.progress.streakCurrent.coerceAtLeast(lost + 1) else lost
    val needed = o.quizzesNeeded.coerceAtLeast(1)
    val done = if (restored) needed else o.quizzesDone.coerceIn(0, needed)

    Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp)) {
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(Modifier.fillMaxWidth().riseIn(), verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(SiIcons.Cross, "Tutup", nav::back)
            Spacer(Modifier.weight(1f))
            if (!restored) o.expiresAt?.let { Countdown(it, onExpired) }
        }

        Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
            if (restored) LitFlame(days) else BrokenFlame(days)
        }

        val missedLabel = when {
            missed.size == 1 -> "Kamu terlewat hari ${dayNames[missed.first().date.dayOfWeek.value - 1]}."
            missed.size > 1 -> "Kamu terlewat ${missed.size} hari."
            else -> "Streak-mu sempat terputus."
        }
        val shieldLabel = if (missed.size == 1 && missed.first().date == LocalDate.now().minusDays(1)) "Kemarin terlindungi." else "Hari yang terlewat terlindungi."
        Column(Modifier.fillMaxWidth().riseIn(80), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (restored) "Streak menyala lagi!" else "Streak $lost harimu terputus",
                fontFamily = BeVietnamPro,
                fontSize = 28.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.035).em,
                color = c.text,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                if (restored) "$shieldLabel Belajar lagi besok supaya terus bertambah." else "$missedLabel Masih bisa dipulihkan sampai tengah malam.",
                fontFamily = BeVietnamPro,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = c.textMuted,
                textAlign = TextAlign.Center,
            )
        }

        WeekRow(week, Modifier.riseIn(140))

        Column(
            Modifier
                .fillMaxWidth()
                .riseIn(200)
                .background(c.surface, RoundedCornerShape(24.dp))
                .border(1.dp, c.line, RoundedCornerShape(24.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Selesaikan $needed kuis hari ini", fontFamily = BeVietnamPro, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.02).em, color = c.text)
                Text("$done/$needed", fontFamily = BeVietnamPro, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = c.text)
            }
            com.example.sipintar.ui.components.GrowBar(
                done.toFloat() / needed,
                if (restored) Palette.Green else Palette.Orange,
                height = 10.dp,
                durationMs = 600,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..needed).forEach { n -> QuizStep(n, done >= n, Modifier.weight(1f)) }
            }
        }

    }
        Spacer(Modifier.height(18.dp))
        Column(Modifier.riseIn(260), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (restored) {
                LedgeButton(
                    "Kembali ke Beranda",
                    nav::home,
                    background = Palette.Ink,
                    content = Palette.Cream,
                    ledge = Color(0xFF170A20),
                    modifier = Modifier.popIn(600),
                )
            } else {
                val topicId = data.topicId
                LedgeButton(
                    if (done == 0) "Kerjakan kuis pertama" else "Kerjakan kuis kedua",
                    { if (topicId != null) nav.quiz(topicId) },
                    background = Palette.Orange,
                    content = Palette.White,
                    ledge = Palette.OrangeDeep,
                    enabled = topicId != null,
                )
                Text(
                    "Pemulihan bisa dipakai sekali setiap 30 hari.\nPengingat ini juga dikirim ke emailmu.",
                    fontFamily = BeVietnamPro,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = c.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Countdown(expiresAt: String, onExpired: () -> Unit) {
    val end = remember(expiresAt) { runCatching { Instant.parse(expiresAt) }.getOrNull() } ?: return
    val left by produceState(Duration.between(Instant.now(), end), end) {
        while (true) {
            value = Duration.between(Instant.now(), end)
            if (value.isNegative) break
            delay(30_000)
        }
    }
    LaunchedEffect(left.isNegative) { if (left.isNegative) onExpired() }
    val h = left.toHours().coerceAtLeast(0)
    val m = (left.toMinutes() % 60).coerceAtLeast(0)
    val label = when {
        left.isNegative -> "Waktu habis"
        h > 0 -> "Sisa $h jam $m menit"
        else -> "Sisa $m menit"
    }
    Row(
        Modifier.background(Palette.DangerTint, CircleShape).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(SiIcons.Timer, null, tint = Palette.DangerDeep, modifier = Modifier.size(14.dp))
        Text(label, fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Palette.DangerDeep)
    }
}

@Composable
private fun BrokenFlame(days: Int) {
    val sway by rememberWave(4000)
    Box(
        Modifier
            .size(150.dp, 190.dp)
            .graphicsLayer { rotationZ = -2f + 4f * sway }
            .semantics { contentDescription = "Api streak padam di $days hari" },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            flamePath(FlamePaths.OUTER, Palette.Line)
            flamePath(FlamePaths.OUTER, Color(0xFFD3CBC2), strokeWidth = 3f)
            flamePath(FlamePaths.CRACK, Palette.Cream, strokeWidth = 5f)
        }
        FlameNumber(days, Color(0xFFA79BA9))
    }
}

@Composable
private fun BoxScope.FlameNumber(days: Int, color: Color, modifier: Modifier = Modifier) {
    Text(
        "$days",
        fontFamily = BeVietnamPro,
        fontSize = 46.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.05).em,
        color = color,
        textAlign = TextAlign.Center,
        modifier = modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp),
    )
}

@Composable
private fun LitFlame(days: Int) {
    val reduced = rememberReducedMotion()
    val ignite = remember { Animatable(if (reduced) 1f else 0f) }
    val scale = remember { Animatable(if (reduced) 1f else 0.7f) }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        launch { ignite.animateTo(1f, tween(800)) }
        scale.animateTo(1f, keyframes { durationMillis = 800; 1.12f at 480 using PopEasing })
    }
    val glow by rememberWave(2400)
    val flicker by rememberWave(1800)
    val sparkA by rememberLoop(1600, 200)
    val sparkB by rememberLoop(1800, 700)
    val sparkC by rememberLoop(1500, 1100)
    val outer = lerp(Palette.Line, Palette.Orange, ignite.value)
    val inner = lerp(Palette.Line, Palette.Yellow, ignite.value)
    Box(Modifier.size(260.dp, 200.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(220.dp)
                .graphicsLayer {
                    val s = 1f + 0.08f * glow
                    scaleX = s
                    scaleY = s
                    alpha = (0.55f + 0.3f * glow) * ignite.value
                }
                .drawBehind {
                    drawCircle(Brush.radialGradient(listOf(Palette.Yellow.copy(alpha = 0.55f), Palette.Orange.copy(alpha = 0f)), radius = size.minDimension / 2))
                },
        )
        if (!reduced) {
            Spark(sparkA, Palette.Yellow, 8.dp, Offset(-45f, 20f))
            Spark(sparkB, Palette.Orange, 6.dp, Offset(75f, 40f))
            Spark(sparkC, Palette.Yellow, 7.dp, Offset(25f, 0f))
        }
        Box(
            Modifier
                .size(150.dp, 190.dp)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .semantics { contentDescription = "Api streak menyala, $days hari" },
        ) {
            Canvas(
                Modifier.fillMaxSize().graphicsLayer {
                    transformOrigin = TransformOrigin(0.5f, 1f)
                    scaleY = 1f + 0.05f * flicker
                    rotationZ = -1.5f * flicker
                },
            ) {
                flamePath(FlamePaths.OUTER, outer)
                flamePath(FlamePaths.INNER, inner)
            }
            FlameNumber(days, Palette.Ink, Modifier.popIn(400))
        }
    }
}

/** Rises 70dp and fades, like the canvas spark keyframes; [at] is offset from the flame's center. */
@Composable
private fun Spark(t: Float, color: Color, size: androidx.compose.ui.unit.Dp, at: Offset) {
    Box(
        Modifier
            .offset(at.x.dp, at.y.dp)
            .size(size)
            .graphicsLayer {
                translationY = -70.dp.toPx() * t
                val s = 0.4f + 0.6f * t
                scaleX = s
                scaleY = s
                alpha = if (t < 0.3f) t / 0.3f else 1f - (t - 0.3f) / 0.7f
            }
            .background(color, CircleShape),
    )
}

@Composable
private fun WeekRow(days: List<Day>, modifier: Modifier) {
    val c = SiTheme.colors
    val description = days.joinToString { d ->
        val name = dayNames[d.date.dayOfWeek.value - 1]
        when (d.mark) {
            Mark.Active -> "$name menyala"
            Mark.Missed -> "$name terlewat"
            Mark.Shielded -> "$name dipulihkan"
            Mark.Today -> "$name hari ini"
            Mark.Empty -> "$name kosong"
        }
    }
    Row(modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = description }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        days.forEachIndexed { i, d ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val dot = Modifier.size(38.dp)
                when (d.mark) {
                    Mark.Active -> Box(dot.background(Palette.OrangeTint, CircleShape), contentAlignment = Alignment.Center) { Text("🔥", fontSize = 18.sp) }
                    Mark.Shielded -> Box(dot.popIn(300 + i * 60).background(Palette.FreezeTint, CircleShape), contentAlignment = Alignment.Center) { Text("🛡️", fontSize = 18.sp) }
                    Mark.Missed -> Box(dot.dashedCircle(Palette.DangerMid), contentAlignment = Alignment.Center) {
                        Text("✕", fontFamily = BeVietnamPro, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Palette.DangerMid)
                    }
                    Mark.Today -> Box(dot.border(4.dp, c.accentTint, CircleShape).padding(4.dp).border(2.dp, c.text, CircleShape))
                    Mark.Empty -> Box(dot.dashedCircle(c.line))
                }
                Text(initials[d.date.dayOfWeek.value - 1], fontFamily = BeVietnamPro, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = c.textMuted)
            }
        }
    }
}

private fun Modifier.dashedCircle(color: Color) = drawBehind {
    val w = 2.dp.toPx()
    drawCircle(color, radius = size.minDimension / 2 - w / 2, style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
}

@Composable
private fun QuizStep(n: Int, ok: Boolean, modifier: Modifier) {
    val bg by animateColorAsState(if (ok) Palette.GreenTint else SiTheme.colors.surfaceMuted, tween(300), label = "stepBg")
    val tick by animateColorAsState(if (ok) Palette.Green else Palette.Line, tween(300), label = "tick")
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(bg).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(26.dp).graphicsLayer { val s = if (ok) 1f else 0.8f; scaleX = s; scaleY = s }.background(tick, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(SiIcons.Check, null, tint = Palette.White, modifier = Modifier.size(14.dp)) }
        Text("Kuis $n", fontFamily = BeVietnamPro, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (ok) Palette.Ink else SiTheme.colors.text)
    }
}
