package com.example.sipintar.ui.quiz

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.sipintar.data.model.ConversationMode
import com.example.sipintar.data.model.Explanation
import com.example.sipintar.ui.components.LedgeButton
import com.example.sipintar.ui.components.Load
import com.example.sipintar.ui.components.OutlineButton
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.theme.BeVietnamPro
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipintar.data.Repository
import com.example.sipintar.data.model.Difficulty
import com.example.sipintar.data.model.Quiz
import com.example.sipintar.data.model.Progress
import com.example.sipintar.data.model.QuizAttempt
import com.example.sipintar.data.model.Reward
import com.example.sipintar.data.model.Topic
import com.example.sipintar.ui.components.CircleIconButton
import com.example.sipintar.ui.components.EmojiTile
import com.example.sipintar.ui.components.GrainyGradient
import com.example.sipintar.ui.components.LinearMeter
import com.example.sipintar.ui.components.Pill
import com.example.sipintar.ui.components.PillButton
import com.example.sipintar.ui.components.PillStyle
import com.example.sipintar.ui.components.RingProgress
import com.example.sipintar.ui.components.SiCard
import com.example.sipintar.ui.components.SiTextField
import com.example.sipintar.ui.components.Sticker
import com.example.sipintar.ui.components.TopBar
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import com.example.sipintar.ui.theme.topicAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed interface QuizStage {
    data object Setup : QuizStage
    data object Generating : QuizStage
    data object Playing : QuizStage
    data object Submitting : QuizStage
    data class Done(val attempt: QuizAttempt, val reward: Reward) : QuizStage
}

class QuizViewModel(private val repo: Repository, val topicId: String, quizId: String? = null) : ViewModel() {
    var topic by mutableStateOf<Topic?>(null)
        private set
    var stage by mutableStateOf<QuizStage>(QuizStage.Setup)
        private set
    var difficulty by mutableStateOf(Difficulty.Medium)
    var count by mutableIntStateOf(10)
    var focus by mutableStateOf("")
    var error by mutableStateOf<String?>(null)

    var quiz by mutableStateOf<Quiz?>(null)
        private set
    val answers = mutableStateListOf<Int>()
    var index by mutableIntStateOf(0)
        private set
    var selected by mutableStateOf<Int?>(null)
    var checked by mutableStateOf(false)
        private set
    var combo by mutableIntStateOf(0)
        private set
    /** Fetched after submit for the level bar, week strip and badge names. */
    var progress by mutableStateOf<Progress?>(null)
        private set
    var celebratingStreak by mutableStateOf(false)
    val user = repo.user

