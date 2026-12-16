package com.example.sipintar.ui.photo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeoSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipintar.data.Repository
import com.example.sipintar.data.model.ConversationMode
import com.example.sipintar.data.model.Difficulty
import com.example.sipintar.data.model.QuizSource
import com.example.sipintar.data.model.Topic
import com.example.sipintar.data.model.VisionExtract
import com.example.sipintar.ui.components.LedgeButton
import com.example.sipintar.ui.components.OutlineButton
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.components.rememberLoop
import com.example.sipintar.ui.components.rememberReducedMotion
import com.example.sipintar.ui.components.rememberWave
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class Stage { Camera, Scanning, Result }
internal enum class Busy { Tutor, Quiz }

private const val MAX_TEXT = 4000
private const val MAX_SEED = 2000

class PhotoViewModel(private val repo: Repository, private val topicId: String) : ViewModel() {
    internal var stage by mutableStateOf(Stage.Camera)
        private set
    var extract by mutableStateOf<VisionExtract?>(null)
        private set
    var text by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    internal var busy by mutableStateOf<Busy?>(null)
        private set
    var topics by mutableStateOf<List<Topic>>(emptyList())
        private set

    init {
        viewModelScope.launch { repo.topics().onSuccess { topics = it } }
    }

    /** [encode] runs off the main thread; it downsizes and rotates the image. */
    fun read(encode: () -> ByteArray) {
        if (stage == Stage.Scanning) return
        error = null
        stage = Stage.Scanning
        viewModelScope.launch {
            val bytes = try {
                withContext(Dispatchers.Default) { encode() }
            } catch (e: PhotoImage.PhotoException) {
                fail(e.message)
                return@launch
            } catch (e: Exception) {
                fail("Foto tidak bisa dibaca. Coba foto lain.")
                return@launch
            }
            repo.extractPhoto(bytes, topicId)
                .onSuccess {
                    extract = it
                    text = it.text.take(MAX_TEXT)
                    stage = Stage.Result
                }
                .onFailure { fail(it.message) }
        }
    }

    fun fail(message: String?) {
        error = message ?: "Foto gagal dibaca. Coba lagi."
        stage = Stage.Camera
    }

    fun retake() {
        extract = null
        text = ""
        error = null
        stage = Stage.Camera
    }

    private val resultTopic get() = extract?.topicId?.takeIf { it.isNotBlank() } ?: topicId

    fun tutor(open: (topicId: String, chatId: String) -> Unit) {
        val seed = text.trim().take(MAX_SEED)
        if (seed.isEmpty() || busy != null) return
        busy = Busy.Tutor
        error = null
        viewModelScope.launch {
            val t = resultTopic
            repo.createChat(t, ConversationMode.Tutor, seed)
                .onSuccess { open(t, it.id) }
                .onFailure { error = it.message }
            busy = null
        }
    }

    fun similarQuiz(open: (topicId: String, quizId: String) -> Unit) {
        val source = text.trim().take(MAX_TEXT)
        if (source.isEmpty() || busy != null) return
        busy = Busy.Quiz
        error = null
        viewModelScope.launch {
            val t = resultTopic
            repo.createQuiz(t, Difficulty.Medium, 5, null, QuizSource.Text(source))
                .onSuccess {
                    repo.stashQuiz(it)
                    open(t, it.id)
                }
                .onFailure { error = it.message }
            busy = null
        }
    }
}

private val Night = Color(0xFF120A17)
private val Plum = Color(0xFF3A2A44)
private val Glass = Palette.Cream.copy(alpha = 0.14f)
private val SheetEasing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.05f)

