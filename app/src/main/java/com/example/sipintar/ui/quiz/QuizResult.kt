package com.example.sipintar.ui.quiz

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.sipintar.data.model.Difficulty
import com.example.sipintar.data.model.Progress
import com.example.sipintar.data.model.Quiz
import com.example.sipintar.data.model.QuizAttempt
import com.example.sipintar.data.model.Reward
import com.example.sipintar.data.model.Topic
import com.example.sipintar.ui.components.Blob
import com.example.sipintar.ui.components.BlobCard
import com.example.sipintar.ui.components.PillButton
import com.example.sipintar.ui.components.PillStyle
import com.example.sipintar.ui.components.RingProgress
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.WeekStreakStrip
import com.example.sipintar.ui.components.popIn
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.components.rememberLoop
import com.example.sipintar.ui.components.rememberReducedMotion
import com.example.sipintar.ui.components.rememberWave
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.components.weekDays
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import kotlinx.coroutines.delay

fun headlineFor(score: Int) = when {
    score == 100 -> "Sempurna!"
    score >= 80 -> "Mantap sekali!"
    score >= 60 -> "Bagus, terus latihan!"
    else -> "Kuis selesai!"
}

/** "4", "4 dan 9", "2, 4, dan 9". */
private fun joinIndonesian(items: List<String>) = when (items.size) {
    0 -> ""
    1 -> items[0]
    2 -> "${items[0]} dan ${items[1]}"
    else -> items.dropLast(1).joinToString(", ") + ", dan " + items.last()
}

/** Result screen (QuizResult canvas). [progress] arrives a moment after submit and drives the level bar. */
@Composable
fun QuizResult(
    attempt: QuizAttempt,
    reward: Reward,
    quiz: Quiz,
    answers: List<Int>,
    topic: Topic?,
    progress: Progress?,
    emailed: Boolean,
    onReview: () -> Unit,
    onContinue: () -> Unit,
) {
    val c = SiTheme.colors
    val marks = quiz.questions.mapIndexed { i, q -> answers.getOrElse(i) { -1 } == q.answerIndex }
    val wrong = marks.withIndex().filter { !it.value }.map { (it.index + 1).toString() }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ScoreHero(attempt, topic, Difficulty.from(quiz.difficulty).label, quiz.questions.size)
            Group(Modifier.riseIn(450), padding = 16.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Jawabanmu", fontFamily = BeVietnamPro, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.02).em, color = c.text, modifier = Modifier.weight(1f))
                    Legend("${marks.count { it }} benar", c.success, c.successText)
                    Spacer(Modifier.size(12.dp))
                    Legend("${wrong.size} salah", c.dangerStrong, c.dangerText)
                }
                Spacer(Modifier.height(12.dp))
                AnswerBlocks(marks, wrong)
                Spacer(Modifier.height(12.dp))
                Text(
                    when {
                        wrong.isEmpty() -> "Semua jawaban benar, tidak ada yang perlu dibahas."
                        emailed -> "Pembahasan soal ${joinIndonesian(wrong)} juga dikirim ke emailmu."
                        else -> "Pembahasan soal ${joinIndonesian(wrong)} ada di halaman pembahasan."
                    },
                    fontFamily = BeVietnamPro,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = c.textMuted,
                )
            }
            Group(Modifier.riseIn(600), padding = 0.dp) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
                    XpRow(reward, progress)
                    HorizontalDivider(color = c.line)
                    StreakRow(reward)
                    reward.rankUp?.let { up ->
                        HorizontalDivider(color = c.line)
                        RewardRow(
                            tile = { WobbleEmoji("🏅") },
                            title = "Pangkat baru: ${up.tier} di ${up.topicName}",
                            body = if (up.firstRating) "Topik ini sekarang punya pangkat. Lihat di Peringkat." else "Naik ke pangkat tertinggimu di topik ini.",
                        )
                    }
                    if (reward.raceFreezeAwarded) {
                        HorizontalDivider(color = c.line)
                        RewardRow(tile = { WobbleEmoji("❄️") }, title = "Kamu mengalahkan minggu lalu", body = "Hadiahnya 1 streak freeze.")
                    }
                    reward.newBadges.forEach { b ->
                        HorizontalDivider(color = c.line)
                        RewardRow(
                            tile = { WobbleEmoji(b.emoji) },
                            title = "Lencana baru: ${b.title}",
                            body = b.description,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Column(Modifier.riseIn(750), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(
                "Lihat pembahasan",
                onReview,
                Modifier.fillMaxWidth().height(56.dp)
                    .shadow(24.dp, CircleShape, ambientColor = Palette.Ink.copy(alpha = 0.25f), spotColor = Palette.Ink.copy(alpha = 0.25f)),
            )
            PillButton("Lanjut", onContinue, Modifier.fillMaxWidth().height(52.dp), style = PillStyle.Secondary)
        }
    }
}

