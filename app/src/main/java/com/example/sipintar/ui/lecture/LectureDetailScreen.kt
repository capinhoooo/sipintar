package com.example.sipintar.ui.lecture

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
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
import com.example.sipintar.data.model.ConversationMode
import com.example.sipintar.data.model.Difficulty
import com.example.sipintar.data.model.Lecture
import com.example.sipintar.data.model.QuizSource
import com.example.sipintar.data.model.Topic
import com.example.sipintar.ui.components.BackHeader
import com.example.sipintar.ui.components.ErrorState
import com.example.sipintar.ui.components.Load
import com.example.sipintar.ui.components.LoadingList
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

internal enum class Action { Quiz, Ask, Save }

class LectureDetailViewModel(private val repo: Repository, private val id: String) : ViewModel() {
    var state by mutableStateOf<Load<Lecture>>(Load.Loading)
        private set
    var topic by mutableStateOf<Topic?>(null)
        private set
    internal var busy by mutableStateOf<Action?>(null)
        private set
    var saved by mutableStateOf(false)
        private set
    var actionError by mutableStateOf<String?>(null)
        private set

    init { load() }

    fun load() {
        state = Load.Loading
        viewModelScope.launch {
            val topics = async { repo.topics() }
            repo.lecture(id)
                .onSuccess { l ->
                    saved = l.savedToReview
                    topic = topics.await().getOrNull()?.firstOrNull { it.id == l.topicId }
                    state = Load.Ready(l)
                }
                .onFailure { state = Load.Failed(it.message ?: "") }
        }
    }

    private fun run(action: Action, block: suspend (Lecture) -> Unit) {
        val l = (state as? Load.Ready)?.data ?: return
        if (busy != null) return
        busy = action
        actionError = null
        viewModelScope.launch {
            block(l)
            busy = null
        }
    }

    fun quiz(open: (topicId: String, quizId: String) -> Unit) = run(Action.Quiz) { l ->
        repo.createQuiz(l.topicId, Difficulty.Medium, 10, null, QuizSource.Lecture(l.id))
            .onSuccess {
                repo.stashQuiz(it)
                open(l.topicId, it.id)
            }
            .onFailure { actionError = it.message }
    }

    fun ask(open: (topicId: String, chatId: String) -> Unit) = run(Action.Ask) { l ->
        val seed = buildString {
            appendLine("Aku baru merekam kuliah \"${l.title}\". Ini ringkasannya:")
            l.summary.forEach { appendLine("- ${it.term}: ${it.desc}") }
            append("Tolong jelaskan lagi poin-poin ini dengan bahasa yang lebih mudah, lalu tanya aku untuk mengecek pemahamanku.")
        }.take(2000)
        repo.createChat(l.topicId, ConversationMode.Normal, seed)
            .onSuccess { open(l.topicId, it.id) }
            .onFailure { actionError = it.message }
    }

    fun save() = run(Action.Save) {
        repo.saveLectureCards(it.id)
            .onSuccess { saved = true }
            .onFailure { e -> actionError = e.message }
    }
}

private val tints = listOf(Palette.PurpleTint, Palette.YellowTint, Palette.OrangeTint, Palette.GreenTint)

