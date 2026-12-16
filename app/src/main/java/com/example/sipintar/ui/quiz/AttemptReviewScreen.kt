package com.example.sipintar.ui.quiz

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipintar.data.Repository
import com.example.sipintar.data.model.AttemptDetail
import com.example.sipintar.data.model.Difficulty
import com.example.sipintar.data.model.Question
import com.example.sipintar.data.model.Topic
import com.example.sipintar.ui.components.CircleIconButton
import com.example.sipintar.ui.components.ErrorState
import com.example.sipintar.ui.components.Load
import com.example.sipintar.ui.components.LoadingList
import com.example.sipintar.ui.components.PillButton
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.rememberReducedMotion
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class AttemptViewModel(private val repo: Repository, private val id: String) : ViewModel() {
    var state by mutableStateOf<Load<AttemptDetail>>(Load.Loading)
        private set
    var topic by mutableStateOf<Topic?>(null)
        private set
    var wrongOnly by mutableStateOf(false)

    init { load() }

    fun load() {
        state = Load.Loading
        viewModelScope.launch {
            state = repo.attempt(id).fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "") })
            (state as? Load.Ready)?.data?.let { d -> repo.topics().onSuccess { list -> topic = list.firstOrNull { it.id == d.attempt.topicId } } }
        }
    }
}

/** Quiz review (Review canvas). [onPractice] opens a practice session for the wrong answers; hidden when null. */
@Composable
fun AttemptReviewScreen(repo: Repository, attemptId: String, nav: Navigator, onPractice: ((wrongCount: Int) -> Unit)? = null) {
    val vm = viewModel(key = attemptId) { AttemptViewModel(repo, attemptId) }
    val c = SiTheme.colors
    Box(Modifier.fillMaxSize().background(c.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            val ready = (vm.state as? Load.Ready)?.data
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircleIconButton(SiIcons.Back, "Kembali", nav::back)
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text("Pembahasan", fontFamily = BeVietnamPro, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.03).em, color = c.text)
                    if (ready != null) {
                        Text(
                            listOfNotNull(
                                vm.topic?.let { "${it.emoji} ${it.name}" },
                                Difficulty.from(ready.attempt.difficulty).label,
                                "${ready.attempt.score}%",
                            ).joinToString(" · "),
                            fontFamily = BeVietnamPro,
                            fontSize = 13.sp,
                            color = c.textMuted,
                        )
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                when (val s = vm.state) {
                    Load.Loading -> LoadingList()
                    is Load.Failed -> ErrorState(s.message, vm::load, Modifier.align(Alignment.Center))
                    is Load.Ready -> Review(s.data, vm, bottomInset = if (onPractice != null) 120.dp else 40.dp)
                }
            }
        }
        val wrong = (vm.state as? Load.Ready)?.data?.let { d -> d.quiz.questions.count { q -> d.answers.getOrElse(q.index) { -1 } != q.answerIndex } } ?: 0
        if (onPractice != null && wrong > 0) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(0f to c.background.copy(alpha = 0f), 0.4f to c.background))
                    .navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 40.dp, bottom = 28.dp),
            ) {
                PillButton(
                    "Latih $wrong soal yang salah",
                    { onPractice(wrong) },
                    Modifier.fillMaxWidth().height(56.dp)
                        .shadow(24.dp, CircleShape, ambientColor = Palette.Ink.copy(alpha = 0.25f), spotColor = Palette.Ink.copy(alpha = 0.25f)),
                    icon = SiIcons.Retry,
                    iconTint = Palette.Yellow,
                )
            }
        }
    }
}

