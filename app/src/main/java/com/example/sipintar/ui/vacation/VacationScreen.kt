package com.example.sipintar.ui.vacation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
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
import com.example.sipintar.data.model.Progress
import com.example.sipintar.data.model.User
import com.example.sipintar.ui.components.BackHeader
import com.example.sipintar.ui.components.ErrorState
import com.example.sipintar.ui.components.FlamePaths
import com.example.sipintar.ui.components.Load
import com.example.sipintar.ui.components.LoadingList
import com.example.sipintar.ui.components.OutlineButton
import com.example.sipintar.ui.components.flamePath
import com.example.sipintar.ui.components.popIn
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.components.rememberLoop
import com.example.sipintar.ui.components.rememberWave
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val indonesian: Locale = Locale.forLanguageTag("id-ID")
private val longDate = DateTimeFormatter.ofPattern("EEEE, d MMMM", indonesian)
private val shortDate = DateTimeFormatter.ofPattern("d MMM", indonesian)
private val monthName = DateTimeFormatter.ofPattern("MMMM", indonesian)
private val OPTIONS = listOf(3 to "Long weekend", 7 to "Seminggu", 14 to "Libur semester")
private val SleepyBlue = Color(0xFF9DBBEB)

/** Today in the student's own timezone, which the server uses for vacation days. */
fun userToday(user: User): LocalDate =
    LocalDate.now(runCatching { ZoneId.of(user.timezone) }.getOrDefault(ZoneId.systemDefault()))

/** Last vacation day when Mode Libur is running, else null. */
fun activeVacationEnd(user: User): LocalDate? =
    user.vacationEnd?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.takeIf { it >= userToday(user) }

/** "5 Des" style label for the profile row. */
fun vacationEndLabel(end: LocalDate): String = shortDate.format(end)

private fun longLabel(d: LocalDate) = longDate.format(d).replaceFirstChar { it.uppercase() }

class VacationViewModel(private val repo: Repository) : ViewModel() {
    var state by mutableStateOf<Load<Pair<User, Progress>>>(Load.Loading)
        private set
    var saving by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init { load() }

    fun load() {
        state = Load.Loading
        viewModelScope.launch {
            val user = async { repo.me() }
            val progress = async { repo.progress() }
            state = runCatching { user.await().getOrThrow() to progress.await().getOrThrow() }
                .fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "") })
        }
    }

    fun start(days: Int) = save { repo.startVacation(days) }

    fun end() = save { repo.endVacation() }

    private fun save(block: suspend () -> Result<User>) {
        val ready = state as? Load.Ready ?: return
        if (saving) return
        saving = true
        error = null
        viewModelScope.launch {
            block()
                .onSuccess { state = Load.Ready(it to ready.data.second) }
                .onFailure { error = it.message }
            saving = false
        }
    }
}

