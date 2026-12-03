package com.rollandostudio.universaltvcast.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.rollandostudio.universaltvcast.ui.TvCastTheme

class TvActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TvCastTheme { TvApp() } }
    }
}

@Composable
fun TvApp() {
    val screen = TvNav.current
    BackHandler(enabled = TvNav.stack.size > 1) {
        if (screen == Screen.Player) com.rollandostudio.universaltvcast.cast.TvCast.stop()
        TvNav.back()
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Changement d'écran : fondu enchaîné, le nouvel écran arrive avec un léger zoom.
        AnimatedContent(screen, transitionSpec = {
            (fadeIn(tween(320)) + scaleIn(tween(320), initialScale = 0.97f)) togetherWith fadeOut(tween(200))
        }, label = "screen") { s ->
            when (s) {
                Screen.Home -> WithMenu(s) { HomeScreen() }
                Screen.Search, Screen.Channels, Screen.Ambiance, Screen.Settings -> WithMenu(s) { SoonScreen(s) }
                is Screen.Folder -> WithMenu(Screen.Home) { FolderScreen(s) }
                Screen.Player -> PlayerScreen()
            }
        }
    }
}