private fun stamp(sec: Int): String {
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

@Composable
fun LectureDetailScreen(repo: Repository, lectureId: String, nav: Navigator) {
    val vm = viewModel(key = "lecture-detail-$lectureId") { LectureDetailViewModel(repo, lectureId) }
    Box(Modifier.fillMaxSize().background(SiTheme.colors.background).statusBarsPadding().navigationBarsPadding()) {
        when (val s = vm.state) {
            Load.Loading -> LoadingList()
            is Load.Failed -> ErrorState(s.message, vm::load, Modifier.align(Alignment.Center))
            is Load.Ready -> Content(s.data, vm, nav)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Content(l: Lecture, vm: LectureDetailViewModel, nav: Navigator) {
    val c = SiTheme.colors
    val minutes = (l.durationSec / 60).coerceAtLeast(1)
    val meta = listOfNotNull(vm.topic?.name, "$minutes menit", "${l.marked.size} ditandai").joinToString(" · ")
    Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp)) {
        BackHeader(l.title, meta, nav::back, Modifier.riseIn())
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (l.summary.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .riseIn(60)
                        .background(c.surface, RoundedCornerShape(24.dp))
                        .border(1.dp, c.line, RoundedCornerShape(24.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("RINGKASAN", fontFamily = BeVietnamPro, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.08.em, color = c.textMuted)
                    l.summary.forEachIndexed { i, item ->
                        Row(Modifier.riseIn(120 + i * 60, 450), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(36.dp).background(tints[i % tints.size], RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                Text(
                                    item.term.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•",
                                    fontFamily = BeVietnamPro,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Palette.Ink,
                                )
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(item.term, fontFamily = BeVietnamPro, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = c.text)
                                Text(item.desc, fontFamily = BeVietnamPro, fontSize = 13.sp, lineHeight = 18.sp, color = c.textMuted)
                            }
                        }
                    }
                }
            }
            l.marked.forEachIndexed { i, m ->
                Row(
                    Modifier.fillMaxWidth().riseIn(300 + i * 40).background(Palette.YellowTint, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("🔖", fontSize = 16.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Ditandai di ${stamp(m.atSec)}", fontFamily = BeVietnamPro, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
                        Text(m.text, fontFamily = BeVietnamPro, fontSize = 14.sp, lineHeight = 20.sp, color = Palette.Ink)
                    }
                }
            }
            if (l.keyTerms.isNotEmpty()) {
                FlowRow(Modifier.riseIn(360), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    l.keyTerms.forEach {
                        Text(
                            it,
                            fontFamily = BeVietnamPro,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Palette.Ink,
                            modifier = Modifier.background(Palette.PurpleTint, CircleShape).padding(horizontal = 11.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
        Column(Modifier.riseIn(420), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            vm.actionError?.let {
                Text(it, fontFamily = BeVietnamPro, fontSize = 13.sp, color = c.dangerText, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite })
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .graphicsLayer { shadowElevation = 10.dp.toPx(); shape = CircleShape; clip = true }
                    .background(Palette.Ink)
                    .pressable({ vm.quiz { t, q -> nav.playQuiz(t, q) } }, enabled = vm.busy == null, haptic = true),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (vm.busy == Action.Quiz) {
                    CircularProgressIndicator(color = Palette.Cream, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                } else {
                    androidx.compose.material3.Icon(SiIcons.Bolt, null, tint = Palette.Yellow, modifier = Modifier.size(18.dp))
                    Text("  Buat 10 soal dari kuliah ini", fontFamily = BeVietnamPro, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Cream)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallPill("Tanya Si Pintar", Modifier.weight(1f), loading = vm.busy == Action.Ask, enabled = vm.busy == null) {
                    vm.ask { t, chatId -> nav.chat(t, chatId) }
                }
                SaveButton(vm.saved, vm.busy == Action.Save, enabled = vm.busy == null && !vm.saved, modifier = Modifier.weight(1f), onClick = vm::save)
            }
            Text("Rekaman suara dihapus setelah diubah jadi teks.", fontFamily = BeVietnamPro, fontSize = 12.sp, color = c.textMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun SmallPill(text: String, modifier: Modifier, loading: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val c = SiTheme.colors
    Box(
        modifier
            .height(48.dp)
            .clip(CircleShape)
            .background(c.surface)
            .border(1.5.dp, c.line, CircleShape)
            .pressable(onClick, enabled = enabled && !loading, haptic = true),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(color = c.text, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        } else {
            Text(text, fontFamily = BeVietnamPro, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = c.text)
        }
    }
}

@Composable
private fun SaveButton(saved: Boolean, loading: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = SiTheme.colors
    val bg by animateColorAsState(if (saved) Palette.GreenTint else c.surface, tween(300), label = "saveBg")
    val border by animateColorAsState(if (saved) Palette.Green else c.line, tween(300), label = "saveBorder")
    Box(
        modifier
            .height(48.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.5.dp, border, CircleShape)
            .pressable(onClick, enabled = enabled && !loading, haptic = true),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(color = c.text, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        } else {
            Text(
                if (saved) "✓ Tersimpan" else "Simpan ke Ulang",
                fontFamily = BeVietnamPro,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (saved) Palette.GreenDeep else c.text,
            )
        }
    }
}
