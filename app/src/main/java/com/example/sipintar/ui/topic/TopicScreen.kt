package com.example.sipintar.ui.topic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipintar.data.Repository
import com.example.sipintar.data.model.Conversation
import com.example.sipintar.data.model.Topic
import com.example.sipintar.data.model.TopicProgress
import com.example.sipintar.ui.components.CircleIconButton
import com.example.sipintar.ui.components.EmojiTile
import com.example.sipintar.ui.components.ErrorState
import com.example.sipintar.ui.components.GrainyGradient
import com.example.sipintar.ui.components.Load
import com.example.sipintar.ui.components.LoadingList
import com.example.sipintar.ui.components.PintarMarkD
import com.example.sipintar.ui.components.SectionHeader
import com.example.sipintar.ui.components.SiCard
import com.example.sipintar.ui.components.Sticker
import com.example.sipintar.ui.home.ConversationRow
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import com.example.sipintar.ui.theme.topicAccent
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars

data class TopicData(val topic: Topic, val progress: TopicProgress?, val chats: List<Conversation>)

class TopicViewModel(private val repo: Repository, private val topicId: String) : ViewModel() {
    var state by mutableStateOf<Load<TopicData>>(Load.Loading)
        private set

    fun refresh() {
        viewModelScope.launch {
            if (state !is Load.Ready) state = Load.Loading
            val topics = async { repo.topics() }
            val progress = async { repo.progress() }
            val chats = async { repo.chats(topicId) }
            state = runCatching {
                val topic = topics.await().getOrThrow().first { it.id == topicId }
                TopicData(
                    topic,
                    progress.await().getOrThrow().topicsProgress.firstOrNull { it.topicId == topicId },
                    chats.await().getOrThrow(),
                )
            }.fold({ Load.Ready(it) }, { e -> if (state is Load.Ready) state else Load.Failed(e.message ?: "Topik tidak ditemukan.") })
        }
    }
}

@Composable
fun TopicScreen(repo: Repository, topicId: String, nav: Navigator) {
    val vm = viewModel(key = topicId) { TopicViewModel(repo, topicId) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    Box(Modifier.fillMaxSize().background(SiTheme.colors.background).statusBarsPadding()) {
        when (val s = vm.state) {
            Load.Loading -> LoadingList()
            is Load.Failed -> ErrorState(s.message, vm::refresh, Modifier.align(Alignment.Center))
            is Load.Ready -> TopicContent(s.data, nav)
        }
    }
}

@Composable
private fun TopicContent(data: TopicData, nav: Navigator) {
    val accent = topicAccent(data.topic.id)
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 40.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            GrainyGradient(
                Modifier.fillMaxWidth().height(280.dp),
                base = accent,
                blobs = listOf(Palette.Cream.copy(alpha = 0.7f), Palette.Orange.copy(alpha = 0.6f), Palette.Purple.copy(alpha = 0.7f)),
            ) {
                CircleIconButton(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    "Kembali",
                    nav::back,
                    Modifier.padding(16.dp),
                )
                Sticker(data.topic.emoji, Modifier.align(Alignment.TopEnd).padding(24.dp), size = 88.dp, rotation = 8f)
                Column(Modifier.align(Alignment.BottomStart).padding(22.dp)) {
                    Text("TOPIK", style = MaterialTheme.typography.labelSmall, color = Palette.Ink)
                    Text(data.topic.name, style = MaterialTheme.typography.displaySmall, color = Palette.Ink)
                    Spacer(Modifier.height(6.dp))
                    Text(data.topic.description, style = MaterialTheme.typography.bodyMedium, color = Palette.Ink)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Pertanyaan", "${data.progress?.questionsAsked ?: 0}", Modifier.weight(1f))
                Stat("Kuis", "${data.progress?.quizzesDone ?: 0}", Modifier.weight(1f))
                Stat("Terbaik", data.progress?.takeIf { it.quizzesDone > 0 }?.let { "${it.bestScore ?: 0}%" } ?: "-", Modifier.weight(1f))
            }
        }
        item {
            ActionCard(
                title = "Tanya Si Pintar",
                body = "Ajukan pertanyaan, minta contoh, atau minta dijelaskan lebih sederhana.",
                onClick = { nav.chat(data.topic.id) },
            ) { PintarMarkD(Modifier.size(48.dp), RoundedCornerShape(16.dp)) }
        }
        item {
            ActionCard(
                title = "Buat kuis",
                body = "Soal pilihan ganda buatan AI lengkap dengan pembahasan. Atur sendiri tingkat kesulitannya.",
                onClick = { nav.quiz(data.topic.id) },
            ) { EmojiTile("📝", SiTheme.colors.xpTint, size = 48.dp) }
        }
        if (data.chats.isNotEmpty()) {
            item { SectionHeader("Percakapan sebelumnya", Modifier.padding(top = 10.dp)) }
            items(data.chats, key = { it.id }) { c -> ConversationRow(c, data.topic) { nav.chat(c.topicId, c.id) } }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    SiCard(modifier, padding = 14.dp) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = SiTheme.colors.text)
        Text(label, style = MaterialTheme.typography.bodySmall, color = SiTheme.colors.textMuted)
    }
}

@Composable
private fun ActionCard(title: String, body: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    SiCard(Modifier.fillMaxWidth(), onClick = onClick, padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            icon()
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = SiTheme.colors.text)
                Spacer(Modifier.height(2.dp))
                Text(body, style = MaterialTheme.typography.bodySmall, color = SiTheme.colors.textMuted)
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = SiTheme.colors.text)
        }
    }
}
