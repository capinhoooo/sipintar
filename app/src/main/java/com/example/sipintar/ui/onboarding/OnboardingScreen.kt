package com.example.sipintar.ui.onboarding

import android.util.Patterns
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipintar.data.Repository
import com.example.sipintar.data.model.UserPatch
import com.example.sipintar.ui.components.Blob
import com.example.sipintar.ui.components.BlobCard
import com.example.sipintar.ui.components.CircleIconButton
import com.example.sipintar.ui.components.CssEaseInOut
import com.example.sipintar.ui.components.PintarHeroArt
import com.example.sipintar.ui.components.PintarMarkA
import com.example.sipintar.ui.components.GrowBar
import com.example.sipintar.ui.components.PillButton
import com.example.sipintar.ui.components.PillStyle
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.SiTextField
import com.example.sipintar.ui.components.popIn
import com.example.sipintar.ui.components.pressable
import com.example.sipintar.ui.components.rememberLoop
import com.example.sipintar.ui.components.rememberReducedMotion
import com.example.sipintar.ui.components.rememberWave
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.components.cssKeyframe
import com.example.sipintar.ui.components.cssLoop
import com.example.sipintar.ui.components.cssSeg
import com.example.sipintar.ui.components.rememberTimeline
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

enum class Step { Welcome, Identity, Verify, Goal }

enum class OtpState { Idle, Verifying, Success }

const val OTP_LENGTH = 4

class OnboardingViewModel(private val repo: Repository) : ViewModel() {
    var step by mutableStateOf(Step.Welcome)
    var name by mutableStateOf("")
    var email by mutableStateOf("")
    var code by mutableStateOf("")
    var goal by mutableIntStateOf(30)
    var reminderHour by mutableIntStateOf(19)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var resendIn by mutableIntStateOf(0)
    var otp by mutableStateOf(OtpState.Idle)
        private set
    /** Bumped on every rejected code so the boxes shake once. */
    var rejections by mutableIntStateOf(0)
        private set
    /** True when this sign-in created the account, so the goal step follows instead of Home. */
    var isNewUser by mutableStateOf(false)
        private set

    val identityValid get() = name.trim().length in 2..40 && Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()

    fun sendCode() {
        if (!identityValid || loading) return
        launchWork {
            repo.startAuth(name, email).onSuccess {
                code = ""
                otp = OtpState.Idle
                step = Step.Verify
                startResendTimer()
            }.onFailure { error = it.message }
        }
    }

    fun verify(onDone: () -> Unit) {
        if (code.length != OTP_LENGTH || otp != OtpState.Idle) return
        error = null
        otp = OtpState.Verifying
        viewModelScope.launch {
            repo.verify(email, code).onSuccess { user ->
                goal = user.dailyGoalXp
                reminderHour = user.reminderHour
                // The code expires in 10 minutes, so an account created within 15 was created by this sign-in.
                isNewUser = runCatching {
                    Duration.between(Instant.parse(user.createdAt), Instant.now()) < Duration.ofMinutes(15)
                }.getOrDefault(false)
                otp = OtpState.Success
                delay(1900)
                proceed(onDone)
            }.onFailure {
                error = it.message
                code = ""
                otp = OtpState.Idle
                rejections++
            }
        }
    }

    private var proceeded = false

    fun proceed(onDone: () -> Unit) {
        if (proceeded || otp != OtpState.Success) return
        proceeded = true
        if (isNewUser) step = Step.Goal else onDone()
    }

    fun finish(onDone: () -> Unit) {
        launchWork {
            repo.updateMe(UserPatch(dailyGoalXp = goal, reminderHour = reminderHour))
                .onSuccess { onDone() }
                .onFailure { error = it.message }
        }
    }

    private fun startResendTimer() {
        viewModelScope.launch {
            resendIn = 45
            while (resendIn > 0) { delay(1000); resendIn-- }
        }
    }

    private fun launchWork(block: suspend () -> Unit) {
        error = null
        loading = true
        viewModelScope.launch { try { block() } finally { loading = false } }
    }
}