@Composable
fun VacationScreen(repo: Repository, nav: Navigator) {
    val vm = viewModel { VacationViewModel(repo) }
    Column(
        Modifier
            .fillMaxSize()
            .background(SiTheme.colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
    ) {
        when (val s = vm.state) {
            Load.Loading -> LoadingList()
            is Load.Failed -> ErrorState(s.message, vm::load, Modifier.fillMaxSize())
            is Load.Ready -> Content(s.data.first, s.data.second, vm, nav)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Content(user: User, progress: Progress, vm: VacationViewModel, nav: Navigator) {
    val c = SiTheme.colors
    val today = userToday(user)
    val end = activeVacationEnd(user)
    val active = end != null
    var days by remember { mutableIntStateOf(7) }
    val back = end?.plusDays(1) ?: today.plusDays(days.toLong())

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BackHeader(
            "Mode Libur",
            if (end != null) "Aktif sampai ${vacationEndLabel(end)}" else "Jeda belajar tanpa kehilangan streak",
            nav::back,
            Modifier.riseIn(),
        )
        SleepScene(active, Modifier.riseIn(60, 550))
        Column(Modifier.riseIn(100, 550), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (active) "Selamat libur, ${user.name}" else "Istirahat tanpa kehilangan streak",
                fontFamily = BeVietnamPro,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.03).em,
                color = c.text,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                if (active) {
                    "Mode Libur aktif. Streak-mu aman, sampai jumpa ${longLabel(back)}."
                } else {
                    "Libur semester, KKN, atau sakit? Kembali belajar hari ${longLabel(back)}."
                },
                fontFamily = BeVietnamPro,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = c.textMuted,
            )
        }
        if (!active) {
            Row(Modifier.riseIn(140, 550).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OPTIONS.forEach { (n, hint) -> DayOption(n, hint, n == days, Modifier.weight(1f)) { days = n } }
            }
        }
        Calendar(today, offUntil = end ?: today.plusDays(days - 1L), Modifier.riseIn(180, 550))
        EffectGrid(progress.streakCurrent, Modifier.riseIn(220, 550))
    }

    Column(Modifier.padding(top = 14.dp).riseIn(280, 550), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        vm.error?.let {
            Text(it, fontFamily = BeVietnamPro, fontSize = 13.sp, color = c.dangerText, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite })
        }
        AnimatedContent(active, transitionSpec = { fadeIn(tween(250)).togetherWith(fadeOut(tween(150))) }, label = "cta") { on ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (on) {
                    OutlineButton("Akhiri lebih awal", vm::end, Modifier.height(56.dp).popIn(), loading = vm.saving)
                    Note("Kami kirim email sehari sebelum liburmu selesai.")
                } else {
                    val left = user.vacationUsesLeft
                    PrimaryButton("Aktifkan Mode Libur", enabled = left > 0, loading = vm.saving) { vm.start(days) }
                    Note(
                        if (left > 0) {
                            "Sisa $left dari 2 kali pemakaian dalam 6 bulan, maksimal 14 hari."
                        } else {
                            "Jatah Mode Libur sudah habis. Bisa dipakai lagi 6 bulan setelah pemakaian pertama."
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, fontFamily = BeVietnamPro, fontSize = 12.sp, lineHeight = 17.sp, color = SiTheme.colors.textMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun PrimaryButton(text: String, enabled: Boolean, loading: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .graphicsLayer {
                alpha = if (enabled) 1f else 0.45f
                shadowElevation = if (enabled) 10.dp.toPx() else 0f
                shape = CircleShape
                clip = true
            }
            .background(Palette.Ink)
            .pressable(onClick, enabled = enabled && !loading, haptic = true),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            androidx.compose.material3.CircularProgressIndicator(color = Palette.Cream, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        } else {
            Text(text, fontFamily = BeVietnamPro, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Cream)
        }
    }
}

@Composable
private fun DayOption(n: Int, hint: String, on: Boolean, modifier: Modifier, onPick: () -> Unit) {
    val c = SiTheme.colors
    val bg by animateColorAsState(if (on) Palette.FreezeTint else c.surface, tween(250), label = "optBg")
    val border by animateColorAsState(if (on) Palette.Ink else c.line, tween(250), label = "optBorder")
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(2.dp, border, RoundedCornerShape(18.dp))
            .selectable(on, role = Role.RadioButton, onClick = onPick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text("$n hari", fontFamily = BeVietnamPro, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.03).em, color = if (on) Palette.Ink else c.text)
        Text(hint, fontFamily = BeVietnamPro, fontSize = 12.sp, color = if (on) Palette.Ink300 else c.textMuted, maxLines = 1)
    }
}

@Composable
private fun Calendar(today: LocalDate, offUntil: LocalDate, modifier: Modifier) {
    val c = SiTheme.colors
    val dates = (0 until 14).map { today.plusDays(it.toLong()) }
    val back = offUntil.plusDays(1)
    val label = "Libur mulai ${longLabel(today)} sampai ${longLabel(offUntil)}, kembali ${longLabel(back)}"
    Column(
        modifier
            .fillMaxWidth()
            .background(c.surface, RoundedCornerShape(22.dp))
            .border(1.dp, c.line, RoundedCornerShape(22.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(monthName.format(today).replaceFirstChar { it.uppercase() }, fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = c.text)
            if (dates.last().month != today.month) {
                Text(monthName.format(dates.last()).replaceFirstChar { it.uppercase() }, fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = c.textMuted)
            }
        }
        Column(Modifier.semantics(mergeDescendants = true) { contentDescription = label }, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            dates.chunked(7).forEach { week ->
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    week.forEach { d ->
                        val off = d <= offUntil
                        val isBack = d == back
                        val bg by animateColorAsState(
                            when {
                                off -> Palette.FreezeTint
                                isBack -> Palette.OrangeTint
                                else -> c.surfaceMuted
                            },
                            tween(350, delayMillis = dates.indexOf(d) * 25),
                            label = "day",
                        )
                        val fg = when {
                            off -> Palette.Freeze
                            isBack -> Palette.Ink
                            else -> c.textMuted
                        }
                        val ring = when {
                            d == today -> Palette.Freeze
                            isBack -> Palette.Orange
                            else -> null
                        }
                        Column(
                            Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(bg)
                                .then(if (ring != null) Modifier.border(2.dp, ring, RoundedCornerShape(12.dp)) else Modifier),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                        ) {
                            Text(
                                d.dayOfWeek.getDisplayName(TextStyle.SHORT, indonesian).take(3),
                                fontFamily = BeVietnamPro,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = fg.copy(alpha = 0.7f),
                            )
                            Text("${d.dayOfMonth}", fontFamily = BeVietnamPro, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = fg)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EffectGrid(streak: Int, modifier: Modifier) {
    val items = listOf(
        "🔥" to if (streak > 0) "Streak $streak hari dibekukan" else "Streak tidak terputus",
        "🏆" to "Peringkat ditandai sedang libur",
        "✉️" to "Email pengingat berhenti",
        "🃏" to "Jadwal ulang digeser",
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (emoji, text) ->
                    Row(
                        Modifier.weight(1f).height(56.dp).background(SiTheme.colors.surfaceMuted, RoundedCornerShape(14.dp)).padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(emoji, fontSize = 16.sp)
                        Text(text, fontFamily = BeVietnamPro, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, color = SiTheme.colors.text)
                    }
                }
            }
        }
    }
}

private val Moon: ImageVector by lazy {
    ImageVector.Builder("moon", 24.dp, 24.dp, 24f, 24f)
        .addPath(PathParser().parsePathString("M20 15A8 8 0 1 1 10 4a6.5 6.5 0 0 0 10 11z").toNodes(), fill = SolidColor(Palette.Yellow))
        .build()
}

/** Sleeping flame under a moon, from the pause canvas; the flame cools to blue while a vacation runs. */
@Composable
private fun SleepScene(active: Boolean, modifier: Modifier) {
    val bob by rememberWave(4000)
    val breathe by rememberWave(3200)
    val tw1 by rememberWave(2000)
    val tw2 by rememberWave(2600, 600)
    val tw3 by rememberWave(2200, 1000)
    val z1 by rememberLoop(2400)
    val z2 by rememberLoop(2400, 1200)
    val flame by animateColorAsState(if (active) SleepyBlue else Palette.Orange, tween(600), label = "flame")
    Box(
        modifier
            .fillMaxWidth()
            .height(140.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(Palette.FreezeTint, Palette.PurpleTint), Offset.Zero, Offset(400f, 900f)))
            .semantics { contentDescription = if (active) "Api streak sedang tidur" else "Api streak siap istirahat" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Moon,
            null,
            tint = Color.Unspecified,
            modifier = Modifier.align(Alignment.TopStart).offset(28.dp, 24.dp).size(40.dp).graphicsLayer { rotationZ = -6f; translationY = -6.dp.toPx() * bob },
        )
        Twinkle(Modifier.align(Alignment.TopEnd).offset((-44).dp, 30.dp), 6, tw1)
        Twinkle(Modifier.align(Alignment.TopEnd).offset((-90).dp, 58.dp), 4, tw2)
        Twinkle(Modifier.align(Alignment.BottomStart).offset(92.dp, (-36).dp), 5, tw3)
        Box(
            Modifier.size(96.dp, 120.dp).graphicsLayer {
                val s = 1f + 0.04f * breathe
                scaleX = s
                scaleY = s
                translationY = -2.dp.toPx() * breathe
            },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                flamePath(FlamePaths.OUTER, flame)
                flamePath(FlamePaths.SLEEPY_EYES, Palette.Ink, strokeWidth = 5f)
                flamePath(FlamePaths.SLEEPY_MOUTH, Palette.Ink, strokeWidth = 4f)
            }
            Zz("z", 18, z1, Modifier.align(Alignment.TopEnd).offset(14.dp, 6.dp))
            Zz("z", 13, z2, Modifier.align(Alignment.TopEnd).offset(24.dp, 0.dp))
        }
    }
}

@Composable
private fun Twinkle(modifier: Modifier, size: Int, t: Float) {
    Box(modifier.size(size.dp).graphicsLayer { alpha = 0.3f + 0.7f * t }.background(Palette.Cream, CircleShape))
}

@Composable
private fun Zz(text: String, size: Int, t: Float, modifier: Modifier) {
    Text(
        text,
        fontFamily = BeVietnamPro,
        fontSize = size.sp,
        fontWeight = FontWeight.ExtraBold,
        color = Palette.Freeze,
        modifier = modifier.graphicsLayer {
            translationX = 18.dp.toPx() * t
            translationY = -40.dp.toPx() * t
            val s = 0.6f + 0.5f * t
            scaleX = s
            scaleY = s
            alpha = if (t < 0.3f) t / 0.3f else 1f - (t - 0.3f) / 0.7f
        },
    )
}
