package com.example.sipintar.ui.home

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.work.ExistingWorkPolicy
import com.example.sipintar.notify.ReminderScheduler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sipintar.data.Repository
import com.example.sipintar.ui.components.SiIcons
import com.example.sipintar.ui.components.rememberReducedMotion
import com.example.sipintar.ui.components.riseIn
import com.example.sipintar.ui.history.HistoryTab
import com.example.sipintar.ui.leaderboard.LeaderboardTab
import com.example.sipintar.ui.navigation.Navigator
import com.example.sipintar.ui.profile.ProfileTab
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme

private enum class Tab(val label: String, val icon: ImageVector) {
    Home("Beranda", SiIcons.Home),
    History("Riwayat", SiIcons.Clock),
    Leaderboard("Peringkat", SiIcons.Trophy),
    Profile("Profil", SiIcons.Person),
}

@Composable
fun MainScreen(repo: Repository, nav: Navigator) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    ReminderSetup(repo)
    Box(Modifier.fillMaxSize().background(SiTheme.colors.background)) {
        AnimatedContent(
            targetState = Tab.entries[tab],
            transitionSpec = { fadeIn(tween(220)).togetherWith(fadeOut(tween(160))) },
            label = "tabs",
            modifier = Modifier.fillMaxSize(),
        ) { current ->
            when (current) {
                Tab.Home -> HomeTab(repo, nav)
                Tab.History -> HistoryTab(repo, nav)
                Tab.Leaderboard -> LeaderboardTab(repo, nav)
                Tab.Profile -> ProfileTab(repo, nav)
            }
        }
        TabBar(
            selected = Tab.entries[tab],
            onSelect = { tab = it.ordinal },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/** Keeps the daily reminder job scheduled and asks for notification permission once (Android 13+). */
@Composable
private fun ReminderSetup(repo: Repository) {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        repo.me().onSuccess { ReminderScheduler.schedule(context, it.reminderHour, ExistingWorkPolicy.KEEP) }
        val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !prefs.getBoolean("permission_asked", false)) {
            prefs.edit().putBoolean("permission_asked", true).apply()
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** WhatsApp-style ink bar; the active tab is one cream block wrapping icon and label. */
@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val bg = SiTheme.colors.background
    Box(modifier.fillMaxWidth()) {
        // Content fades out under the bar instead of colliding with it.
        Box(
            Modifier
                .matchParentSize()
                .background(Brush.verticalGradient(0f to bg.copy(alpha = 0f), 0.6f to bg)),
        )
        Row(
            Modifier
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 40.dp, bottom = 24.dp)
                .riseIn(500, 600)
                .shadow(34.dp, BarShape, ambientColor = Palette.Ink.copy(alpha = 0.32f), spotColor = Palette.Ink.copy(alpha = 0.32f))
                .background(Palette.Ink, BarShape)
                .fillMaxWidth()
                .height(74.dp)
                .padding(horizontal = 6.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tab.entries.forEach { t ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    TabItem(t, t == selected) { onSelect(t) }
                }
            }
        }
    }
}

/** Bottom list padding that keeps the last item clear of the floating tab bar and the system navigation bar. */
@Composable
fun tabBarClearance(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 154.dp

private val BarShape = RoundedCornerShape(30.dp)
private val ActiveShape = RoundedCornerShape(22.dp)

@Composable
private fun TabItem(tab: Tab, active: Boolean, onClick: () -> Unit) {
    val reduced = rememberReducedMotion()
    val fg by animateColorAsState(if (active) Palette.Ink else Palette.Cream.copy(alpha = 0.62f), tween(220), label = "tabFg")
    val block by animateFloatAsState(
        if (active) 1f else 0f,
        if (reduced) snap() else spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "tabBlock",
    )
    Column(
        Modifier
            .size(width = 78.dp, height = 60.dp)
            .drawBehind {
                if (block > 0f) {
                    // Pop the cream block in from 60% like the canvas "pop" keyframes.
                    val s = 0.6f + 0.4f * block
                    val w = size.width * s
                    val h = size.height * s
                    drawRoundRect(
                        Palette.Cream.copy(alpha = block.coerceIn(0f, 1f)),
                        topLeft = Offset((size.width - w) / 2, (size.height - h) / 2),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(22.dp.toPx() * s),
                    )
                }
            }
            .clip(ActiveShape)
            .selectable(selected = active, onClick = onClick, role = Role.Tab, indication = null, interactionSource = null),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(tab.icon, contentDescription = null, tint = fg, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(if (active) 3.dp else 4.dp))
        Text(
            tab.label,
            fontFamily = BeVietnamPro,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = fg,
        )
    }
}