@Composable
fun OnboardingScreen(repo: Repository, onDone: () -> Unit) {
    val vm = viewModel { OnboardingViewModel(repo) }
    AnimatedContent(
        targetState = vm.step,
        transitionSpec = {
            val forward = targetState.ordinal > initialState.ordinal
            (slideInHorizontally(tween(360)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(360)))
                .togetherWith(slideOutHorizontally(tween(300)) { if (forward) -it / 3 else it / 3 } + fadeOut(tween(200)))
        },
        label = "onboarding",
    ) { step ->
        when (step) {
            Step.Welcome -> Welcome { vm.step = Step.Identity }
            Step.Identity -> Identity(vm)
            Step.Verify -> Verify(vm, onDone)
            Step.Goal -> Goal(vm, onDone)
        }
    }
}

@Composable
private fun Welcome(onStart: () -> Unit) {
    val c = SiTheme.colors
    Column(
        Modifier.fillMaxSize().background(c.background).statusBarsPadding().navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Row(Modifier.riseIn(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PintarMarkA(Modifier.size(34.dp), RoundedCornerShape(11.dp))
            Text("Si Pintar", fontFamily = BeVietnamPro, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.03).em, color = c.text)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            WelcomeHero(Modifier.fillMaxWidth().weight(1f, fill = false).height(400.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Teman belajar\nyang selalu siap\nmenjelaskan.",
                    style = MaterialTheme.typography.displayMedium,
                    color = c.text,
                    modifier = Modifier.riseIn(450, 600),
                )
                Text(
                    "Tanya apa saja soal kuliahmu, latihan kuis buatan AI, dan jaga streak belajar setiap hari.",
                    fontFamily = BeVietnamPro,
                    fontSize = 16.sp,
                    lineHeight = 23.sp,
                    color = c.textMuted,
                    modifier = Modifier.riseIn(600, 600),
                )
            }
        }
        PillButton(
            "Mulai belajar",
            onStart,
            Modifier.fillMaxWidth().height(56.dp).riseIn(750, 600)
                .shadow(24.dp, CircleShape, ambientColor = Palette.Ink.copy(alpha = 0.25f), spotColor = Palette.Ink.copy(alpha = 0.25f)),
            trailingIcon = SiIcons.Arrow,
        )
    }
}

private val floatShadow = Palette.Ink.copy(alpha = 0.18f)

private val FlyEasing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.25f)
private val CardInEasing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.2f)

