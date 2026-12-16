package com.example.sipintar.ui.home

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipintar.data.Repository
import com.example.sipintar.data.model.Conversation
import com.example.sipintar.data.model.Progress
import com.example.sipintar.data.model.Quest
import com.example.sipintar.data.model.Topic
import com.example.sipintar.data.model.TopicProgress
import com.example.sipintar.data.model.User
import com.example.sipintar.ui.components.Blob
import com.example.sipintar.ui.components.BlobCard
import com.example.sipintar.ui.components.EmojiTile
import com.example.sipintar.ui.components.ErrorState
import com.example.sipintar.ui.components.GrowBar
import com.example.sipintar.ui.components.Load
import com.example.sipintar.ui.components.LoadingList
import com.example.sipintar.ui.components.RingProgress
import com.example.sipintar.ui.components.SiCard
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.WeekStreakStrip
import com.example.sipintar.ui.components.greeting
import com.example.sipintar.ui.components.popIn
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.components.relativeTime
import com.example.sipintar.ui.components.rememberWave
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.components.todayLong
import com.example.sipintar.ui.components.weekDays
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.review.ExamRow
import com.example.sipintar.data.model.Exam
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import com.example.sipintar.ui.theme.topicAccent
import com.example.sipintar.ui.theme.topicTint
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

data class HomeData(
    val user: User,
    val progress: Progress,
    val topics: List<Topic>,
    val recentChats: List<Conversation>,
    /** Nearest upcoming exam; optional so Home still loads if exams fail. */
    val exam: Exam? = null,
)

class HomeViewModel(private val repo: Repository) : ViewModel() {
    var state by mutableStateOf<Load<HomeData>>(Load.Loading)
        private set

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            // Keep current content on screen during background refreshes.
            if (state !is Load.Ready) state = Load.Loading
            val user = async { repo.me() }
            val progress = async { repo.progress() }
            val topics = async { repo.topics() }
            val chats = async { repo.chats() }
            val exams = async { repo.exams() }
            state = runCatching {
                HomeData(
                    user.await().getOrThrow(),
                    progress.await().getOrThrow(),
                    topics.await().getOrThrow(),
                    chats.await().getOrThrow().take(3),
                    exams.await().getOrNull()?.firstOrNull(),
                )
            }.fold({ Load.Ready(it) }, { e -> if (state is Load.Ready) state else Load.Failed(e.message ?: "") })
        }
    }
}

@Composable
fun HomeTab(repo: Repository, nav: Navigator) {
    val vm = viewModel { HomeViewModel(repo) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        when (val s = vm.state) {
            Load.Loading -> LoadingList()
            is Load.Failed -> ErrorState(s.message, vm::refresh, Modifier.align(Alignment.Center))
            is Load.Ready -> HomeContent(s.data, nav)
        }
    }
}