@Composable
fun PhotoScreen(repo: Repository, topicId: String, nav: Navigator) {
    val vm = viewModel(key = "photo-$topicId") { PhotoViewModel(repo, topicId) }
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        asked = true
    }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) vm.read { PhotoImage.fromUri(context, uri) }
    }
    val pickFromGallery = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    val capture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setResolutionStrategy(ResolutionStrategy(Size(1600, 1200), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                    .build(),
            )
            .build()
    }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var cameraFailed by remember { mutableStateOf(false) }
    var flashOn by remember { mutableStateOf(false) }

    val shoot = {
        capture.flashMode = if (flashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        capture.takePicture(
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val degrees = image.imageInfo.rotationDegrees
                    val bitmap = runCatching { image.toBitmap() }.getOrNull()
                    image.close()
                    if (bitmap == null) vm.fail("Foto gagal diambil. Coba lagi.") else vm.read { PhotoImage.fromBitmap(bitmap, degrees) }
                }

                override fun onError(exception: ImageCaptureException) = vm.fail("Foto gagal diambil. Coba lagi.")
            },
        )
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Night)
            .background(Brush.radialGradient(listOf(Plum, Night), radius = 1400f)),
    ) {
        if (granted && !cameraFailed) {
            CameraPreview(capture, onBound = { camera = it; cameraFailed = it == null }, Modifier.fillMaxSize())
        }
        if (granted && !cameraFailed) Guides(scanning = vm.stage == Stage.Scanning)

        if (!granted || cameraFailed) {
            NoCamera(
                denied = !granted,
                asked = asked,
                onAllow = { permission.launch(Manifest.permission.CAMERA) },
                onSettings = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                },
                onGallery = pickFromGallery,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassButton(SiIcons.Cross, "Tutup kamera", nav::back)
            Text(
                "Foto Soal",
                fontFamily = BeVietnamPro,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Palette.Cream,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            if (camera?.cameraInfo?.hasFlashUnit() == true) {
                GlassButton(SiIcons.Bolt, if (flashOn) "Matikan lampu kilat" else "Nyalakan lampu kilat", { flashOn = !flashOn }, tint = if (flashOn) Palette.Yellow else Palette.Cream)
            } else {
                Spacer(Modifier.size(44.dp))
            }
        }

        if (vm.stage == Stage.Camera) {
            CameraControls(
                error = vm.error,
                canShoot = granted && camera != null,
                onShoot = shoot,
                onGallery = pickFromGallery,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        if (vm.stage == Stage.Scanning) Scanning(Modifier.align(Alignment.BottomCenter))

        AnimatedVisibility(
            vm.stage == Stage.Result,
            enter = slideInVertically(tween(500, easing = SheetEasing)) { it },
            exit = slideOutVertically(tween(300)) { it } + fadeOut(tween(300)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ResultSheet(
                vm,
                onTutor = { vm.tutor { t, chatId -> nav.chat(t, chatId) } },
                onQuiz = { vm.similarQuiz { t, quizId -> nav.playQuiz(t, quizId) } },
            )
        }
    }
}

@Composable
private fun CameraPreview(capture: ImageCapture, onBound: (Camera?) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    DisposableEffect(owner) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        future.addListener(
            {
                val p = runCatching { future.get() }.getOrNull()
                if (p == null) {
                    onBound(null)
                    return@addListener
                }
                provider = p
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                runCatching {
                    p.unbindAll()
                    p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                }.onSuccess(onBound).onFailure { onBound(null) }
            },
            ContextCompat.getMainExecutor(context),
        )
        onDispose { provider?.unbindAll() }
    }
    AndroidView({ view }, modifier)
}

@Composable
private fun BoxScope.Guides(scanning: Boolean) {
    val breathe by rememberWave(2000)
    val sweep by rememberLoop(1600)
    val reduced = rememberReducedMotion()
    Box(
        Modifier
            .align(Alignment.Center)
            .offset(y = (-40).dp)
            .fillMaxWidth()
            .padding(horizontal = 30.dp)
            .height(330.dp),
    ) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = 0.55f + 0.45f * breathe }) {
            val arm = 34.dp.toPx()
            val r = 16.dp.toPx()
            val stroke = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
            val w = size.width
            val h = size.height
            val s = stroke.width / 2
            // Each corner: an arc with two short straight arms.
            listOf(Offset(s, s) to 180f, Offset(w - s - 2 * r, s) to 270f, Offset(w - s - 2 * r, h - s - 2 * r) to 0f, Offset(s, h - s - 2 * r) to 90f)
                .forEach { (topLeft, start) -> drawArc(Palette.Yellow, start, 90f, false, topLeft, GeoSize(2 * r, 2 * r), style = stroke) }
            val y0 = s
            val y1 = h - s
            drawLine(Palette.Yellow, Offset(s + r, y0), Offset(s + arm, y0), stroke.width, StrokeCap.Round)
            drawLine(Palette.Yellow, Offset(s, y0 + r), Offset(s, y0 + arm), stroke.width, StrokeCap.Round)
            drawLine(Palette.Yellow, Offset(w - s - r, y0), Offset(w - s - arm, y0), stroke.width, StrokeCap.Round)
            drawLine(Palette.Yellow, Offset(w - s, y0 + r), Offset(w - s, y0 + arm), stroke.width, StrokeCap.Round)
            drawLine(Palette.Yellow, Offset(s + r, y1), Offset(s + arm, y1), stroke.width, StrokeCap.Round)
            drawLine(Palette.Yellow, Offset(s, y1 - r), Offset(s, y1 - arm), stroke.width, StrokeCap.Round)
            drawLine(Palette.Yellow, Offset(w - s - r, y1), Offset(w - s - arm, y1), stroke.width, StrokeCap.Round)
            drawLine(Palette.Yellow, Offset(w - s, y1 - r), Offset(w - s, y1 - arm), stroke.width, StrokeCap.Round)
        }
        if (scanning) {
            Canvas(Modifier.fillMaxSize()) {
                // Down and back up once per loop, like the canvas scan keyframes (6% to 90%).
                val t = if (reduced) 0.5f else if (sweep < 0.5f) sweep * 2 else (1 - sweep) * 2
                val y = size.height * (0.06f + 0.84f * t)
                val x0 = 8.dp.toPx()
                val glow = 18.dp.toPx()
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, Palette.Yellow.copy(alpha = 0.45f), Color.Transparent), y - glow, y + glow),
                    Offset(x0, y - glow),
                    GeoSize(size.width - 2 * x0, glow * 2),
                )
                drawLine(Palette.Yellow, Offset(x0, y), Offset(size.width - x0, y), 3.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun GlassButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, tint: Color = Palette.Cream) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(Glass).pressable(onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = tint, modifier = Modifier.size(20.dp)) }
}

