package com.example.sipintar

import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.example.sipintar.ui.navigation.AppNav
import com.example.sipintar.ui.splash.SplashIntro
import com.example.sipintar.ui.theme.SiPintarTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as SiPintarApp).container
        var signedIn by mutableStateOf<Boolean?>(null)
        // Hold the splash until we know which graph to open, so there is no onboarding flash.
        splash.setKeepOnScreenCondition { signedIn == null }
        lifecycleScope.launch { signedIn = container.session.load() != null }

        // Brand intro only on a cold launch, and never when the user turned animations off.
        val playIntro = savedInstanceState == null &&
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

        setContent {
            SiPintarTheme {
                var intro by rememberSaveable { mutableStateOf(playIntro) }
                Box(Modifier.fillMaxSize()) {
                    signedIn?.let { AppNav(container, startSignedIn = it) }
                    AnimatedVisibility(intro, enter = EnterTransition.None, exit = fadeOut(tween(320))) {
                        SplashIntro(onFinished = { intro = false })
                    }
                }
            }
        }
    }
}
