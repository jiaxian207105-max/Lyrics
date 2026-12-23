package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val StageDarkColorScheme = darkColorScheme(
    primary = CoralGlow,
    onPrimary = OnCoralDark,
    primaryContainer = CoralContainerDark,
    onPrimaryContainer = CoralSoft,
    secondary = ElectricIndigo,
    onSecondary = Color(0xFF0A1438),
    secondaryContainer = IndigoContainerDark,
    onSecondaryContainer = Color(0xFFD5E0FF),
    tertiary = MintLive,
    onTertiary = Color(0xFF032A1C),
    tertiaryContainer = MintContainerDark,
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = ObsidianBg,
    onBackground = InkPrimaryDark,
    surface = StageSurface,
    onSurface = InkPrimaryDark,
    surfaceVariant = StageSurfaceHigh,
    onSurfaceVariant = InkSecondaryDark,
    outline = StageSurfaceBorder,
    outlineVariant = Color(0xFF202438)
)

private val PearlLightColorScheme = lightColorScheme(
    primary = VermilionPrimary,
    onPrimary = Color.White,
    primaryContainer = VermilionContainer,
    onPrimaryContainer = OnVermilionContainer,
    secondary = CobaltSecondary,
    onSecondary = Color.White,
    secondaryContainer = CobaltContainer,
    onSecondaryContainer = Color(0xFF102070),
    tertiary = EmeraldTertiary,
    onTertiary = Color.White,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = Color(0xFF053827),
    background = IvoryBg,
    onBackground = InkPrimaryLight,
    surface = PaperSurface,
    onSurface = InkPrimaryLight,
    surfaceVariant = PaperSurfaceHigh,
    onSurfaceVariant = InkSecondaryLight,
    outline = PaperBorder,
    outlineVariant = Color(0xFFECE6DC)
)

val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun LyricFlowTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) StageDarkColorScheme else PearlLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
