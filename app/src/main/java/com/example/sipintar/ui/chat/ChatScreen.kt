package com.example.sipintar.ui.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import com.example.sipintar.data.model.Conversation
import com.example.sipintar.data.model.ConversationMode
import com.example.sipintar.data.model.TutorIntent
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.popIn
import com.example.sipintar.ui.theme.BeVietnamPro
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipintar.data.Repository
import com.example.sipintar.data.model.ChatMode
import com.example.sipintar.data.model.Message
import com.example.sipintar.data.model.Reward
import com.example.sipintar.data.model.Topic
import com.example.sipintar.ui.components.CircleIconButton
import com.example.sipintar.ui.components.CssEaseInOut
import com.example.sipintar.ui.components.CssEaseOut
import com.example.sipintar.ui.components.PintarMarkD
import com.example.sipintar.ui.components.cssKeyframe
import com.example.sipintar.ui.components.rememberLoop
import com.example.sipintar.ui.components.rememberReducedMotion
import com.example.sipintar.ui.components.ErrorState
import com.example.sipintar.ui.components.LoadingList
import com.example.sipintar.ui.components.Pill
import com.example.sipintar.ui.components.RewardOverlay
import com.example.sipintar.ui.components.Sticker
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import com.example.sipintar.ui.theme.topicAccent
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID

private const val MAX_LEN = 2000
private const val MAX_HINTS = 2
// Stored user text for intent messages sent without content (backend routers/chats.py INTENT_LABELS).
private const val HINT_LABEL = "Minta petunjuk"
private const val REVEAL_LABEL = "Tunjukkan jawaban"

/** How a stored message is drawn; intent requests are folded into the reply they produced. */
sealed interface ChatItem {
    val key: String
    data class Plain(val message: Message) : ChatItem { override val key get() = message.id }
    data class Hint(val message: Message, val number: Int) : ChatItem { override val key get() = message.id }
}

internal fun chatItems(messages: List<Message>): List<ChatItem> {
    val out = mutableListOf<ChatItem>()
    var hints = 0
    var pending: String? = null
    for (m in messages) {
        if (m.role == "user") {
            if (m.content == HINT_LABEL || m.content == REVEAL_LABEL) {
                pending = m.content
                continue
            }
            hints = 0
            pending = null
            out += ChatItem.Plain(m)
        } else {
            out += when (pending) {
                HINT_LABEL -> ChatItem.Hint(m, ++hints)
                REVEAL_LABEL -> ChatItem.Plain(m).also { hints = 0 }
                else -> ChatItem.Plain(m)
            }
            pending = null
        }
    }
    return out
}

class ChatViewModel(private val repo: Repository, private val topicId: String, initialChatId: String?) : ViewModel() {
    var chatId by mutableStateOf(initialChatId)
        private set
    var topic by mutableStateOf<Topic?>(null)
        private set
    val messages = mutableStateListOf<Message>()
    var loading by mutableStateOf(initialChatId != null)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var sending by mutableStateOf(false)
        private set
    var sendError by mutableStateOf<String?>(null)
    var input by mutableStateOf("")
    var xpToast by mutableStateOf<Int?>(null)
        private set
    var bigReward by mutableStateOf<Reward?>(null)
    var mode by mutableStateOf(ConversationMode.Normal)
        private set
    var hintLevel by mutableIntStateOf(0)
        private set
    var title by mutableStateOf("")
        private set
    /** True after "Tunjukkan jawaban" until the student types again. */
    var revealed by mutableStateOf(false)
        private set
    /** Show the mode banner once the student has toggled, even back to normal. */
    var toggled by mutableStateOf(false)
        private set
    /** Placeholder while an intent request is in flight; it has no user bubble of its own. */
    var pendingIntent by mutableStateOf<TutorIntent?>(null)
        private set

    val tutor get() = mode == ConversationMode.Tutor

    init { load() }

