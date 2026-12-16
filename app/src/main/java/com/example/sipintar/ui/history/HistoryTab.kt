package com.example.sipintar.ui.history

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.sipintar.data.model.ReviewSummary
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipintar.data.Repository
import com.example.sipintar.data.model.Conversation
import com.example.sipintar.data.model.Difficulty
import com.example.sipintar.data.model.QuizAttempt
import com.example.sipintar.data.model.Topic
import com.example.sipintar.ui.components.EmojiTile
import com.example.sipintar.ui.components.EmptyState
import com.example.sipintar.ui.components.ErrorState
import com.example.sipintar.ui.components.LargeTitle
import com.example.sipintar.ui.components.Load
import com.example.sipintar.ui.components.LoadingList
import com.example.sipintar.ui.components.SiCard
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.components.relativeTime
import com.example.sipintar.ui.home.ConversationRow
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.theme.SiTheme
import com.example.sipintar.ui.theme.topicAccent
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import com.example.sipintar.ui.home.tabBarClearance

/** [review] is optional so a review outage never hides the history itself. */
data class HistoryData(val topics: List<Topic>, val chats: List<Conversation>, val attempts: List<QuizAttempt>, val review: ReviewSummary?)

class HistoryViewModel(private val repo: Repository) : ViewModel() {
    var state by mutableStateOf<Load<HistoryData>>(Load.Loading)
        private set

    fun refresh() {
        viewModelScope.launch {
            if (state !is Load.Ready) state = Load.Loading
            val t = async { repo.topics() }
            val c = async { repo.chats() }
            val a = async { repo.attempts() }
            val r = async { repo.reviewSummary() }
            state = runCatching { HistoryData(t.await().getOrThrow(), c.await().getOrThrow(), a.await().getOrThrow(), r.await().getOrNull()) }
                .fold({ Load.Ready(it) }, { e -> if (state is Load.Ready) state else Load.Failed(e.message ?: "") })
        }
    }
}

@Composable
fun HistoryTab(repo: Repository, nav: Navigator) {
    val vm = viewModel { HistoryViewModel(repo) }
    var segment by rememberSaveable { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        LargeTitle("Riwayat", "Jejak belajarmu")
        Segmented(listOf("Percakapan", "Hasil kuis"), segment, { segment = it }, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        Box(Modifier.weight(1f)) {
            when (val s = vm.state) {
                Load.Loading -> LoadingList()
                is Load.Failed -> ErrorState(s.message, vm::refresh, Modifier.align(Alignment.Center))
                is Load.Ready -> if (segment == 0) Chats(s.data, nav) else Attempts(s.data, nav)
            }
        }
    }
}

@Composable
fun Segmented(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().background(SiTheme.colors.surfaceMuted, CircleShape).border(1.dp, SiTheme.colors.line, CircleShape).padding(4.dp),
    ) {
        labels.forEachIndexed { i, label ->
            val active = i == selected
            val bg by animateColorAsState(if (active) SiTheme.colors.surface else Color.Transparent, label = "segBg")
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                color = if (active) SiTheme.colors.text else SiTheme.colors.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .pressable({ onSelect(i) })
                    .background(bg, CircleShape)
                    .then(if (active) Modifier.border(1.dp, SiTheme.colors.line, CircleShape) else Modifier)
                    .padding(vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun listPadding() = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = tabBarClearance())

@Composable
private fun Chats(d: HistoryData, nav: Navigator) {
    if (d.chats.isEmpty()) {
        EmptyState("💬", "Belum ada percakapan", "Pilih topik di Beranda lalu tanyakan apa saja ke Si Pintar.")
        return
    }
    LazyColumn(contentPadding = listPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(d.chats, key = { it.id }) { c -> ConversationRow(c, d.topics.firstOrNull { it.id == c.topicId }) { nav.chat(c.topicId, c.id) } }
    }
}

@Composable
private fun Attempts(d: HistoryData, nav: Navigator) {
    if (d.attempts.isEmpty()) {
        Column {
            EmptyState("📝", "Belum ada kuis", "Kerjakan kuis pertamamu untuk melihat skor dan pembahasannya di sini.")
            d.review?.takeIf { it.total > 0 }?.let { ReviewCardLink(it, nav::review, Modifier.padding(horizontal = 20.dp)) }
        }
        return
    }
    LazyColumn(contentPadding = listPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(d.attempts, key = { it.id }) { a ->
            val topic = d.topics.firstOrNull { it.id == a.topicId }
            AttemptRow(a, topic) { nav.attempt(a.id) }
        }
        d.review?.let { r -> item(key = "review") { ReviewCardLink(r, nav::review, Modifier.padding(top = 4.dp)) } }
    }
}

/** Ink "Ulang berkala" link from the History canvas. */
@Composable
private fun ReviewCardLink(r: ReviewSummary, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .pressable(onClick)
            .background(Palette.Ink, RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(40.dp).background(Palette.Yellow, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
            Icon(SiIcons.Retry, null, tint = Palette.Ink, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Ulang berkala", fontFamily = BeVietnamPro, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Palette.Cream)
            Text(
                when {
                    r.dueToday > 0 -> "${r.dueToday} kartu jatuh tempo hari ini"
                    r.total > 0 -> "Semua kartu hari ini sudah diulang"
                    else -> "Soal yang salah dijawab akan diulang di sini"
                },
                fontFamily = BeVietnamPro,
                fontSize = 13.sp,
                color = Palette.Cream.copy(alpha = 0.75f),
            )
        }
        Icon(SiIcons.Chevron, null, tint = Palette.Cream, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun AttemptRow(a: QuizAttempt, topic: Topic?, onClick: () -> Unit) {
    val c = SiTheme.colors
    SiCard(Modifier.fillMaxWidth(), onClick = onClick, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EmojiTile(topic?.emoji ?: "📝", topicAccent(a.topicId).copy(alpha = 0.3f), size = 44.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(topic?.name ?: a.topicId, style = MaterialTheme.typography.titleSmall, color = c.text)
                Text(
                    "${Difficulty.from(a.difficulty).label} · ${a.correct}/${a.total} benar · ${relativeTime(a.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textMuted,
                )
            }
            val (bg, fg) = when {
                a.score >= 80 -> c.successTint to c.success
                a.score >= 60 -> c.xpTint to c.text
                else -> c.dangerTint to c.danger
            }
            Text(
                "${a.score}",
                style = MaterialTheme.typography.titleMedium,
                color = fg,
                modifier = Modifier.background(bg, CircleShape).padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}
