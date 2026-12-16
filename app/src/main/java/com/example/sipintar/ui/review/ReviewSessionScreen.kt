package com.example.sipintar.ui.review

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipintar.data.Repository
import com.example.sipintar.data.model.ReviewCard
import com.example.sipintar.data.model.ReviewGrade
import com.example.sipintar.data.model.Reward
import com.example.sipintar.data.model.Topic
import com.example.sipintar.ui.components.CircleIconButton
import com.example.sipintar.ui.components.EmptyState
import com.example.sipintar.ui.components.ErrorState
import com.example.sipintar.ui.components.LedgeButton
import com.example.sipintar.ui.components.Load
import com.example.sipintar.ui.components.LoadingList
import com.example.sipintar.ui.components.OutlineButton
import com.example.sipintar.ui.components.PillButton
import com.example.sipintar.ui.components.RewardOverlay
import com.example.sipintar.ui.components.RiseEasing
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.popIn
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.components.rememberReducedMotion
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import com.example.sipintar.ui.theme.topicTint
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** One flashcard on screen; [card] is null for local practice cards built from a quiz attempt. */
data class SessionCard(
    val key: String,
    val topicId: String,
    val front: String,
    val answer: String,
    val explanation: String,
    val meta: String,
    val card: ReviewCard? = null,
)

class ReviewSessionViewModel(private val repo: Repository, private val attemptId: String?) : ViewModel() {
    val practice = attemptId != null
    var state by mutableStateOf<Load<Unit>>(Load.Loading)
        private set
    val queue = mutableStateListOf<SessionCard>()
    var total by mutableIntStateOf(0)
        private set
    var done by mutableIntStateOf(0)
        private set
    var flipped by mutableStateOf(false)
        private set
    var leaving by mutableStateOf(false)
        private set
    var grading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var toast by mutableStateOf<String?>(null)
        private set
    var reward by mutableStateOf<Reward?>(null)
    /** Bumped every time a card leaves, so a requeued card still deals in again. */
    var turn by mutableIntStateOf(0)
        private set
    /** Due cards still waiting after this batch (GET /review/due is capped). */
    var moreDue by mutableIntStateOf(0)
        private set
    private val intervals = mutableListOf<Int>()
    private var topics: List<Topic> = emptyList()
    private var toastJob: Job? = null

    val current get() = queue.firstOrNull()
    val finished get() = state is Load.Ready && total > 0 && queue.isEmpty()

    init { load() }

    fun load() {
        state = Load.Loading
        viewModelScope.launch {
            val t = async { repo.topics() }
            val due = if (attemptId == null) async { repo.reviewDue() } else null
            topics = t.await().getOrDefault(emptyList())
            val cards: Result<List<SessionCard>> = if (attemptId != null) {
                repo.attempt(attemptId).map { d ->
                    d.quiz.questions.filter { q -> d.answers.getOrElse(q.index) { -1 } != q.answerIndex }.map { q ->
                        SessionCard("q${q.index}", d.quiz.topicId, q.question, q.options[q.answerIndex], q.explanation, "")
                    }
                }
            } else {
                due!!.await().map { list -> list.map { it.toSession() } }
            }
            cards.onSuccess { list ->
                queue.clear()
                queue.addAll(list.map { it.copy(meta = it.meta.ifEmpty { practiceMeta(it.topicId) }) })
                total = list.size
                done = 0
                intervals.clear()
                flipped = false
                moreDue = 0
                state = Load.Ready(Unit)
            }.onFailure { state = Load.Failed(it.message ?: "") }
        }
    }

    fun topic(id: String) = topics.firstOrNull { it.id == id }

    fun flip() { if (!leaving && !grading) flipped = !flipped }

    fun grade(g: ReviewGrade) {
        val c = current ?: return
        val card = c.card ?: return
        if (!flipped || leaving || grading) return
        error = null
        grading = true
        viewModelScope.launch {
            repo.gradeCard(card.id, g)
                .onSuccess { res ->
                    intervals += res.intervalDays
                    showToast(if (res.intervalDays <= 1) "Muncul lagi besok" else "Muncul lagi dalam ${res.intervalDays} hari")
                    val r = res.reward
                    if (r.leveledUp || r.newBadges.isNotEmpty() || r.questsCompleted.isNotEmpty() || r.streakRepaired || r.rankUp != null || r.raceFreezeAwarded) reward = r
                    advance(requeue = false)
                }
                .onFailure { error = it.message }
            grading = false
        }
    }

    /** Practice mode: cards not yet remembered go to the back of the queue. */
    fun selfGrade(remembered: Boolean) {
        if (!flipped || leaving) return
        viewModelScope.launch { advance(requeue = !remembered) }
    }

