package com.example.sipintar.ui.profile

import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.vacation.activeVacationEnd
import com.example.sipintar.ui.vacation.vacationEndLabel

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipintar.data.Repository
import com.example.sipintar.data.model.Badge
import com.example.sipintar.data.model.Progress
import com.example.sipintar.data.model.User
import com.example.sipintar.data.model.UserPatch
import com.example.sipintar.ui.components.ErrorState
import com.example.sipintar.ui.components.GrainyGradient
import com.example.sipintar.ui.components.LargeTitle
import com.example.sipintar.ui.components.Load
import com.example.sipintar.ui.components.LoadingList
import com.example.sipintar.ui.components.PintarMarkD
import com.example.sipintar.ui.components.popIn
import com.example.sipintar.ui.components.SectionHeader
import com.example.sipintar.ui.components.SiCard
import com.example.sipintar.ui.components.SiTextField
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import androidx.compose.ui.text.style.TextOverflow
import com.example.sipintar.ui.home.tabBarClearance

data class ProfileData(val user: User, val progress: Progress)

class ProfileViewModel(private val repo: Repository) : ViewModel() {
    var state by mutableStateOf<Load<ProfileData>>(Load.Loading)
        private set
    var message by mutableStateOf<String?>(null)

    fun refresh() {
        viewModelScope.launch {
            if (state !is Load.Ready) state = Load.Loading
            val u = async { repo.me() }
            val p = async { repo.progress() }
            state = runCatching { ProfileData(u.await().getOrThrow(), p.await().getOrThrow()) }
                .fold({ Load.Ready(it) }, { e -> if (state is Load.Ready) state else Load.Failed(e.message ?: "") })
        }
    }

    fun update(patch: UserPatch) {
        val current = (state as? Load.Ready)?.data ?: return
        viewModelScope.launch {
            repo.updateMe(patch)
                .onSuccess { state = Load.Ready(current.copy(user = it)) }
                .onFailure { message = it.message }
        }
    }

    fun logout() = viewModelScope.launch { repo.logout() }

    fun deleteAccount() = viewModelScope.launch { repo.deleteAccount().onFailure { message = it.message } }
}

@Composable
fun ProfileTab(repo: Repository, nav: Navigator) {
    val vm = viewModel { ProfileViewModel(repo) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        LargeTitle("Profil", "Akun dan pengaturan")
        Box(Modifier.weight(1f)) {
            when (val s = vm.state) {
                Load.Loading -> LoadingList()
                is Load.Failed -> ErrorState(s.message, vm::refresh, Modifier.align(Alignment.Center))
                is Load.Ready -> ProfileContent(s.data, vm, nav)
            }
        }
    }
}

private enum class Dialog { None, Name, Goal, Reminder, Logout, Delete }

