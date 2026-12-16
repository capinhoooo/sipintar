package com.example.sipintar.ui.notes

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipintar.data.Repository
import com.example.sipintar.data.model.Difficulty
import com.example.sipintar.data.model.QuizSource
import com.example.sipintar.data.model.StudySource
import com.example.sipintar.ui.components.BackHeader
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.popIn
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.components.rememberWave
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.photo.PhotoImage
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.SiTheme
import com.example.sipintar.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

private const val MAX_PDF_BYTES = 10L * 1024 * 1024
private val COUNTS = listOf(5, 10, 15)

internal sealed interface NoteStage {
    data object Empty : NoteStage
    data class Uploading(val name: String, val size: Long) : NoteStage
    data class Ready(val source: StudySource, val size: Long) : NoteStage
}

private class PdfException(message: String) : Exception(message)

class NotesViewModel(private val repo: Repository, private val topicId: String) : ViewModel() {
    internal var stage by mutableStateOf<NoteStage>(NoteStage.Empty)
        private set
    /** Upload share sent so far; 1 means the server is now reading the file. */
    var progress by mutableFloatStateOf(0f)
        private set
    var error by mutableStateOf<String?>(null)
    val picked = mutableStateListOf<String>()
    var pageFrom by mutableIntStateOf(1)
    var pageTo by mutableIntStateOf(1)
    var difficulty by mutableStateOf(Difficulty.Medium)
    var count by mutableIntStateOf(10)
    var creating by mutableStateOf(false)
        private set

    fun upload(context: Context, uri: Uri) {
        if (stage is NoteStage.Uploading) return
        error = null
        viewModelScope.launch {
            val (name, size) = withContext(Dispatchers.IO) { describe(context, uri) }
            if (size != null && size > MAX_PDF_BYTES) {
                error = "File terlalu besar. Maksimal 10 MB."
                return@launch
            }
            progress = 0f
            stage = NoteStage.Uploading(name, size ?: 0L)
            val bytes = try {
                withContext(Dispatchers.IO) { readPdf(context, uri) }
            } catch (e: PdfException) {
                error = e.message
                stage = NoteStage.Empty
                return@launch
            } catch (e: IOException) {
                error = "File tidak bisa dibuka. Coba pilih lagi."
                stage = NoteStage.Empty
                return@launch
            }
            stage = NoteStage.Uploading(name, bytes.size.toLong())
            repo.uploadPdf(bytes, name, topicId) { progress = it }
                .onSuccess { src ->
                    picked.clear()
                    picked.addAll(src.concepts)
                    pageFrom = 1
                    pageTo = src.pages.coerceAtLeast(1)
                    stage = NoteStage.Ready(src, bytes.size.toLong())
                }
                .onFailure {
                    error = it.message
                    stage = NoteStage.Empty
                }
        }
    }

    fun remove() {
        stage = NoteStage.Empty
        error = null
    }

    fun toggle(concept: String) {
        if (!picked.remove(concept)) picked.add(concept)
    }

    fun create(open: (quizId: String) -> Unit) {
        val ready = stage as? NoteStage.Ready ?: return
        if (creating) return
        creating = true
        error = null
        // Every concept picked means no focus; the server then samples all pages.
        val concepts = picked.toList().takeIf { it.isNotEmpty() && it.size < ready.source.concepts.size }
        viewModelScope.launch {
            repo.createQuiz(topicId, difficulty, count, null, QuizSource.Pdf(ready.source.id, pageFrom, pageTo, concepts))
                .onSuccess {
                    repo.stashQuiz(it)
                    open(it.id)
                }
                .onFailure { error = it.message }
            creating = false
        }
    }

    private fun describe(context: Context, uri: Uri): Pair<String, Long?> {
        var name = "catatan.pdf"
        var size: Long? = null
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 && !c.isNull(it) }?.let { name = c.getString(it) }
                c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
            }
        }
        return name to size
    }

    /** Reads at most 10 MB plus one byte so an unknown-size file cannot exhaust memory. */
    private fun readPdf(context: Context, uri: Uri): ByteArray {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                total += n
                if (total > MAX_PDF_BYTES) throw PdfException("File terlalu besar. Maksimal 10 MB.")
                buffer.write(chunk, 0, n)
            }
            buffer.toByteArray()
        } ?: throw IOException()
        val magic = "%PDF-".toByteArray()
        if (bytes.size < magic.size || !bytes.copyOfRange(0, magic.size).contentEquals(magic)) {
            throw PdfException("Itu bukan file PDF. Pilih file PDF, ya.")
        }
        return bytes
    }
}

