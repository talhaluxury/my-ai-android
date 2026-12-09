package com.myai.core.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * MY AI palette. One calm indigo accent on warm-neutral (light) or near-black (dark) surfaces.
 * Green and blue are reserved for the offline / online mode so mode is readable at a glance.
 */
internal val LightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF4F46E5),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE8E7FD),
    onPrimaryContainer = Color(0xFF1E1B6B),
    secondary = Color(0xFF5C5A66),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEAE8EF),
    onSecondaryContainer = Color(0xFF1F1E26),
    tertiary = Color(0xFF0F7B5F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDDF4EC),
    onTertiaryContainer = Color(0xFF053D2F),
    background = Color(0xFFFAF9F7),
    onBackground = Color(0xFF1C1B1A),
    surface = Color(0xFFFAF9F7),
    onSurface = Color(0xFF1C1B1A),
    surfaceVariant = Color(0xFFEEECE8),
    onSurfaceVariant = Color(0xFF6B6862),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5F3F0),
    surfaceContainer = Color(0xFFF0EEEA),
    surfaceContainerHigh = Color(0xFFEAE8E3),
    surfaceContainerHighest = Color(0xFFE4E1DC),
    outline = Color(0xFF9B978F),
    outlineVariant = Color(0xFFE0DDD7),
    error = Color(0xFFC0362C),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFBE4E1),
    onErrorContainer = Color(0xFF5C120C),
)

internal val DarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFA5A3FF),
    onPrimary = Color(0xFF1B1857),
    primaryContainer = Color(0xFF2B2966),
    onPrimaryContainer = Color(0xFFE3E2FF),
    secondary = Color(0xFFB5B3BF),
    onSecondary = Color(0xFF26252D),
    secondaryContainer = Color(0xFF34333C),
    onSecondaryContainer = Color(0xFFE6E4EC),
    tertiary = Color(0xFF5CD6AE),
    onTertiary = Color(0xFF00382A),
    tertiaryContainer = Color(0xFF12352B),
    onTertiaryContainer = Color(0xFFBDF1DF),
    background = Color(0xFF0F0F11),
    onBackground = Color(0xFFECEBEE),
    surface = Color(0xFF0F0F11),
    onSurface = Color(0xFFECEBEE),
    surfaceVariant = Color(0xFF1E1E23),
    onSurfaceVariant = Color(0xFFA09FA8),
    surfaceContainerLowest = Color(0xFF0A0A0C),
    surfaceContainerLow = Color(0xFF151518),
    surfaceContainer = Color(0xFF1A1A1E),
    surfaceContainerHigh = Color(0xFF212126),
    surfaceContainerHighest = Color(0xFF2A2A30),
    outline = Color(0xFF6E6D76),
    outlineVariant = Color(0xFF2E2E35),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF4A0A05),
    errorContainer = Color(0xFF4A1612),
    onErrorContainer = Color(0xFFFFDAD6),
)

/** Colours that Material 3 has no slot for. Read with `MaterialTheme.myAi`. */
@Immutable
data class MyAiExtras(
    val offline: Color,
    val offlineContainer: Color,
    val online: Color,
    val onlineContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val userBubble: Color,
    val onUserBubble: Color,
    val codeBackground: Color,
    val codeBorder: Color,
    val isDark: Boolean,
)

internal val LightExtras = MyAiExtras(
    offline = Color(0xFF0F7B5F),
    offlineContainer = Color(0xFFDDF4EC),
    online = Color(0xFF1D63B8),
    onlineContainer = Color(0xFFE3EEFB),
    warning = Color(0xFF9A4A07),
    warningContainer = Color(0xFFFEF0D6),
    userBubble = Color(0xFFECEBF9),
    onUserBubble = Color(0xFF1C1B1A),
    codeBackground = Color(0xFFF3F1EE),
    codeBorder = Color(0xFFE0DDD7),
    isDark = false,
)

internal val DarkExtras = MyAiExtras(
    offline = Color(0xFF5CD6AE),
    offlineContainer = Color(0xFF12352B),
    online = Color(0xFF7DB4F5),
    onlineContainer = Color(0xFF12294A),
    warning = Color(0xFFF5B94C),
    warningContainer = Color(0xFF3A2A0A),
    userBubble = Color(0xFF24243A),
    onUserBubble = Color(0xFFECEBEE),
    codeBackground = Color(0xFF17171B),
    codeBorder = Color(0xFF2E2E35),
    isDark = true,
)

internal val LocalMyAiExtras = staticCompositionLocalOf { LightExtras }