/** Welcome hero (Main canvas): mark D assembling across the yellow card, with chips flying in around it. */
@Composable
private fun WelcomeHero(modifier: Modifier) {
    val time = rememberTimeline()
    val shape = RoundedCornerShape(34.dp)
    val shadow = Palette.Ink.copy(alpha = 0.22f)
    BlobCard(
        listOf(
            Blob(Palette.Cream, Offset(0.11f, 0.1f), 170.dp, alpha = 0.7f),
            Blob(Palette.Orange, Offset(0.91f, 0.6f), 170.dp, alpha = 0.45f),
        ),
        modifier
            .graphicsLayer {
                val p = cssSeg(time.value, 50, 600)
                alpha = cssKeyframe(p, CardInEasing, 0f to 0f, 1f to 1f).coerceIn(0f, 1f)
                translationY = cssKeyframe(p, CardInEasing, 0f to 24f, 1f to 0f) * density
                val s = cssKeyframe(p, CardInEasing, 0f to 0.94f, 1f to 1f)
                scaleX = s
                scaleY = s
            }
            .shadow(24.dp, shape, ambientColor = shadow, spotColor = shadow),
        shape = shape,
        base = Palette.Yellow,
    ) {
        PintarHeroArt(time, Modifier.fillMaxSize())
        Box(Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 12.dp).flyIn(time, 1750, fromLeft = true, floatMs = 7000, floatStartMs = 2400)) {
            Column(
                Modifier.rotate(-5f).width(164.dp).floatCard(20.dp).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "Apa itu normalisasi?",
                    fontFamily = BeVietnamPro,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Palette.Cream,
                    modifier = Modifier.align(Alignment.End)
                        .background(Palette.Ink, RoundedCornerShape(14.dp, 14.dp, 4.dp, 14.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                )
                TypingDots(Modifier.background(Palette.Track, RoundedCornerShape(14.dp, 14.dp, 14.dp, 4.dp)).padding(horizontal = 12.dp, vertical = 9.dp))
            }
        }
        Box(Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 16.dp).flyIn(time, 1900, fromLeft = false, floatMs = 5500, floatStartMs = 2500)) {
            val flicker by rememberWave(1400)
            Row(
                Modifier.rotate(8f).floatCard(999.dp).padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(SiIcons.Flame, null, tint = Palette.Orange, modifier = Modifier.size(18.dp).graphicsLayer { val s = 1f + 0.15f * flicker; scaleX = s; scaleY = s })
                Text("7 hari", fontFamily = BeVietnamPro, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
            }
        }
        Box(Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 14.dp).flyIn(time, 2050, fromLeft = true, floatMs = 6500, floatStartMs = 2700)) {
            Row(
                Modifier.rotate(-4f).floatCard(20.dp).padding(start = 9.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Box(Modifier.size(32.dp).background(Palette.Green, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(SiIcons.Check, null, tint = Palette.White, modifier = Modifier.size(18.dp))
                }
                Column {
                    Text("Benar!", fontFamily = BeVietnamPro, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Palette.GreenDeep)
                    Text("Kuis Basis Data", fontFamily = BeVietnamPro, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Palette.Ink300)
                }
                Text(
                    "+15",
                    fontFamily = BeVietnamPro,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Palette.Ink,
                    modifier = Modifier.background(Palette.Yellow, CircleShape).padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 14.dp).flyIn(time, 2200, fromLeft = false, floatMs = 7500, floatStartMs = 2800)) {
            Box(Modifier.size(width = 112.dp, height = 72.dp)) {
                listOf(Triple("💻", 0 to 12, -12f), Triple("🗄️", 31 to 0, 2f), Triple("🌐", 62 to 14, 13f)).forEach { (emoji, pos, deg) ->
                    Box(
                        Modifier.offset(pos.first.dp, pos.second.dp).rotate(deg).size(50.dp).floatCard(16.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(emoji, fontSize = 25.sp) }
                }
            }
        }
    }
}

/** Canvas flyL/flyR entrance at [startMs], then an endless 8dp float (both on the hero timeline). */
private fun Modifier.flyIn(time: State<Float>, startMs: Int, fromLeft: Boolean, floatMs: Int, floatStartMs: Int) = graphicsLayer {
    val t = time.value
    val p = cssSeg(t, startMs, 600)
    val dir = if (fromLeft) -1f else 1f
    alpha = cssKeyframe(p, FlyEasing, 0f to 0f, 0.65f to 1f, 1f to 1f).coerceIn(0f, 1f)
    translationX = cssKeyframe(p, FlyEasing, 0f to 90f * dir, 0.65f to -6f * dir, 1f to 0f) * density
    val float = cssKeyframe(cssLoop(t, floatStartMs, floatMs), CssEaseInOut, 0f to 0f, 0.5f to -8f, 1f to 0f)
    translationY = (cssKeyframe(p, FlyEasing, 0f to 20f, 0.65f to -3f, 1f to 0f) + float) * density
    rotationZ = cssKeyframe(p, FlyEasing, 0f to 14f * dir, 0.65f to -2f * dir, 1f to 0f)
    val s = cssKeyframe(p, FlyEasing, 0f to 0.7f, 0.65f to 1.04f, 1f to 1f)
    scaleX = s
    scaleY = s
}

@Composable
private fun Modifier.floatCard(radius: Dp): Modifier {
    val shape = RoundedCornerShape(radius)
    return shadow(28.dp, shape, ambientColor = floatShadow, spotColor = floatShadow).background(Palette.Cream, shape)
}

@Composable
private fun TypingDots(modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) { i ->
            val t by rememberLoop(1200, delayMs = i * 150)
            // Matches the canvas "dot" keyframes: peak at 40% of the cycle.
            val lift = if (t < 0.4f) t / 0.4f else if (t < 0.8f) 1f - (t - 0.4f) / 0.4f else 0f
            val px = with(LocalDensity.current) { 4.dp.toPx() }
            Box(
                Modifier.size(6.dp)
                    .graphicsLayer { translationY = -px * lift; alpha = 0.35f + 0.65f * lift }
                    .background(Palette.Ink, CircleShape),
            )
        }
    }
}

@Composable
private fun StepScaffold(
    step: Int,
    title: String,
    body: AnnotatedString,
    onBack: (() -> Unit)?,
    badge: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
    footer: @Composable () -> Unit,
) {
    val c = SiTheme.colors
    Column(
        Modifier.fillMaxSize().background(c.background).statusBarsPadding().navigationBarsPadding().imePadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp)) {
                if (onBack != null) CircleIconButton(SiIcons.Back, "Kembali", onBack)
            }
            Row(
                Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "Langkah $step dari 4" },
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                repeat(4) { i ->
                    Box(Modifier.size(width = 22.dp, height = 6.dp).background(if (i < step) c.text else c.line, RoundedCornerShape(3.dp)))
                }
            }
            Spacer(Modifier.width(44.dp))
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Spacer(Modifier.height(0.dp))
            badge?.invoke()
            Column(Modifier.riseIn(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.displaySmall, color = c.text)
                Text(body, fontFamily = BeVietnamPro, fontSize = 16.sp, lineHeight = 23.sp, color = c.textMuted)
            }
            Column { content() }
        }
        Box(Modifier.padding(20.dp)) { footer() }
    }
}

