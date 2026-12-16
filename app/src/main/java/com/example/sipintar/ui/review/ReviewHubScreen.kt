package com.example.sipintar.ui.review

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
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
import com.example.sipintar.data.model.Exam
import com.example.sipintar.data.model.ReviewForecastDay
import com.example.sipintar.data.model.ReviewSummary
import com.example.sipintar.data.model.Topic
import com.example.sipintar.ui.components.BackHeader
import com.example.sipintar.ui.components.Blob
import com.example.sipintar.ui.components.BlobCard
import com.example.sipintar.ui.components.EmptyState
import com.example.sipintar.ui.components.ErrorState
import com.example.sipintar.ui.components.LedgeButton
import com.example.sipintar.ui.components.Load
import com.example.sipintar.ui.components.LoadingList
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.components.rememberReducedMotion
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import com.example.sipintar.ui.theme.topicTint
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate

/** Canvas "pop with overshoot" curve, cubic-bezier(.2,.9,.3,1.1). */
internal val GrowEasing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.1f)

data class ReviewHubData(val summary: ReviewSummary, val topics: List<Topic>, val exam: Exam?)

class ReviewHubViewModel(private val repo: Repository) : ViewModel() {
    var state by mutableStateOf<Load<ReviewHubData>>(Load.Loading)
        private set

    fun refresh() {
        viewModelScope.launch {
            if (state !is Load.Ready) state = Load.Loading
            val s = async { repo.reviewSummary() }
            val t = async { repo.topics() }
            val e = async { repo.exams() }
            state = runCatching {
                // GET /exams is sorted by date, so the first one is the nearest.
                ReviewHubData(s.await().getOrThrow(), t.await().getOrThrow(), e.await().getOrThrow().firstOrNull())
            }.fold({ Load.Ready(it) }, { err -> if (state is Load.Ready) state else Load.Failed(err.message ?: "") })
        }
    }
}

@Composable
fun ReviewHubScreen(repo: Repository, nav: Navigator) {
    val vm = viewModel { ReviewHubViewModel(repo) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    Column(
        Modifier.fillMaxSize().background(SiTheme.colors.background).statusBarsPadding().navigationBarsPadding(),
    ) {
        BackHeader("Ulang berkala", "Diulang tepat sebelum kamu lupa", nav::back, Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp).riseIn())
        Box(Modifier.weight(1f)) {
            when (val s = vm.state) {
                Load.Loading -> LoadingList()
                is Load.Failed -> ErrorState(s.message, vm::refresh, Modifier.align(Alignment.Center))
                is Load.Ready -> HubContent(s.data, nav)
            }
        }
    }
}

@Composable
private fun HubContent(d: ReviewHubData, nav: Navigator) {
    val due = d.summary.dueToday
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        if (d.summary.total == 0) {
            EmptyState(
                "🃏",
                "Belum ada kartu",
                "Soal yang kamu jawab salah di kuis otomatis jadi kartu di sini, lalu muncul lagi tepat sebelum kamu lupa.",
            )
        } else {
            DueHero(due, Modifier.riseIn(60, 550))
            LedgeButton(
                if (due > 0) "Mulai ulang $due kartu" else "Semua kartu hari ini beres",
                nav::reviewSession,
                background = Palette.Yellow,
                content = Palette.Ink,
                ledge = Color_C98F00,
                icon = SiIcons.Retry,
                enabled = due > 0,
                modifier = Modifier.riseIn(120, 550),
            )
            Forecast(d.summary.forecast, Modifier.riseIn(180, 550))
            if (d.summary.topics.isNotEmpty()) TopicList(d, Modifier.riseIn(240, 550))
        }
        ExamRow(d.exam, nav::exam, Modifier.riseIn(300, 550))
    }
}

private val Color_C98F00 = androidx.compose.ui.graphics.Color(0xFFC98F00)

@Composable
private fun DueHero(due: Int, modifier: Modifier) {
    val faint = Palette.Cream.copy(alpha = 0.75f)
    BlobCard(
        listOf(
            Blob(Palette.Purple, Offset(1f, 0.05f), 140.dp, alpha = 0.8f),
            Blob(Palette.Yellow, Offset(0.08f, 1.1f), 110.dp, alpha = 0.45f),
        ),
        modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(22.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("JATUH TEMPO HARI INI", fontFamily = BeVietnamPro, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.08.em, color = faint)
                Text("$due kartu", fontFamily = BeVietnamPro, fontSize = 44.sp, lineHeight = 46.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.045).em, color = Palette.Cream)
                Text(
                    if (due > 0) "Dari soal kuis yang pernah kamu jawab salah." else "Kartu berikutnya muncul sesuai jadwal di bawah.",
                    fontFamily = BeVietnamPro,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = Palette.Cream.copy(alpha = 0.8f),
                )
            }
            Spacer(Modifier.width(16.dp))
            CardFan()
        }
    }
}