@Composable
private fun ScoreHero(attempt: QuizAttempt, topic: Topic?, difficulty: String, count: Int) {
    val faint = Palette.Cream.copy(alpha = 0.75f)
    BlobCard(
        listOf(
            Blob(Palette.Purple, Offset(0.14f, 0.15f), 150.dp, alpha = 0.8f),
            Blob(Palette.Yellow, Offset(0.9f, 0.95f), 130.dp, alpha = 0.55f),
        ),
        Modifier.fillMaxWidth().popIn(0, from = 0.5f),
        shape = RoundedCornerShape(32.dp),
    ) {
        Confetti(Modifier.matchParentSize())
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("KUIS SELESAI", fontFamily = BeVietnamPro, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.08.em, color = faint)
            RingProgress(
                attempt.score / 100f,
                Modifier.semantics { contentDescription = "Skor ${attempt.score} persen" },
                size = 136.dp,
                stroke = 13.dp,
                color = Palette.Yellow,
                track = Palette.Cream.copy(alpha = 0.16f),
            ) {
                Text("${attempt.score}%", fontFamily = BeVietnamPro, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.035).em, color = Palette.Cream)
            }
            Text(headlineFor(attempt.score), fontFamily = BeVietnamPro, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.035).em, color = Palette.Cream, textAlign = TextAlign.Center)
            Text(
                listOfNotNull(topic?.name, difficulty, "$count soal").joinToString(" · "),
                fontFamily = BeVietnamPro,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = faint,
            )
        }
    }
}

private class Piece(val x: Float, val w: Dp, val h: Dp, val round: Boolean, val color: Color, val periodMs: Int, val delayMs: Int)

private val pieces = listOf(
    Piece(0.08f, 9.dp, 14.dp, false, Palette.Yellow, 3200, 200),
    Piece(0.22f, 8.dp, 8.dp, true, Palette.Mint, 2700, 900),
    Piece(0.36f, 7.dp, 13.dp, false, Palette.Pink, 3600, 400),
    Piece(0.51f, 10.dp, 10.dp, false, Palette.Orange, 3000, 1300),
    Piece(0.64f, 8.dp, 14.dp, false, Palette.Sky, 3400, 100),
    Piece(0.77f, 8.dp, 8.dp, true, Palette.Yellow, 2900, 1700),
    Piece(0.90f, 7.dp, 12.dp, false, Palette.Purple, 3300, 700),
)

/** Seven pieces falling on loop inside the score card; hidden under reduced motion. */
@Composable
private fun Confetti(modifier: Modifier) {
    val progress = pieces.map { rememberLoop(it.periodMs, it.delayMs) }
    Canvas(modifier.clipToBounds()) {
        pieces.forEachIndexed { i, p ->
            val t = progress[i].value
            if (t <= 0f) return@forEachIndexed
            val alpha = if (t < 0.1f) t / 0.1f else 1f - (t - 0.1f) / 0.9f
            val x = size.width * p.x
            val y = (-30 + 330 * t).dp.toPx()
            rotate(540f * t, Offset(x + p.w.toPx() / 2, y + p.h.toPx() / 2)) {
                drawRoundRect(
                    p.color,
                    Offset(x, y),
                    Size(p.w.toPx(), p.h.toPx()),
                    CornerRadius(if (p.round) p.w.toPx() / 2 else 2.dp.toPx()),
                    alpha = alpha.coerceIn(0f, 1f),
                )
            }
        }
    }
}