@Composable
private fun Identity(vm: OnboardingViewModel) {
    StepScaffold(
        step = 2,
        title = "Kenalan dulu, yuk",
        body = AnnotatedString("Si Pintar tidak pakai kata sandi. Cukup nama dan email kampusmu, nanti kami kirim kode untuk memastikan itu kamu."),
        onBack = { vm.step = Step.Welcome },
        content = {
            SiTextField(
                vm.name, { vm.name = it.take(40) }, "Nama panggilan", "Misalnya Rina",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            )
            Spacer(Modifier.height(18.dp))
            SiTextField(
                vm.email, { vm.email = it.take(120) }, "Email", "nama@kampus.ac.id",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { vm.sendCode() }),
                error = vm.error,
            )
            Spacer(Modifier.height(20.dp))
            Row(
                Modifier.fillMaxWidth().background(SiTheme.colors.accentTint, RoundedCornerShape(20.dp)).padding(16.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(Icons.Rounded.MailOutline, null, tint = SiTheme.colors.text, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text(
                    "Pengingat belajar dan rangkuman kuis dikirim lewat notifikasi dan email ini. Kamu bisa mematikannya kapan saja.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SiTheme.colors.text,
                )
            }
        },
        footer = {
            PillButton("Kirim kode", vm::sendCode, Modifier.fillMaxWidth(), enabled = vm.identityValid, loading = vm.loading)
        },
    )
}

@Composable
private fun Verify(vm: OnboardingViewModel, onDone: () -> Unit) {
    val c = SiTheme.colors
    val focus = remember { FocusRequester() }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(vm.code) { if (vm.code.length == OTP_LENGTH) vm.verify(onDone) }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(vm.rejections) {
        if (vm.rejections == 0) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.Reject)
        shake.animateTo(0f, keyframes {
            durationMillis = 420
            -12f at 60
            12f at 140
            -8f at 220
            8f at 300
            -3f at 370
        })
    }
    LaunchedEffect(vm.otp) { if (vm.otp == OtpState.Success) haptics.performHapticFeedback(HapticFeedbackType.Confirm) }
    val wobble by rememberWave(4000)
    val wobblePx = with(LocalDensity.current) { 4.dp.toPx() }
    StepScaffold(
        step = 3,
        title = "Cek email kamu",
        body = buildAnnotatedString {
            append("Kami mengirim 4 digit kode ke ")
            withStyle(SpanStyle(color = c.text, fontWeight = FontWeight.Bold)) { append(vm.email.trim()) }
            append(". Kodenya berlaku 10 menit.")
        },
        onBack = { vm.step = Step.Identity }.takeIf { vm.otp == OtpState.Idle },
        badge = {
            Box(
                Modifier.size(76.dp)
                    .graphicsLayer { rotationZ = -6f + 10f * wobble; translationY = -wobblePx * wobble }
                    .background(Palette.YellowTint, RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(SiIcons.Mail, null, tint = Palette.Ink, modifier = Modifier.size(36.dp))
            }
        },
        content = {
            // One hidden field drives the four boxes, so paste and SMS/email autofill just work.
            BasicTextField(
                value = vm.code,
                onValueChange = { v -> if (vm.otp == OtpState.Idle) vm.code = v.filter(Char::isDigit).take(OTP_LENGTH) },
                readOnly = vm.otp != OtpState.Idle,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                textStyle = TextStyle(color = Color.Transparent),
                cursorBrush = SolidColor(Color.Transparent),
                modifier = Modifier
                    .focusRequester(focus)
                    .riseIn(100)
                    .graphicsLayer { translationX = shake.value * density }
                    .semantics { contentDescription = "Kode verifikasi 4 digit" },
                decorationBox = {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        repeat(OTP_LENGTH) { i -> OtpBox(vm, i, Modifier.weight(1f)) }
                    }
                },
            )
            Spacer(Modifier.height(28.dp))
            Box(Modifier.heightIn(min = 64.dp)) {
                AnimatedContent(
                    targetState = vm.otp to vm.error,
                    transitionSpec = { fadeIn(tween(300)).togetherWith(fadeOut(tween(150))) },
                    label = "otpStatus",
                ) { (state, error) ->
                    when {
                        state == OtpState.Verifying -> Row(
                            Modifier.padding(horizontal = 4.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(
                                color = c.text,
                                trackColor = c.accentTint,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(20.dp),
                            )
                            Text("Memeriksa kode...", fontFamily = BeVietnamPro, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                        }
                        state == OtpState.Success -> OtpSuccess(vm.isNewUser) { vm.proceed(onDone) }
                        error != null -> StatusCard(error, c.dangerTint, c.dangerText)
                        else -> StatusCard(
                            "Kode langsung diperiksa begitu 4 angka terisi. Tidak ada di kotak masuk? Cek folder Spam.",
                            c.surfaceMuted,
                            c.textMuted,
                        )
                    }
                }
            }
        },
        footer = {
            Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) {
                if (vm.resendIn > 0) {
                    Text(
                        buildAnnotatedString {
                            append("Kirim ulang kode dalam ")
                            withStyle(SpanStyle(color = c.text, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")) {
                                append("0:%02d".format(vm.resendIn))
                            }
                        },
                        fontFamily = BeVietnamPro,
                        fontSize = 14.sp,
                        color = c.textMuted,
                    )
                } else if (vm.otp == OtpState.Idle) {
                    Text(
                        "Kirim ulang kode",
                        fontFamily = BeVietnamPro,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textDecoration = TextDecoration.Underline,
                        color = c.text,
                        modifier = Modifier.pressable(vm::sendCode, enabled = !vm.loading).padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        },
    )
}

@Composable
private fun OtpBox(vm: OnboardingViewModel, i: Int, modifier: Modifier) {
    val c = SiTheme.colors
    val ch = vm.code.getOrNull(i)?.toString().orEmpty()
    val caret = vm.otp == OtpState.Idle && ch.isEmpty() && i == vm.code.length
    val shape = RoundedCornerShape(22.dp)
    val (bg, border, width) = when {
        vm.otp == OtpState.Success -> Triple(c.successTint, c.success, 2.dp)
        vm.otp == OtpState.Verifying || ch.isNotEmpty() -> Triple(c.surface, c.text, 2.dp)
        caret -> Triple(c.surface, c.accent, 2.dp)
        else -> Triple(c.surface, c.line, 1.5.dp)
    }
    val animBg by animateColorAsState(bg, tween(250), label = "otpBg")
    val animBorder by animateColorAsState(border, tween(250), label = "otpBorder")
    // Each digit pops as it lands; the row breathes while verifying and pops again on success.
    val pop = remember { Animatable(1f) }
    val reduced = rememberReducedMotion()
    LaunchedEffect(ch, vm.otp) {
        if (reduced) return@LaunchedEffect
        when {
            vm.otp == OtpState.Success -> { delay(i * 70L); pop.snapTo(0.6f); pop.animateTo(1f, spring(0.45f, Spring.StiffnessMedium)) }
            vm.otp == OtpState.Verifying -> {
                delay(i * 120L)
                while (true) {
                    pop.animateTo(0.93f, tween(500, easing = FastOutSlowInEasing))
                    pop.animateTo(1f, tween(500, easing = FastOutSlowInEasing))
                }
            }
            ch.isNotEmpty() -> { pop.snapTo(0.6f); pop.animateTo(1f, spring(0.45f, Spring.StiffnessMedium)) }
            else -> pop.snapTo(1f)
        }
    }
    val blink by rememberLoop(1000)
    Box(
        modifier
            .height(76.dp)
            .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
            .drawBehind {
                if (caret) drawRoundRect(c.accentTint, Offset(-5.dp.toPx(), -5.dp.toPx()), Size(size.width + 10.dp.toPx(), size.height + 10.dp.toPx()), CornerRadius(27.dp.toPx()))
            }
            .background(animBg, shape)
            .border(width, animBorder, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (caret) {
            Box(Modifier.size(width = 2.dp, height = 30.dp).graphicsLayer { alpha = if (blink < 0.5f) 1f else 0f }.background(c.text, RoundedCornerShape(1.dp)))
        } else {
            Text(
                ch,
                fontFamily = BeVietnamPro,
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (vm.otp == OtpState.Success) c.successText else c.text,
            )
        }
    }
}

@Composable
private fun StatusCard(text: String, background: Color, color: Color) {
    Row(
        Modifier.fillMaxWidth().background(background, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(SiIcons.Sparkle, null, tint = color, modifier = Modifier.size(18.dp))
        Text(text, fontFamily = BeVietnamPro, fontSize = 14.sp, lineHeight = 20.sp, color = color)
    }
}

@Composable
private fun OtpSuccess(isNewUser: Boolean, onContinue: () -> Unit) {
    val c = SiTheme.colors
    Column(
        Modifier.fillMaxWidth().popIn(200).background(c.successTint, RoundedCornerShape(20.dp)).padding(16.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(30.dp).background(c.success, CircleShape), contentAlignment = Alignment.Center) {
                Icon(SiIcons.Check, null, tint = Palette.White, modifier = Modifier.size(16.dp))
            }
            Text(
                if (isNewUser) "Berhasil! Tinggal atur target harianmu..." else "Berhasil! Membuka berandamu...",
                fontFamily = BeVietnamPro,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = c.successText,
            )
        }
        GrowBar(1f, c.success, track = c.success.copy(alpha = 0.2f), height = 6.dp, delayMs = 300, durationMs = 1600)
        Text(
            if (isNewUser) "Lanjut atur target" else "Lanjut ke Beranda",
            fontFamily = BeVietnamPro,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            textDecoration = TextDecoration.Underline,
            color = c.successText,
            modifier = Modifier.pressable(onContinue),
        )
    }
}

private val goals = listOf(
    Triple(10, "Santai", "Sekitar 5 menit sehari"),
    Triple(20, "Biasa", "Sekitar 10 menit sehari"),
    Triple(30, "Serius", "Sekitar 15 menit sehari"),
    Triple(50, "Intens", "20 menit atau lebih"),
)
private val reminderHours = listOf(7 to "Pagi", 12 to "Siang", 19 to "Malam", 21 to "Larut")

@Composable
private fun Goal(vm: OnboardingViewModel, onDone: () -> Unit) {
    StepScaffold(
        step = 4,
        title = "Atur target harianmu",
        body = AnnotatedString("Target kecil yang konsisten lebih ampuh daripada belajar semalam suntuk sebelum ujian."),
        onBack = null,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                goals.forEach { (xp, label, hint) ->
                    val selected = vm.goal == xp
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .pressable({ vm.goal = xp }, haptic = true)
                            .background(if (selected) SiTheme.colors.accentTint else SiTheme.colors.surface, RoundedCornerShape(20.dp))
                            .border(if (selected) 2.dp else 1.dp, if (selected) SiTheme.colors.text else SiTheme.colors.line, RoundedCornerShape(20.dp))
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.titleMedium, color = SiTheme.colors.text)
                            Text(hint, style = MaterialTheme.typography.bodySmall, color = SiTheme.colors.textMuted)
                        }
                        Text("$xp XP", style = MaterialTheme.typography.titleSmall, color = SiTheme.colors.text)
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            Text("Kirim pengingat email jam", style = MaterialTheme.typography.titleMedium, color = SiTheme.colors.text)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                reminderHours.forEach { (h, label) ->
                    val selected = vm.reminderHour == h
                    Column(
                        Modifier
                            .weight(1f)
                            .pressable({ vm.reminderHour = h })
                            .background(if (selected) SiTheme.colors.primary else SiTheme.colors.surface, RoundedCornerShape(18.dp))
                            .border(1.dp, if (selected) SiTheme.colors.primary else SiTheme.colors.line, RoundedCornerShape(18.dp))
                            .padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("%02d.00".format(h), style = MaterialTheme.typography.titleSmall, color = if (selected) SiTheme.colors.onPrimary else SiTheme.colors.text)
                        Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) SiTheme.colors.onPrimary else SiTheme.colors.textMuted)
                    }
                }
            }
            vm.error?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = SiTheme.colors.danger, textAlign = TextAlign.Start)
            }
        },
        footer = {
            PillButton("Simpan dan mulai", { vm.finish(onDone) }, Modifier.fillMaxWidth(), style = PillStyle.Primary, loading = vm.loading)
        },
    )
}
