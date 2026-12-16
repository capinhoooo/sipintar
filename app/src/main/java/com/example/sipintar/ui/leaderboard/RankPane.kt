package com.example.sipintar.ui.leaderboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipintar.R
import com.example.sipintar.data.Repository
import com.example.sipintar.data.model.Race
import com.example.sipintar.data.model.RankView
import com.example.sipintar.data.model.Topic
import com.example.sipintar.data.model.TopicRank
import com.example.sipintar.ui.components.Blob
import com.example.sipintar.ui.components.BlobCard
import com.example.sipintar.ui.components.EmojiTile
import com.example.sipintar.ui.components.ErrorState
import com.example.sipintar.ui.components.LinearMeter
import com.example.sipintar.ui.components.Load
import com.example.sipintar.ui.components.LoadingList
import com.example.sipintar.ui.components.Pill
import com.example.sipintar.ui.components.SiCard
import com.example.sipintar.ui.home.tabBarClearance
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

private val TIERS = listOf("Pemula", "Dasar", "Cakap", "Mahir", "Ahli", "Master")
private val TIER_FLOORS = listOf(0, 20, 40, 60, 80, 90)
private val DAY_LABELS = listOf("S", "S", "R", "K", "J", "S", "M")

data class RankData(val rank: RankView, val topics: Map<String, Topic>)

class RankViewModel(private val repo: Repository) : ViewModel() {
    var state by mutableStateOf<Load<RankData>>(Load.Loading)
        private set

    fun refresh() {
        viewModelScope.launch {
            if (state !is Load.Ready) state = Load.Loading
            val topics = async { repo.topics() }
            repo.rank()
                .onSuccess { r -> state = Load.Ready(RankData(r, topics.await().getOrDefault(emptyList()).associateBy { it.id })) }
                .onFailure { if (state !is Load.Ready) state = Load.Failed(it.message ?: "") }
        }
    }
}

@Composable
fun RankPane(repo: Repository, nav: Navigator) {
    val vm = viewModel { RankViewModel(repo) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    Box(Modifier.fillMaxSize()) {
        when (val s = vm.state) {
            Load.Loading -> LoadingList()
            is Load.Failed -> ErrorState(s.message, vm::refresh, Modifier.align(Alignment.Center))
            is Load.Ready -> RankList(s.data, nav)
        }
    }
}

/** Urgent drops first, then topics closest to their next tier, then unrated topics with the most answers. */
internal fun sortForAttention(topics: List<TopicRank>): List<TopicRank> = topics.sortedWith(
    compareBy<TopicRank>(
        { if (it.rated && (it.daysUntilDrop ?: 99) <= 2) 0 else if (it.rated) 1 else 2 },
        { if (it.rated && (it.daysUntilDrop ?: 99) <= 2) it.daysUntilDrop else 0 },
        { it.pointsToNext ?: 999 },
        { -it.answers },
    ),
)

@Composable
private fun RankList(d: RankData, nav: Navigator) {
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = tabBarClearance()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { OverallCard(d) }
        item { RaceCard(d.rank.race) }
        item {
            Text(
                "Topik",
                style = MaterialTheme.typography.titleLarge,
                color = SiTheme.colors.text,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
        }
        items(sortForAttention(d.rank.topics), key = { it.topicId }) { t ->
            TopicRow(t, d.topics[t.topicId]) { nav.topic(t.topicId) }
        }
    }
}

@Composable
private fun OverallCard(d: RankData) {
    val o = d.rank.overall
    BlobCard(
        blobs = listOf(
            Blob(Palette.Purple, Offset(0.15f, 0.1f), 160.dp),
            Blob(Palette.Orange, Offset(0.95f, 1.0f), 140.dp, 0.6f),
            Blob(Palette.Yellow, Offset(0.6f, -0.1f), 90.dp, 0.5f),
        ),
        modifier = Modifier.fillMaxWidth().height(196.dp),
    ) {
        Column(Modifier.align(Alignment.CenterStart).padding(start = 22.dp, end = 150.dp)) {
            Text("PANGKATKU", style = MaterialTheme.typography.labelSmall, color = Palette.Cream.copy(alpha = 0.7f))
            Spacer(Modifier.height(4.dp))
            Text(o.tier ?: "Belum ada", style = MaterialTheme.typography.displayMedium, color = Palette.Cream)
            Spacer(Modifier.height(6.dp))
            Text(
                if (o.tier != null) "Skor ${o.score} · ${o.ratedTopics} topik dinilai"
                else "Jawab 10 soal di satu topik untuk pangkat pertamamu.",
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.Cream.copy(alpha = 0.85f),
            )
            if (o.tier != null) {
                Spacer(Modifier.height(12.dp))
                TierLadder(TIERS.indexOf(o.tier))
            }
        }
        Image(
            painterResource(R.drawable.pintar_hero),
            contentDescription = null,
            modifier = Modifier.align(Alignment.BottomEnd).size(168.dp).offset(x = 18.dp, y = 22.dp),
        )
    }
}

@Composable
private fun TierLadder(current: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.semantics { contentDescription = "Tingkat ${current + 1} dari 6" }) {
        TIERS.indices.forEach { i ->
            Box(
                Modifier.width(if (i == current) 22.dp else 12.dp).height(6.dp).background(
                    if (i <= current) Palette.Yellow else Palette.Cream.copy(alpha = 0.25f),
                    CircleShape,
                ),
            )
        }
    }
}