@Composable
fun NotesScreen(repo: Repository, topicId: String, nav: Navigator) {
    val vm = viewModel(key = "notes-$topicId") { NotesViewModel(repo, topicId) }
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.upload(context, uri)
    }
    val pick = { picker.launch(arrayOf("application/pdf")) }
    val ready = vm.stage as? NoteStage.Ready

    Column(
        Modifier
            .fillMaxSize()
            .background(SiTheme.colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        BackHeader("Kuis dari catatan", "Unggah materi kuliah, jadikan latihan", nav::back, Modifier.riseIn())
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            AnimatedContent(
                vm.stage,
                contentKey = { it::class },
                transitionSpec = { fadeIn(tween(260)).togetherWith(fadeOut(tween(160))) },
                label = "notes",
            ) { s ->
                when (s) {
                    NoteStage.Empty -> PickBox(pick)
                    is NoteStage.Uploading -> UploadingCard(s, vm.progress)
                    is NoteStage.Ready -> ReadyContent(s, vm)
                }
            }
            vm.error?.let {
                Text(
                    it,
                    fontFamily = BeVietnamPro,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = SiTheme.colors.dangerText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .background(SiTheme.colors.dangerTint, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(SiIcons.Lock, null, tint = SiTheme.colors.textMuted, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("File hanya dibaca untuk membuat kuis, lalu dihapus.", fontFamily = BeVietnamPro, fontSize = 12.sp, color = SiTheme.colors.textMuted)
            }
            CreateButton(enabled = ready != null && !vm.creating, loading = vm.creating) {
                vm.create { quizId -> nav.playQuiz(topicId, quizId) }
            }
        }
    }
}

@Composable
private fun PickBox(onPick: () -> Unit) {
    val bob by rememberWave(2400)
    val dash = Color(0xFFD9CDE2)
    Column(
        Modifier
            .fillMaxWidth()
            .height(220.dp)
            .riseIn(60)
            .pressable(onPick)
            .clip(RoundedCornerShape(28.dp))
            .background(Palette.Warm)
            .drawBehind {
                val w = 2.dp.toPx()
                drawRoundRect(
                    dash,
                    topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
                    cornerRadius = CornerRadius(28.dp.toPx()),
                    style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))),
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Box(
            Modifier.size(68.dp).graphicsLayer { translationY = -6.dp.toPx() * bob }.background(Palette.PurpleTint, RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(SiIcons.FileUp, null, tint = Palette.Ink, modifier = Modifier.size(32.dp)) }
        Text("Pilih file PDF", fontFamily = BeVietnamPro, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
        Text("Slide atau catatan kuliah, maks. 10 MB", fontFamily = BeVietnamPro, fontSize = 13.sp, color = Palette.Ink300)
    }
}

@Composable
private fun PdfTile() {
    Box(
        Modifier.size(46.dp, 54.dp).background(Palette.DangerTint, RoundedCornerShape(10.dp)).padding(bottom = 8.dp),
        contentAlignment = Alignment.BottomCenter,
    ) { Text("PDF", fontFamily = BeVietnamPro, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Palette.DangerDeep) }
}

@Composable
private fun UploadingCard(s: NoteStage.Uploading, progress: Float) {
    val c = SiTheme.colors
    val sent = progress >= 1f
    val pulse by rememberWave(1200)
    val shown by animateFloatAsState(progress, tween(300), label = "upload")
    Column(
        Modifier
            .fillMaxWidth()
            .riseIn(durationMs = 400)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .background(c.surface, RoundedCornerShape(22.dp))
            .border(1.dp, c.line, RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PdfTile()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(s.name, fontFamily = BeVietnamPro, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (sent) "Membaca isi materi..." else "Mengunggah ${(progress * 100).toInt()}%",
                    fontFamily = BeVietnamPro,
                    fontSize = 13.sp,
                    color = c.textMuted,
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(c.track)) {
            Box(
                Modifier
                    .fillMaxWidth(shown.coerceIn(0.02f, 1f))
                    .fillMaxHeight()
                    .graphicsLayer { alpha = if (sent) 0.55f + 0.45f * pulse else 1f }
                    .background(Palette.Purple, CircleShape),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadyContent(s: NoteStage.Ready, vm: NotesViewModel) {
    val c = SiTheme.colors
    var editPages by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .popIn(from = 0.6f)
                .background(c.surface, RoundedCornerShape(22.dp))
                .border(1.dp, c.line, RoundedCornerShape(22.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PdfTile()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(s.source.filename, fontFamily = BeVietnamPro, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${s.source.pages} halaman · ${PhotoImage.sizeLabel(s.size)}", fontFamily = BeVietnamPro, fontSize = 13.sp, color = c.textMuted)
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(c.track).pressable(vm::remove),
                contentAlignment = Alignment.Center,
            ) { Icon(SiIcons.Cross, "Hapus file", tint = c.text, modifier = Modifier.size(14.dp)) }
        }

        if (s.source.concepts.isNotEmpty()) {
            Column(Modifier.riseIn(100, 450), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Materi yang terdeteksi", fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.textMuted)
                    Text("${vm.picked.size} dipilih", fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.text)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    s.source.concepts.forEach { concept -> ConceptChip(concept, concept in vm.picked) { vm.toggle(concept) } }
                }
            }
        }

        Row(Modifier.riseIn(160, 450), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            InfoTile("Halaman", "${vm.pageFrom} sampai ${vm.pageTo}", Modifier.weight(1f), "Ubah rentang halaman") { editPages = true }
            InfoTile("Kesulitan", vm.difficulty.label, Modifier.weight(1f), "Ganti tingkat kesulitan") {
                vm.difficulty = Difficulty.entries[(vm.difficulty.ordinal + 1) % Difficulty.entries.size]
            }
        }

        Column(Modifier.riseIn(220, 450), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Jumlah soal", fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.textMuted)
            CountSegment(vm.count) { vm.count = it }
        }
    }
    if (editPages) {
        PageRangeDialog(s.source.pages, vm.pageFrom, vm.pageTo, onDismiss = { editPages = false }) { from, to ->
            vm.pageFrom = from
            vm.pageTo = to
            editPages = false
        }
    }
}

@Composable
private fun ConceptChip(label: String, on: Boolean, onToggle: () -> Unit) {
    val c = SiTheme.colors
    val bg by animateColorAsState(if (on) Palette.PurpleTint else c.surface, tween(200), label = "chipBg")
    val border by animateColorAsState(if (on) Palette.Ink else c.line, tween(200), label = "chipBorder")
    Box(
        Modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(bg)
            .border(2.dp, border, CircleShape)
            .semantics { stateDescription = if (on) "Dipilih" else "Tidak dipilih" }
            .pressable(onToggle, role = Role.Checkbox)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontFamily = BeVietnamPro, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (on) Palette.Ink else c.textMuted)
    }
}

@Composable
private fun InfoTile(label: String, value: String, modifier: Modifier, action: String, onClick: () -> Unit) {
    val c = SiTheme.colors
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(c.surface)
            .border(1.dp, c.line, RoundedCornerShape(18.dp))
            .semantics { stateDescription = action }
            .pressable(onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, fontFamily = BeVietnamPro, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = c.textMuted)
        Text(value, fontFamily = BeVietnamPro, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = c.text)
    }
}

@Composable
private fun CountSegment(count: Int, onPick: (Int) -> Unit) {
    val c = SiTheme.colors
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(c.track, RoundedCornerShape(16.dp))
            .padding(4.dp)
            .selectableGroup(),
    ) {
        val segment = maxWidth / COUNTS.size
        val x by animateDpAsState(segment * COUNTS.indexOf(count), spring(dampingRatio = 0.6f, stiffness = 500f), label = "thumb")
        Box(
            Modifier
                .offset(x = x)
                .width(segment)
                .fillMaxHeight()
                .graphicsLayer { shadowElevation = 3.dp.toPx(); shape = RoundedCornerShape(12.dp); clip = true }
                .background(c.surface),
        )
        Row(Modifier.fillMaxSize()) {
            COUNTS.forEach { n ->
                val on = n == count
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(on, role = Role.RadioButton, onClick = { onPick(n) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "$n soal",
                        fontFamily = BeVietnamPro,
                        fontSize = 15.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (on) c.text else c.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun PageRangeDialog(pages: Int, from: Int, to: Int, onDismiss: () -> Unit, onSave: (Int, Int) -> Unit) {
    val c = SiTheme.colors
    var range by remember { mutableStateOf(from.toFloat()..to.toFloat()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Halaman yang dipakai") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "${range.start.toInt()} sampai ${range.endInclusive.toInt()}",
                    fontFamily = BeVietnamPro,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.02).em,
                    color = c.text,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (pages > 1) {
                    RangeSlider(
                        value = range,
                        onValueChange = { range = it },
                        valueRange = 1f..pages.toFloat(),
                        steps = (pages - 2).coerceAtLeast(0),
                        colors = SliderDefaults.colors(thumbColor = Palette.Ink, activeTrackColor = Palette.Purple, inactiveTrackColor = c.track),
                    )
                }
                Text("Pilih bab yang ingin kamu latih saja.", fontFamily = BeVietnamPro, fontSize = 13.sp, color = c.textMuted)
            }
        },
        confirmButton = {
            TextButton({ onSave(range.start.toInt(), range.endInclusive.toInt()) }) { Text("Simpan", color = c.text) }
        },
        dismissButton = { TextButton(onDismiss) { Text("Batal", color = c.textMuted) } },
        containerColor = c.surface,
    )
}

@Composable
private fun CreateButton(enabled: Boolean, loading: Boolean, onClick: () -> Unit) {
    val c = SiTheme.colors
    val bg by animateColorAsState(if (enabled || loading) Palette.Ink else Palette.Line, tween(200), label = "ctaBg")
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .graphicsLayer {
                shadowElevation = if (enabled) 10.dp.toPx() else 0f
                shape = CircleShape
                clip = true
            }
            .background(bg)
            .pressable(onClick, enabled = enabled && !loading, haptic = true),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (loading) {
            androidx.compose.material3.CircularProgressIndicator(color = Palette.Cream, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text("Menyusun soal...", fontFamily = BeVietnamPro, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Palette.Cream)
        } else {
            Icon(SiIcons.Star, null, tint = if (enabled) Palette.Yellow else c.textMuted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Buat kuis dari catatan", fontFamily = BeVietnamPro, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (enabled) Palette.Cream else Palette.Ink300)
        }
    }
}
