package com.example.sipintar.ui.exam

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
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
import com.example.sipintar.data.model.ExamIntensity
import com.example.sipintar.data.model.ExamProjection
import com.example.sipintar.data.model.Topic
import com.example.sipintar.ui.components.BackHeader
import com.example.sipintar.ui.components.Blob
import com.example.sipintar.ui.components.BlobCard
import com.example.sipintar.ui.components.CircleIconButton
import com.example.sipintar.ui.components.EmptyState
import com.example.sipintar.ui.components.ErrorState
import com.example.sipintar.ui.components.GrowBar
import com.example.sipintar.ui.components.Load
import com.example.sipintar.ui.components.LoadingList
import com.example.sipintar.ui.components.PillButton
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.components.rememberReducedMotion
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ExamData(val exams: List<Exam>, val topics: List<Topic>)

/** Mirrors QUIZZES_PER_DAY in backend/app/mastery.py; the plan's minutes already include them. */
internal fun quizzesPerDay(i: ExamIntensity) = if (i == ExamIntensity.Ngebut) 2 else 1

internal fun ExamProjection.of(i: ExamIntensity) = when (i) {
    ExamIntensity.Santai -> santai
    ExamIntensity.Normal -> normal
    ExamIntensity.Ngebut -> ngebut
}

private val longDate = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.forLanguageTag("id-ID"))

internal fun examDateLong(iso: String): String =
    runCatching { longDate.format(LocalDate.parse(iso)).replaceFirstChar { it.uppercase() } }.getOrDefault(iso)

class ExamViewModel(private val repo: Repository) : ViewModel() {
    var state by mutableStateOf<Load<ExamData>>(Load.Loading)
        private set
    var selectedId by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
        private set
    var saving by mutableStateOf(false)
        private set
    /** Sheet target: null closed, [NEW] for create, else the exam id being edited. */
    var sheet by mutableStateOf<String?>(null)
    var sheetError by mutableStateOf<String?>(null)
        private set

    fun refresh() {
        viewModelScope.launch {
            if (state !is Load.Ready) state = Load.Loading
            val e = async { repo.exams() }
            val t = async { repo.topics() }
            state = runCatching { ExamData(e.await().getOrThrow(), t.await().getOrThrow()) }
                .fold({ Load.Ready(it) }, { err -> if (state is Load.Ready) state else Load.Failed(err.message ?: "") })
        }
    }

    val data get() = (state as? Load.Ready)?.data
    val selected get() = data?.exams?.let { list -> list.firstOrNull { it.id == selectedId } ?: list.firstOrNull() }

    private fun replace(exam: Exam) {
        val d = data ?: return
        val list = if (d.exams.any { it.id == exam.id }) d.exams.map { if (it.id == exam.id) exam else it } else d.exams + exam
        state = Load.Ready(d.copy(exams = list.sortedBy { it.examDate }))
    }

    fun setIntensity(i: ExamIntensity) {
        val exam = selected ?: return
        if (exam.intensity == i.wire) return
        error = null
        replace(exam.copy(intensity = i.wire))
        viewModelScope.launch {
            repo.updateExam(exam.id, intensity = i).onSuccess(::replace).onFailure {
                replace(exam)
                error = it.message
            }
        }
    }

    fun save(topicId: String, title: String, date: String, intensity: ExamIntensity) {
        if (saving) return
        sheetError = null
        saving = true
        val editing = sheet?.takeIf { it != NEW }
        viewModelScope.launch {
            val res = if (editing != null) repo.updateExam(editing, title, date, intensity) else repo.createExam(topicId, title, date, intensity)
            res.onSuccess {
                replace(it)
                selectedId = it.id
                sheet = null
            }.onFailure { sheetError = it.message }
            saving = false
        }
    }

    fun delete(id: String) {
        if (saving) return
        sheetError = null
        saving = true
        viewModelScope.launch {
            repo.deleteExam(id).onSuccess {
                data?.let { d -> state = Load.Ready(d.copy(exams = d.exams.filterNot { it.id == id })) }
                if (selectedId == id) selectedId = null
                sheet = null
            }.onFailure { sheetError = it.message }
            saving = false
        }
    }

    fun openSheet(target: String) {
        sheetError = null
        sheet = target
    }

    companion object {
        const val NEW = "new"
    }
}