@Composable
private fun CameraControls(error: String?, canShoot: Boolean, onShoot: () -> Unit, onGallery: () -> Unit, modifier: Modifier) {
    Column(
        modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 32.dp).riseIn(durationMs = 400, distance = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        val tip = error ?: "Arahkan kamera ke satu soal saja"
        Text(
            tip,
            fontFamily = BeVietnamPro,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (error != null) Palette.Ink else Palette.Cream,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .clip(CircleShape)
                .background(if (error != null) Palette.DangerTint else Glass)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Plum)
                    .border(2.dp, Palette.Cream.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .pressable(onGallery),
                contentAlignment = Alignment.Center,
            ) { Icon(SiIcons.Gallery, "Pilih dari galeri", tint = Palette.Cream, modifier = Modifier.size(22.dp)) }
            Box(
                Modifier
                    .size(78.dp)
                    .graphicsLayer { alpha = if (canShoot) 1f else 0.4f }
                    .semantics { contentDescription = "Ambil foto" }
                    .clip(CircleShape)
                    .border(5.dp, Palette.Cream, CircleShape)
                    .pressable(onShoot, enabled = canShoot, haptic = true)
                    .padding(9.dp)
                    .background(Palette.Cream, CircleShape),
            )
            Spacer(Modifier.width(50.dp))
        }
    }
}