    /** Explanations per question index, kept so reopening the sheet does not call Groq again. */
    val explanations = mutableStateMapOf<Int, Load<Explanation>>()
    var explainOpen by mutableStateOf(false)
        private set
    var seeding by mutableStateOf(false)
        private set
    var seedError by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch { repo.topics().onSuccess { list -> topic = list.firstOrNull { it.id == topicId } } }
        // A quiz already generated from a photo, PDF or lecture skips setup.
        quizId?.let(repo::takeQuiz)?.let(::start)
    }

    private fun start(q: Quiz) {
        quiz = q
        answers.clear()
        explanations.clear()
        index = 0
        selected = null
        checked = false
        combo = 0
        stage = QuizStage.Playing
    }

    fun generate() {
        error = null
        stage = QuizStage.Generating
        viewModelScope.launch {
            repo.createQuiz(topicId, difficulty, count, focus)
                .onSuccess(::start)
                .onFailure {
                    error = it.message
                    stage = QuizStage.Setup
                }
        }
    }

    val current get() = quiz?.questions?.getOrNull(index)
    val isCorrect get() = selected != null && selected == current?.answerIndex

    fun check() {
        if (selected == null || checked) return
        checked = true
        answers.add(selected!!)
        combo = if (isCorrect) combo + 1 else 0
    }

    fun openExplain() {
        explainOpen = true
        seedError = null
        if (explanations[index] !is Load.Ready) loadExplain()
    }

    fun closeExplain() { explainOpen = false }

    fun loadExplain() {
        val q = quiz ?: return
        val chosen = selected ?: return
        val i = index
        explanations[i] = Load.Loading
        viewModelScope.launch {
            explanations[i] = repo.explain(q.id, i, chosen).fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "") })
        }
    }

    /** Opens a tutor chat seeded with the current question, choices, and both answers. */
    fun askTutor(onReady: (chatId: String) -> Unit) {
        val q = current ?: return
        val chosen = selected ?: return
        if (seeding) return
        val letters = "ABCD"
        val seed = buildString {
            appendLine("Aku masih bingung dengan soal ini:")
            appendLine(q.question)
            appendLine()
            q.options.forEachIndexed { i, o -> appendLine("${letters[i]}. $o") }
            appendLine()
            appendLine("Jawabanku: ${letters[chosen]}. ${q.options[chosen]}")
            appendLine("Jawaban benar: ${letters[q.answerIndex]}. ${q.options[q.answerIndex]}")
            append("Bimbing aku pelan-pelan supaya paham kenapa.")
        }.take(2000)
        seedError = null
        seeding = true
        viewModelScope.launch {
            repo.createChat(topicId, ConversationMode.Tutor, seed)
                .onSuccess { onReady(it.id) }
                .onFailure { seedError = it.message }
            seeding = false
        }
    }

    fun next() {
        explainOpen = false
        val q = quiz ?: return
        if (index + 1 < q.questions.size) {
            index++
            selected = null
            checked = false
        } else {
            submit()
        }
    }

    fun submit() {
        val q = quiz ?: return
        error = null
        stage = QuizStage.Submitting
        viewModelScope.launch {
            repo.submitQuiz(q.id, answers.toList())
                .onSuccess {
                    stage = QuizStage.Done(it.attempt, it.reward)
                    repo.progress().onSuccess { p -> progress = p }
                }
                .onFailure {
                    error = it.message
                    stage = QuizStage.Playing
                }
        }
    }
}

@Composable
fun QuizScreen(repo: Repository, topicId: String, nav: Navigator, quizId: String? = null) {
    val vm = viewModel(key = "quiz-$topicId-$quizId") { QuizViewModel(repo, topicId, quizId) }
    var confirmExit by remember { mutableStateOf(false) }
    val inProgress = vm.stage == QuizStage.Playing || vm.stage == QuizStage.Submitting
    BackHandler(enabled = inProgress) { confirmExit = true }

    Box(Modifier.fillMaxSize().background(SiTheme.colors.background)) {
        AnimatedContent(
            targetState = vm.stage::class to vm.celebratingStreak,
            transitionSpec = { fadeIn(tween(260)).togetherWith(fadeOut(tween(200))) },
            label = "quizStage",
        ) {
            when (val s = vm.stage) {
                QuizStage.Setup -> Setup(vm, nav)
                QuizStage.Generating -> Generating(vm.topic, topicId)
                QuizStage.Playing, QuizStage.Submitting -> Play(vm, onClose = { confirmExit = true }, onTutor = { nav.chat(topicId, it) })
                is QuizStage.Done -> if (vm.celebratingStreak) {
                    StreakCelebration(s.reward.streakCurrent, vm.progress, onContinue = nav::back)
                } else {
                    val user by vm.user.collectAsState()
                    QuizResult(
                        s.attempt,
                        s.reward,
                        vm.quiz ?: return@AnimatedContent,
                        vm.answers,
                        vm.topic,
                        vm.progress,
                        emailed = user?.notifyQuizResult == true,
                        onReview = { nav.attempt(s.attempt.id) },
                        onContinue = { if (s.reward.streakExtended) vm.celebratingStreak = true else nav.back() },
                    )
                }
            }
        }
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("Keluar dari kuis?") },
            text = { Text("Progres kuis ini tidak akan disimpan dan XP-nya tidak dihitung.") },
            confirmButton = { TextButton({ confirmExit = false; nav.back() }) { Text("Keluar", color = SiTheme.colors.danger) } },
            dismissButton = { TextButton({ confirmExit = false }) { Text("Lanjutkan kuis", color = SiTheme.colors.text) } },
            containerColor = SiTheme.colors.surface,
        )
    }
}