@Composable
private fun RaceCard(r: Race) {
    val c = SiTheme.colors
    val today = r.thisWeek.indexOfLast { it != null }.coerceAtLeast(0)
    val mine = r.thisWeek[today] ?: 0
    val theirs = r.lastWeek.last()
    SiCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Balapan minggu ini", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("Kamu vs kamu minggu lalu", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            }
            if (r.beatLastWeek) Pill("Menang", background = Palette.YellowTint, color = Palette.Ink)
        }
        Spacer(Modifier.height(14.dp))
        RaceChart(r, Modifier.fillMaxWidth().height(120.dp))
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            DAY_LABELS.forEachIndexed { i, d ->
                Text(
                    d,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (i == today) c.text else c.textFaint,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Legend(Palette.Orange, "Minggu ini · $mine XP", dashed = false)
            Legend(c.textFaint, "Minggu lalu · $theirs XP", dashed = true)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            when {
                r.beatLastWeek && r.freezeAwarded -> "Kamu sudah mengalahkan minggu lalu. Hadiahnya 1 streak freeze."
                r.beatLastWeek -> "Kamu sudah mengalahkan minggu lalu. Pertahankan sampai Minggu!"
                r.hasOpponent -> "${theirs - mine + 1} XP lagi untuk mengalahkan minggu lalu dan dapat 1 streak freeze."
                else -> "Minggu lalu masih sepi. Kumpulkan 30 XP minggu ini supaya minggu depan ada lawan."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = c.text,
        )
    }
}

@Composable
private fun Legend(color: Color, label: String, dashed: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width(16.dp).height(4.dp)) {
            drawLine(
                color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = size.height,
                cap = StrokeCap.Round, pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6f, 6f)) else null,
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = SiTheme.colors.textMuted)
    }
}

@Composable
private fun RaceChart(r: Race, modifier: Modifier) {
    val c = SiTheme.colors
    val peak = (r.lastWeek + r.thisWeek.filterNotNull()).maxOrNull()?.coerceAtLeast(1) ?: 1
    val mine = r.thisWeek
    Canvas(modifier.semantics { contentDescription = "Grafik XP minggu ini dibanding minggu lalu" }) {
        val stepX = size.width / 7f
        fun point(i: Int, v: Int) = Offset(stepX * i + stepX / 2, size.height - size.height * v / peak * 0.92f - 4f)
        for (k in 0..2) {
            val y = size.height * k / 2f
            drawLine(c.line, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }
        val last = Path().apply { r.lastWeek.forEachIndexed { i, v -> point(i, v).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
        drawPath(last, c.textFaint, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 12f))))
        val upTo = mine.indexOfLast { it != null }
        if (upTo >= 0) {
            val fill = Path().apply {
                moveTo(point(0, 0).x, size.height)
                for (i in 0..upTo) point(i, mine[i] ?: 0).let { lineTo(it.x, it.y) }
                lineTo(point(upTo, 0).x, size.height)
                close()
            }
            drawPath(fill, Palette.Orange.copy(alpha = 0.14f))
            val line = Path().apply { for (i in 0..upTo) point(i, mine[i] ?: 0).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
            drawPath(line, Palette.Orange, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))
            val end = point(upTo, mine[upTo] ?: 0)
            drawCircle(Palette.Orange, 7.dp.toPx(), end)
            drawCircle(Palette.Cream, 3.dp.toPx(), end)
        }
    }
}

private fun tierColor(tier: String?): Color = when (tier) {
    "Master" -> Palette.Yellow
    "Ahli" -> Palette.Purple
    "Mahir" -> Palette.Orange
    "Cakap" -> Palette.Green
    else -> Palette.Ink300
}

@Composable
private fun TopicRow(t: TopicRank, topic: Topic?, onClick: () -> Unit) {
    val c = SiTheme.colors
    val name = topic?.name ?: t.topicId
    val dropping = t.rated && (t.daysUntilDrop ?: 99) <= 2
    SiCard(Modifier.fillMaxWidth(), onClick = onClick, padding = 16.dp, color = if (dropping) c.dangerTint else c.surface) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EmojiTile(topic?.emoji ?: "📘", tierColor(t.tier).copy(alpha = 0.22f), size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(caption(t), style = MaterialTheme.typography.bodySmall, color = if (dropping) c.dangerText else c.textMuted)
            }
            Spacer(Modifier.width(8.dp))
            Pill(t.tier ?: "Belum dinilai", background = if (t.rated) tierColor(t.tier) else c.surfaceMuted, color = Palette.Ink)
        }
        Spacer(Modifier.height(12.dp))
        LinearMeter(meter(t), color = if (dropping) c.danger else tierColor(t.tier), height = 8.dp)
        if (t.focus.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("Latih: ${t.focus.joinToString(", ")}", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
        }
    }
}

internal fun caption(t: TopicRank): String = when {
    !t.rated -> "${t.answers}/${t.answersNeeded} soal untuk mendapat pangkat"
    (t.daysUntilDrop ?: 99) <= 2 -> {
        val to = TIERS[(TIERS.indexOf(t.tier) - 1).coerceAtLeast(0)]
        if (t.daysUntilDrop == 1) "Turun ke $to besok. Satu kuis cukup untuk menahannya."
        else "Turun ke $to dalam ${t.daysUntilDrop} hari. Satu kuis cukup untuk menahannya."
    }
    t.nextTier == null -> "Pangkat tertinggi. Skor ${t.score}"
    else -> "${t.pointsToNext} poin lagi ke ${t.nextTier}"
}

/** Progress inside the current tier, or toward the 10 answers needed for a first rank. */
internal fun meter(t: TopicRank): Float {
    if (!t.rated) return t.answers.toFloat() / t.answersNeeded
    val i = TIERS.indexOf(t.tier).coerceAtLeast(0)
    val lo = TIER_FLOORS[i]
    val hi = TIER_FLOORS.getOrElse(i + 1) { 101 }
    return ((t.score ?: lo) - lo).toFloat() / (hi - lo)
}