@Composable
private fun Scanning(modifier: Modifier) {
    val flash = remember { Animatable(0.9f) }
    LaunchedEffect(Unit) { flash.animateTo(0f, tween(350)) }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = flash.value }.background(Color.White))
    Text(
        "Membaca soal...",
        fontFamily = BeVietnamPro,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = Palette.Cream,
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 70.dp)
            .riseIn(durationMs = 300, distance = 14.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .clip(CircleShape)
            .background(Glass)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
private fun NoCamera(denied: Boolean, asked: Boolean, onAllow: () -> Unit, onSettings: () -> Unit, onGallery: () -> Unit, modifier: Modifier) {
    Column(
        modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(72.dp).background(Plum, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
            Icon(SiIcons.Camera, null, tint = Palette.Yellow, modifier = Modifier.size(34.dp))
        }
        Text(
            if (denied) "Si Pintar butuh kamera untuk membaca soal" else "Kamera tidak bisa dibuka",
            fontFamily = BeVietnamPro,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.02).em,
            color = Palette.Cream,
            textAlign = TextAlign.Center,
        )
        Text(
            if (denied) {
                "Foto hanya dibaca lalu dihapus. Kalau belum mau memberi izin, kamu tetap bisa memilih foto dari galeri."
            } else {
                "Mungkin kamera sedang dipakai aplikasi lain. Kamu tetap bisa memilih foto dari galeri."
            },
            fontFamily = BeVietnamPro,
            fontSize = 14.sp,
            lineHeight = 21.sp,
            color = Palette.Cream.copy(alpha = 0.75f),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        if (denied) {
            // After a second refusal Android stops showing the dialog, so offer Settings instead.
            LedgeButton(
                if (asked) "Buka pengaturan" else "Izinkan kamera",
                if (asked) onSettings else onAllow,
                background = Palette.Yellow,
                content = Palette.Ink,
                ledge = Palette.Ochre,
            )
        }
        OutlineButton(
            "Pilih dari galeri",
            onGallery,
            content = Palette.Cream,
            border = Palette.Cream.copy(alpha = 0.4f),
            background = Color.Transparent,
            icon = SiIcons.Gallery,
        )
        if (denied && asked) {
            Text(
                "Izinkan lagi",
                fontFamily = BeVietnamPro,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = Palette.Cream.copy(alpha = 0.75f),
                textDecoration = TextDecoration.Underline,
                modifier = Modifier.clip(CircleShape).pressable(onAllow).padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun ResultSheet(vm: PhotoViewModel, onTutor: () -> Unit, onQuiz: () -> Unit) {
    val extract = vm.extract ?: return
    val topic = vm.topics.firstOrNull { it.id == extract.topicId }
    var editing by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(editing) { if (editing) focus.requestFocus() }
    val hasText = vm.text.isNotBlank()
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
            .background(Palette.Cream)
            .navigationBarsPadding()
            .imePadding()
            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 5.dp).background(Palette.Line, RoundedCornerShape(3.dp)))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Soal terbaca", fontFamily = BeVietnamPro, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.02).em, color = Palette.Ink)
                extract.subject?.takeIf { it.isNotBlank() }?.let {
                    Text(it, fontFamily = BeVietnamPro, fontSize = 13.sp, color = Palette.Ink300)
                }
            }
            if (topic != null) {
                Text(
                    "${topic.emoji} ${topic.name}",
                    fontFamily = BeVietnamPro,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Palette.Ink,
                    modifier = Modifier.clip(CircleShape).background(Palette.YellowTint).padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Palette.White)
                .border(1.5.dp, if (editing) Palette.Ink else Palette.Line, RoundedCornerShape(16.dp)),
        ) {
            BasicTextField(
                value = vm.text,
                onValueChange = { vm.text = it.take(MAX_TEXT) },
                readOnly = !editing,
                textStyle = TextStyle(fontFamily = BeVietnamPro, fontSize = 14.sp, lineHeight = 21.sp, color = Palette.Ink),
                cursorBrush = SolidColor(Palette.Ink),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .verticalScroll(rememberScrollState())
                    .focusRequester(focus)
                    .padding(start = 14.dp, end = 44.dp, top = 12.dp, bottom = 12.dp),
            )
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (editing) Palette.Ink else Palette.Track)
                    .pressable({ editing = !editing }),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (editing) SiIcons.Check else SiIcons.Pencil,
                    if (editing) "Selesai mengubah" else "Ubah teks",
                    tint = if (editing) Palette.Cream else Palette.Ink,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        vm.error?.let {
            Text(it, fontFamily = BeVietnamPro, fontSize = 13.sp, color = Palette.DangerDeep, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        LedgeButton(
            "Bimbing aku pelan-pelan",
            onTutor,
            background = Palette.Ink,
            content = Palette.Cream,
            ledge = Color(0xFF170A20),
            icon = SiIcons.Cap,
            enabled = hasText && vm.busy == null,
            loading = vm.busy == Busy.Tutor,
        )
        OutlineButton(
            "Buat 5 soal mirip",
            onQuiz,
            enabled = hasText && vm.busy == null,
            loading = vm.busy == Busy.Quiz,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(SiIcons.Lock, null, tint = Palette.Ink300, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text("Foto hanya dibaca lalu dihapus, tidak disimpan.", fontFamily = BeVietnamPro, fontSize = 12.sp, color = Palette.Ink300)
        }
        Text(
            "Foto ulang",
            fontFamily = BeVietnamPro,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = Palette.Ink300,
            textDecoration = TextDecoration.Underline,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .height(40.dp)
                .clip(CircleShape)
                .pressable(vm::retake, enabled = vm.busy == null)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}
