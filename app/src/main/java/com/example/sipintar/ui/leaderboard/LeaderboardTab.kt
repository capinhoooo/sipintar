package com.example.sipintar.ui.leaderboard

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipintar.data.Repository
import com.example.sipintar.data.model.Leaderboard
import com.example.sipintar.data.model.LeaderboardEntry
import com.example.sipintar.ui.components.EmptyState
import com.example.sipintar.ui.components.ErrorState
import com.example.sipintar.ui.components.LargeTitle
import com.example.sipintar.ui.components.Load
import com.example.sipintar.ui.components.LoadingList
import com.example.sipintar.ui.components.SiCard
import com.example.sipintar.ui.history.Segmented
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.theme.Palette
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import com.example.sipintar.ui.theme.SiTheme
import kotlinx.coroutines.launch
import com.example.sipintar.ui.home.tabBarClearance

class LeaderboardViewModel(private val repo: Repository) : ViewModel() {
    var state by mutableStateOf<Load<Leaderboard>>(Load.Loading)
        private set

    fun refresh() {
        viewModelScope.launch {
            if (state !is Load.Ready) state = Load.Loading
            repo.leaderboard()
                .onSuccess { state = Load.Ready(it) }
                .onFailure { if (state !is Load.Ready) state = Load.Failed(it.message ?: "") }
        }
    }
}

@Composable
fun LeaderboardTab(repo: Repository, nav: Navigator) {
    var view by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        LargeTitle("Peringkat", if (view == 0) "Pangkatku" else "Liga mingguan")
        Segmented(listOf("Pangkatku", "Liga mingguan"), view, { view = it }, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        Box(Modifier.weight(1f)) {
            if (view == 0) RankPane(repo, nav) else WeeklyLeague(repo)
        }
    }
}

@Composable
private fun WeeklyLeague(repo: Repository) {
    val vm = viewModel { LeaderboardViewModel(repo) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    Box(Modifier.fillMaxSize()) {
        when (val s = vm.state) {
            Load.Loading -> LoadingList()
            is Load.Failed -> ErrorState(s.message, vm::refresh, Modifier.align(Alignment.Center))
            is Load.Ready -> Board(s.data)
        }
    }
}

@Composable
private fun Board(b: Leaderboard) {
    if (b.entries.isEmpty()) {
        EmptyState("🏆", "Liga minggu ini masih kosong", "Kumpulkan XP lewat chat dan kuis untuk jadi yang pertama di papan peringkat.")
        return
    }
    val podium = b.entries.take(3)
    val rest = b.entries.drop(3)
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = tabBarClearance()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                "Peringkat direset setiap Senin. Nama saja yang terlihat, emailmu tetap privat.",
                style = MaterialTheme.typography.bodySmall,
                color = SiTheme.colors.textMuted,
            )
        }
        item { Podium(podium) }
        b.me?.rank?.let { rank ->
            if (rank > 3) item { MeCard(rank, b.me.xp) }
        }
        items(rest, key = { it.rank }) { e -> RankRow(e) }
    }
}

@Composable
private fun Podium(top: List<LeaderboardEntry>) {
    // Visual order 2nd, 1st, 3rd like a real podium.
    val order = listOfNotNull(top.getOrNull(1), top.getOrNull(0), top.getOrNull(2))
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        order.forEach { e ->
            val (height, color, medal) = when (e.rank) {
                1 -> Triple(150.dp, Palette.Yellow, "🥇")
                2 -> Triple(118.dp, Palette.Purple, "🥈")
                else -> Triple(96.dp, Palette.Orange, "🥉")
            }
            PodiumColumn(e, height, color, medal, Modifier.weight(1f))
        }
    }
}

@Composable
private fun PodiumColumn(e: LeaderboardEntry, height: Dp, color: Color, medal: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Avatar(e.name, 56.dp, color, if (e.isMe) SiTheme.colors.text else null)
        Spacer(Modifier.height(8.dp))
        Text(e.name, style = MaterialTheme.typography.titleSmall, color = SiTheme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${e.xp} XP", style = MaterialTheme.typography.bodySmall, color = SiTheme.colors.textMuted)
        if (e.onVacation) {
            Spacer(Modifier.height(4.dp))
            VacationTag()
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.fillMaxWidth().height(height).background(color.copy(alpha = 0.35f), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)),
            contentAlignment = Alignment.TopCenter,
        ) {
            Text(medal, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(top = 12.dp))
        }
    }
}

@Composable
private fun Avatar(name: String, size: Dp, color: Color, ring: Color?) {
    Box(
        Modifier
            .size(size)
            .then(if (ring != null) Modifier.border(3.dp, ring, CircleShape) else Modifier)
            .padding(if (ring != null) 4.dp else 0.dp)
            .background(color, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = Palette.Ink, textAlign = TextAlign.Center)
    }
}

@Composable
private fun MeCard(rank: Int, xp: Int) {
    SiCard(Modifier.fillMaxWidth(), color = SiTheme.colors.accentTint, padding = 16.dp) {
        Text("Posisimu sekarang #$rank dengan $xp XP. Satu kuis lagi bisa menaikkan peringkatmu.", style = MaterialTheme.typography.titleSmall, color = SiTheme.colors.text)
    }
}

@Composable
private fun RankRow(e: LeaderboardEntry) {
    val c = SiTheme.colors
    SiCard(Modifier.fillMaxWidth(), color = if (e.isMe) c.accentTint else c.surface, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${e.rank}", style = MaterialTheme.typography.titleMedium, color = c.textMuted, modifier = Modifier.width(32.dp))
            Avatar(e.name, 40.dp, c.surfaceMuted, null)
            Spacer(Modifier.width(12.dp))
            Text(
                if (e.isMe) "${e.name} (kamu)" else e.name,
                style = MaterialTheme.typography.titleSmall,
                color = c.text,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (e.onVacation) {
                VacationTag()
                Spacer(Modifier.width(8.dp))
            }
            Text("${e.xp} XP", style = MaterialTheme.typography.titleSmall, color = c.text)
        }
    }
}

/** Small marker for students in Mode Libur; the server flags them but does not protect their rank. */
@Composable
private fun VacationTag() {
    Text(
        "😴 Libur",
        fontFamily = com.example.sipintar.ui.theme.BeVietnamPro,
        fontSize = 11.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        color = Palette.Freeze,
        modifier = Modifier
            .semantics { contentDescription = "Sedang Mode Libur" }
            .background(Palette.FreezeTint, CircleShape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}