@Composable
fun ExamScreen(repo: Repository, nav: Navigator) {
    val vm = viewModel { ExamViewModel(repo) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    Column(Modifier.fillMaxSize().background(SiTheme.colors.background).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp).riseIn(), verticalAlignment = Alignment.CenterVertically) {
            BackHeader("Mode Ujian", "Semua materi sempat diulang sebelum hari H", nav::back, Modifier.weight(1f))
            vm.selected?.let { e -> CircleIconButton(Icons.Rounded.Edit, "Ubah ujian", { vm.openSheet(e.id) }) }
        }
        Box(Modifier.weight(1f)) {
            when (val s = vm.state) {
                Load.Loading -> LoadingList()
                is Load.Failed -> ErrorState(s.message, vm::refresh, Modifier.align(Alignment.Center))
                is Load.Ready -> {
                    val exam = vm.selected
                    if (exam == null) {
                        EmptyState(
                            "📅",
                            "Ada ujian sebentar lagi?",
                            "Masukkan tanggalnya. Si Pintar mengatur kartu dan kuis harian supaya semua materi sempat diulang sebelum hari H.",
                            Modifier.align(Alignment.Center),
                            action = { PillButton("Atur Mode Ujian", { vm.openSheet(ExamViewModel.NEW) }) },
                        )
                    } else {
                        ExamContent(vm, s.data, exam, nav)
                    }
                }
            }
        }
    }
    val target = vm.sheet
    val d = vm.data
    if (target != null && d != null) {
        ExamSheet(
            editing = d.exams.firstOrNull { it.id == target },
            topics = d.topics,
            takenTopics = d.exams.filter { it.id != target }.map { it.topicId }.toSet(),
            saving = vm.saving,
            error = vm.sheetError,
            onSave = vm::save,
            onDelete = vm::delete,
            onDismiss = { vm.sheet = null },
        )
    }
}

@Composable
private fun ExamContent(vm: ExamViewModel, d: ExamData, exam: Exam, nav: Navigator) {
    val topic = d.topics.firstOrNull { it.id == exam.topicId }
    val intensity = ExamIntensity.from(exam.intensity)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (d.exams.size > 1) ExamChips(d, exam.id) { vm.selectedId = it }
        Hero(exam, topic, intensity, Modifier.riseIn(60, 550))
        Mastery(exam, Modifier.riseIn(120, 550))
        Column(Modifier.riseIn(180, 550), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Intensitas belajar", fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SiTheme.colors.textMuted)
            IntensityControl(intensity, vm::setIntensity)
            vm.error?.let { Text(it, fontFamily = BeVietnamPro, fontSize = 13.sp, color = SiTheme.colors.danger) }
        }
        exam.planToday?.let { plan ->
            Column(
                Modifier.riseIn(240, 550).fillMaxWidth().background(Palette.YellowTint, RoundedCornerShape(22.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                    Text("RENCANA HARI INI", fontFamily = BeVietnamPro, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.08.em, color = Palette.Ink)
                    Text("± ${plan.minutes} menit", fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
                }
                PlanLine("🃏", "${plan.cards} kartu", if (plan.cards > 0) "Ulang berkala ${topic?.name.orEmpty()}".trim() else "Belum ada kartu jatuh tempo untuk topik ini")
                val q = quizzesPerDay(intensity)
                PlanLine("📝", "$q kuis", plan.quizConcept ?: topic?.name.orEmpty())
            }
            val toCards = plan.cards > 0
            PillButton(
                "Mulai rencana hari ini",
                { if (toCards) nav.reviewSession() else nav.quiz(exam.topicId) },
                Modifier.riseIn(300, 550).fillMaxWidth().height(56.dp)
                    .shadow(24.dp, CircleShape, ambientColor = Palette.Ink.copy(alpha = 0.25f), spotColor = Palette.Ink.copy(alpha = 0.25f)),
            )
        }
    }
}

@Composable
private fun ExamChips(d: ExamData, selected: String, onPick: (String) -> Unit) {
    val c = SiTheme.colors
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        d.exams.forEach { e ->
            val on = e.id == selected
            Text(
                e.title,
                fontFamily = BeVietnamPro,
                fontSize = 13.sp,
                fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = if (on) c.onPrimary else c.text,
                modifier = Modifier
                    .pressable({ onPick(e.id) })
                    .background(if (on) c.primary else c.surface, CircleShape)
                    .border(1.dp, if (on) c.primary else c.line, CircleShape)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun Hero(exam: Exam, topic: Topic?, intensity: ExamIntensity, modifier: Modifier) {
    val reduced = rememberReducedMotion()
    val tick = remember(exam.id) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(exam.id) { if (!reduced) { delay(300); tick.animateTo(1f, tween(600, easing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.2f))) } }
    val ready = exam.projected?.of(intensity) ?: exam.mastery
    BlobCard(listOf(Blob(Palette.Orange, Offset(0.95f, 0f), 150.dp, alpha = 0.55f)), modifier.fillMaxWidth()) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    listOfNotNull(exam.title, topic?.name).joinToString(" · "),
                    fontFamily = BeVietnamPro,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Palette.Ink,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 6.dp).background(Palette.Yellow, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
                )
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.clipToBounds()) {
                        Text(
                            if (exam.daysLeft == 0) "Hari H" else "${exam.daysLeft}",
                            fontFamily = BeVietnamPro,
                            fontSize = if (exam.daysLeft == 0) 44.sp else 56.sp,
                            lineHeight = 58.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.05).em,
                            color = Palette.Cream,
                            modifier = Modifier.graphicsLayer {
                                translationY = (1f - tick.value) * size.height
                                alpha = tick.value.coerceIn(0f, 1f)
                            },
                        )
                    }
                    if (exam.daysLeft > 0) {
                        Text("hari lagi", fontFamily = BeVietnamPro, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Palette.Cream, modifier = Modifier.padding(bottom = 10.dp))
                    }
                }
                Text(examDateLong(exam.examDate), fontFamily = BeVietnamPro, fontSize = 13.sp, color = Palette.Cream.copy(alpha = 0.75f))
            }
            ReadinessRing(ready)
        }
    }
}