@Composable
private fun CardFan() {
    val reduced = rememberReducedMotion()
    val a = remember { Animatable(if (reduced) 1f else 0f) }
    val b = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        launch { delay(400); a.animateTo(1f, tween(700, easing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.2f))) }
        launch { delay(500); b.animateTo(1f, tween(700, easing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.2f))) }
    }
    val px = with(LocalDensity.current) { 6.dp.toPx() }
    Box(Modifier.size(84.dp, 96.dp)) {
        val card = Modifier.padding(horizontal = 10.dp, vertical = 6.dp).fillMaxSize()
        Box(card.graphicsLayer { rotationZ = -10f * a.value; translationX = -px * a.value }.background(Palette.YellowTint, RoundedCornerShape(16.dp)))
        Box(card.graphicsLayer { rotationZ = 8f * b.value; translationX = px * b.value }.background(Palette.PurpleTint, RoundedCornerShape(16.dp)))
        Box(card.background(Palette.Cream, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            Text("?", fontFamily = BeVietnamPro, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
        }
    }
}

/** Mon..Sun initials as on the canvas strip. */
internal fun dayInitial(date: LocalDate): String = when (date.dayOfWeek) {
    DayOfWeek.MONDAY -> "S"
    DayOfWeek.TUESDAY -> "S"
    DayOfWeek.WEDNESDAY -> "R"
    DayOfWeek.THURSDAY -> "K"
    DayOfWeek.FRIDAY -> "J"
    DayOfWeek.SATURDAY -> "S"
    else -> "M"
}

private fun dayName(date: LocalDate): String =
    listOf("Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu")[date.dayOfWeek.value - 1]

@Composable
private fun Forecast(days: List<ReviewForecastDay>, modifier: Modifier) {
    val c = SiTheme.colors
    val parsed = days.mapNotNull { d -> runCatching { LocalDate.parse(d.date) to d.count }.getOrNull() }
    val max = parsed.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    val reduced = rememberReducedMotion()
    Column(
        modifier
            .fillMaxWidth()
            .background(c.surface, RoundedCornerShape(24.dp))
            .border(1.dp, c.line, RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Text("7 hari ke depan", fontFamily = BeVietnamPro, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.02).em, color = c.text)
            Text("${parsed.sumOf { it.second }} kartu", fontFamily = BeVietnamPro, fontSize = 13.sp, color = c.textMuted)
        }
        val label = "Kartu jatuh tempo: " + parsed.joinToString(", ") { (d, n) -> "${dayName(d)} $n" }
        Row(
            Modifier.fillMaxWidth().height(110.dp).semantics { contentDescription = label },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            parsed.forEachIndexed { i, (_, n) ->
                val grow = remember { Animatable(if (reduced) 1f else 0f) }
                LaunchedEffect(Unit) {
                    if (!reduced) { delay(300L + i * 60L); grow.animateTo(1f, tween(600, easing = GrowEasing)) }
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "$n",
                        fontFamily = BeVietnamPro,
                        fontSize = 11.sp,
                        fontWeight = if (i == 0) FontWeight.ExtraBold else FontWeight.Bold,
                        color = if (i == 0) c.text else c.textMuted,
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height((80f * n / max).dp.coerceAtLeast(4.dp))
                            .graphicsLayer { scaleY = grow.value; transformOrigin = TransformOrigin(0.5f, 1f) }
                            .background(
                                when {
                                    n == 0 -> c.track
                                    i == 0 -> Palette.Yellow
                                    else -> Palette.PurpleTint
                                },
                                RoundedCornerShape(8.dp),
                            ),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            parsed.forEachIndexed { i, (d, _) ->
                Text(
                    dayInitial(d),
                    fontFamily = BeVietnamPro,
                    fontSize = 12.sp,
                    fontWeight = if (i == 0) FontWeight.ExtraBold else FontWeight.SemiBold,
                    color = if (i == 0) c.text else c.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TopicList(d: ReviewHubData, modifier: Modifier) {
    val c = SiTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .background(c.surface, RoundedCornerShape(22.dp))
            .border(1.dp, c.line, RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp),
    ) {
        d.summary.topics.forEachIndexed { i, t ->
            val topic = d.topics.firstOrNull { it.id == t.topicId }
            if (i > 0) HorizontalDivider(color = c.line)
            Row(Modifier.padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(38.dp).background(topicTint(t.topicId), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Text(topic?.emoji ?: "📚", fontSize = 19.sp)
                }
                Text(topic?.name ?: t.topicId, fontFamily = BeVietnamPro, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text, modifier = Modifier.weight(1f))
                if (t.due > 0) {
                    Text(
                        "${t.due}",
                        fontFamily = BeVietnamPro,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Palette.Ink,
                        modifier = Modifier.semantics { contentDescription = "${t.due} jatuh tempo" }
                            .background(Palette.YellowTint, CircleShape).padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
                Text("${t.total} kartu", fontFamily = BeVietnamPro, fontSize = 13.sp, color = c.textMuted, textAlign = TextAlign.End, modifier = Modifier.width(60.dp))
            }
        }
    }
}

@Composable
internal fun ExamRow(exam: Exam?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .pressable(onClick)
            .background(Palette.OrangeTint, RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(38.dp).background(Palette.Orange, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            if (exam != null) {
                Text("${exam.daysLeft}", fontFamily = BeVietnamPro, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Palette.White)
            } else {
                Icon(SiIcons.Calendar, null, tint = Palette.White, modifier = Modifier.size(18.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(if (exam != null) "Mode Ujian" else "Atur Mode Ujian", fontFamily = BeVietnamPro, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
            Text(
                if (exam != null) "${exam.title}, ${daysLeftLabel(exam.daysLeft)}" else "Kartu diatur supaya semua sempat diulang sebelum ujian",
                fontFamily = BeVietnamPro,
                fontSize = 13.sp,
                color = Palette.Ink300,
            )
        }
        Icon(SiIcons.Chevron, null, tint = Palette.Ink, modifier = Modifier.size(16.dp))
    }
}

internal fun daysLeftLabel(days: Int): String = when (days) {
    0 -> "hari ini"
    1 -> "besok"
    else -> "$days hari lagi"
}
