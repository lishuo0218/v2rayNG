package com.v2ray.ang.ui.ubte

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.v2ray.ang.dto.ubte.UbteThemeMode

@Immutable
data class UbtePalette(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val well: Color,
    val hairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentCyan: Color,
    val connected: Color,
    val connectedSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
)

private val LightPalette = UbtePalette(
    isDark = false,
    canvas = Color(0xFFF3F5F9),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFFFFFFF),
    well = Color(0xFFEAEEF5),
    hairline = Color(0xFFE1E7F0),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textTertiary = Color(0xFF8391A6),
    accent = Color(0xFF2563EB),
    accentSoft = Color(0xFFEFF6FF),
    accentCyan = Color(0xFF0891B2),
    connected = Color(0xFF10B981),
    connectedSoft = Color(0xFFECFDF5),
    warning = Color(0xFFD97706),
    warningSoft = Color(0xFFFFFBEB),
    danger = Color(0xFFEF4444),
    dangerSoft = Color(0xFFFEF2F2),
)

private val DarkPalette = UbtePalette(
    isDark = true,
    canvas = Color(0xFF090D16),
    surface = Color(0xFF111827),
    surfaceElevated = Color(0xFF161F31),
    well = Color(0xFF192234),
    hairline = Color(0xFF1F2A3D),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFF94A3B8),
    textTertiary = Color(0xFF64748B),
    accent = Color(0xFF60A5FA),
    accentSoft = Color(0xFF172554),
    accentCyan = Color(0xFF22D3EE),
    connected = Color(0xFF34D399),
    connectedSoft = Color(0xFF062C22),
    warning = Color(0xFFFBBF24),
    warningSoft = Color(0xFF2E2105),
    danger = Color(0xFFF87171),
    dangerSoft = Color(0xFF2F1418),
)

private val UbteLightColors = lightColorScheme(
    primary = LightPalette.accent,
    onPrimary = Color.White,
    primaryContainer = LightPalette.accentSoft,
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = LightPalette.accentCyan,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFECFEFF),
    onSecondaryContainer = Color(0xFF155E75),
    tertiary = LightPalette.connected,
    onTertiary = Color.White,
    error = LightPalette.danger,
    onError = Color.White,
    errorContainer = LightPalette.dangerSoft,
    onErrorContainer = Color(0xFF991B1B),
    background = LightPalette.canvas,
    onBackground = LightPalette.textPrimary,
    surface = LightPalette.surface,
    onSurface = LightPalette.textPrimary,
    surfaceVariant = LightPalette.well,
    onSurfaceVariant = LightPalette.textSecondary,
    outline = LightPalette.hairline,
    outlineVariant = LightPalette.hairline,
)

private val UbteDarkColors = darkColorScheme(
    primary = DarkPalette.accent,
    onPrimary = Color(0xFF0B1120),
    primaryContainer = DarkPalette.accentSoft,
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = DarkPalette.accentCyan,
    onSecondary = Color(0xFF082F49),
    secondaryContainer = Color(0xFF0E3A4A),
    onSecondaryContainer = Color(0xFFCFFAFE),
    tertiary = DarkPalette.connected,
    onTertiary = Color(0xFF04261D),
    error = DarkPalette.danger,
    onError = Color(0xFF3B0A0D),
    errorContainer = DarkPalette.dangerSoft,
    onErrorContainer = Color(0xFFFECACA),
    background = DarkPalette.canvas,
    onBackground = DarkPalette.textPrimary,
    surface = DarkPalette.surface,
    onSurface = DarkPalette.textPrimary,
    surfaceVariant = DarkPalette.well,
    onSurfaceVariant = DarkPalette.textSecondary,
    outline = DarkPalette.hairline,
    outlineVariant = DarkPalette.hairline,
)

val LocalUbtePalette = staticCompositionLocalOf { LightPalette }

object UbteThemeTokens {
    val palette: UbtePalette
        @Composable get() = LocalUbtePalette.current
}

@Composable
fun UbteTheme(
    themeMode: UbteThemeMode = UbteThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        UbteThemeMode.SYSTEM -> systemDark
        UbteThemeMode.LIGHT -> false
        UbteThemeMode.DARK -> true
    }
    val palette = if (darkTheme) DarkPalette else LightPalette
    val colors = if (darkTheme) UbteDarkColors else UbteLightColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            WindowCompat.getInsetsController(activity.window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalUbtePalette provides palette) {
        MaterialTheme(
            colorScheme = colors,
            content = content,
        )
    }
}
