package com.example.sipintar.ui.exam

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.sipintar.data.model.Exam
import com.example.sipintar.data.model.ExamIntensity
import com.example.sipintar.data.model.Topic
import com.example.sipintar.ui.components.OutlineButton
import com.example.sipintar.ui.components.PillButton
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.SiTextField
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import com.example.sipintar.ui.theme.topicTint
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private const val MAX_TITLE = 60
// Backend rejects dates more than a year out (routers/exams.py MAX_DAYS_AHEAD).
private const val MAX_DAYS_AHEAD = 365L

// DatePicker works in UTC midnight millis; convert at the edges so the local date never shifts.
private fun LocalDate.utcMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.utcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ExamSheet(
    editing: Exam?,
    topics: List<Topic>,
    takenTopics: Set<String>,
    saving: Boolean,
    error: String?,
    onSave: (topicId: String, title: String, date: String, intensity: ExamIntensity) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = SiTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var topicId by rememberSaveable { mutableStateOf(editing?.topicId ?: topics.firstOrNull { it.id !in takenTopics }?.id) }
    var title by rememberSaveable { mutableStateOf(editing?.title.orEmpty()) }
    var date by rememberSaveable { mutableStateOf(editing?.examDate) }
    var intensity by rememberSaveable { mutableStateOf(ExamIntensity.from(editing?.intensity ?: ExamIntensity.Normal.wire)) }
    var picking by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val valid = topicId != null && title.isNotBlank() && date != null

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = c.background) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(
                if (editing != null) "Ubah ujian" else "Atur Mode Ujian",
                fontFamily = BeVietnamPro,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.03).em,
                color = c.text,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Topik", fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.textMuted)
                if (editing != null) {
                    // PATCH /exams cannot move an exam to another topic.
                    val t = topics.firstOrNull { it.id == editing.topicId }
                    TopicChip(t, editing.topicId, selected = true, enabled = false) {}
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        topics.forEach { t ->
                            TopicChip(t, t.id, selected = topicId == t.id, enabled = t.id !in takenTopics) { topicId = t.id }
                        }
                    }
                    if (takenTopics.isNotEmpty()) {
                        Text("Topik yang sudah punya ujian tidak bisa dipilih lagi.", fontFamily = BeVietnamPro, fontSize = 12.sp, color = c.textMuted)
                    }
                }
            }
            SiTextField(
                title,
                { title = it.take(MAX_TITLE) },
                "Nama ujian",
                "Misalnya: UAS Basis Data",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tanggal ujian", fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.textMuted)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressable({ picking = true })
                        .background(c.surface, RoundedCornerShape(18.dp))
                        .border(1.5.dp, c.line, RoundedCornerShape(18.dp))
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(SiIcons.Calendar, null, tint = c.text, modifier = Modifier.size(18.dp))
                    Text(
                        date?.let(::examDateLong) ?: "Pilih tanggal",
                        fontFamily = BeVietnamPro,
                        fontSize = 16.sp,
                        color = if (date == null) c.textFaint else c.text,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Intensitas belajar", fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.textMuted)
                IntensityControl(intensity, { intensity = it })
            }
            error?.let { Text(it, fontFamily = BeVietnamPro, fontSize = 14.sp, color = c.danger) }
            PillButton(
                if (editing != null) "Simpan perubahan" else "Mulai Mode Ujian",
                { onSave(topicId!!, title.trim(), date!!, intensity) },
                Modifier.fillMaxWidth(),
                enabled = valid,
                loading = saving,
            )
            if (editing != null) {
                OutlineButton("Hapus ujian", { confirmDelete = true }, content = c.danger, enabled = !saving)
            }
            Spacer(Modifier.height(4.dp))
        }
    }

    if (picking) {
        val today = LocalDate.now()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date?.let { runCatching { LocalDate.parse(it).utcMillis() }.getOrNull() },
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val d = utcTimeMillis.utcDate()
                    return !d.isBefore(today) && !d.isAfter(today.plusDays(MAX_DAYS_AHEAD))
                }

                override fun isSelectableYear(year: Int) = year in today.year..today.plusDays(MAX_DAYS_AHEAD).year
            },
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(
                    {
                        state.selectedDateMillis?.let { date = it.utcDate().toString() }
                        picking = false
                    },
                    enabled = state.selectedDateMillis != null,
                ) { Text("Pilih", color = c.text) }
            },
            dismissButton = { TextButton({ picking = false }) { Text("Batal", color = c.textMuted) } },
        ) {
            DatePicker(state = state)
        }
    }

    if (confirmDelete && editing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Hapus ujian ini?") },
            text = { Text("Rencana harian untuk ${editing.title} akan berhenti. Kartu Ulang berkala tetap tersimpan.") },
            confirmButton = {
                TextButton({ confirmDelete = false; onDelete(editing.id) }) { Text("Hapus", color = c.danger) }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Batal", color = c.text) } },
            containerColor = c.surface,
        )
    }
}

@Composable
private fun TopicChip(topic: Topic?, id: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val c = SiTheme.colors
    Text(
        listOfNotNull(topic?.emoji, topic?.name ?: id).joinToString(" "),
        fontFamily = BeVietnamPro,
        fontSize = 14.sp,
        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
        color = when { selected -> Palette.Ink; enabled -> c.text; else -> c.textFaint },
        modifier = Modifier
            .pressable(onClick, enabled = enabled, role = Role.RadioButton)
            .background(if (selected) topicTint(id) else c.surface.copy(alpha = if (enabled) 1f else 0.5f), CircleShape)
            .border(if (selected) 2.dp else 1.dp, if (selected) Palette.Ink else c.line, CircleShape)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}