@Composable
private fun ReadinessRing(ready: Int) {
    val reduced = rememberReducedMotion()
    val p by animateFloatAsState(
        ready / 100f,
        if (reduced) tween(0) else tween(700, easing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.05f)),
        label = "ready",
    )
    Box(Modifier.size(96.dp).semantics { contentDescription = "Perkiraan kesiapan saat ujian $ready persen" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = 9.dp.toPx()
            // Canvas circle r=40 in a 96 box: inset (96 - 80) / 2 = 8 from the edge to the stroke center.
            val inset = 8.dp.toPx()
            val arc = Size(size.width - inset * 2, size.height - inset * 2)
            val tl = Offset(inset, inset)
            drawArc(Palette.Cream.copy(alpha = 0.15f), -90f, 360f, false, tl, arc, style = Stroke(s))
            drawArc(Palette.Yellow, -90f, 360f * p.coerceIn(0f, 1f), false, tl, arc, style = Stroke(s, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$ready%", fontFamily = BeVietnamPro, fontSize = 22.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.03).em, color = Palette.Cream)
            Text("saat ujian", fontFamily = BeVietnamPro, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, color = Palette.Cream.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun Mastery(exam: Exam, modifier: Modifier) {
    val c = SiTheme.colors
    Column(
        modifier.fillMaxWidth().background(c.surface, RoundedCornerShape(24.dp)).border(1.dp, c.line, RoundedCornerShape(24.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Text("Penguasaan materi", fontFamily = BeVietnamPro, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.02).em, color = c.text)
            Text("Sekarang ${exam.mastery}%", fontFamily = BeVietnamPro, fontSize = 13.sp, color = c.textMuted)
        }
        if (exam.concepts.isEmpty()) {
            Text(
                "Belum ada data per konsep. Kerjakan kuis topik ini supaya penguasaanmu terlihat di sini.",
                fontFamily = BeVietnamPro,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = c.textMuted,
            )
        }
        exam.concepts.forEachIndexed { i, k ->
            val note = when (k.status) {
                "focus" -> "Perlu fokus"
                "new" -> "Belum mulai"
                else -> null
            }
            val color = when {
                note != null -> Palette.Orange
                k.mastery >= 80 -> c.success
                else -> Palette.Purple
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(k.concept, fontFamily = BeVietnamPro, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.text, modifier = Modifier.weight(1f))
                    if (note != null) {
                        Text(
                            note,
                            fontFamily = BeVietnamPro,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Palette.DangerDeep,
                            modifier = Modifier.background(Palette.OrangeTint, CircleShape).padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Text("${k.mastery}%", fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = c.text, textAlign = TextAlign.End, modifier = Modifier.width(40.dp))
                }
                GrowBar(k.mastery / 100f, color, delayMs = 300 + i * 80, durationMs = 700)
            }
        }
    }
}

@Composable
internal fun IntensityControl(selected: ExamIntensity, onPick: (ExamIntensity) -> Unit, modifier: Modifier = Modifier) {
    val c = SiTheme.colors
    val reduced = rememberReducedMotion()
    val index = ExamIntensity.entries.indexOf(selected)
    val x by animateFloatAsState(
        index.toFloat(),
        if (reduced) tween(0) else tween(350, easing = CubicBezierEasing(0.3f, 1.3f, 0.5f, 1f)),
        label = "thumb",
    )
    BoxWithConstraints(
        modifier.fillMaxWidth().height(48.dp).background(c.track, RoundedCornerShape(16.dp)).padding(4.dp),
    ) {
        val w = maxWidth / 3
        Box(
            Modifier
                .offset(x = w * x)
                .width(w)
                .fillMaxHeight()
                .shadow(4.dp, RoundedCornerShape(12.dp), ambientColor = Palette.Ink.copy(alpha = 0.12f), spotColor = Palette.Ink.copy(alpha = 0.12f))
                .background(c.surface, RoundedCornerShape(12.dp)),
        )
        Row(Modifier.fillMaxSize().selectableGroup()) {
            ExamIntensity.entries.forEach { i ->
                val on = i == selected
                Box(
                    Modifier.weight(1f).fillMaxHeight().selectable(on, role = Role.RadioButton, onClick = { onPick(i) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        i.label,
                        fontFamily = BeVietnamPro,
                        fontSize = 15.sp,
                        fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (on) c.text else c.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlanLine(emoji: String, bold: String, rest: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(emoji, fontSize = 16.sp)
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.ExtraBold))
                append(bold)
                pop()
                if (rest.isNotBlank()) append(" $rest")
            },
            fontFamily = BeVietnamPro,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = Palette.Ink,
        )
    }
}