    private suspend fun advance(requeue: Boolean) {
        leaving = true
        delay(380)
        val c = queue.removeAt(0)
        if (requeue) queue.add(c) else done++
        flipped = false
        leaving = false
        turn++
        if (queue.isEmpty() && !practice) {
            repo.reviewSummary().onSuccess { moreDue = it.dueToday }
        }
    }

    private fun showToast(text: String) {
        toastJob?.cancel()
        toastJob = viewModelScope.launch {
            toast = text
            delay(1600)
            toast = null
        }
    }

    val summary: String get() {
        if (practice) return "$total soal dilatih. Semuanya sudah ada di Ulang berkala dan muncul lagi besok."
        val tomorrow = intervals.count { it <= 1 }
        return "$total kartu selesai diulang. $tomorrow muncul lagi besok, ${intervals.size - tomorrow} dijadwalkan beberapa hari lagi."
    }

    private fun practiceMeta(topicId: String) = "Salah di kuis ${topic(topicId)?.name ?: ""}".trim()

    private fun ReviewCard.toSession(): SessionCard {
        // Quiz cards store "correct option\n\nexplanation"; lecture cards are free text.
        val answer = answerIndex?.let { options?.getOrNull(it) } ?: back.substringBefore("\n\n")
        val explanation = if (answerIndex != null || back.contains("\n\n")) back.substringAfter("\n\n", "") else ""
        return SessionCard(id, topicId, front, answer, explanation, metaFor(this), this)
    }

    private fun metaFor(c: ReviewCard): String {
        val topicName = topic(c.topicId)?.name.orEmpty()
        if (c.reps == 0) return if (c.source == "lecture") "Dari rekaman kuliah $topicName".trim() else "Salah di kuis $topicName".trim()
        val last = runCatching { LocalDate.parse(c.dueDate).minusDays(c.intervalDays.toLong()) }.getOrNull()
        return "Diulang ${c.reps} kali" + (last?.let { ", terakhir ${relativeDay(it)}" } ?: "")
    }
}

private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("id-ID"))

internal fun relativeDay(date: LocalDate): String = when (val d = ChronoUnit.DAYS.between(date, LocalDate.now())) {
    0L -> "hari ini"
    1L -> "kemarin"
    in 2L..6L -> "$d hari lalu"
    else -> dayMonth.format(date)
}

internal fun intervalLabel(days: Int) = if (days <= 1) "Besok" else "$days hari"

@Composable
fun ReviewSessionScreen(repo: Repository, attemptId: String?, nav: Navigator) {
    val vm = viewModel(key = "review-session-${attemptId ?: "due"}") { ReviewSessionViewModel(repo, attemptId) }
    Box(Modifier.fillMaxSize().background(SiTheme.colors.background).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp)) {
            SessionHeader(vm, nav::back)
            Spacer(Modifier.height(18.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (val s = vm.state) {
                    Load.Loading -> LoadingList()
                    is Load.Failed -> ErrorState(s.message, vm::load, Modifier.align(Alignment.Center))
                    is Load.Ready -> when {
                        vm.total == 0 -> EmptyState(
                            "🎉",
                            if (vm.practice) "Tidak ada soal yang salah" else "Tidak ada kartu jatuh tempo",
                            if (vm.practice) "Semua jawabanmu di kuis ini sudah benar." else "Semua kartu sudah diulang. Cek lagi besok, ya.",
                            Modifier.align(Alignment.Center),
                            action = { PillButton("Kembali", nav::back) },
                        )
                        vm.finished -> Finished(vm, nav)
                        else -> InSession(vm)
                    }
                }
            }
        }
        AnimatedVisibility(
            vm.toast != null,
            enter = fadeIn(tween(240)) + slideInVertically(tween(240)) { it / 2 } + scaleIn(tween(240), initialScale = 0.9f),
            exit = fadeOut(tween(240)) + slideOutVertically(tween(240)) { -it / 4 },
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 72.dp),
        ) { Toast(vm.toast.orEmpty()) }
    }
    vm.reward?.let { RewardOverlay(it, "Kerja bagus!") { vm.reward = null } }
}