    fun load() {
        viewModelScope.launch {
            repo.topics().onSuccess { list -> topic = list.firstOrNull { it.id == topicId } }
            val id = chatId ?: return@launch
            loading = true
            loadError = null
            repo.chat(id)
                .onSuccess {
                    messages.clear()
                    messages.addAll(it.messages)
                    applyConversation(it.conversation)
                    val lastUser = it.messages.lastOrNull { m -> m.role == "user" }
                    revealed = lastUser?.content == REVEAL_LABEL && it.messages.lastOrNull()?.role == "assistant"
                }
                .onFailure { loadError = it.message }
            loading = false
        }
    }

    private fun applyConversation(c: Conversation) {
        mode = if (c.mode == ConversationMode.Tutor.wire) ConversationMode.Tutor else ConversationMode.Normal
        hintLevel = c.hintLevel
        title = c.title
    }

    fun toggleMode() {
        val previous = mode
        val next = if (tutor) ConversationMode.Normal else ConversationMode.Tutor
        mode = next
        toggled = true
        hintLevel = 0
        revealed = false
        val id = chatId ?: return
        viewModelScope.launch {
            repo.setChatMode(id, next)
                .onSuccess(::applyConversation)
                .onFailure {
                    mode = previous
                    sendError = it.message
                }
        }
    }

    /** Next tutor step: a hint while hints remain, then the full answer. */
    fun askHint() {
        val id = chatId ?: return
        if (sending || revealed || !tutor) return
        val intent = if (hintLevel >= MAX_HINTS) TutorIntent.Reveal else TutorIntent.Hint
        sendError = null
        sending = true
        pendingIntent = intent
        viewModelScope.launch {
            repo.send(id, "", ChatMode.Normal, intent)
                .onSuccess { res ->
                    messages.add(res.userMessage)
                    messages.add(res.assistantMessage)
                    hintLevel = res.hintLevel
                    if (intent == TutorIntent.Reveal) revealed = true
                    onReward(res.reward)
                }
                .onFailure { sendError = it.message }
            pendingIntent = null
            sending = false
        }
    }

    fun send(mode: ChatMode = ChatMode.Normal, text: String = input) {
        val content = text.trim()
        if (sending || (mode == ChatMode.Normal && content.isEmpty())) return
        sendError = null
        sending = true
        val optimistic = Message(
            id = "local-${UUID.randomUUID()}",
            role = "user",
            content = when (mode) {
                ChatMode.Normal -> content
                ChatMode.Simpler -> "Jelaskan lebih sederhana"
                ChatMode.Example -> "Beri contoh"
            },
            createdAt = Instant.now().toString(),
        )
        messages.add(optimistic)
        if (mode == ChatMode.Normal) input = ""
        viewModelScope.launch {
            val id = chatId ?: repo.createChat(topicId, this@ChatViewModel.mode).getOrElse {
                fail(optimistic, content, mode, it.message)
                return@launch
            }.also { applyConversation(it) }.id.also { chatId = it }
            repo.send(id, if (mode == ChatMode.Normal) content else "", mode)
                .onSuccess { res ->
                    val i = messages.indexOfFirst { it.id == optimistic.id }
                    if (i >= 0) messages[i] = res.userMessage
                    messages.add(res.assistantMessage)
                    hintLevel = res.hintLevel
                    if (mode == ChatMode.Normal) {
                        revealed = false
                        if (title.isEmpty()) title = content.take(60)
                    }
                    onReward(res.reward)
                }
                .onFailure { fail(optimistic, content, mode, it.message) }
            sending = false
        }
    }

    private fun fail(optimistic: Message, content: String, mode: ChatMode, message: String?) {
        messages.remove(optimistic)
        if (mode == ChatMode.Normal && input.isEmpty()) input = content
        sendError = message
        sending = false
    }

