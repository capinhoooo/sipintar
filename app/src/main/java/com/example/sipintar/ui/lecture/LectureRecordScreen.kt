package com.example.sipintar.ui.lecture

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipintar.data.Repository
import com.example.sipintar.data.model.Topic
import com.example.sipintar.ui.components.LedgeButton
import com.example.sipintar.ui.components.OutlineButton
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.popIn
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.components.rememberLoop
import com.example.sipintar.ui.components.rememberWave
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.text.style.TextOverflow

private const val MAX_AUDIO_BYTES = 25L * 1024 * 1024

class LectureViewModel(private val repo: Repository, private val topicId: String) : ViewModel() {
    var topic by mutableStateOf<Topic?>(null)
        private set
    var uploading by mutableStateOf(false)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    /** 0 upload, 1 transcribe, 2 summarize. */
    var step by mutableIntStateOf(0)
        private set
    var uploadError by mutableStateOf<String?>(null)
        private set
    var starting by mutableStateOf(false)
    private var job: Job? = null

    init {
        viewModelScope.launch { repo.topics().onSuccess { list -> topic = list.firstOrNull { it.id == topicId } } }
    }

    fun upload(onDone: (lectureId: String) -> Unit) {
        val s = LectureRecorder.state.value
        val file = s.file ?: return
        if (job?.isActive == true) return
        uploadError = null
        if (!file.exists()) {
            uploadError = "Rekaman tidak ditemukan. Coba rekam lagi."
            return
        }
        if (file.length() > MAX_AUDIO_BYTES) {
            uploadError = "Rekaman lebih dari 25 MB dan tidak bisa dikirim."
            return
        }
        uploading = true
        progress = 0f
        step = 0
        job = viewModelScope.launch {
            // Whisper and the summary run in one request, so later steps follow a rough time estimate.
            val pacer = launch {
                while (progress < 1f) delay(200)
                step = 1
                delay((s.durationSec * 40L).coerceIn(4_000, 60_000))
                step = 2
            }
            repo.uploadLecture(file, s.topicId ?: topicId, s.marks, s.durationSec) { progress = it }
                .onSuccess {
                    pacer.cancel()
                    onDone(it.id)
                    LectureRecorder.discard()
                }
                .onFailure {
                    pacer.cancel()
                    uploadError = it.message
                }
            uploading = false
        }
    }
}

private enum class Screen { Recorder, Processing }

@Composable
fun LectureRecordScreen(repo: Repository, topicId: String, nav: Navigator) {
    val vm = viewModel(key = "lecture-$topicId") { LectureViewModel(repo, topicId) }
    val context = LocalContext.current
    val rec by LectureRecorder.state.collectAsState()
    LaunchedEffect(Unit) { LectureRecorder.cleanStale(context) }

    var micDenied by remember { mutableStateOf(false) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val mic = result[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        micDenied = !mic
        // Notifications are optional; recording works without the visible notification.
        if (mic) {
            vm.starting = true
            RecorderService.start(context, topicId)
        }
    }
    val start = {
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissions.launch(wanted.toTypedArray())
    }
    LaunchedEffect(rec.status) { if (rec.status != LectureRecorder.Status.Idle) vm.starting = false }
    LaunchedEffect(rec.status) {
        if (rec.status == LectureRecorder.Status.Finished && !vm.uploading && vm.uploadError == null) vm.upload(nav::lectureResult)
    }

    var confirmDiscard by remember { mutableStateOf(false) }
    val active = rec.status != LectureRecorder.Status.Idle && rec.status != LectureRecorder.Status.Failed
    BackHandler(enabled = active) { confirmDiscard = true }

    val screen = if (rec.status == LectureRecorder.Status.Finished) Screen.Processing else Screen.Recorder
    AnimatedContent(screen, transitionSpec = { fadeIn(tween(300)).togetherWith(fadeOut(tween(200))) }, label = "lecture") { s ->
        when (s) {
            Screen.Recorder -> Recorder(
                rec,
                vm.topic,
                micDenied = micDenied,
                starting = vm.starting,
                onBack = { if (active) confirmDiscard = true else nav.back() },
                onStart = start,
                onSettings = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                },
            )
            Screen.Processing -> Processing(
                rec,
                vm,
                onRetry = { vm.upload(nav::lectureResult) },
                onDiscard = { confirmDiscard = true },
            )
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Buang rekaman ini?") },
            text = { Text("Rekaman kuliah yang belum diolah akan dihapus dari ponselmu.") },
            confirmButton = {
                TextButton({
                    confirmDiscard = false
                    LectureRecorder.discard()
                    nav.back()
                }) { Text("Buang", color = SiTheme.colors.danger) }
            },
            dismissButton = { TextButton({ confirmDiscard = false }) { Text("Lanjutkan", color = SiTheme.colors.text) } },
            containerColor = SiTheme.colors.surface,
        )
    }
}