@Composable
private fun Legend(text: String, dot: Color, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(8.dp).background(dot, CircleShape))
        Text(text, fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun AnswerBlocks(marks: List<Boolean>, wrong: List<String>) {
    val c = SiTheme.colors
    val description = if (wrong.isEmpty()) "Semua soal benar" else "Soal ${joinIndonesian(wrong)} salah, sisanya benar"
    Column(Modifier.semantics(mergeDescendants = true) { contentDescription = description }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        marks.chunked(10).forEachIndexed { row, chunk ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                chunk.forEachIndexed { j, ok ->
                    val i = row * 10 + j
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val shape = RoundedCornerShape(9.dp)
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(30.dp)
                                .popIn(600 + i * 60, from = 0.5f)
                                .background(if (ok) c.success else c.dangerTint, shape)
                                .then(if (ok) Modifier else Modifier.border(1.5.dp, c.dangerStrong, shape)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (ok) Icon(SiIcons.Check, null, tint = Palette.White, modifier = Modifier.size(13.dp))
                            else Icon(SiIcons.Cross, null, tint = c.dangerStrong, modifier = Modifier.size(12.dp))
                        }
                        Text("${i + 1}", fontFamily = BeVietnamPro, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = c.textMuted)
                    }
                }
                repeat(10 - chunk.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Group(modifier: Modifier, padding: Dp, content: @Composable ColumnScope.() -> Unit) {
    val c = SiTheme.colors
    val shape = RoundedCornerShape(24.dp)
    Column(modifier.fillMaxWidth().background(c.surface, shape).border(1.dp, c.line, shape).padding(padding), content = content)
}

@Composable
private fun RewardRow(tile: @Composable () -> Unit, title: String, body: String) {
    val c = SiTheme.colors
    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        tile()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, fontFamily = BeVietnamPro, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.text)
            Text(body, fontFamily = BeVietnamPro, fontSize = 13.sp, color = c.textMuted)
        }
    }
}

@Composable
private fun Tile(background: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.size(40.dp).background(background, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun XpRow(reward: Reward, progress: Progress?) {
    val c = SiTheme.colors
    val reduced = rememberReducedMotion()
    val xp = remember { Animatable(if (reduced) reward.xpAwarded.toFloat() else 0f) }
    LaunchedEffect(Unit) {
        // Canvas counts up 4 XP every 30 ms.
        if (!reduced) xp.animateTo(reward.xpAwarded.toFloat(), tween((reward.xpAwarded * 30 / 4).coerceIn(400, 1500), easing = LinearEasing))
    }
    val bar = remember { Animatable(0f) }
    LaunchedEffect(progress) {
        val p = progress ?: return@LaunchedEffect
        val now = if (p.levelXpNeeded == 0) 0f else p.levelXp.toFloat() / p.levelXpNeeded
        val before = if (reward.leveledUp) {
            val prevNeeded = 50 * (p.level - 1)
            if (prevNeeded <= 0) 0f else (prevNeeded - (reward.xpAwarded - p.levelXp)).coerceAtLeast(0).toFloat() / prevNeeded
        } else {
            (p.levelXp - reward.xpAwarded).coerceAtLeast(0).toFloat() / p.levelXpNeeded.coerceAtLeast(1)
        }
        if (reduced) { bar.snapTo(now); return@LaunchedEffect }
        bar.snapTo(before)
        delay(800)
        if (reward.leveledUp) {
            bar.animateTo(1f, tween(990, easing = FastOutSlowInEasing))
            bar.snapTo(0f)
        }
        bar.animateTo(now, tween(if (reward.leveledUp) 810 else 1000, easing = FastOutSlowInEasing))
    }
    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(Palette.YellowTint) { Icon(SiIcons.Bolt, null, tint = Palette.Yellow, modifier = Modifier.size(20.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "+${xp.value.toInt()} XP",
                    fontFamily = BeVietnamPro,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    color = c.text,
                    modifier = Modifier.weight(1f).semantics { contentDescription = "Dapat ${reward.xpAwarded} XP" },
                )
                if (reward.leveledUp) {
                    Text(
                        "Naik ke Level ${reward.level}",
                        fontFamily = BeVietnamPro,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Palette.Ink,
                        modifier = Modifier.popIn(1900, from = 0.5f).background(Palette.PurpleTint, CircleShape).padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(8.dp).background(c.track, CircleShape)) {
                Box(Modifier.fillMaxWidth(bar.value).height(8.dp).background(Palette.Purple, CircleShape))
            }
        }
    }
}

@Composable
private fun StreakRow(reward: Reward) {
    val flicker by rememberWave(1400)
    RewardRow(
        tile = {
            Tile(Palette.OrangeTint) {
                Icon(SiIcons.Flame, null, tint = Palette.Orange, modifier = Modifier.size(20.dp).graphicsLayer { val s = 1f + 0.15f * flicker; scaleX = s; scaleY = s })
            }
        },
        title = "Streak ${reward.streakCurrent} hari",
        body = if (reward.streakRepaired) "Streakmu berhasil dipulihkan." else "Streak hari ini sudah aman.",
    )
}

@Composable
private fun WobbleEmoji(emoji: String) {
    val w by rememberWave(2600, delayMs = 1500)
    Tile(SiTheme.colors.successTint, Modifier.graphicsLayer { rotationZ = -6f + 12f * w }) { Text(emoji, fontSize = 20.sp) }
}

/** Full-screen "streak bertambah" moment (Streak canvas) shown after "Lanjut" when today extended the streak. */
@Composable
fun StreakCelebration(streak: Int, progress: Progress?, onContinue: () -> Unit) {
    val c = SiTheme.colors
    Box(Modifier.fillMaxSize().background(c.background)) {
        val glow by rememberWave(3000)
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .offset(y = 16.dp)
                .size(380.dp)
                .graphicsLayer { val s = 1f + 0.1f * glow; scaleX = s; scaleY = s; alpha = 0.55f + 0.3f * glow }
                .background(Brush.radialGradient(0f to Palette.OrangeTint, 0.7f to Palette.OrangeTint.copy(alpha = 0f))),
        )
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                FlameHero()
                Spacer(Modifier.height(4.dp))
                RollingNumber(streak)
                Text(
                    "hari streak!",
                    style = MaterialTheme.typography.displaySmall,
                    color = c.text,
                    modifier = Modifier.riseIn(1200),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Kamu belajar $streak hari berturut-turut. ${milestoneCopy(streak, progress)}",
                    fontFamily = BeVietnamPro,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = c.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.riseIn(1300),
                )
                if (progress != null) {
                    Spacer(Modifier.height(26.dp))
                    Group(Modifier.riseIn(1400), padding = 16.dp) {
                        WeekStreakStrip(weekDays(progress), dot = 34.dp, checkMarks = true, popDelayMs = 1500)
                        Spacer(Modifier.height(14.dp))
                        HorizontalDivider(color = c.line)
                        Spacer(Modifier.height(12.dp))
                        FreezeRow(streak, progress.streakFreezes)
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            StreakButton(onContinue, Modifier.riseIn(1600))
        }
    }
}

private fun milestoneCopy(streak: Int, progress: Progress?): String {
    val next = listOf(3, 7, 30).firstOrNull { it > streak } ?: return "Pertahankan terus!"
    val title = progress?.badges?.firstOrNull { it.id == "streak_$next" }?.title ?: return "Pertahankan terus!"
    val left = next - streak
    return if (left == 1) "Satu hari lagi untuk lencana $title." else "$left hari lagi untuk lencana $title."
}

@Composable
private fun FreezeRow(streak: Int, freezes: Int) {
    val c = SiTheme.colors
    val nextFreezeDay = (streak / 7 + 1) * 7
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(34.dp).background(c.freezeTint, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
            Icon(SiIcons.Shield, null, tint = c.freeze, modifier = Modifier.size(18.dp))
        }
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = c.text, fontWeight = FontWeight.Bold)) {
                    append(if (freezes == 0) "Belum ada pelindung streak." else "$freezes pelindung streak tersisa.")
                }
                append(
                    when {
                        freezes >= 2 -> " Jumlahnya sudah maksimal."
                        freezes == 0 -> " Kamu dapat satu di hari ke-$nextFreezeDay."
                        else -> " Kamu dapat satu lagi di hari ke-$nextFreezeDay."
                    },
                )
            },
            fontFamily = BeVietnamPro,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = c.text.copy(alpha = 0.85f),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun FlameHero() {
    val reduced = rememberReducedMotion()
    val enter = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced) {
            delay(100)
            enter.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow))
        }
    }
    val sway by rememberWave(2400, delayMs = 1000)
    val density = LocalDensity.current
    Box(Modifier.size(width = 170.dp, height = 190.dp), contentAlignment = Alignment.BottomCenter) {
        Sparks()
        Image(
            SiIcons.BigFlame,
            contentDescription = "Api streak",
            modifier = Modifier
                .size(width = 150.dp, height = 180.dp)
                .graphicsLayer {
                    val e = enter.value
                    alpha = e.coerceIn(0f, 1f)
                    translationY = with(density) { 40.dp.toPx() } * (1f - e)
                    val s = (0.3f + 0.7f * e) * (1f + 0.04f * sway)
                    scaleX = s
                    scaleY = s
                    rotationZ = -3f + 6f * sway
                    transformOrigin = TransformOrigin(0.5f, 1f)
                },
        )
    }
}

