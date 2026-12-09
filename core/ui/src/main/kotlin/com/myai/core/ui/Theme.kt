package com.myai.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import com.myai.core.model.ThemeMode

/** Same signature as the previous skeleton theme, so `MainActivity` needs no change. */
@Composable
fun MyAiTheme(themeMode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    // The skeleton used Android 12+ dynamic colour. A fixed brand palette is used instead so the
    // offline/online colours stay meaningful and the app looks the same on every phone.
    CompositionLocalProvider(LocalMyAiExtras provides if (dark) DarkExtras else LightExtras) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = MyAiTypography,
            shapes = MyAiShapes,
            content = content,
        )
    }
}

val MaterialTheme.myAi: MyAiExtras
    @Composable @ReadOnlyComposable get() = LocalMyAiExtras.current