@Composable
private fun ProfileContent(d: ProfileData, vm: ProfileViewModel, nav: Navigator) {
    var dialog by remember { mutableStateOf(Dialog.None) }
    val u = d.user
    val p = d.progress
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = tabBarClearance()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            GrainyGradient(Modifier.fillMaxWidth(), animate = false) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(68.dp).background(Palette.Cream, CircleShape), contentAlignment = Alignment.Center) {
                        Text(u.name.take(1).uppercase(), style = MaterialTheme.typography.headlineLarge, color = Palette.Ink)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(u.name, style = MaterialTheme.typography.headlineMedium, color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(u.email, style = MaterialTheme.typography.bodySmall, color = Palette.Ink.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        Spacer(Modifier.height(6.dp))
                        Text("Level ${p.level} · ${p.xpTotal} XP", style = MaterialTheme.typography.labelMedium, color = Palette.Ink)
                    }
                    val glow = Palette.Yellow.copy(alpha = 0.45f)
                    PintarMarkD(
                        Modifier.popIn(300).size(48.dp)
                            .shadow(14.dp, RoundedCornerShape(16.dp), ambientColor = glow, spotColor = glow)
                            .pressable(nav::kenalan),
                        RoundedCornerShape(16.dp),
                        contentDescription = "Kenalan dengan Pintar",
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("🔥", "${p.streakCurrent}", "Streak", Modifier.weight(1f))
                Stat("🏅", "${p.streakLongest}", "Terpanjang", Modifier.weight(1f))
                Stat("🧊", "${p.streakFreezes}", "Pelindung", Modifier.weight(1f))
            }
        }
        item {
            Text(
                "Pelindung streak didapat setiap 7 hari beruntun dan otomatis dipakai kalau kamu terlewat sehari.",
                style = MaterialTheme.typography.bodySmall,
                color = SiTheme.colors.textMuted,
            )
        }
        item { SectionHeader("Lencana", Modifier.padding(top = 4.dp)) }
        item { Badges(p.badges) }
        item { SectionHeader("Belajar", Modifier.padding(top = 4.dp)) }
        item {
            Group {
                NavRow("Nama panggilan", u.name) { dialog = Dialog.Name }
                Divider()
                NavRow("Target harian", "${u.dailyGoalXp} XP") { dialog = Dialog.Goal }
                Divider()
                NavRow("Jam pengingat", "%02d.00".format(u.reminderHour)) { dialog = Dialog.Reminder }
                Divider()
                val vacationEnd = activeVacationEnd(u)
                NavRow("Mode Libur", if (vacationEnd != null) "Aktif sampai ${vacationEndLabel(vacationEnd)}" else "Mati", nav::vacation)
            }
        }
        item { SectionHeader("Email", Modifier.padding(top = 4.dp)) }
        item {
            Group {
                ToggleRow("Pengingat streak", "Dikirim kalau kamu belum belajar hari ini", u.notifyStreak) {
                    vm.update(UserPatch(notifyStreak = it))
                }
                Divider()
                ToggleRow("Rangkuman kuis", "Skor dan pembahasan soal yang salah", u.notifyQuizResult) {
                    vm.update(UserPatch(notifyQuizResult = it))
                }
                Divider()
                ToggleRow("Laporan mingguan", "Rekap XP dan peringkat setiap Minggu", u.notifyWeekly) {
                    vm.update(UserPatch(notifyWeekly = it))
                }
            }
        }
        item {
            Text(
                "Semua email dikirim ke ${u.email}. Setiap email juga punya tautan berhenti berlangganan.",
                style = MaterialTheme.typography.bodySmall,
                color = SiTheme.colors.textMuted,
            )
        }
        vm.message?.let { msg -> item { Text(msg, style = MaterialTheme.typography.bodySmall, color = SiTheme.colors.danger) } }
        item {
            Group { ActionRow("Keluar", SiTheme.colors.text) { dialog = Dialog.Logout } }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Group { ActionRow("Hapus akun dan semua data", SiTheme.colors.danger) { dialog = Dialog.Delete } }
                Text(
                    "Akun, riwayat, dan progresmu akan dihapus permanen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SiTheme.colors.textMuted,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }

    when (dialog) {
        Dialog.Name -> NameDialog(u.name, onDismiss = { dialog = Dialog.None }) { vm.update(UserPatch(name = it)); dialog = Dialog.None }
        Dialog.Goal -> ChoiceDialog(
            "Target harian",
            listOf(10, 20, 30, 50).map { it to "$it XP" },
            u.dailyGoalXp,
            onDismiss = { dialog = Dialog.None },
        ) { vm.update(UserPatch(dailyGoalXp = it)); dialog = Dialog.None }
        Dialog.Reminder -> ChoiceDialog(
            "Jam pengingat",
            listOf(6, 7, 9, 12, 15, 18, 19, 20, 21, 22).map { it to "%02d.00".format(it) },
            u.reminderHour,
            onDismiss = { dialog = Dialog.None },
        ) { vm.update(UserPatch(reminderHour = it)); dialog = Dialog.None }
        Dialog.Logout -> Confirm(
            "Keluar dari Si Pintar?",
            "Riwayat dan progresmu tetap tersimpan. Masuk lagi kapan saja dengan email yang sama.",
            "Keluar",
            onDismiss = { dialog = Dialog.None },
        ) { vm.logout(); dialog = Dialog.None }
        Dialog.Delete -> Confirm(
            "Hapus akun?",
            "Semua percakapan, hasil kuis, XP, dan streak akan dihapus permanen. Tindakan ini tidak bisa dibatalkan.",
            "Hapus permanen",
            onDismiss = { dialog = Dialog.None },
        ) { vm.deleteAccount(); dialog = Dialog.None }
        Dialog.None -> Unit
    }
}

@Composable
private fun Stat(emoji: String, value: String, label: String, modifier: Modifier) {
    SiCard(modifier, padding = 14.dp) {
        Text(emoji, fontSize = 22.sp)
        Spacer(Modifier.height(6.dp))
        Text(value, style = MaterialTheme.typography.headlineSmall, color = SiTheme.colors.text)
        Text(label, style = MaterialTheme.typography.bodySmall, color = SiTheme.colors.textMuted)
    }
}

@Composable
private fun Badges(badges: List<Badge>) {
    SiCard(Modifier.fillMaxWidth(), padding = 16.dp) {
        badges.chunked(3).forEachIndexed { i, row ->
            if (i > 0) Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { b ->
                    val earned = b.earnedAt != null
                    Column(Modifier.weight(1f).graphicsLayer { alpha = if (earned) 1f else 0.38f }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier
                                .size(60.dp)
                                .background(if (earned) SiTheme.colors.xpTint else SiTheme.colors.surfaceMuted, RoundedCornerShape(20.dp))
                                .border(1.dp, SiTheme.colors.line, RoundedCornerShape(20.dp)),
                            contentAlignment = Alignment.Center,
                        ) { Text(if (earned) b.emoji else "🔒", fontSize = 26.sp) }
                        Spacer(Modifier.height(6.dp))
                        Text(b.title, style = MaterialTheme.typography.labelMedium, color = SiTheme.colors.text, textAlign = TextAlign.Center, maxLines = 2)
                        Text(b.description, style = MaterialTheme.typography.labelSmall, color = SiTheme.colors.textMuted, textAlign = TextAlign.Center, maxLines = 2)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Apple-style inset grouped list container. */
@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    SiCard(Modifier.fillMaxWidth(), padding = 0.dp, content = content)
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(start = 18.dp), thickness = 0.5.dp, color = SiTheme.colors.line)

@Composable
private fun NavRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(onClick).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = SiTheme.colors.text, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge, color = SiTheme.colors.textMuted)
        Text("  ›", style = MaterialTheme.typography.titleLarge, color = SiTheme.colors.textFaint)
    }
}

@Composable
private fun ToggleRow(label: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = SiTheme.colors.text)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = SiTheme.colors.textMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Palette.White,
                checkedTrackColor = SiTheme.colors.success,
                checkedBorderColor = SiTheme.colors.success,
                uncheckedThumbColor = Palette.White,
                uncheckedTrackColor = SiTheme.colors.line,
                uncheckedBorderColor = SiTheme.colors.line,
            ),
        )
    }
}