    private fun onReward(r: Reward) {
        // Badges and level-ups deserve the full celebration; routine XP gets a quiet toast.
        if (r.leveledUp || r.newBadges.isNotEmpty() || r.questsCompleted.isNotEmpty() || r.raceFreezeAwarded) bigReward = r
        if (r.xpAwarded > 0) {
            viewModelScope.launch {
                xpToast = r.xpAwarded
                delay(1800)
                xpToast = null
            }
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = chatId ?: return onDone()
        viewModelScope.launch {
            repo.deleteChat(id).onSuccess { onDone() }.onFailure { sendError = it.message }
        }
    }
}

private val starters = mapOf(
    "pemrograman" to listOf("Apa bedanya class dan object?", "Jelaskan rekursi dengan contoh", "Kapan pakai for vs while?"),
    "basis-data" to listOf("Apa itu normalisasi 3NF?", "Bedanya INNER JOIN dan LEFT JOIN", "Fungsi primary key dan foreign key"),
    "jaringan-komputer" to listOf("Jelaskan 7 layer OSI", "Bedanya TCP dan UDP", "Cara kerja subnetting"),
    "sistem-informasi" to listOf("Apa itu SDLC?", "Contoh sistem ERP di perusahaan", "Bedanya data dan informasi"),
    "struktur-data" to listOf("Kapan pakai stack vs queue?", "Cara kerja binary search tree", "Apa itu kompleksitas Big O?"),
    "kecerdasan-buatan" to listOf("Bedanya AI, ML, dan deep learning", "Cara kerja neural network", "Apa itu overfitting?"),
)

@Composable
fun ChatScreen(repo: Repository, topicId: String, chatId: String?, nav: Navigator) {
    val vm = viewModel(key = "chat-$topicId-$chatId") { ChatViewModel(repo, topicId, chatId) }
    var confirmDelete by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val itemCount = chatItems(vm.messages).size + if (vm.sending) 1 else 0

    LaunchedEffect(itemCount) { if (itemCount > 0) listState.animateScrollToItem(itemCount - 1) }

    // Pintar nods once for a reply that arrives while the screen is open, not for loaded history.
    val lastReply = vm.messages.lastOrNull()?.takeIf { it.role == "assistant" }?.id
    var primed by remember { mutableStateOf(false) }
    var freshReply by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(vm.loading, lastReply) {
        if (vm.loading) return@LaunchedEffect
        if (primed && lastReply != null) freshReply = lastReply
        primed = true
    }

    Column(Modifier.fillMaxSize().background(SiTheme.colors.background).statusBarsPadding().imePadding()) {
        ChatHeader(vm, nav::back, nav::kenalan) { confirmDelete = true }
        if (vm.tutor || vm.toggled) ModeBanner(vm.tutor)
        Box(Modifier.weight(1f)) {
            when {
                vm.loading -> LoadingList()
                vm.loadError != null -> ErrorState(vm.loadError!!, vm::load, Modifier.align(Alignment.Center))
                vm.messages.isEmpty() -> Intro(vm.topic, topicId) { vm.send(text = it) }
                else -> LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val shown = chatItems(vm.messages)
                    items(shown, key = { it.key }) { item ->
                        when (item) {
                            is ChatItem.Hint -> HintBubble(item)
                            is ChatItem.Plain -> {
                                val m = item.message
                                Bubble(m, nod = m.id == freshReply) { freshReply = null }
                                val isLastAssistant = m.role == "assistant" && m == vm.messages.lastOrNull()
                                if (isLastAssistant && !vm.sending && !vm.tutor) FollowUps(vm)
                            }
                        }
                    }
                    if (vm.sending) item { Typing() }
                }
            }
            // Explicit call: the enclosing Column's scoped overload is not usable inside this Box.
            androidx.compose.animation.AnimatedVisibility(
                vm.xpToast != null,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
            ) {
                Pill("⚡ +${vm.xpToast ?: 0} XP", background = SiTheme.colors.xp, color = Palette.Ink)
            }
        }
        vm.sendError?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = SiTheme.colors.danger,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }
        Composer(vm) { nav.photo(topicId) }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Hapus percakapan ini?") },
            text = { Text("Semua pesan di percakapan ini akan dihapus permanen.") },
            confirmButton = {
                TextButton({ confirmDelete = false; vm.delete(nav::back) }) { Text("Hapus", color = SiTheme.colors.danger) }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Batal", color = SiTheme.colors.text) } },
            containerColor = SiTheme.colors.surface,
        )
    }
    vm.bigReward?.let { RewardOverlay(it, "Kerja bagus!") { vm.bigReward = null } }
}