@Composable
private fun SessionHeader(vm: ReviewSessionViewModel, onBack: () -> Unit) {
    val c = SiTheme.colors
    val ratio = if (vm.total == 0) 0f else vm.done.toFloat() / vm.total
    val w by animateFloatAsState(ratio, tween(500, easing = RiseEasing), label = "sessionBar")
    Row(Modifier.fillMaxWidth().riseIn(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircleIconButton(SiIcons.Back, "Kembali", onBack)
        Box(
            Modifier
                .weight(1f)
                .height(10.dp)
                .semantics {
                    contentDescription = "Progres sesi"
                    progressBarRangeInfo = ProgressBarRangeInfo(vm.done.toFloat(), 0f..vm.total.coerceAtLeast(1).toFloat())
                }
                .background(c.track, RoundedCornerShape(5.dp)),
        ) {
            Box(Modifier.fillMaxWidth(w).height(10.dp).background(c.success, RoundedCornerShape(5.dp)))
        }
        Text("${vm.done}/${vm.total}", fontFamily = BeVietnamPro, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = c.text)
    }
}

@Composable
private fun InSession(vm: ReviewSessionViewModel) {
    val card = vm.current ?: return
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp, bottom = 10.dp)) {
            Box(
                Modifier.fillMaxSize().padding(start = 22.dp, end = 22.dp, top = 22.dp).padding(bottom = 0.dp)
                    .graphicsLayer { translationY = 10.dp.toPx() }.rotate(3f).background(Palette.PurpleTint, RoundedCornerShape(28.dp)),
            )
            Box(
                Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 12.dp)
                    .graphicsLayer { translationY = 4.dp.toPx() }.rotate(-2f).background(Palette.YellowTint, RoundedCornerShape(28.dp)),
            )
            FlipCard(vm, card)
        }
        vm.error?.let {
            Text(it, fontFamily = BeVietnamPro, fontSize = 13.sp, color = SiTheme.colors.danger, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        Box(Modifier.fillMaxWidth().height(68.dp), contentAlignment = Alignment.Center) {
            if (!vm.flipped) {
                LedgeButton("Lihat jawaban", vm::flip, background = Palette.Ink, content = Palette.Cream, ledge = Color(0xFF170A20))
            } else if (vm.practice) {
                Row(Modifier.fillMaxWidth().riseIn(durationMs = 350), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GradeButton("Belum ingat", "Ulangi lagi", Palette.DangerTint, Palette.DangerDeep, Modifier.weight(1f)) { vm.selfGrade(false) }
                    GradeButton("Sudah ingat", "Lanjut", Palette.GreenTint, Palette.GreenDeep, Modifier.weight(1f)) { vm.selfGrade(true) }
                }
            } else {
                val p = card.card?.preview ?: return@Box
                Row(Modifier.fillMaxWidth().riseIn(durationMs = 350), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GradeButton("Lupa", intervalLabel(p.again), Palette.DangerTint, Palette.DangerDeep, Modifier.weight(1f), vm.grading) { vm.grade(ReviewGrade.Again) }
                    GradeButton("Sulit", intervalLabel(p.hard), Palette.YellowTint, Color(0xFF6B4B00), Modifier.weight(1f), vm.grading) { vm.grade(ReviewGrade.Hard) }
                    GradeButton("Ingat", intervalLabel(p.good), Palette.GreenTint, Palette.GreenDeep, Modifier.weight(1f), vm.grading) { vm.grade(ReviewGrade.Good) }
                    GradeButton("Mudah", intervalLabel(p.easy), Palette.PurpleTint, Color(0xFF4A2A6B), Modifier.weight(1f), vm.grading) { vm.grade(ReviewGrade.Easy) }
                }
            }
        }
    }
}

