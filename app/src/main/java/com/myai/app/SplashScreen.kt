package com.myai.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.myai.core.ui.MyAiLogo
import kotlinx.coroutines.delay

/**
 * In-app splash: the logo eases in, the tagline follows, then [onFinished] runs after about 1.1 s.
 * It does no loading (nothing is initialised here), so keep it short. The system splash that Android
 * 12+ shows before this uses the same background colour (see values/themes.xml and values-v31).
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val done by rememberUpdatedState(onFinished)
    val logo = remember { Animatable(0f) }
    val tagline = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        logo.animateTo(1f, tween(550, easing = FastOutSlowInEasing))
        tagline.animateTo(1f, tween(350))
        delay(250)
        done()
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MyAiLogo(
            size = 88.dp,
            modifier = Modifier.graphicsLayer {
                alpha = logo.value
                scaleX = 0.85f + 0.15f * logo.value
                scaleY = 0.85f + 0.15f * logo.value
            },
        )
        Text(
            "MY AI",
            Modifier.padding(top = 24.dp).graphicsLayer { alpha = logo.value },
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            "Private AI that runs on your phone",
            Modifier.padding(top = 8.dp).graphicsLayer { alpha = tagline.value },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
