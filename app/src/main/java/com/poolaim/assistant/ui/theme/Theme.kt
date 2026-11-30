package com.poolaim.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val FeltGreen = Color(0xFF0E6B3A)
val FeltGreenDark = Color(0xFF0A5530)
val CushionGreen = Color(0xFF0B4F2B)
val RailWood = Color(0xFF3B2414)
val RailWoodLight = Color(0xFF5A3820)
val AccentGreen = Color(0xFF2EE88A)
val AccentGold = Color(0xFFFFC94D)
val Danger = Color(0xFFFF5C5C)
val EstimateBlue = Color(0xFF6EC6FF)
val SurfaceDark = Color(0xFF12161A)
val BackgroundDark = Color(0xFF0A0D10)

private val Scheme = darkColorScheme(
    primary = AccentGreen,
    onPrimary = Color(0xFF00210F),
    primaryContainer = Color(0xFF0F3D26),
    onPrimaryContainer = Color(0xFFB8F5D2),
    secondary = AccentGold,
    onSecondary = Color(0xFF2A1F00),
    secondaryContainer = Color(0xFF3A2F10),
    onSecondaryContainer = Color(0xFFFFE6A8),
    tertiary = EstimateBlue,
    background = BackgroundDark,
    onBackground = Color(0xFFE6EAED),
    surface = SurfaceDark,
    onSurface = Color(0xFFE6EAED),
    surfaceVariant = Color(0xFF1C2329),
    onSurfaceVariant = Color(0xFFB4BEC6),
    surfaceContainer = Color(0xFF161B20),
    surfaceContainerHigh = Color(0xFF1C2228),
    outline = Color(0xFF3A444C),
    error = Danger,
)

private val AppTypography = Typography().let { t ->
    t.copy(
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
    )
}

@Composable
fun PoolAimTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = AppTypography, content = content)
}
