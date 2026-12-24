package com.sarx.kmlrecorder.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val FieldBackground = Color(0xFF0B1220)
val FieldSurface = Color(0xFF121C2E)
val FieldSurfaceVariant = Color(0xFF1B2942)
val FieldBorder = Color(0xFF283A5A)
val SignalReady = Color(0xFF22C55E)
val SignalReadyBg = Color(0xFF0D2E1D)
val SignalWeak = Color(0xFFF59E0B)
val SignalWeakBg = Color(0xFF332208)
val SignalError = Color(0xFFEF4444)
val SignalErrorBg = Color(0xFF351313)
val AccentBlue = Color(0xFF38BDF8)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)

private val FieldColorScheme = darkColorScheme(
    primary = SignalReady,
    onPrimary = Color(0xFF042411),
    primaryContainer = SignalReadyBg,
    onPrimaryContainer = Color(0xFFBBF7D0),
    secondary = AccentBlue,
    onSecondary = Color(0xFF062030),
    secondaryContainer = FieldSurfaceVariant,
    onSecondaryContainer = TextPrimary,
    tertiary = SignalWeak,
    background = FieldBackground,
    onBackground = TextPrimary,
    surface = FieldSurface,
    onSurface = TextPrimary,
    surfaceVariant = FieldSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    outline = FieldBorder,
    error = SignalError,
    errorContainer = SignalErrorBg,
    onErrorContainer = Color(0xFFFECACA)
)

@Composable
fun SarxKmlRecorderTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FieldColorScheme,
        content = content
    )
}