@Composable
private fun Sparks() {
    val specs = listOf(
        Triple(Offset(30f, 40f), 8.dp to Palette.Yellow, 2200 to 900),
        Triple(Offset(70f, 60f), 6.dp to Palette.Orange, 2600 to 1300),
        Triple(Offset(126f, 50f), 7.dp to Palette.Yellow, 2400 to 1700),
        Triple(Offset(96f, 30f), 5.dp to Palette.Orange, 2000 to 2100),
    )
    val loops = specs.map { (_, _, timing) -> rememberLoop(timing.first, timing.second) }
    Canvas(Modifier.size(width = 170.dp, height = 190.dp)) {
        specs.forEachIndexed { i, (pos, look, _) ->
            val t = loops[i].value
            if (t <= 0f) return@forEachIndexed
            val alpha = if (t < 0.2f) t / 0.2f else 1f - (t - 0.2f) / 0.8f
            val r = look.first.toPx() / 2 * (0.6f + 0.4f * t)
            val center = Offset(pos.x.dp.toPx() + r, size.height - pos.y.dp.toPx() - r - 150.dp.toPx() * t)
            drawCircle(look.second, r, center, alpha = alpha.coerceIn(0f, 1f))
        }
    }
}

@Composable
private fun RollingNumber(value: Int) {
    val c = SiTheme.colors
    val reduced = rememberReducedMotion()
    val roll = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced) {
            delay(1000)
            roll.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    val rowPx = with(LocalDensity.current) { 110.dp.toPx() }
    Box(Modifier.height(110.dp).clipToBounds().semantics { contentDescription = "$value hari" }) {
        Column(Modifier.graphicsLayer { translationY = -rowPx * roll.value }, horizontalAlignment = Alignment.CenterHorizontally) {
            listOf((value - 1).coerceAtLeast(0) to c.track, value to Palette.Orange).forEach { (n, color) ->
                Text(
                    "$n",
                    fontFamily = BeVietnamPro,
                    fontSize = 104.sp,
                    lineHeight = 110.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.05).em,
                    color = color,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.height(110.dp),
                )
            }
        }
    }
}

/** Orange 3D button with a hard bottom edge, as on the streak canvas. */
@Composable
private fun StreakButton(onClick: () -> Unit, modifier: Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(60.dp)
            .pressable(onClick, haptic = true),
    ) {
        Box(Modifier.fillMaxWidth().height(56.dp).offset(y = 4.dp).background(Palette.OrangeDeep, CircleShape))
        Box(Modifier.fillMaxWidth().height(56.dp).background(Palette.Orange, CircleShape), contentAlignment = Alignment.Center) {
            Text("Lanjut", fontFamily = BeVietnamPro, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Palette.White)
        }
    }
}