@Composable
private fun Review(d: AttemptDetail, vm: AttemptViewModel, bottomInset: androidx.compose.ui.unit.Dp) {
    val picks = d.quiz.questions.map { q -> d.answers.getOrElse(q.index) { -1 } }
    val wrongCount = d.quiz.questions.count { picks[it.index] != it.answerIndex }
    val shown = d.quiz.questions.filter { !vm.wrongOnly || picks[it.index] != it.answerIndex }
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = bottomInset),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FilterTabs(
                all = "Semua (${d.quiz.questions.size})",
                wrong = "Salah ($wrongCount)",
                wrongOnly = vm.wrongOnly,
                onChange = { vm.wrongOnly = it },
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        if (shown.isEmpty()) {
            item {
                Text(
                    "Semua jawabanmu benar. Tidak ada yang perlu dibahas.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SiTheme.colors.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                )
            }
        }
        itemsIndexed(shown, key = { _, q -> q.index }) { i, q ->
            ReviewCard(q, picks[q.index], Modifier.animateItem().riseIn(i.coerceAtMost(6) * 60, 400))
        }
    }
}

/** Two-segment control whose white thumb slides with a slight overshoot. */
@Composable
private fun FilterTabs(all: String, wrong: String, wrongOnly: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val c = SiTheme.colors
    val reduced = rememberReducedMotion()
    val thumb by animateFloatAsState(
        if (wrongOnly) 1f else 0f,
        if (reduced) snap() else spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "thumb",
    )
    BoxWithConstraints(
        modifier.fillMaxWidth().height(44.dp).background(c.track, RoundedCornerShape(16.dp)).padding(4.dp).selectableGroup(),
    ) {
        val half = maxWidth / 2
        Box(
            Modifier
                .offset { IntOffset((half.toPx() * thumb).roundToInt(), 0) }
                .width(half)
                .fillMaxHeight()
                .shadow(8.dp, RoundedCornerShape(12.dp), ambientColor = Palette.Ink.copy(alpha = 0.12f), spotColor = Palette.Ink.copy(alpha = 0.12f))
                .background(c.surface, RoundedCornerShape(12.dp)),
        )
        Row(Modifier.fillMaxSize()) {
            listOf(all to false, wrong to true).forEach { (label, value) ->
                val selected = wrongOnly == value
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(selected, onClick = { onChange(value) }, role = Role.Tab, indication = null, interactionSource = null),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontFamily = BeVietnamPro,
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (selected) c.text else c.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReviewCard(q: Question, picked: Int, modifier: Modifier) {
    val c = SiTheme.colors
    val correct = picked == q.answerIndex
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.fillMaxWidth().background(c.surface, shape).border(1.dp, c.line, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Soal ${q.index + 1}", fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.textMuted, modifier = Modifier.weight(1f))
            Text(
                if (correct) "Benar" else "Salah",
                fontFamily = BeVietnamPro,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (correct) c.successText else c.dangerText,
                modifier = Modifier.background(if (correct) c.successTint else c.dangerTint, CircleShape).padding(horizontal = 9.dp, vertical = 3.dp),
            )
        }
        Text(q.question, fontFamily = BeVietnamPro, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, color = c.text)
        if (correct) {
            AnswerLine(true, "Jawabanmu: ${q.options[q.answerIndex]}")
        } else {
            AnswerLine(false, if (picked in q.options.indices) "Jawabanmu: ${q.options[picked]}" else "Tidak dijawab")
            AnswerLine(true, "Jawaban benar: ${q.options[q.answerIndex]}")
            Row(
                Modifier.fillMaxWidth().background(c.surfaceMuted, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(SiIcons.Bulb, null, tint = if (c.isDark) Palette.Yellow else Palette.Ochre, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                Text(q.explanation, fontFamily = BeVietnamPro, fontSize = 13.sp, lineHeight = 19.sp, color = c.text.copy(alpha = 0.85f))
            }
        }
    }
}

@Composable
private fun AnswerLine(ok: Boolean, text: String) {
    val c = SiTheme.colors
    Row(
        Modifier.fillMaxWidth().background(if (ok) c.successTint else c.dangerTint, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(if (ok) SiIcons.Check else SiIcons.Cross, null, tint = if (ok) c.success else c.dangerStrong, modifier = Modifier.size(16.dp))
        Text(text, fontFamily = BeVietnamPro, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (ok) c.successText else c.dangerText)
    }
}