private val Faint = Palette.Cream.copy(alpha = 0.6f)
private val GlassFill = Palette.Cream.copy(alpha = 0.12f)

private fun clock(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

@Composable
private fun Recorder(
    rec: LectureRecorder.State,
    topic: Topic?,
    micDenied: Boolean,
    starting: Boolean,
    onBack: () -> Unit,
    onStart: () -> Unit,
    onSettings: () -> Unit,
) {
    val recording = rec.status == LectureRecorder.Status.Recording
    val paused = rec.status == LectureRecorder.Status.Paused
    val live = recording || paused
    val drift by rememberWave(12000)
    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.Ink)
            .drawBehind {
                val c = Offset(size.width + 30.dp.toPx() - 30.dp.toPx() * drift, -10.dp.toPx() + 24.dp.toPx() * drift)
                val r = 190.dp.toPx() * (1f + 0.15f * drift)
                drawCircle(Brush.radialGradient(listOf(Palette.Purple.copy(alpha = 0.45f), Palette.Purple.copy(alpha = 0f)), c, r), r, c)
            },
    ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(Modifier.riseIn(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(Palette.Cream.copy(alpha = 0.1f)).pressable(onBack), contentAlignment = Alignment.Center) {
                    Icon(SiIcons.Back, "Kembali", tint = Palette.Cream, modifier = Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        topic?.name.orEmpty(),
                        fontFamily = BeVietnamPro,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Palette.Cream,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "Rekam kuliah · 🇮🇩 Bahasa Indonesia",
                        fontFamily = BeVietnamPro,
                        fontSize = 13.sp,
                        color = Palette.Cream.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Column(Modifier.fillMaxWidth().padding(top = 18.dp).riseIn(60), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val blink by rememberWave(1200)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier
                            .size(9.dp)
                            .graphicsLayer { alpha = if (recording) 1f - 0.75f * blink else 1f }
                            .background(if (recording) Palette.Orange else Faint, CircleShape),
                    )
                    Text(
                        when {
                            recording -> "MEREKAM"
                            paused -> "DIJEDA"
                            else -> "SIAP MEREKAM"
                        },
                        fontFamily = BeVietnamPro,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.08.em,
                        color = if (recording) Color(0xFFFFB8A3) else Faint,
                    )
                }
                Text(
                    clock(rec.elapsedMs),
                    fontFamily = BeVietnamPro,
                    fontSize = 64.sp,
                    lineHeight = 68.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.04).em,
                    color = Palette.Cream,
                    modifier = Modifier.semantics { contentDescription = "Durasi ${rec.elapsedMs / 60000} menit ${(rec.elapsedMs / 1000) % 60} detik" },
                )
            }

            Waveform(rec.levels, active = recording, Modifier.fillMaxWidth().height(90.dp))

            Column(
                Modifier
                    .fillMaxWidth()
                    .riseIn(140)
                    .background(Palette.Cream.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
                    .border(1.dp, Palette.Cream.copy(alpha = 0.12f), RoundedCornerShape(24.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    micDenied -> {
                        Text("IZIN MIKROFON", fontFamily = BeVietnamPro, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.08.em, color = Faint)
                        Text(
                            "Si Pintar butuh mikrofon untuk merekam kuliah. Rekaman hanya dipakai untuk membuat ringkasan, lalu dihapus.",
                            fontFamily = BeVietnamPro, fontSize = 15.sp, lineHeight = 23.sp, color = Palette.Cream,
                        )
                        Text(
                            "Buka pengaturan",
                            fontFamily = BeVietnamPro,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Palette.Yellow,
                            modifier = Modifier.clip(CircleShape).pressable(onSettings).padding(vertical = 6.dp),
                        )
                    }
                    rec.error != null -> {
                        Text("REKAMAN GAGAL", fontFamily = BeVietnamPro, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.08.em, color = Color(0xFFFFB8A3))
                        Text(rec.error, fontFamily = BeVietnamPro, fontSize = 15.sp, lineHeight = 23.sp, color = Palette.Cream, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    else -> {
                        Text("TRANSKRIP", fontFamily = BeVietnamPro, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.08.em, color = Faint)
                        Text("Transkrip muncul setelah selesai merekam", fontFamily = BeVietnamPro, fontSize = 15.sp, lineHeight = 23.sp, color = Palette.Cream)
                        Text("Maksimal 90 menit per rekaman. Rekaman berhenti otomatis di menit ke-90.", fontFamily = BeVietnamPro, fontSize = 13.sp, lineHeight = 19.sp, color = Palette.Cream.copy(alpha = 0.45f))
                    }
                }
            }

            if (rec.marks.isNotEmpty()) {
                Text(
                    "🔖 ${rec.marks.size} bagian ditandai",
                    fontFamily = BeVietnamPro,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Palette.Ink,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .popIn()
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .background(Palette.Yellow, CircleShape)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }

            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SideButton(
                    if (paused) SiIcons.Play else SiIcons.Pause,
                    if (paused) "Lanjutkan merekam" else "Jeda",
                    Palette.Cream,
                    enabled = live,
                ) { if (paused) LectureRecorder.resume() else LectureRecorder.pause() }
                MainButton(live = live, recording = recording, starting = starting, onStart = onStart, onStop = { LectureRecorder.finish() })
                SideButton(SiIcons.Bookmark, "Tandai bagian penting", Palette.Yellow, enabled = live, onClick = LectureRecorder::mark)
            }
            Text(
                "Tap 🔖 saat dosen bilang \"ini keluar di ujian\"",
                fontFamily = BeVietnamPro,
                fontSize = 12.sp,
                color = Faint,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun Waveform(levels: List<Float>, active: Boolean, modifier: Modifier) {
    val bars = 30
    val padded = List((bars - levels.size).coerceAtLeast(0)) { 0.08f } + levels.takeLast(bars)
    Canvas(modifier.semantics { }) {
        val w = 5.dp.toPx()
        val gap = 4.dp.toPx()
        val total = bars * w + (bars - 1) * gap
        val x0 = (size.width - total) / 2
        val maxH = size.height
        padded.forEachIndexed { i, level ->
            val h = (maxH * if (active) level else level * 0.6f).coerceAtLeast(6.dp.toPx())
            val x = x0 + i * (w + gap) + w / 2
            drawLine(
                if (i % 5 == 2) Palette.Yellow else Palette.Purple,
                Offset(x, (maxH - h) / 2 + w / 2),
                Offset(x, (maxH + h) / 2 - w / 2),
                strokeWidth = w,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun SideButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(60.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.35f }
            .clip(CircleShape)
            .background(GlassFill)
            .pressable(onClick, enabled = enabled, haptic = true),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = tint, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun MainButton(live: Boolean, recording: Boolean, starting: Boolean, onStart: () -> Unit, onStop: () -> Unit) {
    val ring by rememberLoop(1800)
    val corner by animateDpAsState(if (live) 8.dp else 14.dp, label = "corner")
    Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
        if (recording) {
            Box(
                Modifier
                    .size(88.dp)
                    .graphicsLayer {
                        val s = 1f + 0.7f * ring
                        scaleX = s
                        scaleY = s
                        alpha = 0.5f * (1f - ring)
                    }
                    .background(Palette.Orange, CircleShape),
            )
        }
        Box(
            Modifier
                .size(88.dp)
                .semantics { contentDescription = if (live) "Selesai merekam" else "Mulai merekam" }
                .clip(CircleShape)
                .background(Palette.Orange)
                .border(4.dp, Palette.Cream, CircleShape)
                .pressable(if (live) onStop else onStart, enabled = !starting, haptic = true),
            contentAlignment = Alignment.Center,
        ) {
            if (starting) {
                androidx.compose.material3.CircularProgressIndicator(color = Palette.Cream, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
            } else {
                Box(Modifier.size(28.dp).background(Palette.Cream, RoundedCornerShape(if (live) corner else 50.dp)))
            }
        }
    }
}

@Composable
private fun Processing(rec: LectureRecorder.State, vm: LectureViewModel, onRetry: () -> Unit, onDiscard: () -> Unit) {
    val c = SiTheme.colors
    val spin by rememberLoop(1200)
    val minutes = (rec.elapsedMs / 60000).coerceAtLeast(1)
    Column(
        Modifier.fillMaxSize().background(c.background).statusBarsPadding().navigationBarsPadding().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(76.dp).popIn().background(Palette.Ink, RoundedCornerShape(26.dp)), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(34.dp).graphicsLayer { rotationZ = if (vm.uploadError == null) 360f * spin else 0f }) {
                val w = 2.4f / 24f * size.width
                drawArc(Palette.Purple, 0f, 270f, false, Offset(w / 2 + size.width * 0.125f, w / 2 + size.height * 0.125f), androidx.compose.ui.geometry.Size(size.width * 0.75f - w, size.height * 0.75f - w), style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        Text(
            if (vm.uploadError != null) "Kuliah belum terkirim" else "Mengolah kuliah $minutes menit",
            fontFamily = BeVietnamPro,
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.03).em,
            color = c.text,
            textAlign = TextAlign.Center,
        )
        if (rec.autoStopped) {
            Text("Rekaman berhenti otomatis di menit ke-90.", fontFamily = BeVietnamPro, fontSize = 14.sp, color = c.textMuted, textAlign = TextAlign.Center)
        }
        val error = vm.uploadError
        if (error != null) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    error,
                    fontFamily = BeVietnamPro,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = c.dangerText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .background(c.dangerTint, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                )
                Text("Rekamanmu masih tersimpan di ponsel, jadi bisa dikirim lagi.", fontFamily = BeVietnamPro, fontSize = 13.sp, color = c.textMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                LedgeButton("Coba kirim lagi", onRetry, background = Palette.Ink, content = Palette.Cream, ledge = Color(0xFF170A20), icon = SiIcons.Retry)
                OutlineButton("Buang rekaman", onDiscard, content = c.dangerText)
            }
        } else {
            val labels = listOf(
                if (vm.step == 0 && vm.progress > 0f) "Mengunggah rekaman ${(vm.progress * 100).toInt()}%" else "Mengunggah rekaman",
                "Mengubah suara jadi teks",
                "Merangkum poin penting",
            )
            Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                labels.forEachIndexed { i, label -> StepRow(label, done = vm.step > i, active = vm.step == i) }
            }
            Text("Rekaman suara dihapus setelah diubah jadi teks.", fontFamily = BeVietnamPro, fontSize = 12.sp, color = c.textMuted, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun StepRow(label: String, done: Boolean, active: Boolean) {
    val c = SiTheme.colors
    val bg by animateColorAsState(if (done) Palette.GreenTint else if (active) c.surface else Color.Transparent, tween(350), label = "stepBg")
    val spin by rememberLoop(800)
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (done || active) 1f else 0.45f }
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .then(if (active) Modifier.border(1.dp, c.line, RoundedCornerShape(18.dp)) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
            when {
                done -> Box(Modifier.size(26.dp).background(Palette.Green, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(SiIcons.Check, null, tint = Palette.White, modifier = Modifier.size(14.dp))
                }
                active -> Canvas(Modifier.size(26.dp).graphicsLayer { rotationZ = 360f * spin }) {
                    val w = 3.dp.toPx()
                    drawArc(Palette.Purple, 0f, 270f, false, Offset(w / 2, w / 2), androidx.compose.ui.geometry.Size(size.width - w, size.height - w), style = Stroke(w))
                }
                else -> Box(Modifier.size(26.dp).border(2.dp, c.line, CircleShape))
            }
        }
        Text(label, fontFamily = BeVietnamPro, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (done) Palette.Ink else c.text)
    }
}