@Composable
private fun Intro(topic: Topic?, topicId: String, onPick: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Sticker(topic?.emoji ?: "💬", size = 80.dp, background = topicAccent(topicId).copy(alpha = 0.35f))
        Spacer(Modifier.padding(10.dp))
        Text("Mau belajar apa hari ini?", style = MaterialTheme.typography.headlineMedium, color = SiTheme.colors.text)
        Spacer(Modifier.padding(4.dp))
        Text(
            "Tanyakan apa saja seputar ${topic?.name ?: "topik ini"}. Kalau belum paham, minta penjelasan yang lebih sederhana.",
            style = MaterialTheme.typography.bodyMedium,
            color = SiTheme.colors.textMuted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.padding(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            starters[topicId].orEmpty().forEach { q ->
                Text(
                    q,
                    style = MaterialTheme.typography.titleSmall,
                    color = SiTheme.colors.text,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressable({ onPick(q) }, haptic = true)
                        .background(SiTheme.colors.surface, RoundedCornerShape(18.dp))
                        .border(1.dp, SiTheme.colors.line, RoundedCornerShape(18.dp))
                        .padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun Bubble(m: Message, nod: Boolean, onNodded: () -> Unit) {
    val c = SiTheme.colors
    if (m.role == "user") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Text(
                m.content,
                style = MaterialTheme.typography.bodyLarge,
                color = c.onPrimary,
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .background(c.primary, RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            ReplyAvatar(nod, onNodded)
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .weight(1f)
                    .background(c.surface, RoundedCornerShape(6.dp, 22.dp, 22.dp, 22.dp))
                    .border(1.dp, c.line, RoundedCornerShape(6.dp, 22.dp, 22.dp, 22.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                val t = MaterialTheme.typography
                Markdown(
                    m.content,
                    colors = markdownColor(text = c.text),
                    typography = markdownTypography(
                        h1 = t.headlineSmall,
                        h2 = t.titleLarge,
                        h3 = t.titleMedium,
                        h4 = t.titleSmall,
                        text = t.bodyLarge,
                        paragraph = t.bodyLarge,
                        bullet = t.bodyLarge,
                        list = t.bodyLarge,
                        ordered = t.bodyLarge,
                        code = t.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                    ),
                )
            }
        }
    }
}

@Composable
private fun FollowUps(vm: ChatViewModel) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(start = 38.dp, top = 8.dp),
    ) {
        item { FollowUp("🪄 Lebih sederhana") { vm.send(ChatMode.Simpler) } }
        item { FollowUp("💡 Beri contoh") { vm.send(ChatMode.Example) } }
    }
}

@Composable
private fun FollowUp(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = SiTheme.colors.text,
        modifier = Modifier
            .pressable(onClick, haptic = true)
            .background(SiTheme.colors.accentTint, CircleShape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
private fun Typing() {
    val t = rememberInfiniteTransition(label = "typing")
    Row(
        Modifier
            .padding(start = 38.dp)
            .background(SiTheme.colors.surface, RoundedCornerShape(22.dp))
            .border(1.dp, SiTheme.colors.line, RoundedCornerShape(22.dp))
            .padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(3) { i ->
            val a by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(500, delayMillis = i * 150), RepeatMode.Reverse), label = "dot$i")
            Box(Modifier.size(8.dp).graphicsLayer { alpha = a }.background(SiTheme.colors.text, CircleShape))
        }
    }
}

@Composable
private fun Composer(vm: ChatViewModel, onPhoto: () -> Unit) {
    val c = SiTheme.colors
    val canSend = vm.input.isNotBlank() && !vm.sending
    val canHint = vm.tutor && vm.chatId != null && vm.messages.any { it.role == "user" }
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (vm.tutor) Modifier.drawBehind { drawLine(c.line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) } else Modifier)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
    if (canHint) HintButton(vm)
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(c.surface)
                .border(1.5.dp, c.line, CircleShape)
                .pressable(onPhoto),
            contentAlignment = Alignment.Center,
        ) {
            Icon(SiIcons.Camera, "Foto soal", tint = c.text, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = vm.input,
            onValueChange = { vm.input = it.take(MAX_LEN) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.text),
            cursorBrush = SolidColor(c.text),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            maxLines = 5,
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .background(c.surface, RoundedCornerShape(26.dp))
                        .border(1.dp, c.line, RoundedCornerShape(26.dp))
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (vm.input.isEmpty()) Text(if (vm.tutor && vm.messages.isNotEmpty()) "Tulis jawabanmu..." else "Tanya apa saja...", style = MaterialTheme.typography.bodyLarge, color = c.textFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
            },
        )
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .size(52.dp)
                .graphicsLayer { alpha = if (canSend) 1f else 0.35f }
                .pressable({ vm.send() }, enabled = canSend, haptic = true)
                .background(c.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.AutoMirrored.Rounded.Send, "Kirim", tint = c.onPrimary, modifier = Modifier.size(22.dp))
        }
    }
    }
}

