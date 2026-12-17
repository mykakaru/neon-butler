package com.neon.butler.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object NeonTokens {
    val CardFillTop = Color(0xB02C2236)
    val CardFillBottom = Color(0xA61E1828)
    val CardStroke = Color(0x24FFFFFF)

    val AppBg = Color(0xFF15111B)
    val Surface1 = Color(0xFF1F1927)
    val Surface2 = Color(0xFF2A2234)
    val Outline = Color(0xFF3A3046)
    val SheetFill = Color(0xEB1E1826)

    val Text1 = Color(0xFFF5F0FA)
    val Text2 = Color(0xB8E6DDF0)
    val Text3 = Color(0x80E6DDF0)
    val FillGhost = Color(0x1FFFFFFF)

    val AccentNeon = Color(0xFFC9A7FF)
    val AccentSakura = Color(0xFFFF9EC7)
    val AccentGpt = Color(0xFF7FE0C2)
    val AccentGemini = Color(0xFF8AB4FF)
    val AccentH = Color(0xFF7FD4F5)
    val AccentAstra = Color(0xFF7FE0C2)
    val AccentSol = Color(0xFFB8E07A)
    val CodeBg = Color(0xFF120E17)
    val AccentC = Color(0xFF8AB4FF)
    val AccentOpus = Color(0xFFFFB38A)

    val StateIdle = Color(0xFF9AE6B4)
    val StateRun = Color(0xFFFFC37A)
    val StateErr = Color(0xFFFF7A8A)
    val OnAccent = Color(0xFF241A33)

    val PrimaryGradientBrush = Brush.linearGradient(
        colors = listOf(AccentNeon, AccentSakura),
        start = Offset(0f, 0f),
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
    )
}

private val NeonDarkColorScheme = darkColorScheme(
    primary = NeonTokens.AccentNeon,
    onPrimary = NeonTokens.OnAccent,
    secondary = NeonTokens.AccentSakura,
    onSecondary = NeonTokens.OnAccent,
    background = NeonTokens.AppBg,
    onBackground = NeonTokens.Text1,
    surface = NeonTokens.Surface1,
    onSurface = NeonTokens.Text1,
    surfaceVariant = NeonTokens.Surface2,
    onSurfaceVariant = NeonTokens.Text2,
    outline = NeonTokens.Outline,
    error = NeonTokens.StateErr,
    onError = NeonTokens.OnAccent
)

private val NeonTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.SemiBold,
        color = NeonTokens.Text1
    ),
    titleMedium = TextStyle(
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
        color = NeonTokens.Text1
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 23.sp,
        color = NeonTokens.Text1
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 22.sp,
        color = NeonTokens.Text2
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = NeonTokens.Text1
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Normal,
        color = NeonTokens.Text3
    )
)

@Composable
fun NeonButlerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NeonDarkColorScheme,
        typography = NeonTypography,
        content = content
    )
}