@Composable
private fun Setup(vm: QuizViewModel, nav: Navigator) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        TopBar("Buat kuis", nav::back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text(vm.topic?.name ?: "", style = MaterialTheme.typography.labelLarge, color = SiTheme.colors.textMuted)
            Text("Seberapa siap kamu?", style = MaterialTheme.typography.displaySmall, color = SiTheme.colors.text)
            Spacer(Modifier.height(24.dp))
            Text("Tingkat kesulitan", style = MaterialTheme.typography.titleMedium, color = SiTheme.colors.text)
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Difficulty.entries.forEach { d ->
                    val selected = vm.difficulty == d
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .pressable({ vm.difficulty = d }, haptic = true)
                            .background(if (selected) SiTheme.colors.accentTint else SiTheme.colors.surface, RoundedCornerShape(20.dp))
                            .border(if (selected) 2.dp else 1.dp, if (selected) SiTheme.colors.text else SiTheme.colors.line, RoundedCornerShape(20.dp))
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EmojiTile(
                            when (d) { Difficulty.Easy -> "🌱"; Difficulty.Medium -> "🌿"; Difficulty.Hard -> "🌳" },
                            SiTheme.colors.surfaceMuted,
                            size = 44.dp,
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.label, style = MaterialTheme.typography.titleMedium, color = SiTheme.colors.text)
                            Text(d.hint, style = MaterialTheme.typography.bodySmall, color = SiTheme.colors.textMuted)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Text("Jumlah soal", style = MaterialTheme.typography.titleMedium, color = SiTheme.colors.text)
            Spacer(Modifier.height(10.dp))
            // Segmented control in the iOS style: one track, a filled thumb for the active segment.
            Row(
                Modifier.fillMaxWidth().background(SiTheme.colors.surfaceMuted, CircleShape).border(1.dp, SiTheme.colors.line, CircleShape).padding(4.dp),
            ) {
                listOf(5, 10, 15).forEach { n ->
                    val selected = vm.count == n
                    val bg by animateColorAsState(if (selected) SiTheme.colors.primary else Color.Transparent, label = "seg")
                    Text(
                        "$n soal",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (selected) SiTheme.colors.onPrimary else SiTheme.colors.text,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).pressable({ vm.count = n }).background(bg, CircleShape).padding(vertical = 12.dp),
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SiTextField(
                    vm.focus,
                    { vm.focus = it.take(100) },
                    "Fokus materi (opsional)",
                    "Misal: rekursi",
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
                Row(
                    Modifier
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Palette.PurpleTint)
                        .pressable({ nav.notes(vm.topicId) })
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(SiIcons.File, null, tint = Palette.Ink, modifier = Modifier.size(18.dp))
                    Text("Dari PDF", fontFamily = BeVietnamPro, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(SiTheme.colors.surface)
                    .border(1.dp, SiTheme.colors.line, RoundedCornerShape(20.dp))
                    .pressable({ nav.lecture(vm.topicId) })
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(40.dp).background(Palette.Ink, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(SiIcons.Mic, null, tint = Palette.Purple, modifier = Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text("Rekam kuliah", fontFamily = BeVietnamPro, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = SiTheme.colors.text)
                    Text("Rangkum penjelasan dosen, lalu jadikan soal", fontFamily = BeVietnamPro, fontSize = 13.sp, color = SiTheme.colors.textMuted)
                }
                Icon(SiIcons.Chevron, null, tint = SiTheme.colors.textMuted, modifier = Modifier.size(16.dp))
            }
            vm.error?.let {
                Spacer(Modifier.height(16.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = SiTheme.colors.danger)
            }
            Spacer(Modifier.height(24.dp))
        }
        PillButton("Buat ${vm.count} soal", vm::generate, Modifier.fillMaxWidth().padding(20.dp))
    }
}

private val tips = listOf(
    "Menyusun soal yang pas dengan levelmu...",
    "Menyiapkan pilihan jawaban yang menjebak secukupnya...",
    "Menulis pembahasan untuk setiap soal...",
    "Hampir siap, tarik napas dulu...",
)

@Composable
private fun Generating(topic: Topic?, topicId: String) {
    var tip by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(2400); tip = (tip + 1) % tips.size } }
    GrainyGradient(
        Modifier.fillMaxSize(),
        shape = RoundedCornerShape(0.dp),
        base = topicAccent(topicId),
        blobs = listOf(Palette.Cream, Palette.Orange.copy(alpha = 0.6f), Palette.Purple),
    ) {
        Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val bob = rememberInfiniteTransition(label = "bob")
            val r by bob.animateFloat(
                -10f, 10f,
                infiniteRepeatable(tween(900), RepeatMode.Reverse),
                label = "r",
            )
            Sticker(topic?.emoji ?: "📝", size = 96.dp, rotation = r)
            Spacer(Modifier.height(28.dp))
            Text("Si Pintar sedang\nmenyusun kuismu", style = MaterialTheme.typography.displaySmall, color = Palette.Ink, textAlign = TextAlign.Center)
            Spacer(Modifier.height(14.dp))
            AnimatedContent(tips[tip], transitionSpec = { fadeIn().togetherWith(fadeOut()) }, label = "tip") {
                Text(it, style = MaterialTheme.typography.bodyLarge, color = Palette.Ink, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun Play(vm: QuizViewModel, onClose: () -> Unit, onTutor: (chatId: String) -> Unit) {
    val quiz = vm.quiz ?: return
    val q = vm.current ?: return
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(vm.checked) {
        if (vm.checked) haptics.performHapticFeedback(if (vm.isCorrect) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
    }
    BackHandler(enabled = vm.explainOpen && !vm.seeding) { vm.closeExplain() }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(Icons.Rounded.Close, "Keluar dari kuis", onClose)
            Spacer(Modifier.width(14.dp))
            LinearMeter(
                (vm.index + if (vm.checked) 1 else 0).toFloat() / quiz.questions.size,
                Modifier.weight(1f),
                color = SiTheme.colors.success,
                height = 14.dp,
            )
            Spacer(Modifier.width(14.dp))
            Text("${vm.index + 1}/${quiz.questions.size}", style = MaterialTheme.typography.titleSmall, color = SiTheme.colors.textMuted)
        }
        AnimatedContent(
            targetState = vm.index,
            transitionSpec = {
                (slideInHorizontally(tween(320)) { it / 2 } + fadeIn(tween(320)))
                    .togetherWith(slideOutHorizontally(tween(260)) { -it / 2 } + fadeOut(tween(200)))
            },
            label = "question",
            modifier = Modifier.weight(1f),
        ) { idx ->
            val question = quiz.questions[idx]
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pill(Difficulty.from(quiz.difficulty).label)
                    if (vm.combo >= 2) {
                        Spacer(Modifier.width(8.dp))
                        Pill("🔥 ${vm.combo} benar beruntun", background = SiTheme.colors.xpTint)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(question.question, style = MaterialTheme.typography.headlineMedium, color = SiTheme.colors.text)
                Spacer(Modifier.height(24.dp))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    question.options.forEachIndexed { i, opt ->
                        OptionCard(
                            letter = "ABCD"[i].toString(),
                            text = opt,
                            state = when {
                                !vm.checked -> if (vm.selected == i) OptionState.Selected else OptionState.Idle
                                i == question.answerIndex -> OptionState.Correct
                                i == vm.selected -> OptionState.Wrong
                                else -> OptionState.Dimmed
                            },
                            onClick = { if (!vm.checked) vm.selected = i },
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
        vm.error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = SiTheme.colors.danger, modifier = Modifier.padding(horizontal = 20.dp))
        }
        Feedback(vm, q.explanation, "ABCD"[q.answerIndex] + ". " + q.options[q.answerIndex])
    }
    AnimatedVisibility(
        vm.explainOpen,
        enter = slideInVertically(tween(500, easing = SheetEasing)) { it },
        exit = slideOutVertically(tween(300)) { it } + fadeOut(tween(300)),
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        ExplainPanel(
            state = vm.explanations[vm.index] ?: Load.Loading,
            chosen = vm.selected?.let { q.options.getOrNull(it) }.orEmpty(),
            seeding = vm.seeding,
            seedError = vm.seedError,
            lastQuestion = vm.index + 1 == quiz.questions.size,
            onRetry = vm::loadExplain,
            onAskTutor = { vm.askTutor(onTutor) },
            onContinue = vm::next,
        )
    }
    }
}

/** Canvas sheet curve, cubic-bezier(.2,.9,.3,1.05). */
private val SheetEasing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.05f)

private enum class OptionState { Idle, Selected, Correct, Wrong, Dimmed }

@Composable
private fun OptionCard(letter: String, text: String, state: OptionState, onClick: () -> Unit) {
    val c = SiTheme.colors
    val bg by animateColorAsState(
        when (state) {
            OptionState.Selected -> c.accentTint
            OptionState.Correct -> c.successTint
            OptionState.Wrong -> c.dangerTint
            else -> c.surface
        },
        label = "optBg",
    )
    val border by animateColorAsState(
        when (state) {
            OptionState.Selected -> c.text
            OptionState.Correct -> c.success
            OptionState.Wrong -> c.danger
            else -> c.line
        },
        label = "optBorder",
    )
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick, enabled = state == OptionState.Idle || state == OptionState.Selected, haptic = true)
            .background(bg, shape)
            .border(if (state == OptionState.Idle || state == OptionState.Dimmed) 1.dp else 2.dp, border, shape)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .background(if (state == OptionState.Idle || state == OptionState.Dimmed) c.surfaceMuted else border, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                when (state) { OptionState.Correct -> "✓"; OptionState.Wrong -> "✕"; else -> letter },
                style = MaterialTheme.typography.titleSmall,
                color = if (state == OptionState.Idle || state == OptionState.Dimmed) c.text else if (state == OptionState.Selected) c.onPrimary else Palette.White,
            )
        }
        Spacer(Modifier.width(14.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (state == OptionState.Dimmed) c.textMuted else c.text,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun Feedback(vm: QuizViewModel, explanation: String, correctText: String) {
    val c = SiTheme.colors
    val last = vm.index + 1 == (vm.quiz?.questions?.size ?: 0)
    Box(Modifier.fillMaxWidth()) {
        AnimatedVisibility(
            vm.checked,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            if (vm.isCorrect) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(c.successTint, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .padding(20.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🎉", style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.width(10.dp))
                        Text("Benar!", style = MaterialTheme.typography.headlineSmall, color = c.success)
                    }
                    Spacer(Modifier.height(8.dp))
                    // Long explanations scroll inside the sheet so the button stays reachable.
                    Text(
                        explanation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.text,
                        modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                    )
                    Spacer(Modifier.height(16.dp))
                    PillButton(
                        if (last) "Lihat hasil" else "Lanjut",
                        vm::next,
                        Modifier.fillMaxWidth(),
                        style = PillStyle.Success,
                        loading = vm.stage == QuizStage.Submitting,
                    )
                }
            } else {
                WrongSheet(vm, explanation, correctText, last)
            }
        }
        if (!vm.checked) {
            PillButton(
                "Periksa",
                vm::check,
                Modifier.fillMaxWidth().padding(20.dp),
                enabled = vm.selected != null,
            )
        }
    }
}

@Composable
private fun WrongSheet(vm: QuizViewModel, explanation: String, correctText: String, last: Boolean) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Palette.DangerTint, RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
            .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(36.dp).background(Palette.DangerMid, CircleShape), contentAlignment = Alignment.Center) {
                Icon(SiIcons.Cross, null, tint = Palette.White, modifier = Modifier.size(18.dp))
            }
            Text("Kurang tepat", fontFamily = BeVietnamPro, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.03).em, color = Palette.DangerDeep)
        }
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Jawaban benar: $correctText.") }
                append(" ")
                append(explanation)
            },
            fontFamily = BeVietnamPro,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            color = Color(0xFF6B1A0C),
            modifier = Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()),
        )
        OutlineButton(
            "Kenapa jawabanku salah?",
            vm::openExplain,
            content = Palette.DangerDeep,
            border = Palette.DangerDeep.copy(alpha = 0.35f),
            icon = SiIcons.Star,
            enabled = vm.stage != QuizStage.Submitting,
        )
        LedgeButton(
            if (last) "Lihat hasil" else "Lanjut",
            vm::next,
            background = Palette.DangerMid,
            content = Palette.White,
            ledge = Color(0xFF8F1E0C),
            loading = vm.stage == QuizStage.Submitting,
        )
    }
}