@Composable
private fun HomeContent(data: HomeData, nav: Navigator) {
    val p = data.progress
    val progressByTopic = p.topicsProgress.associateBy { it.topicId }
    val week = remember(p) { weekDays(p) }
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = tabBarClearance()),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item { Header(data.user.name, p, Modifier.riseIn()) }
        if (p.streakRepairAvailable) item(key = "repair") { RepairBanner(nav::streakRepair, Modifier.riseIn(60, 600)) }
        item { GoalHero(p, Modifier.riseIn(80, 600)) }
        data.exam?.let { e -> item(key = "exam") { ExamRow(e, nav::exam, Modifier.riseIn(160, 600)) } }
        item { WeekStreakStrip(week) }
        item {
            Column(Modifier.riseIn(300, 600), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Misi harian")
                Quests(p.quests)
            }
        }
        item { SectionTitle("Pilih topik", Modifier.riseIn(420, 600)) }
        items(data.topics.chunked(2)) { row ->
            Row(Modifier.riseIn(420, 600), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { t -> TopicCard(t, progressByTopic[t.id], Modifier.weight(1f)) { nav.topic(t.id) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (data.recentChats.isNotEmpty()) {
            item { SectionTitle("Lanjutkan percakapan") }
            items(data.recentChats, key = { it.id }) { c ->
                val topic = data.topics.firstOrNull { it.id == c.topicId }
                ConversationRow(c, topic) { nav.chat(c.topicId, c.id) }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.03).em), color = SiTheme.colors.text, modifier = modifier)
}

@Composable
private fun Header(name: String, p: Progress, modifier: Modifier) {
    val flicker by rememberWave(1400)
    Row(modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(todayLong(), style = MaterialTheme.typography.labelMedium, color = SiTheme.colors.textMuted)
            Text("${greeting()}, $name", style = MaterialTheme.typography.headlineLarge, color = SiTheme.colors.text)
        }
        Row(
            Modifier
                .semantics(mergeDescendants = true) { contentDescription = "Streak ${p.streakCurrent} hari" }
                .background(Palette.OrangeTint, CircleShape)
                .padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(SiIcons.Flame, null, tint = Palette.Orange, modifier = Modifier.size(16.dp).graphicsLayer { val s = 1f + 0.15f * flicker; scaleX = s; scaleY = s })
            Text("${p.streakCurrent}", fontFamily = BeVietnamPro, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
        }
    }
}

@Composable
private fun GoalHero(p: Progress, modifier: Modifier) {
    val ratio = if (p.dailyGoalXp == 0) 0f else p.todayXp.toFloat() / p.dailyGoalXp
    val faint = Palette.Cream.copy(alpha = 0.75f)
    BlobCard(
        listOf(
            Blob(Palette.Purple, Offset(0.95f, 0.05f), 150.dp),
            Blob(Palette.Orange, Offset(0.08f, 1.05f), 125.dp, alpha = 0.6f),
        ),
        modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                RingProgress(
                    ratio,
                    Modifier.semantics { contentDescription = "${p.todayXp} dari ${p.dailyGoalXp} XP" },
                    size = 92.dp,
                    stroke = 10.dp,
                    color = Palette.Yellow,
                    track = Palette.Cream.copy(alpha = 0.18f),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${p.todayXp}", fontFamily = BeVietnamPro, fontSize = 22.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Cream)
                        Text("/${p.dailyGoalXp} XP", fontFamily = BeVietnamPro, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold, color = faint)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("TARGET HARI INI", fontFamily = BeVietnamPro, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.08.em, color = faint)
                    Text(
                        when {
                            p.todayXp >= p.dailyGoalXp -> "Target tercapai.\nKeren!"
                            p.todayXp == 0 -> "Yuk mulai\nhari ini."
                            else -> "Sedikit lagi,\nterus jalan."
                        },
                        fontFamily = BeVietnamPro,
                        fontSize = 22.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.03).em,
                        color = Palette.Cream,
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Level ${p.level}", style = MaterialTheme.typography.labelMedium, color = Palette.Cream)
                Text("${p.levelXp} / ${p.levelXpNeeded} XP", style = MaterialTheme.typography.labelMedium, color = faint)
            }
            Spacer(Modifier.height(8.dp))
            GrowBar(
                if (p.levelXpNeeded == 0) 0f else p.levelXp.toFloat() / p.levelXpNeeded,
                Palette.Purple,
                track = Palette.Cream.copy(alpha = 0.18f),
                height = 10.dp,
                delayMs = 500,
            )
        }
    }
}

@Composable
private fun Quests(quests: List<Quest>) {
    val c = SiTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .background(c.surface, RoundedCornerShape(24.dp))
            .border(1.dp, c.line, RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        quests.forEachIndexed { i, q ->
            if (i > 0) HorizontalDivider(color = c.line)
            val (icon, tint, fill) = when {
                q.done -> Triple(SiIcons.Check, c.success, c.success)
                q.id == "earn_xp" -> Triple(SiIcons.Bolt, Palette.Yellow, Palette.Yellow)
                q.id == "ask_questions" -> Triple(SiIcons.Chat, Palette.Ink, Palette.Purple)
                else -> Triple(SiIcons.Sparkle, Palette.Ink, Palette.Purple)
            }
            val tile = when {
                q.done -> c.successTint
                q.id == "earn_xp" -> Palette.YellowTint
                else -> Palette.PurpleTint
            }
            Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(36.dp).then(if (q.done) Modifier.popIn(900) else Modifier).background(tile, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(q.title, style = MaterialTheme.typography.titleSmall, color = c.text)
                    GrowBar(if (q.target == 0) 0f else q.progress.toFloat() / q.target, fill, delayMs = 550 + i * 100)
                }
                Text(
                    if (q.done) "Selesai" else "${q.progress.coerceAtMost(q.target)}/${q.target}",
                    fontFamily = BeVietnamPro,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (q.done) c.success else c.textMuted,
                )
            }
        }
    }
}

@Composable
private fun TopicCard(topic: Topic, progress: TopicProgress?, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .pressable(onClick)
            .heightIn(min = 120.dp)
            .background(topicTint(topic.id), RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(topic.emoji, fontSize = 28.sp, lineHeight = 28.sp)
        Text(topic.name, fontFamily = BeVietnamPro, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em, color = Palette.Ink)
        Text(
            progress?.takeIf { it.quizzesDone > 0 }?.let { "Kuis terbaik ${it.bestScore ?: 0}%" } ?: "Belum ada kuis",
            fontFamily = BeVietnamPro,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Palette.Ink300,
        )
    }
}

@Composable
fun ConversationRow(c: Conversation, topic: Topic?, onClick: () -> Unit) {
    SiCard(Modifier.fillMaxWidth(), onClick = onClick, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (topic != null) EmojiTile(topic.emoji, topicAccent(topic.id).copy(alpha = 0.3f), size = 44.dp)
            else Icon(Icons.AutoMirrored.Rounded.Chat, null, tint = SiTheme.colors.text)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    c.title.ifBlank { "Percakapan baru" },
                    style = MaterialTheme.typography.titleSmall,
                    color = SiTheme.colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(topic?.name, relativeTime(c.updatedAt)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = SiTheme.colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = SiTheme.colors.textFaint, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun RepairBanner(onClick: () -> Unit, modifier: Modifier) {
    val flicker by rememberWave(1400)
    Row(
        modifier
            .fillMaxWidth()
            .pressable(onClick, haptic = true)
            .background(Palette.OrangeTint, RoundedCornerShape(22.dp))
            .border(1.5.dp, Palette.Orange.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(44.dp).background(Palette.Orange, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Icon(SiIcons.Flame, null, tint = Palette.Yellow, modifier = Modifier.size(24.dp).graphicsLayer { val s = 1f + 0.12f * flicker; scaleX = s; scaleY = s })
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Streak-mu bisa dipulihkan hari ini", fontFamily = BeVietnamPro, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
            Text("Selesaikan 2 kuis sebelum tengah malam", fontFamily = BeVietnamPro, fontSize = 13.sp, color = Palette.Ink300)
        }
        Icon(SiIcons.Chevron, null, tint = Palette.Ink, modifier = Modifier.size(16.dp))
    }
}
