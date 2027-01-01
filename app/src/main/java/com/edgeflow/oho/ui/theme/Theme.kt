package com.edgeflow.oho.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.edgeflow.oho.core.model.ThemeMode

/**
 * Samsung One UI 7 / Good Lock inspired color system:
 * - Pitch-black AMOLED dark surfaces (#010102) with elevated #17191F cards and One UI Blue (#387AFF)
 * - Soft cool-gray One UI light surfaces (#F2F2F7) with pure white (#FFFFFF) cards and One UI Blue (#0381FE)
 */
private val OneUiDarkColors = darkColorScheme(
    primary = Color(0xFF387AFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1A3668),
    onPrimaryContainer = Color(0xFFDCE8FF),
    secondary = Color(0xFF4FC3F7),
    onSecondary = Color(0xFF04222B),
    background = Color(0xFF010102),
    onBackground = Color(0xFFF4F6FA),
    surface = Color(0xFF010102),
    onSurface = Color(0xFFF4F6FA),
    surfaceVariant = Color(0xFF17191F),
    onSurfaceVariant = Color(0xFF9AA3B2),
    outline = Color(0xFF282C37),
    error = Color(0xFFFF6B6B)
)

private val OneUiLightColors = lightColorScheme(
    primary = Color(0xFF0381FE),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBFF),
    onPrimaryContainer = Color(0xFF00346B),
    secondary = Color(0xFF008CFF),
    onSecondary = Color.White,
    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF121417),
    surface = Color(0xFFF2F2F7),
    onSurface = Color(0xFF121417),
    surfaceVariant = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFF636B78),
    outline = Color(0xFFE4E7EE),
    error = Color(0xFFD93025)
)

private val OneUiTypography = Typography(
    headlineMedium = TextStyle(fontSize = 27.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 19.5.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.5.sp),
    labelMedium = TextStyle(fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun EdgeFlowTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val scheme = if (dark) OneUiDarkColors else OneUiLightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = OneUiTypography,
        content = content
    )
}