@Composable
private fun ActionRow(label: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.bodyLarge,
        color = color,
        modifier = Modifier.fillMaxWidth().pressable(onClick).padding(horizontal = 18.dp, vertical = 16.dp),
    )
}

@Composable
private fun NameDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by remember { mutableStateOf(current) }
    val valid = value.trim().length in 2..40
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nama panggilan") },
        text = { SiTextField(value, { value = it.take(40) }, "Nama", "Nama panggilanmu") },
        confirmButton = { TextButton({ onSave(value.trim()) }, enabled = valid) { Text("Simpan", color = SiTheme.colors.text) } },
        dismissButton = { TextButton(onDismiss) { Text("Batal", color = SiTheme.colors.textMuted) } },
        containerColor = SiTheme.colors.surface,
    )
}

@Composable
private fun ChoiceDialog(title: String, options: List<Pair<Int, String>>, selected: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                options.forEach { (v, label) ->
                    val active = v == selected
                    Text(
                        label,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (active) SiTheme.colors.onPrimary else SiTheme.colors.text,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressable({ onPick(v) })
                            .background(if (active) SiTheme.colors.primary else SiTheme.colors.surfaceMuted, RoundedCornerShape(14.dp))
                            .padding(14.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Tutup", color = SiTheme.colors.text) } },
        containerColor = SiTheme.colors.surface,
    )
}

@Composable
private fun Confirm(title: String, body: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onConfirm) { Text(action, color = SiTheme.colors.danger) } },
        dismissButton = { TextButton(onDismiss) { Text("Batal", color = SiTheme.colors.text) } },
        containerColor = SiTheme.colors.surface,
    )
}