@Composable
private fun ChatHeader(vm: ChatViewModel, onBack: () -> Unit, onPintar: () -> Unit, onDelete: () -> Unit) {
    val c = SiTheme.colors
    val chipBg by animateColorAsState(if (vm.tutor) c.primary else c.surface, tween(250), label = "chipBg")
    val chipFg by animateColorAsState(if (vm.tutor) c.onPrimary else c.textMuted, tween(250), label = "chipFg")
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind { drawLine(c.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
            .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircleIconButton(SiIcons.Back, "Kembali", onBack)
        HeaderAvatar(onPintar)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                vm.title.ifBlank { "Tanya Si Pintar" },
                fontFamily = BeVietnamPro,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                vm.topic?.let { "Pintar · ${it.name}" } ?: "Pintar",
                fontFamily = BeVietnamPro,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            Modifier
                .height(36.dp)
                .semantics { stateDescription = if (vm.tutor) "Mode Tutor aktif" else "Mode Tutor mati" }
                .toggleable(vm.tutor, role = Role.Switch, onValueChange = { vm.toggleMode() })
                .background(chipBg, CircleShape)
                .then(if (vm.tutor) Modifier else Modifier.border(1.5.dp, c.line, CircleShape))
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(SiIcons.Cap, null, tint = chipFg, modifier = Modifier.size(15.dp))
            Text("Tutor", fontFamily = BeVietnamPro, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = chipFg)
        }
        if (vm.chatId != null) {
            Box(Modifier.size(44.dp).clip(CircleShape).pressable(onDelete), contentAlignment = Alignment.Center) {
                Icon(SiIcons.Trash, "Hapus percakapan", tint = c.textMuted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** 40dp mark D with a pulsing "online" dot; opens Kenalan. */
@Composable
private fun HeaderAvatar(onClick: () -> Unit) {
    val ring by rememberLoop(1800)
    val online = SiTheme.colors.success
    val edge = SiTheme.colors.background
    Box(Modifier.size(40.dp).pressable(onClick).semantics { contentDescription = "Tentang Pintar" }) {
        PintarMarkD(Modifier.fillMaxSize(), RoundedCornerShape(13.dp), blinkPeriodMs = 4000, blinkDelayMs = 1200)
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .offset(2.dp, 2.dp)
                .size(12.dp)
                .drawBehind {
                    // box-shadow ring growing 0 to 7dp while fading, ease-out.
                    val p = CssEaseOut.transform(ring)
                    if (p > 0f) drawCircle(online, radius = size.minDimension / 2 + 7.dp.toPx() * p, alpha = 0.55f * (1f - p))
                }
                .background(edge, CircleShape)
                .padding(2.dp)
                .background(online, CircleShape),
        )
    }
}

/** 30dp mark D beside each reply: blinks on a loop and nods once when [nod] is set. */
@Composable
private fun ReplyAvatar(nod: Boolean, onNodded: () -> Unit) {
    val reduced = rememberReducedMotion()
    val p = remember { Animatable(1f) }
    LaunchedEffect(nod) {
        if (!nod) return@LaunchedEffect
        if (!reduced) {
            p.snapTo(0f)
            p.animateTo(1f, tween(700, easing = LinearEasing))
        }
        onNodded()
    }
    PintarMarkD(
        Modifier.size(30.dp).graphicsLayer {
            val x = p.value
            translationY = cssKeyframe(x, CssEaseInOut, 0f to 0f, 0.3f to 1.5f, 0.6f to -1f, 1f to 0f) * density
            rotationZ = cssKeyframe(x, CssEaseInOut, 0f to 0f, 0.3f to -4f, 0.6f to 2f, 1f to 0f)
        },
        RoundedCornerShape(10.dp),
        blinkPeriodMs = 4000,
        blinkDelayMs = 1200,
        contentDescription = "Pintar",
    )
}

@Composable
private fun ModeBanner(tutor: Boolean) {
    val bg by animateColorAsState(if (tutor) Palette.PurpleTint else SiTheme.colors.track, tween(250), label = "bannerBg")
    val fg = if (tutor) Color(0xFF4A2A6B) else SiTheme.colors.textMuted
    Row(
        Modifier.fillMaxWidth().background(bg).padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(SiIcons.Info, null, tint = fg, modifier = Modifier.size(16.dp))
        Text(
            if (tutor) "Mode Tutor: Si Pintar membimbing lewat pertanyaan dan petunjuk." else "Mode biasa: Si Pintar langsung memberi jawaban.",
            fontFamily = BeVietnamPro,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
        )
    }
}

@Composable
private fun HintBubble(item: ChatItem.Hint) {
    Row(
        Modifier
            .popIn(from = 0.7f, origin = TransformOrigin(0f, 0.5f))
            .widthIn(max = 320.dp)
            .background(Palette.YellowTint, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(SiIcons.Bulb, null, tint = Color(0xFF6B4B00), modifier = Modifier.padding(top = 2.dp).size(16.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Petunjuk ${item.number}: ") }
                // Hints are short; strip markdown emphasis instead of rendering a full markdown block.
                append(item.message.content.replace("**", ""))
            },
            fontFamily = BeVietnamPro,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = Palette.Ink,
        )
    }
}

@Composable
private fun HintButton(vm: ChatViewModel) {
    val c = SiTheme.colors
    val reveal = vm.hintLevel >= MAX_HINTS
    val label = when {
        vm.revealed -> "Jawaban sudah ditampilkan"
        reveal -> "Tunjukkan jawaban"
        else -> "Minta petunjuk (${vm.hintLevel + 1}/$MAX_HINTS)"
    }
    val (bg, fg, border) = when {
        vm.revealed -> Triple(c.track, c.textMuted, c.line)
        reveal -> Triple(c.primary, c.onPrimary, null)
        else -> Triple(Palette.YellowTint, Palette.Ink, Palette.Yellow)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .graphicsLayer { alpha = if (vm.sending && !vm.revealed) 0.6f else 1f }
            .pressable(vm::askHint, enabled = !vm.revealed && !vm.sending)
            .background(bg, CircleShape)
            .then(if (border != null) Modifier.border(1.5.dp, border, CircleShape) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(SiIcons.Bulb, null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, fontFamily = BeVietnamPro, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = fg)
    }
}