@Composable
private fun FlipCard(vm: ReviewSessionViewModel, card: SessionCard) {
    val reduced = rememberReducedMotion()
    val density = LocalDensity.current
    // Re-keyed per card so each one deals in fresh.
    val deal = remember(vm.turn) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(vm.turn) { if (!reduced) deal.animateTo(1f, tween(450, easing = GrowEasing)) }
    val leave by animateFloatAsState(if (vm.leaving) 1f else 0f, if (reduced || !vm.leaving) tween(0) else tween(380, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)), label = "leave")
    val rotation by animateFloatAsState(
        if (vm.flipped) 180f else 0f,
        if (reduced) tween(0) else tween(600, easing = CubicBezierEasing(0.3f, 1.2f, 0.5f, 1f)),
        label = "flip",
    )
    val topic = vm.topic(card.topicId)
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val d = deal.value
                val px = with(density) { 40.dp.toPx() }
                translationY = (1f - d) * px - leave * px
                val s = (0.9f + 0.1f * d) * (1f - 0.08f * leave)
                scaleX = s
                scaleY = s
                alpha = (d * (1f - leave)).coerceIn(0f, 1f)
            }
            .semantics { contentDescription = if (vm.flipped) "Tampilkan soal" else "Tampilkan jawaban" }
            .pressable(vm::flip, role = Role.Button),
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                rotationY = rotation
                cameraDistance = 12f * density.density
            },
        ) {
            if (rotation <= 90f) {
                CardFace(Palette.White, bordered = true) {
                    Text(
                        listOfNotNull(topic?.emoji, topic?.name).joinToString(" ").ifEmpty { card.topicId },
                        fontFamily = BeVietnamPro,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Palette.Ink,
                        modifier = Modifier.background(topicTint(card.topicId), CircleShape).padding(horizontal = 11.dp, vertical = 5.dp),
                    )
                    Text(
                        card.front,
                        fontFamily = BeVietnamPro,
                        fontSize = 22.sp,
                        lineHeight = 29.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.02).em,
                        color = Palette.Ink,
                        modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    )
                    Spacer(Modifier.weight(1f))
                    Text(card.meta, fontFamily = BeVietnamPro, fontSize = 13.sp, color = Palette.Ink300)
                }
            } else {
                CardFace(Palette.Ink, bordered = false, Modifier.graphicsLayer { rotationY = 180f }) {
                    Text("JAWABAN", fontFamily = BeVietnamPro, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.08.em, color = Palette.Cream.copy(alpha = 0.7f))
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val long = card.answer.length > 40
                        Text(
                            card.answer,
                            fontFamily = BeVietnamPro,
                            fontSize = if (long) 22.sp else 32.sp,
                            lineHeight = if (long) 28.sp else 36.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.035).em,
                            color = Palette.Yellow,
                        )
                        if (card.explanation.isNotBlank()) {
                            Text(card.explanation, fontFamily = BeVietnamPro, fontSize = 15.sp, lineHeight = 22.sp, color = Palette.Cream.copy(alpha = 0.85f))
                        }
                    }
                    Text(
                        if (vm.practice) "Sudah ingat jawabannya?" else "Seberapa mudah kamu mengingatnya?",
                        fontFamily = BeVietnamPro,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Palette.Cream.copy(alpha = 0.7f),
                    )
                }
            }
        }
    }
}

@Composable
private fun CardFace(color: Color, bordered: Boolean, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier
            .fillMaxSize()
            .shadow(if (bordered) 16.dp else 20.dp, shape, ambientColor = Palette.Ink.copy(alpha = 0.2f), spotColor = Palette.Ink.copy(alpha = 0.25f))
            .background(color, shape)
            .then(if (bordered) Modifier.border(1.dp, Palette.Line, shape) else Modifier)
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

@Composable
private fun GradeButton(label: String, sub: String, bg: Color, fg: Color, modifier: Modifier, busy: Boolean = false, onClick: () -> Unit) {
    Column(
        modifier
            .height(64.dp)
            .graphicsLayer { alpha = if (busy) 0.6f else 1f }
            .pressable(onClick, enabled = !busy, haptic = true)
            .background(bg, RoundedCornerShape(18.dp)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Text(label, fontFamily = BeVietnamPro, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = fg)
        Text(sub, fontFamily = BeVietnamPro, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = fg.copy(alpha = 0.85f))
    }
}

@Composable
private fun Toast(text: String) {
    Row(
        Modifier
            .semantics { contentDescription = text }
            .shadow(12.dp, CircleShape, ambientColor = Palette.Ink.copy(alpha = 0.25f), spotColor = Palette.Ink.copy(alpha = 0.25f))
            .background(Palette.Ink, CircleShape)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(SiIcons.Calendar, null, tint = Palette.Yellow, modifier = Modifier.size(16.dp))
        Text(text, fontFamily = BeVietnamPro, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Palette.Cream)
    }
}

@Composable
private fun Finished(vm: ReviewSessionViewModel, nav: Navigator) {
    val c = SiTheme.colors
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(96.dp).popIn().background(c.successTint, RoundedCornerShape(32.dp)), contentAlignment = Alignment.Center) {
            Icon(SiIcons.Check, null, tint = c.success, modifier = Modifier.size(48.dp))
        }
        Text("Sesi selesai!", fontFamily = BeVietnamPro, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.035).em, color = c.text, modifier = Modifier.riseIn(200))
        Text(vm.summary, fontFamily = BeVietnamPro, fontSize = 15.sp, lineHeight = 22.sp, color = c.textMuted, textAlign = TextAlign.Center, modifier = Modifier.riseIn(300))
        Spacer(Modifier.height(10.dp))
        when {
            vm.practice -> OutlineButton("Ulangi sesi", vm::load, Modifier.width(200.dp).riseIn(400))
            vm.moreDue > 0 -> OutlineButton("Lanjut ${vm.moreDue} kartu lagi", vm::load, Modifier.width(240.dp).riseIn(400))
        }
        PillButton("Kembali ke Beranda", nav::home, Modifier.fillMaxWidth().height(56.dp).riseIn(500))
    }
}
